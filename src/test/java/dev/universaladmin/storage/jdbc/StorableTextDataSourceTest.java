package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Against a stand-in for a {@code latin1} table that refuses what is not in that character set. */
class StorableTextDataSourceTest {

    private static final String INSERT = "\nINSERT INTO punishments (target_id, reason, created_at) VALUES (?, ?, ?)";

    private final DataSource pool = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final List<Map<Integer, Object>> saved = new ArrayList<>();
    private final StorableTextDataSource dataSource = new StorableTextDataSource(pool);
    /** What the database answers a text it does not know with. */
    private SQLException refusal = new SQLException("Incorrect string value: '\\xF0\\x9F\\x92\\x80' for column 'reason' at row 1", "HY000", 1366);

    @BeforeEach
    void setUp() throws SQLException {
        when(pool.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenAnswer(call -> statement(call.getArgument(0)));
        when(connection.prepareStatement(anyString(), anyInt())).thenAnswer(call -> statement(call.getArgument(0)));
        dataSource.refusing(Map.of("punishments", Set.of("latin1")));
    }

    @Test
    void savesTheBanWithoutTheCharacterTheTableDoesNotKnow() throws SQLException {
        assertEquals(1, insert(INSERT, "Fliegen übers Dach 💀 Ж"));

        assertEquals(List.of(Map.of(1, "069a79f4", 2, "Fliegen übers Dach ? ?", 3, 5L)), saved);
    }

    @Test
    void leavesATextAloneThatTheTableTakes() throws SQLException {
        insert(INSERT, "Schläge");

        assertEquals("Schläge", saved.get(0).get(2));
    }

    @Test
    void passesOnEveryOtherError() {
        refusal = new SQLException("Data too long for column 'reason' at row 1", "22001", 1406);
        assertSame(refusal, assertThrows(SQLException.class, () -> insert(INSERT, "💀")));
        // Nothing to replace: MySQL uses the same number for a text where a number belongs.
        refusal = new SQLException("Incorrect integer value: 'x' for column 'created_at' at row 1", "HY000", 1366);
        assertSame(refusal, assertThrows(SQLException.class, () -> insert(INSERT, "REFUSE")));
        assertEquals(List.of(), saved);
    }

    /** An extension decides for itself what a refused text means - its keys may be texts. */
    @Test
    void leavesOtherTablesAlone() {
        assertSame(refusal, assertThrows(SQLException.class,
                () -> insert("INSERT INTO ua_discord_links (a, b, c) VALUES (?, ?, ?)", "💀")));
    }

    @Test
    void isThePlainPoolWhenEveryTableStoresEverything() throws SQLException {
        dataSource.refusing(Map.of());

        assertSame(connection, dataSource.getConnection());
    }

    private int insert(String sql, String reason) throws SQLException {
        try (Connection used = dataSource.getConnection();
                PreparedStatement statement = used.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, "069a79f4");
            statement.setString(2, reason);
            statement.setLong(3, 5);
            return statement.executeUpdate();
        }
    }

    private PreparedStatement statement(String sql) throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        Map<Integer, Object> values = new TreeMap<>();
        doAnswer(call -> values.put(call.getArgument(0), call.getArgument(1))).when(statement).setString(anyInt(), any());
        doAnswer(call -> values.put(call.getArgument(0), call.getArgument(1))).when(statement).setLong(anyInt(), anyLong());
        when(statement.executeUpdate()).thenAnswer(call -> {
            String text = String.valueOf(values.get(2));
            if (text.equals("REFUSE") || !text.equals(inLatin1(text))) {
                throw refusal;
            }
            saved.add(Map.copyOf(values));
            return 1;
        });
        if (sql.equals("SELECT CONVERT(CONVERT(? USING latin1) USING utf8mb4)")) {
            ResultSet result = mock(ResultSet.class);
            when(result.getString(eq(1))).thenAnswer(call -> inLatin1(String.valueOf(values.get(1))));
            when(statement.executeQuery()).thenReturn(result);
        }
        return statement;
    }

    private static String inLatin1(String text) {
        Charset latin1 = StandardCharsets.ISO_8859_1;
        return new String(text.getBytes(latin1), latin1);
    }
}
