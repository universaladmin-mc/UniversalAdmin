# 0003 - Repository Pattern over JDBC Instead of an ORM

## Status

Accepted, amended in 2.0.0 (see [below](#amendment-200-one-modules-tables-are-that-modules-problem)).

## Context

Storage has to support SQLite (default, zero setup) and optionally
MySQL/MariaDB, be fully async (no blocking on the Paper main thread), and
must not let SQL queries leak into services/GUI/commands. The data volume
and schema complexity of an admin plugin is modest (a handful of tables per
module), not that of an enterprise system.

## Decision

- A `Repository<T, ID>` interface (async, `CompletableFuture`-based) as the
  only persistence abstraction services/actions know about.
- Concrete implementations write raw JDBC with `PreparedStatement` (no
  ORM/Hibernate/JPA), encapsulated in `*Repository` implementation classes
  in a `jdbc` subpackage.
- `HikariCP` as the connection pool, `sqlite-jdbc` and `mariadb-java-client`
  as the only drivers (the latter also for MySQL, see
  [../storage.md](../storage.md)).
- `Migration`/`MigrationRunner` for versioned, forward-only schema
  management with a `schema_version` table, instead of an external
  migration tool (Flyway/Liquibase).
- Dialect differences (auto-increment, upsert syntax) are handled per
  affected migration/repository method via
  `connection.getMetaData().getDatabaseProductName()`, not through a SQL
  abstraction layer.

## Consequences

- More manual work per query than with an ORM, but full control over the
  generated queries and no ORM learning curve/"magic" for contributors.
- Dialect differences have to be handled manually wherever they occur - see
  `AuditSchemaMigration`/`JdbcPlayerProfileRepository` as the pattern.
  Deliberately kept local instead of in a generic abstraction, as long as
  the number of affected spots stays small.
- Flyway/Liquibase would have brought more features (checksums, rollback
  scripts), but also an additional dependency and its own configuration
  file for a use case `MigrationRunner` covers in about 100 lines of code.

## Alternatives

- **JPA/Hibernate:** would save boilerplate for complex object graphs, but
  the domain models are deliberately simple, immutable records - ORM entity
  mapping (mutable proxies, lazy loading, session semantics) doesn't fit
  this model and would push it toward becoming mutable.
- **jOOQ or another query builder:** reduces string-SQL errors, but a
  codegen step/additional dependency isn't justified yet for a modest
  number of queries. Can be reconsidered if query complexity grows.

## Amendment (2.0.0): One Module's Tables Are That Module's Problem

All built-in modules shared one numbering for their migrations, and one
failure ended the start: a mistake in the table of a new, optional module
would have switched off bans, whitelist and everything else with it. Modules
developed at the same time also had to agree on numbers.

- **New built-in modules number their migrations from 1 in a namespace of
  their own**, the module's id - the mechanism extensions have had since API
  1.8. The shared numbering stays as it is for the modules that use it; moving
  them would mean rewriting `schema_version` on every server, for nothing.
- **A failure in a namespace fails the module it belongs to**, like an
  exception in its `onLoad`. A failure in the shared numbering still ends the
  start, because there nobody can tell who depends on the table.
- **The owner of a migration is noted when it is registered**
  (`MigrationRunner#register(Migration, Key)`, which
  `ModuleContext#registerMigration` calls with the module's id). The
  alternatives: deriving the module from the text of the namespace would fail
  silently for a namespace that is not a module id, and a method on `Module`
  that lists its namespaces could contradict what it registers.
- `MigrationRunner#runPending()` keeps throwing, for extensions that call it.
  The start uses `runPendingByOwner()`, which returns the failures.
