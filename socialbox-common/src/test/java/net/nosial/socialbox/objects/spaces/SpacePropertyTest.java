package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatSettings;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SpacePropertyTest
{
    private static final Map<SpacePropertyName, String> VALUES = Map.of(SpacePropertyName.TITLE, "Garden", SpacePropertyName.DESCRIPTION, "All about\ngardens",
            SpacePropertyName.TOPIC, "Harvest", SpacePropertyName.RULES, "Be kind\nNo adverts", SpacePropertyName.URL, "https://example.org",
            SpacePropertyName.LOCATION, "Porto", SpacePropertyName.LANGUAGE, "pt-BR", SpacePropertyName.EMAIL_ADDRESS, "hello@example.org",
            SpacePropertyName.PHONE_NUMBER, "+351912345678", SpacePropertyName.ACCENT_COLOR, "TEAL");

    @Test
    public void testEveryPropertyIsHeldAndSigned()
    {
        ChatSettings chat = ChatSettings.group("Start", null);
        BoardSettings board = BoardSettings.community("Start", null);
        Set<String> seen = new HashSet<>();
        assertTrue(seen.add(signed(chat)));
        for(SpacePropertyName name : List.of(SpacePropertyName.values()).reversed())
        {
            chat = chat.withProperty(name, VALUES.get(name));
            board = board.withProperty(name, VALUES.get(name));
            assertTrue(chat.isValid(), name.name());
            assertTrue(board.isValid(), name.name());
            assertEquals(VALUES.get(name), chat.property(name));
            assertTrue(seen.add(signed(chat)), name + " is not in the signed bytes");
        }

        assertEquals(List.of(SpacePropertyName.values()), chat.properties().stream().map(SpaceProperty::name).toList());
        assertEquals("Garden", board.title());
        assertEquals("All about\ngardens", board.description());
        assertNull(chat.withProperty(SpacePropertyName.TOPIC, null).property(SpacePropertyName.TOPIC));
        assertFalse(chat.withProperty(SpacePropertyName.TITLE, null).isValid(), "a space without a title");
    }

    private static String signed(ChatSettings settings)
    {
        return HexFormat.of().formatHex(SpaceProperty.write(new LpWriter(), settings.properties()).toByteArray());
    }

    @Test
    public void testOneFormOnly()
    {
        SpaceProperty title = new SpaceProperty(SpacePropertyName.TITLE, "Garden");
        SpaceProperty topic = new SpaceProperty(SpacePropertyName.TOPIC, "Harvest");
        SpaceProperty rules = new SpaceProperty(SpacePropertyName.RULES, "Be kind");
        assertTrue(SpaceProperty.areValid(List.of(title, topic, rules)));
        assertFalse(SpaceProperty.areValid(List.of()));
        assertFalse(SpaceProperty.areValid(List.of(topic)));
        assertFalse(SpaceProperty.areValid(List.of(title, rules, topic)));
        assertFalse(SpaceProperty.areValid(List.of(title, topic, topic)));
        assertFalse(SpaceProperty.areValid(List.of(title, new SpaceProperty(null, "Unknown"))));
    }

    @Test
    public void testValues()
    {
        assertFalse(SpacePropertyName.TITLE.validate("x".repeat(301)));
        assertFalse(SpacePropertyName.TOPIC.validate("Two\nlines"));
        assertFalse(SpacePropertyName.DESCRIPTION.validate("Reads \u202Ebackwards"));
        assertFalse(SpacePropertyName.RULES.validate("x".repeat(10_001)));
        assertFalse(SpacePropertyName.URL.validate("javascript:alert(1)"));
        for(String tag : List.of("en", "pt-BR", "zh-Hant-TW"))
        {
            assertTrue(SpacePropertyName.LANGUAGE.validate(tag), tag);
        }

        for(String tag : List.of("", "english language", "pt_BR", "-en", "x".repeat(100)))
        {
            assertFalse(SpacePropertyName.LANGUAGE.validate(tag), tag);
        }
    }

    @Test
    public void testChanges()
    {
        List<SpaceProperty> before = ChatSettings.group("Garden", "Old").withProperty(SpacePropertyName.TOPIC, "Seeds").properties();
        List<SpaceProperty> after = ChatSettings.group("Garden", "New").withProperty(SpacePropertyName.LANGUAGE, "pt").properties();
        assertEquals(List.of(new SpaceProperty(SpacePropertyName.DESCRIPTION, "New"), new SpaceProperty(SpacePropertyName.TOPIC, null),
                new SpaceProperty(SpacePropertyName.LANGUAGE, "pt")), SpaceProperty.changes(before, after));
        assertTrue(SpaceProperty.changes(before, before).isEmpty());
    }
}
