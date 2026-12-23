package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.inbox.ReadReceipt;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class InboxSettingsTest extends SocialboxTestCase
{
    private static final long DAY = 86_400_000L;

    @Test
    public void testRetentionBounds()
    {
        TestUser bob = this.register("bob", this.home);
        for(long retention : new long[]{1, Long.MAX_VALUE, -5, 0, 7 * DAY})
        {
            InboxSettings answered = bob.client().inbox().setSettings(new InboxSettings(true, true, true, true, retention));
            InboxSettings stored = this.signIn(bob.identity()).inbox().getSettings();
            assertEquals(answered, stored, "inboxSetSettings answered settings it did not keep");
            assertTrue(stored.retention() == 0 || stored.retention() >= 1_000 && stored.retention() <= 3_650 * DAY, "retention " + stored.retention());
        }

        assertEquals(7 * DAY, bob.client().inbox().getSettings().retention());
        assertEquals(0, bob.client().inbox().setSettings(new InboxSettings(true, true, true, true, 0)).retention());
    }

    @Test
    public void testReceiptsArriveWithEveryCategoryOff()
    {
        TestUser alice = this.register("alice", this.remote);
        TestUser bob = this.register("bob", this.remote);
        bob.client().inbox().setSettings(new InboxSettings(false, false, false, false));

        // A receipt is a system message, so turning every category off cannot stop a sender learning nothing new
        assertEquals(StandardError.RECIPIENT_REJECTED.getCode(), send(alice, bob).error());
        SendResult receipt = alice.client().inbox().send(new MailDraft(InboxMessageType.RECEIPT, List.of(bob.address()), null, null, null, null,
                Codec.toMap(new ReadReceipt(UUID.randomUUID(), System.currentTimeMillis())), null, null, null, null, null));
        assertEquals(DeliveryStatus.DELIVERED, receipt.results().getFirst().status());

        // It names nothing bob asked about, so bob's devices delete it without showing it
        assertTrue(bob.client().inbox().sync().isEmpty());
        assertTrue(bob.client().inbox().listEntries().isEmpty());
    }

    @Test
    public void testSwitchTakesEffectAtOnce()
    {
        TestUser alice = this.register("alice", this.remote);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.third);
        bob.client().inbox().setSettings(new InboxSettings(false, true, true, true));

        assertEquals(StandardError.RECIPIENT_REJECTED.getCode(), send(alice, bob).error());
        assertTrue(send(alice, carol).status() != DeliveryStatus.FAILED);
        assertTrue(alice.client().inbox().getSettings().message());

        bob.client().inbox().setSettings(new InboxSettings(true, true, true, true));
        assertEquals(DeliveryStatus.DELIVERED, send(alice, bob).status());
        assertEquals(1, eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).size());
    }

    @Test
    public void testSettingsAreShared()
    {
        TestUser bob = this.register("bob", this.home);
        List<SocialboxClient> sessions = parallel(4, index -> index == 0 ? bob.client() : this.signIn(bob.identity()));
        List<InboxSettings> written = parallel(4, index -> sessions.get(index).inbox().setSettings(new InboxSettings(index % 2 == 0, index % 2 == 0,
                index % 2 == 1, index % 2 == 1)));
        InboxSettings stored = sessions.get(3).inbox().getSettings();
        assertTrue(written.contains(stored), "the stored settings mix several writes: " + stored);
        assertEquals(stored.message(), stored.share());
        assertEquals(stored.invitation(), stored.notification());
        assertFalse(stored.message() == stored.invitation());

        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        for(SocialboxClient caller : List.of(visitor, this.anonymous(this.home, TransportType.HTTP)))
        {
            assertNoAccountRefusal(() -> caller.inbox().getSettings());
            assertNoAccountRefusal(() -> caller.inbox().setSettings(new InboxSettings(false, false, false, false)));
        }

        assertEquals(stored, bob.client().inbox().getSettings());
    }

    private static DeliveryResult send(TestUser from, TestUser to)
    {
        return from.client().inbox().send(MailDraft.mail(List.of(to.address()), "Hello", "Are you taking mail?")).results().getFirst();
    }
}
