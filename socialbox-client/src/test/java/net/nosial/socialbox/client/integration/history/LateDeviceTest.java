package net.nosial.socialbox.client.integration.history;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class LateDeviceTest extends SocialboxTestCase
{
    @Test
    public void testMailForgottenByTheServer(@TempDir Path phoneHistory, @TempDir Path laptopHistory) throws Exception
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        InboxSettings settings = bob.client().inbox().getSettings();
        bob.client().inbox().setSettings(new InboxSettings(settings.message(), settings.share(), settings.invitation(), settings.notification(), 2000, settings.bots()));

        try(LocalHistory phone = bob.client().openHistory(phoneHistory))
        {
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Remember this", "Kept by the phone"));
            eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty());
            assertEquals(1, phone.keepMail(false));

            // Every device stored it and the retention passed, so the server lets it go, leaving a marker
            eventually(() ->
            {
                bob.client().inbox().sync();
                return bob.client().inbox().listEntries();
            }, List::isEmpty);
            assertEquals(1, bob.client().inbox().listKeptEntries().size());

            // A new device signs in later. It has no copy, so it asks the account's other devices
            SocialboxClient laptop = this.signIn(bob.identity());
            try(LocalHistory late = laptop.openHistory(laptopHistory))
            {
                laptop.inbox().sync();
                assertTrue(laptop.inbox().listKeptEntries().isEmpty());
                bob.client().sync().pull();
                assertEquals(1, phone.answerHandoffs());

                laptop.sync().pull();
                assertEquals(1, late.completeHandoffs());
                List<MailboxEntry> kept = laptop.inbox().listKeptEntries();
                assertEquals(1, kept.size());
                assertEquals("Kept by the phone", laptop.inbox().open(kept.getFirst()).mail().text());
                assertTrue(kept.getFirst().verification().isVerified());
            }
        }
    }
}
