package net.nosial.socialbox.client.integration.inbox;

import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.contacts.ContactLink;
import net.nosial.socialbox.objects.contacts.ReachPass;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class ReachPassTest extends SocialboxTestCase
{
    @Test
    public void testFirstMessageCarriesPass()
    {
        TestUser bob = this.registerHidden("bob", this.home);
        TestUser carol = this.registerHidden("carol", this.remote);
        carol.client().contacts().openLink(bob.client().contacts().createLink());
        carol.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Found you through your link"));

        MailboxEntry first = this.awaitSubject(bob, "Hi");
        assertTrue(first.verification().isVerified(), String.valueOf(first.verification()));
        assertNotNull(first.summary().pass());
        assertEquals(first.summary().pass().passUuid(), bob.client().contacts().heldPass(carol.address()).passUuid());

        bob.client().inbox().send(MailDraft.mail(List.of(carol.address()), "Re: Hi", "Hello back"));
        this.awaitSubject(carol, "Re: Hi");
    }

    @Test
    public void testLeakedPassIsRevoked()
    {
        TestUser bob = this.registerHidden("bob", this.home);
        TestUser carol = this.registerHidden("carol", this.remote);
        TestUser mallory = this.registerHidden("mallory", this.home);
        carol.client().contacts().openLink(bob.client().contacts().createLink());
        carol.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Hello"));
        this.awaitSubject(bob, "Hi");

        ReachPass leaked = bob.client().contacts().heldPass(carol.address());
        assertNotNull(leaked);
        mallory.client().contacts().openLink(new ContactLink(carol.address(), leaked));
        mallory.client().inbox().send(MailDraft.mail(List.of(carol.address()), "Leaked", "Wrote with bob's pass"));

        MailboxEntry misused = this.awaitSubject(carol, "Leaked");
        assertCryptography(() -> carol.client().inbox().open(misused));
        assertNull(carol.client().contacts().issued(bob.address()));
    }

    private MailboxEntry awaitSubject(TestUser user, String subject)
    {
        return eventually(() ->
        {
            user.client().inbox().sync();
            return user.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null &&
                    subject.equals(entry.summary().subject())).findFirst().orElse(null);
        }, entry -> entry != null);
    }
}
