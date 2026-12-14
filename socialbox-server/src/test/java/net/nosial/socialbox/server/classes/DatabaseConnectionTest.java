package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
