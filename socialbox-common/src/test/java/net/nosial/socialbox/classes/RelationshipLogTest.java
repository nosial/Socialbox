package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RelationshipLogTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("john@example.com");
    private static final PeerAddress BLOCKED = PeerAddress.parse("spam@example.com");
    private static final byte[] SALT = new byte[32];

    @Test
    public void testBlockAndUnblock()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair session = SigningKeyPair.generate();
        AccountState state = withSession(account, session);
        byte[] tag = RelationshipLog.tag(SALT, BLOCKED);

        RelationshipLog log = RelationshipLog.blocks(ADDRESS);
        RelationshipEntry block = RelationshipEntry.create(ADDRESS, log.getHead(), RelationshipEntryType.BLOCK, tag, null, session);
        log.apply(state, block);
        assertTrue(log.isBlocked(tag));
        assertEquals(0, log.getSeq());

        log.apply(state, RelationshipEntry.create(ADDRESS, log.getHead(), RelationshipEntryType.UNBLOCK, tag, null, session));
        assertFalse(log.isBlocked(tag));
        log.requireExtends(block.head());

        // Replaying the first entry again, or skipping ahead, breaks the chain
        assertIntegrity(() -> log.apply(state, block));
        RelationshipHead skipped = new RelationshipHead(log.getSeq() + 1, log.getHead().hash(), log.getHead().time());
        assertIntegrity(() -> log.apply(state, RelationshipEntry.create(ADDRESS, skipped, RelationshipEntryType.BLOCK, tag, null, session)));
        // A head the list does not hold
        assertIntegrity(() -> log.requireExtends(new RelationshipHead(1, new byte[32], 0)));
    }

    @Test
    public void testGrantRevokedOnce()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair session = SigningKeyPair.generate();
        AccountState state = withSession(account, session);
        UUID grant = UUID.randomUUID();

        RelationshipLog log = RelationshipLog.revocations(ADDRESS);
        log.apply(state, RelationshipEntry.create(ADDRESS, log.getHead(), RelationshipEntryType.REVOKE, null, grant, session));
        assertTrue(log.isRevoked(grant));
        assertIntegrity(() -> log.apply(state, RelationshipEntry.create(ADDRESS, log.getHead(), RelationshipEntryType.REVOKE, null, grant, session)));
    }

    @Test
    public void testRevokedSessionsStopAtTheirHead()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair session = SigningKeyPair.generate();
        SigningKeyPair other = SigningKeyPair.generate();
        AccountState state = withSession(account, session);
        state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, other.publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account));
        byte[] tag = RelationshipLog.tag(SALT, BLOCKED);

        RelationshipLog log = RelationshipLog.blocks(ADDRESS);
        RelationshipEntry first = RelationshipEntry.create(ADDRESS, null, RelationshipEntryType.BLOCK, tag, null, session);
        log.apply(state, first);
        AccountState revoked = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_REVOKE, session.publicKey(), null, null,
                first.head(), null, 0, account));

        // What it signed before still replays
        RelationshipLog replayed = RelationshipLog.blocks(ADDRESS).apply(revoked, List.of(first));
        // A new entry by the revoked key fails, even dated before its revocation
        RelationshipEntry backdated = sign(new RelationshipEntry(ADDRESS, 1, first.hash(), RelationshipEntryType.UNBLOCK, tag, null, first.time(),
                session.publicKey(), new byte[0]), session);
        assertIntegrity(() -> replayed.apply(revoked, backdated));
        // It signed nothing in the (empty) revocation list
        assertIntegrity(() -> RelationshipLog.revocations(ADDRESS).apply(revoked,
                RelationshipEntry.create(ADDRESS, null, RelationshipEntryType.REVOKE, null, UUID.randomUUID(), session)));
        // Active sessions go on
        replayed.apply(revoked, RelationshipEntry.create(ADDRESS, replayed.getHead(), RelationshipEntryType.UNBLOCK, tag, null, other));

        // A list whose entry differs from the head a revocation named is refused, whoever signed it
        AccountState named = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_REVOKE, session.publicKey(), null, null,
                first.head(), null, 0, account));
        RelationshipEntry rewritten = RelationshipEntry.create(ADDRESS, null, RelationshipEntryType.BLOCK, tag, null, other);
        assertIntegrity(() -> RelationshipLog.blocks(ADDRESS).apply(named, rewritten));

        // Unknown keys never sign
        AccountState current = state;
        assertIntegrity(() -> RelationshipLog.blocks(ADDRESS).apply(current,
                RelationshipEntry.create(ADDRESS, null, RelationshipEntryType.BLOCK, tag, null, SigningKeyPair.generate())));
    }

    @Test
    public void testOnlyRevocationsCarryHeads()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = withSession(account, SigningKeyPair.generate());
        RelationshipHead head = new RelationshipHead(0, new byte[32], 1);
        assertFalse(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, head, null, 0, account).isWellFormed());
        assertFalse(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_REVOKE, SigningKeyPair.generate().publicKey(), null, null,
                new RelationshipHead(0, new byte[3], 1), null, 0, account).isWellFormed());
    }

    @Test
    public void testResume()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair session = SigningKeyPair.generate();
        AccountState state = withSession(account, session);
        byte[] tag = RelationshipLog.tag(SALT, BLOCKED);

        RelationshipLog full = RelationshipLog.blocks(ADDRESS);
        full.apply(state, RelationshipEntry.create(ADDRESS, null, RelationshipEntryType.BLOCK, tag, null, session));
        RelationshipEntry second = RelationshipEntry.create(ADDRESS, full.getHead(), RelationshipEntryType.UNBLOCK, tag, null, session);
        full.apply(state, second);

        RelationshipLog resumed = RelationshipLog.resume(ADDRESS, true, state, second.head(), second);
        assertTrue(resumed.isPartial());
        assertEquals(1, resumed.getSeq());

        RelationshipEntry forged = new RelationshipEntry(ADDRESS, second.seq(), second.prev(), second.type(), tag, null, second.time(), second.signer(),
                SigningKeyPair.generate().sign(second.tbs()));
        assertArrayEquals(second.hash(), forged.hash());
        assertIntegrity(() -> RelationshipLog.resume(ADDRESS, true, state, second.head(), forged));

        PeerAddress other = PeerAddress.parse("jane@example.com");
        RelationshipEntry foreign = RelationshipEntry.create(other, full.getHead(), RelationshipEntryType.BLOCK, tag, null, session);
        VerificationException e = assertIntegrity(() -> RelationshipLog.resume(ADDRESS, true, state, foreign.head(), foreign));
        assertTrue(e.getMessage().contains("broken"), e.getMessage());
        assertIntegrity(() -> RelationshipLog.resume(ADDRESS, true, state, second.head(), null));
    }

    private static AccountState withSession(SigningKeyPair account, SigningKeyPair session)
    {
        AccountState state = TestLogs.registered(ADDRESS, account);
        return state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, session.publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account));
    }

    private static RelationshipEntry sign(RelationshipEntry unsigned, SigningKeyPair key)
    {
        return new RelationshipEntry(unsigned.address(), unsigned.seq(), unsigned.prev(), unsigned.type(), unsigned.tag(), unsigned.grantUuid(),
                unsigned.time(), unsigned.signer(), key.sign(unsigned.tbs()));
    }

    private static VerificationException assertIntegrity(Runnable action)
    {
        VerificationException e = assertThrows(VerificationException.class, action::run);
        assertEquals(VerificationException.Reason.INTEGRITY, e.getReason());
        return e;
    }
}
