package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ConcurrentInboxTest extends SocialboxTestCase
{
    private static final int SENDERS = 8;
    private static final int MESSAGES = 5;

    @Test
    public void testParallelSenders()
    {
        TestUser recipient = this.register("busy", TestServers.TEAPOT);
        List<TestUser> senders = parallel(SENDERS, index -> this.register("sender", TestServers.ALL.get(index % TestServers.ALL.size())));

        parallel(SENDERS, index ->
        {
            for(int i = 0; i < MESSAGES; i++)
            {
                senders.get(index).client().inbox().send(MailDraft.mail(List.of(recipient.address()), "Message " + i, "Body " + i));
            }

            return null;
        });

        List<MailboxEntry> entries = eventually(() ->
        {
            recipient.client().inbox().sync();
            return recipient.client().inbox().listEntries();
        }, all -> all.size() >= SENDERS * MESSAGES, 30_000L);
        assertEquals(SENDERS * MESSAGES, entries.size());
        assertTrue(entries.stream().allMatch(entry -> entry.verification().isVerified()));
        Set<String> messages = entries.stream().map(entry -> String.valueOf(entry.summary().messageUuid())).collect(Collectors.toSet());
        assertEquals(SENDERS * MESSAGES, messages.size());
    }
}
