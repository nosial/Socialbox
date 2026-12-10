package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

import java.nio.ByteBuffer;

public record Envelope(EnvelopeHeader header, byte[] headerBytes, byte[] body, byte[] signature)
{
    /**
     * Seals an envelope.
     *
     * @param header The header, which becomes the AEAD additional data.
     * @param key The direction's session key; the key of the sequence number's epoch is derived from it.
     * @param body The body.
     * @param signature The signature, null or empty if none.
     * @return The sealed envelope.
     */
    public static SealedEnvelope seal(EnvelopeHeader header, byte[] key, byte[] body, byte[] signature)
    {
        // lp(body) || lp(signature) is written straight into the payload and encrypted there, so the body is copied once
        byte[] content = body == null ? new byte[0] : body;
        byte[] signed = signature == null ? new byte[0] : signature;
        byte[] payload = new byte[8 + content.length + signed.length + Cryptography.SEAL_OVERHEAD];
        ByteBuffer.wrap(payload, Cryptography.NONCE_LENGTH, 8 + content.length + signed.length).putInt(content.length).put(content)
                .putInt(signed.length).put(signed);
        return new SealedEnvelope(header, Cryptography.sealInPlace(SessionKeys.epochKey(key, header.seq()), payload, header.encode()));
    }

    /**
     * Opens an envelope, authenticating its header with the payload. A header rebuilt from HTTP headers authenticates
     * exactly like one read from a frame, because both encode to the same bytes.
     *
     * @param envelope The sealed envelope.
     * @param key The direction's session key.
     * @return The opened envelope.
     * @throws SocialboxException If the envelope does not authenticate.
     * @throws IllegalArgumentException If the envelope is malformed.
     */
    public static Envelope open(SealedEnvelope envelope, byte[] key)
    {
        byte[] headerBytes = envelope.header().encode();
        byte[] payload = envelope.payload();
        byte[] plaintext = Cryptography.unseal(SessionKeys.epochKey(key, envelope.header().seq()), payload, headerBytes);

        try
        {
            LpReader reader = new LpReader(plaintext);
            byte[] body = reader.lp();
            byte[] signature = reader.lp();
            return new Envelope(envelope.header(), headerBytes, body, signature);
        }
        catch(IllegalArgumentException e)
        {
            throw new IllegalArgumentException("Malformed envelope plaintext", e);
        }
    }

    /**
     * Returns the input the signature of a client envelope covers.
     *
     * @param headerBytes The raw header bytes.
     * @param body The body.
     * @return The signing input.
     */
    public static byte[] requestSignatureInput(byte[] headerBytes, byte[] body)
    {
        return LpWriter.label(DomainLabel.REQUEST).lp(headerBytes).lp(body).toByteArray();
    }
}
