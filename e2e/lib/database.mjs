// The MySQL or MariaDB database that the servers of a network share: one that is there already (E2E_DATABASE),
// or one of our own, started for the run from a MariaDB that is installed on this machine.

import { execFile, execFileSync, spawn } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync } from 'node:fs'
import { connect, createServer } from 'node:net'
import { delimiter, dirname, join } from 'node:path'
import { promisify } from 'node:util'
import { createCertificate } from './certificate.mjs'
import { RUN } from './config.mjs'
import { sleep, until } from './wait.mjs'

const WINDOWS = process.platform === 'win32'

/** Of our own database, which only this machine can reach and which is gone after the run. */
const LOGIN = { username: 'e2e', password: 'e2e' }

/**
 * Starts a database for this run if there is none, and says how to reach it.
 *
 * @returns {Promise<string | null>} an address like mysql://user:password@127.0.0.1:3306, or null if there is nothing to
 *          start
 */
export async function startDatabase () {
  if (process.env.E2E_DATABASE) {
    const server = new DatabaseServer(process.env.E2E_DATABASE)
    // Asked for by name: not being there is a failure, not a reason to skip anything.
    await until(() => server.query('SELECT 1'), { timeout: 60_000, message: `${server} to answer` })
    return process.env.E2E_DATABASE
  }
  const programs = installedMariaDb()
  if (!programs) return null
  const folder = join(RUN, 'mariadb')
  mkdirSync(folder, { recursive: true })
  const data = join(folder, 'data')
  execFileSync(programs.install, [`--datadir=${data}`, ...(WINDOWS ? ['--silent'] : ['--auth-root-authentication-method=normal', '--skip-test-db'])],
    { stdio: 'ignore' })
  const certificate = createCertificate(join(folder, 'certificate'), join(dirname(process.env.E2E_JAVA), WINDOWS ? 'keytool.exe' : 'keytool'))
  if (certificate) process.env.E2E_DATABASE_TRUST_STORE = certificate.trustStore
  const port = await freePort()
  const running = spawnWhileThisRuns(programs.server, [
    '--no-defaults', `--datadir=${data}`, `--port=${port}`, '--bind-address=127.0.0.1', ...(WINDOWS ? [] : [`--socket=${join(folder, 'socket')}`]),
    `--log-error=${join(folder, 'mariadb.log')}`, '--innodb-buffer-pool-size=64M', '--performance-schema=OFF', '--skip-log-bin',
    ...(certificate ? [`--ssl-cert=${certificate.cert}`, `--ssl-key=${certificate.key}`] : [])
  ])
  const root = new DatabaseServer(`mysql://root@127.0.0.1:${port}`)
  await until(() => {
    if (running.exitCode !== null) throw new Error(`MariaDB ended with ${running.exitCode}, see ${folder}`)
    return root.query('SELECT 1')
  }, { timeout: 60_000, message: 'MariaDB to start' })
  await root.query(`CREATE USER '${LOGIN.username}'@'%' IDENTIFIED BY '${LOGIN.password}'; GRANT ALL ON *.* TO '${LOGIN.username}'@'%' WITH GRANT OPTION`)
  return `mysql://${LOGIN.username}:${LOGIN.password}@127.0.0.1:${port}`
}

/**
 * Starts a program that ends with this process, however that ends - even killed, or by closing the window. In between is
 * a process that only waits for its input to be closed, which the system does in all these cases. `stdin.end()` on what
 * this returns ends the program earlier.
 */
export function spawnWhileThisRuns (program, args, variables = {}) {
  const guard = `
    const [program, ...args] = process.argv.slice(1)
    const child = require('node:child_process').spawn(program, args, { stdio: 'ignore', windowsHide: true })
    child.on('error', () => process.exit(1)).on('exit', code => process.exit(code ?? 1))
    process.stdin.on('error', () => child.kill('SIGKILL')).on('close', () => child.kill('SIGKILL')).resume()`
  const running = spawn(process.execPath, ['--input-type=commonjs', '-e', guard, '--', program, ...args],
    { stdio: ['pipe', 'ignore', 'ignore'], windowsHide: true, env: { ...process.env, ...variables } })
  // Nobody has to stop it for this process to end.
  running.unref()
  running.stdin.unref()
  return running
}

/** What it takes to run a MariaDB, from E2E_MARIADB_HOME, the usual folder on Windows or the PATH. */
function installedMariaDb () {
  const programFiles = process.env.ProgramFiles ?? ''
  const folders = [
    process.env.E2E_MARIADB_HOME && join(process.env.E2E_MARIADB_HOME, 'bin'),
    ...(WINDOWS && existsSync(programFiles) ? readdirSync(programFiles).filter(name => /^MariaDB /.test(name)).sort().reverse() : [])
      .map(name => join(programFiles, name, 'bin')),
    ...(process.env.PATH ?? '').split(delimiter), '/usr/sbin'
  ].filter(Boolean)
  const program = name => folders.map(folder => join(folder, name + (WINDOWS ? '.exe' : ''))).find(existsSync)
  const programs = { server: program('mariadbd'), install: program('mariadb-install-db'), client: program('mariadb') }
  return Object.values(programs).every(Boolean) ? programs : null
}

function client () {
  if (client.found) return client.found
  const folders = (process.env.PATH ?? '').split(delimiter)
  const onPath = ['mariadb', 'mysql'].flatMap(name => folders.map(folder => join(folder, name + (WINDOWS ? '.exe' : '')))).find(existsSync)
  client.found = installedMariaDb()?.client ?? onPath
  if (!client.found) throw new Error('E2E_DATABASE needs the program "mysql" or "mariadb" to create the databases with.')
  return client.found
}

/** A database server, asked with its own command line client. */
export class DatabaseServer {
  constructor (address) {
    const url = new URL(address)
    this.host = url.hostname
    this.port = Number(url.port || 3306)
    this.username = decodeURIComponent(url.username)
    this.password = decodeURIComponent(url.password)
  }

  /** Runs SQL and returns the rows, each a list of texts (NULL is null). */
  async query (sql, database) {
    const { stdout } = await promisify(execFile)(client(), [
      '--no-defaults', '--protocol=TCP', `--host=${this.host}`, `--port=${this.port}`, `--user=${this.username}`,
      '--default-character-set=utf8mb4', '--batch', '--skip-column-names', `--execute=${sql}`, ...(database ? [database] : [])
    ], { env: { ...process.env, MYSQL_PWD: this.password }, encoding: 'utf8', windowsHide: true, timeout: 30_000 })
    const rows = stdout.split(/\r?\n/).filter(Boolean).map(line => line.split('\t').map(value => value === 'NULL' ? null : value))
    // A statement without a result is an answer, too.
    return rows.length ? rows : [[]]
  }

  /**
   * Creates a user with every right on the database `schema`, nobody has logged in as it so far.
   *
   * @param {{old?: boolean, only?: string}} options `old`: with the login from before MySQL 8; `only`: a condition such as
   *        REQUIRE SSL
   */
  async createUser (name, password, schema, { old = false, only = '' } = {}) {
    // MariaDB has never changed its default, and has a syntax of its own for it.
    const method = old && await this.isMySql8() ? 'WITH mysql_native_password BY' : 'BY'
    await this.query(`DROP USER IF EXISTS '${name}'@'%'; CREATE USER '${name}'@'%' IDENTIFIED ${method} '${password}' ${only};
      GRANT ALL PRIVILEGES ON ${schema}.* TO '${name}'@'%'; FLUSH PRIVILEGES`)
  }

  /** Whether it is MySQL with the login of today, caching_sha2_password: not MariaDB, not MySQL 5. */
  async isMySql8 () {
    const [[version]] = await this.query('SELECT version()')
    return !/mariadb/i.test(version) && parseInt(version) >= 8
  }

  toString () { return `the database at ${this.host}:${this.port}` }
}

/**
 * Stands between one server and the database, so that a scenario can take the database away from this server without
 * stopping it for the others - and without being allowed to stop it.
 */
export class DatabaseLine {
  #connections = new Set()
  #opened = 0

  /**
   * Set before the server starts: its connections are not equally fast, the second takes this many milliseconds longer
   * for every message, the third twice as long and so on, up to the fourth. So whatever the server hands in at the same
   * time reaches the database in another order.
   */
  uneven = 0

  constructor (server) { this.server = server }

  async open () {
    this.listener = createServer(near => {
      const far = connect(this.server.port, this.server.host)
      const connection = { near, far }
      this.#connections.add(connection)
      for (const [socket, other] of [[near, far], [far, near]]) {
        socket.on('error', () => {})
        socket.on('close', () => {
          other.destroy()
          this.#connections.delete(connection)
        })
      }
      const slower = this.uneven * (this.#opened++ % 4)
      if (slower) near.on('data', data => setTimeout(() => far.write(data), slower))
      else near.pipe(far)
      far.pipe(near)
    })
    await new Promise((resolve, reject) => {
      this.listener.once('error', reject)
      this.listener.listen(this.port ?? 0, '127.0.0.1', resolve)
    })
    this.port = this.listener.address().port
    return this
  }

  /** As if the database was stopped: open connections break, new ones are refused. */
  async cut () {
    const closed = new Promise(resolve => this.listener.close(resolve))
    await this.drop()
    await closed
  }

  /** As if a firewall closed the open connections: new ones get through. */
  async drop () {
    this.#connections.forEach(({ near, far }) => {
      near.destroy()
      far.destroy()
    })
    // The sockets of the server need a moment to notice.
    await sleep(100)
  }

  async close () { if (this.listener.listening) await this.cut() }
}

async function freePort () {
  return new Promise((resolve, reject) => {
    const probe = createServer()
    probe.once('error', reject)
    probe.listen(0, '127.0.0.1', () => {
      const { port } = probe.address()
      probe.close(() => resolve(port))
    })
  })
}
