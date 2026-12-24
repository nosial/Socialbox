package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.contacts.ContactTrust;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class MetadataBudgetTest extends SocialboxTestCase
{
    private static final int CROWD = 12;

    @TempDir
    Path directory;

    @Test
    public void testHiddenCrowdLooksUnregistered()
    {
        List<TestUser> hidden = this.registerHiddenAcross("hidden", CROWD);
        List<PeerAddress> ghosts = new ArrayList<>();
        for(int i = 0; i < CROWD; i++)
        {
            ghosts.add(randomAddress("hidden", this.servers.get(i % this.servers.size())));
        }

        TestUser stranger = this.register("stranger", this.home);
        for(int i = 0; i < CROWD; i++)
        {
            PeerAddress target = hidden.get(i).address();
            PeerAddress ghost = ghosts.get(i);
            assertEquals(target.domain(), ghost.domain());
            SocialboxClient anonymous = this.anonymous(target.domain(), TransportType.HTTP);
            for(SocialboxClient prober : List.of(stranger.client(), anonymous))
            {
                assertSameRefusal(target, ghost, () -> prober.resolvePeer(target), () -> prober.resolvePeer(ghost));
                assertSameRefusal(target, ghost, () -> prober.getAccountLog(target, 0), () -> prober.getAccountLog(ghost, 0));
                assertSameStanding(prober.originOf(target.domain()).getStanding(target, null, null, null, null),
                        prober.originOf(ghost.domain()).getStanding(ghost, null, null, null, null));
            }

            assertSameRefusal(target, ghost, () -> stranger.client().inbox().send(MailDraft.mail(List.of(target), "Hi", "Guessing")),
                    () -> stranger.client().inbox().send(MailDraft.mail(List.of(ghost), "Hi", "Guessing")));
        }

        List<PeerAddress> mixed = new ArrayList<>(ghosts);
        hidden.forEach(user -> mixed.add(user.address()));
        assertTrue(stranger.client().resolvePeers(mixed).stream().allMatch(peer -> peer == null));

        for(TestUser user : hidden)
        {
            assertEquals(user.address(), user.client().resolvePeer(user.address()).address());
        }
    }

    @Test
    public void testStandingOfGuessedKeysTellsNothing()
    {
        TestUser hidden = this.registerHidden("hidden", this.home);
        TestUser open = this.register("open", this.home);
        PeerAddress ghost = randomAddress("ghost", this.home);
        TestUser stranger = this.register("stranger", this.remote);
        SocialboxClient origin = stranger.client().originOf(this.home);
        TypedKey guessed = Cryptography.generateSigningKeyPair().publicKey();
        TypedKey real = hidden.client().getIdentityKeyPair().publicKey();

        for(SocialboxClient asker : List.of(origin, open.client(), this.anonymous(this.home, TransportType.TCP)))
        {
            for(PeerAddress account : List.of(ghost, hidden.address(), open.address()))
            {
                for(TypedKey key : List.of(guessed, real))
                {
                    if(!account.equals(asker.getAddress()))
                    {
                        assertError(StandardError.FORBIDDEN, () -> asker.getStanding(account, key, null, null, null));
                    }
                }
            }
        }

        assertEquals(StandingStatus.ACTIVE, hidden.client().getStanding(hidden.address(), real).status());
        assertEquals(StandingStatus.NOT_FOUND, hidden.client().getStanding(hidden.address(), guessed).status());
    }

    @Test
    public void testFilesLookAlike() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.remote);
        Path source = this.directory.resolve("secret.bin");
        Files.write(source, Cryptography.randomBytes(2_000));
        FileEntry entry = alice.client().files().upload(source, "secret.bin", "application/octet-stream", null);
        UUID owned = entry.reference().fileUuid();
        UUID unknown = UUID.randomUUID();

        FileEntry revokedEntry = alice.client().files().upload(source, "revoked.bin", "application/octet-stream", null);
        UUID revoked = revokedEntry.reference().fileUuid();
        alice.client().files().grant(revoked, List.of(bob.address()));
        alice.client().files().revoke(revoked, List.of(bob.address()));

        List<SocialboxClient> probers = List.of(bob.client(), carol.client().forDomain(this.home), this.anonymous(this.home, TransportType.HTTP));
        for(SocialboxClient prober : probers)
        {
            String expected = fileRefusal(() -> prober.files().open(unknown), unknown);
            assertEquals(expected, fileRefusal(() -> prober.files().open(owned), owned));
            assertEquals(expected, fileRefusal(() -> prober.files().open(revoked), revoked));
            String info = fileRefusal(() -> prober.files().getInfo(unknown), unknown);
            assertEquals(info, fileRefusal(() -> prober.files().getInfo(owned), owned));
            assertEquals(info, fileRefusal(() -> prober.files().getInfo(revoked), revoked));
        }

        assertTrue(bob.client().files().delete(List.of(owned, unknown)).isEmpty());
        assertArrayEquals(Files.readAllBytes(source), alice.client().files().downloadBytes(entry.reference()));
    }

    @Test
    public void testFieldsFollowTheCallersTier()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.third);
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.FIRST_NAME, "Alice", PrivacyState.CONTACTS));
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.EMAIL_ADDRESS, "alice@example.org", PrivacyState.PRIVATE));
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.URL, "https://example.org/alice", PrivacyState.PUBLIC));
        Set<InformationFieldName> publicFields = Set.of(InformationFieldName.DISPLAY_NAME, InformationFieldName.URL);

        assertEquals(publicFields, fields(carol.client().resolvePeer(alice.address())));
        assertEquals(publicFields, fields(this.anonymous(this.home, TransportType.HTTP).resolvePeer(alice.address())));

        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Hi"));
        alice.client().contacts().setTrust(bob.address(), ContactTrust.TRUSTED);
        TrustGrant grant = eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().contacts().held(alice.address());
        }, held -> held != null && held.has(TrustScope.CONTACT));
        assertTrue(grant.has(TrustScope.CONTACT));
        Set<InformationFieldName> contactFields = Set.of(InformationFieldName.DISPLAY_NAME, InformationFieldName.URL, InformationFieldName.FIRST_NAME);
        assertEquals(contactFields, fields(bob.client().resolvePeer(alice.address())));

        assertEquals(publicFields, fields(carol.client().resolvePeer(alice.address(), bob.client().contacts().heldPass(alice.address()))));

        alice.client().contacts().setTrust(bob.address(), ContactTrust.KNOWN);
        assertTrue(fields(bob.client().resolvePeer(alice.address())).stream().noneMatch(field -> field == InformationFieldName.FIRST_NAME));
        assertTrue(fields(alice.client().resolvePeer(alice.address())).contains(InformationFieldName.EMAIL_ADDRESS), "the owner sees everything");
    }

    @Test
    public void testHidingAgainTakesEffectAtOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser carol = this.register("carol", this.remote);
        PeerAddress ghost = randomAddress("ghost", this.home);
        assertEquals(alice.address(), carol.client().resolvePeer(alice.address()).address());

        alice.client().settings().setDiscoverable(false);
        assertSameRefusal(alice.address(), ghost, () -> carol.client().resolvePeer(alice.address(), null), () -> carol.client().resolvePeer(ghost, null));
        assertSameStanding(carol.client().originOf(this.home).getStanding(alice.address(), null, null, null, null),
                carol.client().originOf(this.home).getStanding(ghost, null, null, null, null));
    }

    private static void assertSameRefusal(PeerAddress target, PeerAddress ghost, Executable hidden, Executable unknown)
    {
        SocialboxException a = assertThrows(SocialboxException.class, hidden, "a hidden account answered");
        SocialboxException b = assertThrows(SocialboxException.class, unknown, "an unknown address answered");
        assertEquals(b.getError(), a.getError(), a.getMessage());
        assertEquals(mask(b.getMessage(), ghost), mask(a.getMessage(), target));
        assertEquals(b.getRetryAfter(), a.getRetryAfter());
    }

    private static void assertSameStanding(Standing hidden, Standing unknown)
    {
        assertEquals(StandingStatus.NOT_FOUND, hidden.status());
        assertEquals(unknown.status(), hidden.status());
        assertEquals(unknown.logSeq(), hidden.logSeq());
        assertArrayEquals(unknown.logHash(), hidden.logHash());
        assertEquals(unknown.sessionKey(), hidden.sessionKey());
        assertEquals(unknown.expires() - unknown.issued(), hidden.expires() - hidden.issued(), "lifetimes differ");
    }

    private static String mask(String message, PeerAddress address)
    {
        return message == null ? null : message.replace(address.toString(), "?").replace(address.username(), "?");
    }

    private static String fileRefusal(Executable executable, UUID fileUuid)
    {
        SocialboxException e = assertThrows(SocialboxException.class, executable);
        assertEquals(StandardError.NOT_FOUND, e.getError(), e.getMessage());
        return e.getError() + ":" + (e.getMessage() == null ? null : e.getMessage().replace(fileUuid.toString(), "?"));
    }

    private static Set<InformationFieldName> fields(Peer peer)
    {
        return peer.information().stream().map(InformationField::name).collect(Collectors.toSet());
    }
}
