package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.SyncWrite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.BOARDS)
public class MaliciousClientTest extends SocialboxTestCase
{
    private static final int MAX_GENERATIONS_PER_DAY = 16;
    private static final Set<String> SWEEP_SKIPS = Set.of(StandardMethod.SESSIONS_CLOSE.getName(), StandardMethod.UPDATES_POLL.getName());

    @Test
    public void testForgedGenerations()
    {
        TestUser user = this.register("forgedgen", this.home);
        SocialboxClient client = user.client();
        AccountState state = client.resolveOwnState();
        List<byte[]> secrets = client.requireKeyRing().getSecrets();
        byte[] secret = SyncCryptography.generateRootSecret();
        long number = state.getCurrentGeneration().number() + 1;
        TypedKey self = client.getIdentityKeyPair().publicKey();
        TypedKey encryptionKey = SyncCryptography.encryptionKeyPair(user.address(), number, secret).publicKey();
        List<byte[]> all = new ArrayList<>(secrets);
        all.add(secret);
        KeyBox ownBox = SyncCryptography.sealKeyBox(user.address(), self, client.getSessionIdentity().kexKeyPair().publicKey(), number, secret);
        KeyBox accountBox = SyncCryptography.sealKeyBox(user.address(), state.getAccountKexKey(), state.getAccountKexKey(), number, secret);

        AccountLogEntry stranger = AccountLogEntry.create(state, user.address(), AccountLogEntryType.GENERATION, encryptionKey, null,
                List.of(self), IdentityFile.generate(user.address()).accountKeyPair());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(stranger), List.of(ownBox, accountBox)));

        AccountLogEntry valid = AccountLogEntry.create(state, user.address(), AccountLogEntryType.GENERATION, encryptionKey, null, List.of(self),
                client.getIdentityKeyPair());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox)));
        KeyBox outsider = SyncCryptography.sealKeyBox(user.address(), SessionIdentity.generate(user.address()).signingKeyPair().publicKey(),
                state.getAccountKexKey(), number, secret);
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox, outsider)));

        KeyBox shortBox = SyncCryptography.sealKeyBox(user.address(), self, client.getSessionIdentity().kexKeyPair().publicKey(), number - 1,
                secrets.getLast());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(shortBox, accountBox)));

        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(
                List.of(user.identity().addSession(state, SessionIdentity.generate(user.address()))), List.of(ownBox)));

        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox)));
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox),
                SyncCryptography.sealRootLink(user.address(), number - 1, secret, secrets.getLast())));

        assertEquals(state.getSeq(), client.resolveOwnState().getSeq());
        client.settings().appendAccountLog(List.of(valid), List.of(ownBox, accountBox), SyncCryptography.sealRootLink(user.address(), number, secret,
                secrets.getLast()));
        assertEquals(number, client.resolveOwnState().getCurrentGeneration().number());
    }

    @Test
    public void testRevokedSessionCannotRotate()
    {
        TestUser user = this.register("revokedrotate", this.remote);
        SocialboxClient thief = this.signIn(user.identity());
        thief.requireKeyRing();
        SocialboxClient thiefWithoutIdentity = this.track(SocialboxClient.restore(thief.exportSession(true), null));
        user.client().revokeSession(user.identity(), thief.getIdentityKeyPair().publicKey());
        SocialboxException e = assertThrows(SocialboxException.class, () -> thiefWithoutIdentity.rotateRootSecret(List.of()));
        assertTrue(Set.of(StandardError.SESSION_EXPIRED, StandardError.SESSION_NOT_FOUND, StandardError.ACCOUNT_LOG_INVALID).contains(e.getError()));
    }

    @Test
    public void testRotationSpamIsLimited()
    {
        TestUser user = this.register("spam", this.home);
        SocialboxClient signedIn = this.signIn(user.identity());
        signedIn.requireKeyRing();
        SocialboxClient thief = this.track(SocialboxClient.restore(signedIn.exportSession(true), null));
        TypedKey thiefKey = thief.getIdentityKeyPair().publicKey();
        assertLimited(StandardError.RATE_LIMITED, () ->
        {
            for(int i = 0; i <= MAX_GENERATIONS_PER_DAY; i++)
            {
                thief.rotateRootSecret(List.of());
            }
        });

        AccountState state = user.client().resolveOwnState();
        long counted = state.getGenerations().stream().filter(generation -> !state.getAccountKey().equals(generation.signer())).count();
        assertTrue(counted <= MAX_GENERATIONS_PER_DAY, counted + " generations started by sessions");

        user.client().revokeSession(user.identity(), thiefKey);
        assertFalse(user.client().resolveOwnState().getSession(thiefKey).isActive());
    }

    @Test
    public void testReplayedWrite()
    {
        TestUser user = this.register("replay", this.remote);
        byte[] id = new byte[32];
        id[0] = 1;
        SyncWrite write = new SyncWrite(id, 0, 1, new byte[256 + Cryptography.SEAL_OVERHEAD]);
        user.client().sync().put(List.of(write));
        assertError(StandardError.SYNC_CONFLICT, () -> user.client().sync().put(List.of(write)));
    }

    @Test
    public void testDeepPayload()
    {
        TestUser user = this.register("deep", this.home);
        Map<String, Object> nested = new HashMap<>();
        Map<String, Object> current = nested;
        for(int i = 0; i < 64; i++)
        {
            Map<String, Object> next = new HashMap<>();
            current.put("x", next);
            current = next;
        }

        SocialboxException e = assertThrows(SocialboxException.class, () -> user.client().call("ping", nested, 0));
        assertTrue(Set.of(StandardError.RPC_BAD_REQUEST, StandardError.BAD_REQUEST, StandardError.RPC_INVALID_ARGUMENTS).contains(e.getError()),
                e.getError().toString());
        assertTrue(user.client().ping());
    }

    @Test
    public void testBotsAreNeverRegistered()
    {
        PeerAddress botAddress = new PeerAddress("e" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + "bot",
                this.home);
        assertTrue(botAddress.isBot());
        assertRefused(StandardError.USERNAME_RESERVED, () -> this.track(SocialboxClient.builder().identity(IdentityFile.generate(botAddress))
                .challengeHandler(challengeHandler(null, null)).connect()));
    }

    @Test
    public void testEmptyCallsNeverCrash()
    {
        TestUser user = this.register("empty", this.home);
        for(SocialboxClient client : List.of(user.client(), this.anonymous(this.remote, TransportType.TCP), this.anonymous(this.home, TransportType.HTTP)))
        {
            for(String name : client.getAllowedMethodNames())
            {
                StandardMethod method = Arrays.stream(StandardMethod.values()).filter(candidate -> candidate.getName().equals(name)).findFirst()
                        .orElse(null);
                if(method == null || SWEEP_SKIPS.contains(name))
                {
                    continue;
                }

                assertCleanAnswer(name, () -> client.call(method, Map.of(), 10_000L, Object.class));
            }

            assertTrue(client.ping(), "the session survived the sweep");
        }
    }

    /**
     * Revisions at the ends of the range never pass for the revision a record has (core section 13.3).
     */
    @Test
    public void testRevisionExtremes()
    {
        TestUser user = this.register("revision", this.home);
        byte[] id = Cryptography.randomBytes(32);
        byte[] blob = new byte[256 + Cryptography.SEAL_OVERHEAD];
        for(long revision : new long[]{-1, Long.MIN_VALUE, Long.MAX_VALUE, 1})
        {
            SocialboxException e = assertThrows(SocialboxException.class, () -> user.client().sync().put(List.of(new SyncWrite(id, revision, 1, blob))),
                    String.valueOf(revision));
            assertTrue(Set.of(StandardError.SYNC_CONFLICT, StandardError.RPC_INVALID_ARGUMENTS).contains(e.getError()), revision + ": " + e.getError());
        }

        for(long generation : new long[]{0, -1, Long.MAX_VALUE})
        {
            assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(new SyncWrite(id, 0, generation, blob))));
        }

        assertTrue(user.client().sync().list(0, null).items().isEmpty());
        user.client().sync().put(List.of(new SyncWrite(id, 0, 1, blob)));
        assertError(StandardError.SYNC_CONFLICT, () -> user.client().sync().put(List.of(new SyncWrite(id, Long.MAX_VALUE, 1, blob))));
        assertEquals(1, user.client().sync().list(0, null).items().size());
    }

    /**
     * Addresses are folded before anything else, so any spelling of one reaches the same account and none registers a
     * second one (core section 2.3).
     */
    @Test
    public void testAddressSpellingsAreOneAccount()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser carol = this.register("carol", this.remote);
        PeerAddress shouted = new PeerAddress(alice.address().username().toUpperCase(Locale.ROOT), alice.address().domain().toUpperCase(Locale.ROOT));
        assertEquals(alice.address(), shouted);
        assertEquals(alice.address(), carol.client().resolvePeer(shouted).address());
        assertRefused(StandardError.NAME_TAKEN, () -> this.signIn(IdentityFile.generate(shouted)));
        carol.client().inbox().send(MailDraft.mail(List.of(shouted), "Loud", "Hello"));
        assertTrue(eventually(() -> alice.client().inbox().sync(), entries -> !entries.isEmpty()).stream()
                .anyMatch(entry -> entry.summary() != null && "Loud".equals(entry.summary().subject())));
    }

    /**
     * Pages and cursors outside any sensible range are refused or answered empty, and no page is longer than the
     * server's advertised max_page however much is asked for (core section 6.6).
     */
    @Test
    public void testPagingExtremes()
    {
        TestUser alice = this.register("pages", this.home);
        long maxPage = alice.client().getServer().information().getProperty(ServerProperty.MAX_PAGE);
        BoardAddress board = alice.client().boards().create(uniqueName("pages"), BoardSettings.community("Pages", null)).board();
        alice.client().boards().post(board, "One", "First", List.of());

        for(int page : new int[]{-1, 0, Integer.MIN_VALUE, Integer.MAX_VALUE})
        {
            assertCleanAnswer("boards page " + page, () -> alice.client().boards().listPosts(board, BoardSort.NEW, page));
            assertCleanAnswer("files page " + page, () -> alice.client().files().list(page, null));
        }

        for(Integer limit : new Integer[]{0, -5, Integer.MIN_VALUE, Integer.MAX_VALUE})
        {
            assertCleanAnswer("files limit " + limit, () ->
            {
                Page<?> answered = alice.client().files().list(1, limit);
                assertTrue(answered.items().size() <= maxPage);
            });
            assertCleanAnswer("sync limit " + limit, () -> assertTrue(alice.client().sync().list(0, limit).items().size() <= maxPage));
            assertCleanAnswer("inbox limit " + limit, () -> assertTrue(alice.client().inbox().list(0, limit).items().size() <= maxPage));
        }

        for(long after : new long[]{-1, Long.MIN_VALUE, Long.MAX_VALUE})
        {
            assertCleanAnswer("sync after " + after, () -> alice.client().sync().list(after, null));
            assertCleanAnswer("inbox after " + after, () -> alice.client().inbox().list(after, null));
        }

        assertEquals(1, alice.client().boards().listPosts(board, BoardSort.NEW, 1).items().size());
    }

    @Test
    public void testOddIdentifiers()
    {
        TestUser alice = this.register("oddids", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("oddids"), BoardSettings.community("Odd", null)).board();
        List<UUID> odd = List.of(new UUID(0, 0), new UUID(-1, -1), UUID.randomUUID(), UUID.nameUUIDFromBytes(new byte[]{1}), minutesAgo(60 * 24 * 365 * 30),
                minutesAgo(-60 * 24 * 365));
        for(UUID id : odd)
        {
            assertError(StandardError.NOT_FOUND, () -> alice.client().files().open(id));
            assertCleanAnswer("board item " + id, () -> assertTrue(alice.client().boards().getItems(board, List.of(id)).isEmpty()));
            assertCleanAnswer("delivery " + id, () -> alice.client().inbox().listDeliveries(List.of(id)));
        }

        assertCleanAnswer("all at once", () -> alice.client().boards().getItems(board, odd));
        assertTrue(alice.client().files().delete(odd).isEmpty());
    }

    @Test
    public void testHostileProfileValues()
    {
        TestUser alice = this.register("values", this.home);
        String before = alice.client().settings().getInformationField(InformationFieldName.DISPLAY_NAME).value();
        for(String hostile : new String[]{"Al\u0000ice", "Alice‮ecila", "Ali\nce", "⁦Admin⁩", "x".repeat(InformationFieldName.MAX_NAME_LENGTH + 1),
                "x".repeat(InformationFieldName.MAX_VALUE_LENGTH * 4), " ", ""})
        {
            assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().settings().updateInformationField(InformationFieldName.DISPLAY_NAME, hostile));
        }

        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().settings().addInformationField(InformationFieldName.URL, "javascript:alert(1)",
                PrivacyState.PUBLIC));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().settings().addInformationField(InformationFieldName.BIRTHDAY, "2999-01-01",
                PrivacyState.PRIVATE));
        assertEquals(before, alice.client().settings().getInformationField(InformationFieldName.DISPLAY_NAME).value());
        assertEquals(before, this.register("viewer", this.remote).client().resolvePeer(alice.address()).information().stream()
                .filter(field -> field.name() == InformationFieldName.DISPLAY_NAME).findFirst().orElseThrow().value());
    }
}
