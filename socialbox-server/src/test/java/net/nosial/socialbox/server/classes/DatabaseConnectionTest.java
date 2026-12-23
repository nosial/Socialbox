package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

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

    @Test
    public void testARefusedUuidIsTheCallersMistake()
    {
        assertEquals(StandardError.RPC_INVALID_ARGUMENTS, DatabaseConnection.refused("",
                new SQLException("Incorrect uuid value: '00000000-0000-8000-8000-000000000000' for column `s`.`files`.`file_uuid` at row 1")).getError());
        assertEquals(StandardError.INTERNAL_SERVER_ERROR, DatabaseConnection.refused("", new SQLException("Deadlock found")).getError());
    }
}
