package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.contacts.ContactTrust;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class ProfileUpdatesTest extends SocialboxTestCase
{
    @Test
    public void testOwnDevicesHearEveryChange() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient laptop = this.signIn(alice.identity());
        long before = head(laptop, UpdateStreams.ACCOUNT, null);

        Picture picture = alice.client().settings().setPicture(image());
        assertEquals(List.of(EventType.PROFILE_CHANGED), events(laptop, before));
        assertEquals(picture, laptop.getSelf().picture());

        before = head(laptop, UpdateStreams.ACCOUNT, null);
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.BIRTHDAY, "2000-01-01", PrivacyState.PRIVATE));
        assertTrue(alice.client().settings().deletePicture());
        alice.client().settings().setDiscoverable(false);
        assertEquals(List.of(EventType.PROFILE_CHANGED, EventType.PROFILE_CHANGED, EventType.SETTINGS_CHANGED), events(laptop, before));
    }

    @Test
    public void testFollowersHearOnlyWhatTheyMaySee() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.third);
        ReachPass pass = this.trust(alice, bob);
        String open = UpdateStreams.PROFILE_PREFIX + alice.address();
        String contact = UpdateStreams.CONTACT_PREFIX + alice.address();
        SocialboxClient bobThere = bob.client().originOf(this.home);
        SocialboxClient carolThere = carol.client().originOf(this.home);
        long openBefore = head(carolThere, open, null);
        long contactBefore = head(bobThere, contact, pass);

        assertTrue(alice.client().settings().addInformationField(InformationFieldName.LOCATION, "Here", PrivacyState.PRIVATE));
        assertEquals(contactBefore, head(bobThere, contact, pass), "nobody hears of a private field");

        assertTrue(alice.client().settings().addInformationField(InformationFieldName.STATUS, "BUSY", PrivacyState.CONTACTS));
        assertEquals(openBefore, head(carolThere, open, null), "a stranger does not hear of a field of the contacts");
        UpdatePage page = page(bobThere, contact, contactBefore, pass);
        assertEquals(EventType.PROFILE_CHANGED, Codec.convert(page.items().getFirst(), Event.class).type());
        assertEquals("BUSY", bob.client().resolvePeer(alice.address()).information().stream()
                .filter(field -> field.name() == InformationFieldName.STATUS).findFirst().orElseThrow().value());

        Picture picture = alice.client().settings().setPicture(image());
        assertTrue(alice.client().settings().updateInformationField(InformationFieldName.DISPLAY_NAME, "Alice again"));
        page = page(carolThere, open, openBefore, null);
        assertEquals(1, page.items().size(), "many changes are one notice");
        assertEquals(picture, carol.client().resolvePeer(alice.address()).picture());
        assertTrue(page(carolThere, open, page.cursor(), null).items().isEmpty());
        assertTrue(page(carolThere, open, page.cursor() + 1000, null).reset());
    }

    @Test
    public void testRefusedProfilesAreLeftOut()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser hidden = this.registerHidden("hidden", this.home);
        TestUser carol = this.register("carol", this.home);
        String open = UpdateStreams.PROFILE_PREFIX + alice.address();
        List<UpdatePage> pages = carol.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.CONTACT_PREFIX + alice.address(), null),
                UpdateCursor.of(UpdateStreams.PROFILE_PREFIX + hidden.address(), null),
                UpdateCursor.of(UpdateStreams.PROFILE_PREFIX + randomAddress("ghost", this.home), null), UpdateCursor.of(open, null)), null, null).streams();
        assertEquals(List.of(open), pages.stream().map(UpdatePage::stream).toList());
    }

    @Test
    public void testPushedUntilTheGrantIsRevoked() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ReachPass pass = this.trust(alice, bob);
        String contact = UpdateStreams.CONTACT_PREFIX + alice.address();
        SocialboxClient there = bob.client().originOf(this.home);
        List<UpdatePage> pushed = new CopyOnWriteArrayList<>();
        there.addUpdateListener(page ->
        {
            if(contact.equals(page.stream()))
            {
                pushed.add(page);
            }
        });
        assertEquals(1, there.updates().subscribe(List.of(new UpdateCursor(contact, null, null, pass)), null).streams().size());

        alice.client().settings().setPicture(image());
        eventually(() -> pushed, pages -> pages.stream().anyMatch(page -> !page.items().isEmpty()));

        alice.client().contacts().setTrust(bob.address(), ContactTrust.KNOWN);
        eventually(() -> pushed, pages -> pages.getLast().signal() != null && ChatSignal.ENDED.equals(pages.getLast().signal().type()));
        int heard = pushed.size();
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.STATUS, "AWAY", PrivacyState.CONTACTS));
        assertNull(page(there, contact, 0L, pass), "a revoked pass follows nothing");
        assertEquals(heard, pushed.size());
    }

    private ReachPass trust(TestUser owner, TestUser contact)
    {
        owner.client().inbox().send(MailDraft.mail(List.of(contact.address()), "Hi", "Hi"));
        owner.client().contacts().setTrust(contact.address(), ContactTrust.TRUSTED);
        eventually(() ->
        {
            contact.client().inbox().sync();
            return contact.client().contacts().held(owner.address());
        }, held -> held != null && held.has(TrustScope.CONTACT));
        return contact.client().contacts().heldPass(owner.address());
    }

    private static long head(SocialboxClient client, String stream, ReachPass pass)
    {
        return page(client, stream, null, pass).cursor();
    }

    private static UpdatePage page(SocialboxClient client, String stream, Long after, ReachPass pass)
    {
        return client.updates().poll(List.of(new UpdateCursor(stream, after, null, pass)), null, null).streams().stream().findFirst().orElse(null);
    }

    private static List<EventType> events(SocialboxClient client, long after)
    {
        return page(client, UpdateStreams.ACCOUNT, after, null).items().stream().map(item -> Codec.convert(item, Event.class).type())
                .filter(type -> type == EventType.PROFILE_CHANGED || type == EventType.SETTINGS_CHANGED).toList();
    }

    private static byte[] image() throws IOException
    {
        try(InputStream stream = ProfileUpdatesTest.class.getResourceAsStream("/pictures/valid-64.jxl"))
        {
            return stream.readAllBytes();
        }
    }
}
