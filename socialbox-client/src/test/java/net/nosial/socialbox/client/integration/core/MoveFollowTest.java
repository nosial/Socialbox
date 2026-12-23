package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.MovingMethods;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.client.objects.contacts.ContactGroup;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Servers(FunctionSet.INBOX)
public class MoveFollowTest extends SocialboxTestCase
{
    @Test
    public void testContactFollowsTheMove()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser carol = this.register("carol", this.third);
        this.befriend(alice, carol);
        byte[] accountId = carol.client().contacts().resolve(alice.address()).getAccountId();

        PeerAddress next = randomAddress("alice", this.remote);
        SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        assertNotNull(moved);

        eventually(() ->
        {
            carol.client().inbox().sync();
            return carol.client().contacts().get(next);
        }, contact -> contact != null);
        assertArrayEquals(accountId, carol.client().contacts().resolve(next).getAccountId());
    }

    @Test
    public void testGroupFollowsTheMove()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser carol = this.register("carol", this.third);
        this.befriend(alice, carol);
        ContactGroup family = new ContactGroup(UUID.randomUUID(), "Family", List.of(alice.address()));
        carol.client().contacts().saveGroup(family);

        PeerAddress next = randomAddress("alice", this.remote);
        this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        ContactGroup moved = eventually(() ->
        {
            carol.client().inbox().sync();
            return carol.client().contacts().listGroups().getFirst();
        }, group -> group.members().contains(next));
        assertEquals(List.of(next), moved.members());
    }

    @Test
    public void testNobodyAnnouncesAnotherAccountsMove() throws InterruptedException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser carol = this.register("carol", this.third);
        TestUser mallory = this.register("mallory", this.home);
        this.befriend(alice, carol);
        this.befriend(mallory, carol);

        List<AccountLogEntry> log = mallory.client().getAccountLog(alice.address(), -1);
        mallory.client().inbox().send(new MailDraft(InboxMessageType.ACCOUNT_MOVED, List.of(carol.address()), null, null, null, null,
                Codec.toMap(new MovingMethods.Moved(log)), null, null, null, null, null));

        Thread.sleep(3_000);
        carol.client().inbox().sync();
        assertNotNull(carol.client().contacts().get(alice.address()));
        assertNotNull(carol.client().contacts().get(mallory.address()));
    }

    private void befriend(TestUser one, TestUser other)
    {
        one.client().inbox().send(MailDraft.mail(List.of(other.address()), "Hi", "Hello"));
        other.client().inbox().send(MailDraft.mail(List.of(one.address()), "Hi", "Hello back"));
    }
}
