package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.classes.TestLogs;
import net.nosial.socialbox.classes.cryptography.MerkleLog;
import net.nosial.socialbox.classes.cryptography.SparseMerkleMap;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a verifier keeps of a log, and which branches of the recovery key it still accepts.
 */
public class AccountPinsTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("john@example.com");
    private static final PeerAddress ELSEWHERE = PeerAddress.parse("john@teapot.com");
    private static final long DAY = 86_400_000L;
    private static final long WINDOW = ProtocolConstant.OVERRIDE_WINDOW.getValue();
    private static final long START = 1_700_000_000_000L;

    private final SigningKeyPair account = SigningKeyPair.generate();
    private final SigningKeyPair recovery = SigningKeyPair.generate();
    private final SigningKeyPair host = SigningKeyPair.generate();
    private final AccountState start = AccountState.replay(ADDRESS, TestLogs.start(ADDRESS, this.account, this.recovery));

    @Test
    public void testKeepsTheSettledHeadAndThoseAfterIt()
    {
        AccountState state = this.start;
        AccountPins pins = AccountPins.of(state, START);
        assertNull(pins.settled(START + WINDOW - 1));
        assertEquals(1, pins.settled(START + WINDOW).seq());

        // Four heads a day for forty days
        for(int i = 1; i <= 160; i++)
        {
            state = this.grow(state);
            pins = pins.advance(state, START + i * DAY / 4);
        }

        long now = START + 40 * DAY;
        assertEquals(state.getSeq(), pins.head().seq());
        assertTrue(pins.heads().size() <= 17, "kept " + pins.heads().size());
        AccountPins.Held settled = pins.settled(now);
        assertEquals(pins.heads().getFirst(), settled);
        assertTrue(now - settled.since() >= WINDOW && now - settled.since() <= WINDOW + 2 * DAY);

        AccountPins read = Codec.decode(Encoding.MSGPACK, Codec.encode(Encoding.MSGPACK, pins), AccountPins.class);
        assertEquals(pins.heads().size(), read.heads().size());
        assertArrayEquals(pins.head().hash(), read.head().hash());
        assertArrayEquals(AccountPins.hash(this.recovery.publicKey()), read.recoveryKey());
    }

    @Test
    public void testNoOtherForkIsAccepted()
    {
        AccountPins pins = AccountPins.of(this.grow(this.start), START);
        assertFalse(accepts(this.grow(this.start), pins, START), "the account key replaces nothing");
        assertFalse(accepts(this.start, pins, START), "a log rolled back");
        assertTrue(accepts(this.recovered(this.start, this.recovery), pins, START));

        // The recovery both logs hold does not explain what the account key signed after it
        AccountState both = this.recovered(this.start, this.recovery);
        SigningKeyPair thief = SigningKeyPair.generate();
        AccountState rotated = this.start.apply(this.rotate(this.start, thief, this.recovery));
        AccountPins seen = AccountPins.of(rotated, START).advance(grow(rotated, thief), START + 2 * DAY);
        assertFalse(accepts(grow(rotated, thief), seen, START + 2 * DAY));
        assertTrue(accepts(both, AccountPins.of(both, START), START));
    }

    @Test
    public void testAFinalEntryNeedsAReceipt()
    {
        AccountState stolen = this.grow(this.start);
        AccountPins pins = AccountPins.of(stolen, START);
        AccountState recovered = this.recovered(this.start, this.recovery);
        long later = START + WINDOW;
        assertTrue(accepts(recovered, pins, later - 1));
        assertFalse(accepts(recovered, pins, later));

        assertTrue(accepts(recovered, pins, 3 * WINDOW + START, this.receipt(ADDRESS, recovered, later)));
        assertFalse(accepts(recovered, pins, later, this.receipt(ADDRESS, recovered, later + 1)), "made too late");
        assertFalse(accepts(recovered, pins, later, this.receipt(ELSEWHERE, recovered, START)), "another domain");
        assertFalse(accepts(recovered, pins, later, this.receipt(ADDRESS, stolen, START)), "another log");
        assertFalse(accepts(recovered, pins, later, this.receipt(ADDRESS, this.start, START)), "names nothing of the branch");
        TransparencyProof valid = this.receipt(ADDRESS, recovered, START);
        assertFalse(AccountVerifier.isAccepted(recovered, pins, later, () -> List.of(valid), head -> false), "a host key nobody trusts");
        assertFalse(accepts(recovered, pins, later, new TransparencyProof(valid.head(), valid.seq(), valid.hash(), List.of(new byte[32]), valid.history(), List.of())));
    }

    @Test
    public void testOnlyThePinnedRecoveryKeyMovesTheAccountLate()
    {
        AccountState moved = this.recovered(this.start, this.recovery);
        moved = moved.apply(AccountLogEntry.move(moved, ELSEWHERE, this.recovery));
        assertTrue(accepts(moved, AccountPins.of(this.grow(this.start), START), START + 5 * WINDOW));

        // Once the key was replaced for good, the old one no longer moves the account
        SigningKeyPair next = SigningKeyPair.generate();
        AccountState replaced = this.start.apply(AccountLogEntry.create(this.start, ADDRESS, AccountLogEntryType.RECOVERY_KEY_SET, next.publicKey(), null, null, this.account));
        assertFalse(accepts(moved, AccountPins.of(replaced, START), START + 5 * WINDOW));
        assertTrue(accepts(moved, AccountPins.of(replaced, START), START + 1));
    }

    @Test
    public void testASmallerHistoryIsNeverNewer()
    {
        TransparencyHead small = TransparencyHead.create("example.com", 1, new byte[32], new byte[32], this.host);
        TransparencyHead dated = new TransparencyHead("example.com", 2, small.historyRoot(), small.mapRoot(), small.time() - 1, small.hostKey(), small.signature());
        TransparencyHead grown = new TransparencyHead("example.com", 2, small.historyRoot(), small.mapRoot(), small.time(), small.hostKey(), small.signature());
        assertFalse(Transparency.isOrdered(small, dated));
        assertFalse(Transparency.isOrdered(dated, small));
        assertTrue(Transparency.isOrdered(small, grown));
        assertTrue(Transparency.isOrdered(grown, small));
    }

    private static boolean accepts(AccountState state, AccountPins pins, long now, TransparencyProof... receipts)
    {
        return AccountVerifier.isAccepted(state, pins, now, () -> List.of(receipts), head -> true);
    }

    private AccountState grow(AccountState state)
    {
        return grow(state, this.account);
    }

    private static AccountState grow(AccountState state, SigningKeyPair signer)
    {
        return state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, signer));
    }

    private AccountState recovered(AccountState state, SigningKeyPair key)
    {
        return state.apply(this.rotate(state, SigningKeyPair.generate(), key));
    }

    private AccountLogEntry rotate(AccountState state, SigningKeyPair next, SigningKeyPair signer)
    {
        return AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.ACCOUNT_KEY_ROTATE, next.publicKey(), SyncCryptography.accountKexKeyPair(ADDRESS, next).publicKey(), null, signer);
    }

    /**
     * Makes the proof a domain gives of a log's head, dated as wanted.
     */
    private TransparencyProof receipt(PeerAddress address, AccountState state, long time)
    {
        SparseMerkleMap map = new SparseMerkleMap();
        map.put(Transparency.key(address), Transparency.value(state.getSeq(), state.getHash()));
        MerkleLog history = new MerkleLog();
        history.append(Transparency.epochLeaf(0, map.root()));
        TransparencyHead unsigned = new TransparencyHead(address.domain(), 1, history.root(1), map.root(), time, this.host.publicKey(), new byte[0]);
        TransparencyHead head = new TransparencyHead(address.domain(), 1, history.root(1), map.root(), time, this.host.publicKey(), this.host.sign(unsigned.tbs()));
        return new TransparencyProof(head, state.getSeq(), state.getHash(), map.prove(Transparency.key(address)), history.inclusion(0, 1), List.of());
    }
}
