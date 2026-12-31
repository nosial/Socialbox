package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

public class DatabaseConnectionTest
{
    @Test
    public void testPagesSql()
    {
        assertEquals("(SELECT * FROM t WHERE k=? AND modseq>? ORDER BY modseq LIMIT ?)", DatabaseConnection.pagesSql("SELECT * FROM t", "k", 1));
        String three = DatabaseConnection.pagesSql("SELECT * FROM t", "k", 3);
        assertEquals(2, three.split(" UNION ALL ").length - 1);
        assertEquals(9, three.chars().filter(c -> c == '?').count());
        assertEquals(64, DatabaseConnection.PAGES_PER_STATEMENT);
    }

    @Test
    public void testACollectionTakesOnePlaceholderPerValue()
    {
        String sql = "DELETE FROM t WHERE a=? AND b IN (?) AND c=?";
        assertEquals("DELETE FROM t WHERE a=? AND b IN (?, ?, ?) AND c=?", DatabaseConnection.expand(sql, 1L, List.of("x", "y", "z"), null));
        assertArrayEquals(new Object[]{1L, "x", "y", "z", null}, DatabaseConnection.flatten(1L, List.of("x", "y", "z"), null));

        assertEquals(sql, DatabaseConnection.expand(sql, 1L, Set.of("x"), 2L));
        assertArrayEquals(new Object[]{1L, "x", 2L}, DatabaseConnection.flatten(1L, Set.of("x"), 2L));
        assertSame(sql, DatabaseConnection.expand(sql, 1L, new byte[]{1, 2}, 2L));
    }

    @Test
    public void testAnEmptyCollectionIsBoundToNull()
    {
        assertEquals("SELECT * FROM t WHERE a IN (?) AND b=?", DatabaseConnection.expand("SELECT * FROM t WHERE a IN (?) AND b=?", List.of(), 5));
        assertArrayEquals(new Object[]{null, 5}, DatabaseConnection.flatten(List.of(), 5));
    }

    @Test
    public void testAValueWithAQuestionMarkIsNoPlaceholder()
    {
        List<String> values = Arrays.asList("?", "') OR 1=1 --");
        assertEquals("SELECT * FROM t WHERE a IN (?, ?)", DatabaseConnection.expand("SELECT * FROM t WHERE a IN (?)", values));
    }

    @Test
    public void testTheLastPageDoesNotOverflow()
    {
        assertEquals(0, DatabaseConnection.offset(1, 50));
        assertEquals(50, DatabaseConnection.offset(2, 50));
        assertEquals((Integer.MAX_VALUE - 1L) * 100, DatabaseConnection.offset(Integer.MAX_VALUE, 100));
    }

    @Test
    public void testARefusedUuidIsTheCallersMistake()
    {
        assertEquals(StandardError.RPC_INVALID_ARGUMENTS, DatabaseConnection.refused("",
                new SQLException("Incorrect uuid value: '00000000-0000-8000-8000-000000000000' for column `s`.`files`.`file_uuid` at row 1")).getError());
        assertEquals(StandardError.INTERNAL_SERVER_ERROR, DatabaseConnection.refused("", new SQLException("Deadlock found")).getError());
    }
}
