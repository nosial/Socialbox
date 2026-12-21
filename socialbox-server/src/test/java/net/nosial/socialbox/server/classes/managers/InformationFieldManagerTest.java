package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.server.enums.DatabaseTable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class InformationFieldManagerTest
{
    @Test
    public void testTheTableTakesEveryField() throws IOException
    {
        try(InputStream stream = DatabaseTable.class.getResourceAsStream("/database/peer_information.sql"))
        {
            String table = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            for(InformationFieldName name : InformationFieldName.values())
            {
                assertTrue(table.contains("'" + name.name() + "'"), name.name());
            }

            for(PrivacyState privacy : PrivacyState.values())
            {
                assertTrue(table.contains("'" + privacy.name() + "'"), privacy.name());
            }
        }
    }
}
