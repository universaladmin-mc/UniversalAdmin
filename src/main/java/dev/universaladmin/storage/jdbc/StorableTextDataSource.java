package dev.universaladmin.storage.jdbc;

import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;

/**
 * For tables that could not be converted to utf8mb4 (see
 * {@link Utf8mb4Tables}): saves a row the database refuses because of a
 * character once more, with {@code ?} for what the table does not know. A ban
 * whose reason lost an emoji is better than no ban.
 *
 * <p>Only for UniversalAdmin's own tables, and only for those that need it:
 * without any, this is the plain pool. An {@code executeBatch} is not repeated,
 * since part of it may be saved already - only imports use one, and they say
 * that nothing was imported.
 */
final class StorableTextDataSource implements DataSource {

    /** "Incorrect string value" - MySQL uses it for other values, too, but then there is no text to change. */
    private static final int REFUSED_TEXT = 1366;

    private static final Pattern WRITTEN_TABLE = Pattern.compile(
            "\\s*(?:INSERT\\s+(?:IGNORE\\s+)?INTO|REPLACE\\s+INTO|UPDATE)\\s+(\\w+).*", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final DataSource pool;
    private volatile Map<String, Set<String>> refusing = Map.of();

    StorableTextDataSource(DataSource pool) {
        this.pool = pool;
    }

    /** @param refusing the character sets of the tables that do not take every character, by table */
    void refusing(Map<String, Set<String>> refusing) {
        this.refusing = Map.copyOf(refusing);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return refusing.isEmpty() ? pool.getConnection() : watched(pool.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return pool.getConnection(username, password);
    }

    private Connection watched(Connection connection) {
        return proxy(Connection.class, (method, args) -> {
            Object result = invoke(connection, method, args);
            if (result instanceof PreparedStatement statement && args[0] instanceof String sql) {
                Matcher written = WRITTEN_TABLE.matcher(sql);
                Set<String> charsets = written.matches() ? refusing.get(written.group(1)) : null;
                return charsets == null ? statement : watched(connection, statement, charsets);
            }
            return result;
        });
    }

    private static PreparedStatement watched(Connection connection, PreparedStatement statement, Set<String> charsets) {
        Map<Integer, String> texts = new HashMap<>();
        return proxy(PreparedStatement.class, (method, args) -> {
            String name = method.getName();
            if (name.equals("clearParameters")) {
                texts.clear();
            } else if (name.startsWith("set") && args.length > 1 && args[0] instanceof Integer index) {
                if (args[1] instanceof String text) {
                    texts.put(index, text);
                } else {
                    texts.remove(index);
                }
            }
            try {
                return invoke(statement, method, args);
            } catch (SQLException e) {
                boolean executed = args == null && (name.equals("execute") || name.equals("executeUpdate") || name.equals("executeLargeUpdate"));
                if (!executed || e.getErrorCode() != REFUSED_TEXT || !replaceUnknown(connection, statement, texts, charsets)) {
                    throw e;
                }
                return invoke(statement, method, args);
            }
        });
    }

    /** @return whether there was anything to replace */
    private static boolean replaceUnknown(Connection connection, PreparedStatement statement, Map<Integer, String> texts,
            Set<String> charsets) throws SQLException {
        boolean replaced = false;
        for (Map.Entry<Integer, String> text : texts.entrySet()) {
            String storable = text.getValue();
            for (String charset : charsets) {
                // The database knows its character sets best; it puts a ? for what is not in one.
                try (PreparedStatement convert = connection.prepareStatement(
                        "SELECT CONVERT(CONVERT(? USING " + charset + ") USING utf8mb4)")) {
                    convert.setString(1, storable);
                    try (ResultSet result = convert.executeQuery()) {
                        result.next();
                        storable = result.getString(1);
                    }
                }
            }
            if (!storable.equals(text.getValue())) {
                statement.setString(text.getKey(), storable);
                replaced = true;
            }
        }
        return replaced;
    }

    private static <T> T proxy(Class<T> type, Call call) {
        return type.cast(Proxy.newProxyInstance(StorableTextDataSource.class.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> call.on(method, args)));
    }

    private static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    @FunctionalInterface
    private interface Call {
        Object on(Method method, Object[] args) throws Throwable;
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        return type.isInstance(this) ? type.cast(this) : pool.unwrap(type);
    }

    @Override
    public boolean isWrapperFor(Class<?> type) throws SQLException {
        return type.isInstance(this) || pool.isWrapperFor(type);
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return pool.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter writer) throws SQLException {
        pool.setLogWriter(writer);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        pool.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return pool.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return pool.getParentLogger();
    }
}
