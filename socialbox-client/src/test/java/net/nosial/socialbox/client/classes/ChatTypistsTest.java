package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ChatTypistsTest
{
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress BOB = PeerAddress.parse("bob@coffee.com");

    @Test
    public void testOrderAndChats() throws InterruptedException
    {
        ChatTypists typists = new ChatTypists();
        assertTrue(typists.typing("#one@coffee.com", ALICE, 60_000));
        Thread.sleep(5);
        assertTrue(typists.typing("#one@coffee.com", BOB, 60_000));
        // A refresh keeps the place an account took when it started
        assertFalse(typists.typing("#one@coffee.com", ALICE, 60_000));
        assertEquals(List.of(ALICE, BOB), typists.typists("#one@coffee.com"));
        assertEquals(List.of(), typists.typists("#two@coffee.com"));
    }

    @Test
    public void testExpiry() throws InterruptedException
    {
        ChatTypists typists = new ChatTypists();
        typists.typing("#one@coffee.com", ALICE, 50);
        typists.typing("#one@coffee.com", BOB, 60_000);
        Thread.sleep(120);
        assertEquals(List.of(BOB), typists.typists("#one@coffee.com"));
        // Typing again after the signal ended starts anew
        assertTrue(typists.typing("#one@coffee.com", ALICE, 60_000));
    }

    @Test
    public void testMessagesEndTyping()
    {
        ChatTypists typists = new ChatTypists();
        long now = System.currentTimeMillis();
        typists.typing("#one@coffee.com", ALICE, 60_000);
        typists.typing("#one@coffee.com", BOB, 60_000);

        // A message from well before the typing began is a late arrival, not the message being typed
        assertFalse(typists.stopped("#one@coffee.com", ALICE, now - 60_000));
        assertTrue(typists.stopped("#one@coffee.com", ALICE, now));
        assertEquals(List.of(BOB), typists.typists("#one@coffee.com"));
        assertFalse(typists.stopped("#one@coffee.com", ALICE, now));
        assertFalse(typists.stopped("#two@coffee.com", BOB, now));
        assertFalse(typists.stopped("#one@coffee.com", null, now));
    }
}
