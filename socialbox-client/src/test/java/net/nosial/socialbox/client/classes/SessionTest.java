package net.nosial.socialbox.client.classes;

import static net.nosial.socialbox.client.support.ErrorAssert.assertCryptography;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.protocol.Transcript;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.FinishResult;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.SessionKeys;
import net.nosial.socialbox.objects.protocol.TransportKey;
import net.nosial.socialbox.objects.server.ServerHello;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionTest
{
    private static final int WINDOW = (int) ProtocolConstant.REPLAY_WINDOW.getDefault();
    private static final long SKEW = ProtocolConstant.MAX_CLOCK_SKEW.getDefault();

    private final SigningKeyPair identity = SigningKeyPair.generate();
    private final SigningKeyPair host = SigningKeyPair.generate();
    private final KeyExchangeKeyPair clientEphemeral = KeyExchangeKeyPair.generate();
    private final Cryptography.Encapsulation serverEncapsulation = KeyExchangeKeyPair.encapsulate(this.clientEphemeral.publicKey());
    private final UUID sessionUuid = UUID.randomUUID();
    private final ClientHello clientHello = new ClientHello(Protocol.VERSION, CryptographyParameters.DEFAULT, this.clientEphemeral.publicKey(), "example.com");

    @Test
    public void testHandshake()
    {
        ServerHello serverHello = this.serverHello(this.host);
        Session.Established established = Session.establish(this.clientHello, serverHello, this.clientEphemeral, WINDOW, SKEW);
        SessionKeys serverKeys = SessionKeys.derive(established.transcript(), this.serverEncapsulation.secret());

        ClientFinish claims = new ClientFinish(null, this.identity.publicKey(), null, UUID.randomUUID(), null, "test", "1.0.0", null, null);
        SigningKeyPair account = SigningKeyPair.generate();
        Envelope finish = Envelope.open(established.session().sealFinish(established.transcript(), claims, this.identity, account), serverKeys.clientToServer());
        assertEquals(EnvelopeType.FINISH, finish.header().type());
        assertEquals(1, finish.header().seq());
        ClientFinish received = Capnp.decode(finish.body(), ClientFinish.class, ProtocolConstant.MAX_FRAME_SIZE.getInt());
        assertEquals(claims.renews(), received.renews());
        assertTrue(Cryptography.verify(this.identity.publicKey(), Transcript.finishSignatureInput(established.transcript(), received), received.signature()));
        assertTrue(Cryptography.verify(account.publicKey(), Transcript.accountProofInput(established.transcript(), received), received.accountProof()));
        ClientFinish other = new ClientFinish(null, this.identity.publicKey(), null, UUID.randomUUID(), null, "test", "1.0.0", null, null);
        assertFalse(Cryptography.verify(this.identity.publicKey(), Transcript.finishSignatureInput(established.transcript(), other), received.signature()));

        SealedEnvelope refusal = Envelope.seal(EnvelopeHeader.now(EnvelopeType.FINISH, this.sessionUuid, 1), serverKeys.serverToClient(),
                Capnp.encode(new FinishResult(null, new FinishResult.Failure(StandardError.FORBIDDEN.getCode(), "No", null))));
        assertEquals(StandardError.FORBIDDEN.getCode(), established.session().openFinish(refusal).error().code());

        ServerHello forged = this.serverHello(SigningKeyPair.generate());
        ServerHello mixed = new ServerHello(forged.version(), forged.sessionUuid(), forged.encapsulation(), this.host.publicKey(), forged.signature());
        assertCryptography(() -> Session.establish(this.clientHello, mixed, this.clientEphemeral, WINDOW, SKEW));
    }

    @Test
    public void testAdvancePast()
    {
        Session session = new Session(this.sessionUuid, new TransportKey(0, new byte[32]), new TransportKey(0, new byte[32]), WINDOW, SKEW);
        assertTrue(session.advancePast(5000));
        assertTrue(session.advancePast(4000));
        assertTrue(session.advancePast(5000));
        assertEquals(5001, session.sealMessages(new byte[0]).header().seq());
        assertFalse(session.advancePast(-1));
        assertFalse(session.advancePast(Long.MAX_VALUE));
        assertFalse(session.advancePast((TransportKey.MAX_SKIPPED + 2L) * TransportKey.EPOCH_LENGTH), "the server would make this client derive keys without end");
        assertEquals(5002, session.sealMessages(new byte[0]).header().seq());
    }

    @Test
    public void testMessages()
    {
        Session.Established established = Session.establish(this.clientHello, this.serverHello(this.host), this.clientEphemeral, WINDOW, SKEW);
        Session session = established.session();
        SessionKeys keys = SessionKeys.derive(established.transcript(), this.serverEncapsulation.secret());

        byte[] body = new byte[]{1, 2, 3};
        SealedEnvelope request = session.sealMessages(body);
        Envelope opened = Envelope.open(request, keys.clientToServer());
        assertEquals(EnvelopeType.MESSAGES, opened.header().type());
        assertArrayEquals(body, opened.body());

        SealedEnvelope answer = Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, this.sessionUuid, 1), keys.serverToClient(), new byte[]{1});
        assertArrayEquals(new byte[]{1}, session.open(answer).body());
        assertThrows(IllegalArgumentException.class, () -> session.open(answer));

        SealedEnvelope finish = Envelope.seal(EnvelopeHeader.now(EnvelopeType.FINISH, this.sessionUuid, 2), keys.serverToClient(), new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> session.open(finish));

        SealedEnvelope foreign = Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 3), keys.serverToClient(), new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> session.open(foreign));

        SealedEnvelope stale = Envelope.seal(new EnvelopeHeader(Protocol.VERSION, EnvelopeType.MESSAGES, this.sessionUuid, 4,
                System.currentTimeMillis() - 2 * SKEW), keys.serverToClient(), new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> session.open(stale));

        SealedEnvelope otherKey = Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, this.sessionUuid, 5), keys.clientToServer(), new byte[0]);
        assertCryptography(() -> session.open(otherKey));
    }

    @Test
    public void testKeysMoveOnOnlyWithGenuineEnvelopes()
    {
        TransportKey server = new TransportKey(0, new byte[32]);
        Session session = new Session(this.sessionUuid, new TransportKey(0, new byte[32]), server, WINDOW, SKEW);
        long far = 5L * TransportKey.EPOCH_LENGTH;
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.MESSAGES, this.sessionUuid, far);
        assertCryptography(() -> session.open(Envelope.seal(header, Cryptography.randomBytes(32), new byte[0])));
        assertEquals(0, server.getEpoch(), "a forged envelope never deletes a key");

        session.open(Envelope.seal(header, new TransportKey(0, new byte[32]).at(far), new byte[0]));
        assertEquals(5, server.getEpoch());
        long before = far - 1;
        session.open(Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, this.sessionUuid, before), new TransportKey(0, new byte[32]).at(before), new byte[0]));
        assertCryptography(() -> session.open(Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, this.sessionUuid, 1), new byte[32], new byte[0])));
    }

    @Test
    public void testWindowReachesAsFarAsTheKeys()
    {
        Session session = new Session(this.sessionUuid, new TransportKey(0, new byte[32]), new TransportKey(0, new byte[32]), WINDOW, SKEW);
        long highest = 3L * TransportKey.EPOCH_LENGTH;
        session.open(this.fromServer(highest));
        session.open(this.fromServer(highest - TransportKey.EPOCH_LENGTH + 1));
        assertThrows(IllegalArgumentException.class, () -> session.open(this.fromServer(highest - TransportKey.EPOCH_LENGTH)));
        long last = highest + TransportKey.EPOCH_LENGTH - 1;
        session.open(this.fromServer(last));
        session.open(this.fromServer(last - TransportKey.EPOCH_LENGTH + 2));
    }

    private SealedEnvelope fromServer(long seq)
    {
        return Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, this.sessionUuid, seq), new TransportKey(0, new byte[32]).at(seq), new byte[0]);
    }

    /**
     * Returns the server's hello, signed over the transcript by a host key.
     *
     * @param signer The host key pair that signs.
     * @return The hello.
     */
    private ServerHello serverHello(SigningKeyPair signer)
    {
        ServerHello unsigned = new ServerHello(Protocol.VERSION, this.sessionUuid, this.serverEncapsulation.ciphertext(), signer.publicKey(), null);
        byte[] transcript = Transcript.compute(this.clientHello, unsigned);
        return new ServerHello(Protocol.VERSION, this.sessionUuid, this.serverEncapsulation.ciphertext(), signer.publicKey(),
                signer.sign(Transcript.serverSignatureInput(transcript)));
    }
}
