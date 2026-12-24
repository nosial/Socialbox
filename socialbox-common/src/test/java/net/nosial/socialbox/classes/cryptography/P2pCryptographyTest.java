package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.objects.p2p.P2pMediaSeal;
import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.enums.p2p.P2pEnvelopeType;
import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.enums.p2p.P2pSignalType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.objects.p2p.P2pPayload;
import net.nosial.socialbox.objects.p2p.P2pSignal;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class P2pCryptographyTest
{
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress BOB = PeerAddress.parse("bob@teapot.com");
    private static final String SCOPE = ChatMessage.direct(UUID.randomUUID());
    private static final String SDP = "v=0\r\na=fingerprint:sha-256 AA:BB:CC\r\n";

    private static P2pPayload ring(KeyExchangeKeyPair callKey)
    {
        return new P2pPayload(List.of(P2pMediaType.AUDIO), callKey.publicKey(), null, null, null, null, null, null, null, null, null, null);
    }

    private static P2pPayload offer(String sdp)
    {
        return new P2pPayload(null, null, null, sdp, null, null, null, null, null, null, null, null);
    }

    @Test
    public void broadcastOpensOnlyForItsScopeCallAndEpoch()
    {
        SigningKeyPair alice = Cryptography.generateSigningKeyPair();
        UUID call = UUID.randomUUID();
        byte[] key = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
        P2pSignal signal = P2pSignal.create(SCOPE, call, P2pSignalType.RING, ALICE, null, null, 1, ring(Cryptography.generateKeyExchangeKeyPair()), alice);
        P2pEnvelope envelope = P2pCryptography.broadcast(key, 3, signal);

        assertEquals(P2pEnvelopeType.RING, envelope.type());
        P2pSignal opened = P2pCryptography.openBroadcast(key, envelope);
        assertTrue(opened.verifySignature());
        assertEquals(call, opened.callUuid());

        // A server that moves the envelope to another scope, call, epoch or type breaks the seal or the binding
        assertCryptography(() -> P2pCryptography.openBroadcast(key, new P2pEnvelope(ChatMessage.direct(UUID.randomUUID()), call, envelope.type(), null,
                null, null, 3, null, envelope.sealed(), null, 0, 0)));
        assertCryptography(() -> P2pCryptography.openBroadcast(key, new P2pEnvelope(SCOPE, UUID.randomUUID(), envelope.type(), null, null, null, 3, null,
                envelope.sealed(), null, 0, 0)));
        assertCryptography(() -> P2pCryptography.openBroadcast(key, new P2pEnvelope(SCOPE, call, envelope.type(), null, null, null, 2, null,
                envelope.sealed(), null, 0, 0)));
        assertCryptography(() -> P2pCryptography.openBroadcast(key, new P2pEnvelope(SCOPE, call, P2pEnvelopeType.JOIN, null, null, null, 3, null,
                envelope.sealed(), null, 0, 0)));
        assertCryptography(() -> P2pCryptography.openBroadcast(Cryptography.randomBytes(Cryptography.KEY_LENGTH), envelope));
    }

    @Test
    public void directedOpensOnlyForItsDevice()
    {
        SigningKeyPair alice = Cryptography.generateSigningKeyPair();
        SigningKeyPair bobDevice = Cryptography.generateSigningKeyPair();
        KeyExchangeKeyPair bobCall = Cryptography.generateKeyExchangeKeyPair();
        UUID call = UUID.randomUUID();
        P2pSignal signal = P2pSignal.create(SCOPE, call, P2pSignalType.OFFER, ALICE, BOB, bobDevice.publicKey(), 2, offer(SDP), alice);
        P2pEnvelope envelope = P2pCryptography.directed(bobCall.publicKey(), null, signal);

        assertTrue(envelope.isDirected());
        assertEquals(P2pEnvelopeType.SIGNAL, envelope.type());
        assertEquals(SDP, P2pCryptography.openDirected(bobCall, envelope).payload().sdp());

        // Another device's call key opens nothing, and the envelope cannot be readdressed to another device
        assertCryptography(() -> P2pCryptography.openDirected(Cryptography.generateKeyExchangeKeyPair(), envelope));
        assertCryptography(() -> P2pCryptography.openDirected(bobCall, new P2pEnvelope(SCOPE, call, envelope.type(), null, null,
                Cryptography.generateSigningKeyPair().publicKey(), 0, envelope.seal(), envelope.sealed(), null, 0, 0)));
    }

    @Test
    public void aSwappedFingerprintBreaksTheSignature()
    {
        SigningKeyPair alice = Cryptography.generateSigningKeyPair();
        UUID call = UUID.randomUUID();
        P2pSignal signal = P2pSignal.create(SCOPE, call, P2pSignalType.OFFER, ALICE, BOB, Cryptography.generateSigningKeyPair().publicKey(), 1, offer(SDP), alice);
        assertTrue(signal.verifySignature());

        P2pSignal swapped = new P2pSignal(signal.scope(), signal.callUuid(), signal.type(), signal.from(), signal.to(), signal.toKey(), signal.seq(),
                signal.time(), offer(SDP.replace("AA:BB:CC", "DD:EE:FF")), signal.signer(), signal.signature());
        assertFalse(swapped.verifySignature());

        P2pSignal otherScope = new P2pSignal(ChatMessage.direct(UUID.randomUUID()), signal.callUuid(), signal.type(), signal.from(), signal.to(),
                signal.toKey(), signal.seq(), signal.time(), signal.payload(), signal.signer(), signal.signature());
        assertFalse(otherScope.verifySignature());
    }

    @Test
    public void forwardedFramesAreTheSendersOwn()
    {
        SigningKeyPair alice = Cryptography.generateSigningKeyPair();
        SigningKeyPair forwarder = Cryptography.generateSigningKeyPair();
        UUID call = UUID.randomUUID();
        List<byte[]> frames = List.of(new byte[]{1}, new byte[]{2, 2}, new byte[]{3, 3, 3});
        P2pMediaSeal seal = P2pCryptography.sealMedia(SCOPE, call, 7, 100, frames, alice);
        assertTrue(P2pCryptography.verifyMedia(SCOPE, call, alice.publicKey(), seal));
        assertTrue(P2pCryptography.isListed(seal, 102, frames.get(2)));
        assertTrue(P2pCryptography.isListed(seal, 100, frames.get(0)));

        assertFalse(P2pCryptography.isListed(seal, 101, new byte[]{9}));
        assertFalse(P2pCryptography.isListed(seal, 101, frames.get(0)));
        assertFalse(P2pCryptography.isListed(seal, 99, frames.get(0)));
        assertFalse(P2pCryptography.isListed(seal, 103, frames.get(2)));

        assertFalse(P2pCryptography.verifyMedia(SCOPE, call, alice.publicKey(), P2pCryptography.sealMedia(SCOPE, call, 7, 100, frames, forwarder)));
        assertFalse(P2pCryptography.verifyMedia(SCOPE, UUID.randomUUID(), alice.publicKey(), seal));
        assertFalse(P2pCryptography.verifyMedia("#lounge@coffee.com", call, alice.publicKey(), seal));
        assertFalse(P2pCryptography.verifyMedia(SCOPE, call, alice.publicKey(), new P2pMediaSeal(8, 100, seal.digests(), seal.signature())));
        assertFalse(P2pCryptography.verifyMedia(SCOPE, call, alice.publicKey(), new P2pMediaSeal(7, 101, seal.digests(), seal.signature())));
        assertFalse(P2pCryptography.verifyMedia(SCOPE, call, alice.publicKey(), new P2pMediaSeal(7, 100, new byte[5], seal.signature())));

        assertEquals(103, seal.next());

        byte[] sealedList = new byte[]{4, 4};
        assertFalse(P2pCryptography.isListed(seal, 103, sealedList));
        P2pMediaSeal last = P2pCryptography.sealMedia(SCOPE, call, 7, seal.next(), List.of(sealedList, new byte[]{5}), alice);
        assertTrue(P2pCryptography.verifyMedia(SCOPE, call, alice.publicKey(), last));
        assertTrue(P2pCryptography.isListed(last, 103, sealedList));
        assertEquals(105, last.next());
    }

    @Test
    public void shapesAreChecked()
    {
        SigningKeyPair alice = Cryptography.generateSigningKeyPair();
        UUID call = UUID.randomUUID();
        assertTrue(P2pSignal.create(SCOPE, call, P2pSignalType.OFFER, ALICE, BOB, alice.publicKey(), 1, offer(SDP), alice).isWellFormed());
        assertFalse(P2pSignal.create(SCOPE, call, P2pSignalType.OFFER, ALICE, null, null, 1, offer(SDP), alice).isWellFormed());
        assertFalse(P2pSignal.create(SCOPE, call, P2pSignalType.HANGUP, ALICE, BOB, alice.publicKey(), 1, null, alice).isWellFormed());
        assertFalse(P2pSignal.create(SCOPE, call, P2pSignalType.RING, ALICE, null, null, 1, null, alice).isWellFormed());
        assertFalse(P2pSignal.create(SCOPE, call, P2pSignalType.HANGUP, ALICE, null, null, 0, null, alice).isWellFormed());
        assertCryptography(() -> P2pCryptography.clear(P2pSignal.create(SCOPE, call, P2pSignalType.OFFER, ALICE, BOB, alice.publicKey(), 1, offer(SDP),
                alice)));

        P2pEnvelope clear = P2pCryptography.clear(P2pSignal.create("#lounge@coffee.com", call, P2pSignalType.HEARTBEAT, ALICE, null, null, 1, null, alice));
        assertTrue(clear.isWellFormed(65_536));
        assertFalse(new P2pEnvelope(clear.scope(), call, P2pEnvelopeType.LEAVE, null, null, null, 0, null, null, clear.signal(), 0, 0).isWellFormed(65_536),
                "the clear signal's type matches its envelope");
        assertFalse(new P2pEnvelope("#other@coffee.com", call, clear.type(), null, null, null, 0, null, null, clear.signal(), 0, 0).isWellFormed(65_536),
                "the clear signal's scope matches its envelope");
    }
}
