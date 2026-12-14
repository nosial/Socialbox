package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.objects.p2p.P2pSignal;

import java.util.UUID;

public final class P2pCryptography
{
    private static final int MAX_PLAINTEXT = (int) ServerProperty.P2P_MAX_SIGNAL.getMaximum();

    /**
     * Wraps a public scope's broadcast signal in the clear.
     *
     * @param signal The signal.
     * @return The envelope.
     */
    public static P2pEnvelope clear(P2pSignal signal)
    {
        requireBroadcast(signal);
        return new P2pEnvelope(signal.scope(), signal.callUuid(), signal.type().envelopeType(), null, null, null, 0, null, null, signal, 0, 0);
    }

    /**
     * Seals a broadcast signal under the scope's key of an epoch.
     *
     * @param key The scope's key of the epoch.
     * @param epoch The epoch.
     * @param signal The signal.
     * @return The envelope.
     */
    public static P2pEnvelope broadcast(byte[] key, long epoch, P2pSignal signal)
    {
        requireBroadcast(signal);
        byte[] sealed = Cryptography.seal(key, SyncCryptography.pad(Capnp.encode(signal)), broadcastAad(signal.scope(), signal.callUuid(), epoch));
        return new P2pEnvelope(signal.scope(), signal.callUuid(), signal.type().envelopeType(), null, null, null, epoch, null, sealed, null, 0, 0);
    }

    /**
     * Seals a directed signal to the receiving device's call key.
     *
     * @param callKey The receiving device's call key, from its signed ring, accept or join.
     * @param route The receiving session at a group call's origin, null in a direct chat.
     * @param signal The signal, naming the receiving account and device.
     * @return The envelope.
     */
    public static P2pEnvelope directed(TypedKey callKey, UUID route, P2pSignal signal)
    {
        if(signal == null || signal.type() == null || !signal.type().isDirected() || signal.to() == null || signal.toKey() == null)
        {
            throw new CryptographyException("A directed signal names its receiving account and device");
        }

        byte[] messageKey = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
        byte[] context = directedContext(signal.scope(), signal.callUuid(), signal.toKey());
        SealedKey seal = SealCryptography.seal(DomainLabel.P2P_DIRECT, context, signal.to(), callKey, messageKey);
        byte[] sealed = Cryptography.seal(messageKey, SyncCryptography.pad(Capnp.encode(signal)), context);
        return new P2pEnvelope(signal.scope(), signal.callUuid(), signal.type().envelopeType(), null, route, signal.toKey(), 0, seal, sealed, null, 0, 0);
    }

    /**
     * Opens a broadcast envelope sealed under the scope's key.
     *
     * @param key The scope's key of the envelope's epoch.
     * @param envelope The envelope.
     * @return The signal, not yet checked against its sender's account log.
     * @throws CryptographyException If it does not open, or names another scope, call or type than its envelope.
     */
    public static P2pSignal openBroadcast(byte[] key, P2pEnvelope envelope)
    {
        if(envelope == null || envelope.isDirected() || envelope.sealed() == null)
        {
            throw new CryptographyException("Not a sealed broadcast envelope");
        }

        byte[] plaintext = SyncCryptography.unpad(Cryptography.unseal(key, envelope.sealed(), broadcastAad(envelope.scope(), envelope.callUuid(), envelope.epoch())));
        return requireMatches(decode(plaintext), envelope);
    }

    /**
     * Opens a directed envelope sealed to this device.
     *
     * @param callKeyPair This device's call key pair.
     * @param envelope The envelope.
     * @return The signal, not yet checked against its sender's account log.
     * @throws CryptographyException If it does not open, or names another scope, call, type or device than its
     * envelope.
     */
    public static P2pSignal openDirected(KeyExchangeKeyPair callKeyPair, P2pEnvelope envelope)
    {
        if(envelope == null || !envelope.isDirected() || envelope.seal() == null || envelope.sealed() == null)
        {
            throw new CryptographyException("Not a directed envelope");
        }

        byte[] context = directedContext(envelope.scope(), envelope.callUuid(), envelope.toKey());
        byte[] messageKey = SealCryptography.unseal(DomainLabel.P2P_DIRECT, context, envelope.seal(), callKeyPair);
        P2pSignal signal = requireMatches(decode(SyncCryptography.unpad(Cryptography.unseal(messageKey, envelope.sealed(), context))), envelope);
        if(!envelope.toKey().equals(signal.toKey()) || (envelope.seal().recipient() != null && !envelope.seal().recipient().equals(signal.to())))
        {
            throw new CryptographyException("A directed signal names another device than its envelope");
        }

        return signal;
    }

    /**
     * Returns a public scope's clear broadcast signal after checking it matches its envelope.
     *
     * @param envelope The envelope.
     * @return The signal, not yet checked against its sender's account log.
     * @throws CryptographyException If it carries none, or names another scope, call or type.
     */
    public static P2pSignal openClear(P2pEnvelope envelope)
    {
        if(envelope == null || envelope.signal() == null || envelope.isDirected())
        {
            throw new CryptographyException("Not a clear broadcast envelope");
        }

        return requireMatches(envelope.signal(), envelope);
    }

    /**
     * Checks that a signal is well formed and names the same scope, call, envelope type, and directedness as its envelope.
     *
     * @param signal The signal to check.
     * @param envelope The envelope the signal must match.
     * @return The checked signal.
     * @throws CryptographyException If the signal is null, malformed, or names another scope, call or type than its envelope.
     */
    private static P2pSignal requireMatches(P2pSignal signal, P2pEnvelope envelope)
    {
        if(signal == null || !signal.isWellFormed() || !envelope.scope().equals(signal.scope()) || !envelope.callUuid().equals(signal.callUuid()) ||
                signal.type().envelopeType() != envelope.type() || signal.type().isDirected() != envelope.isDirected())
        {
            throw new CryptographyException("A signal names another scope, call or type than its envelope");
        }

        return signal;
    }

    /**
     * Requires the signal to be a broadcast signal.
     *
     * @param signal The signal to check.
     * @throws CryptographyException If the signal is null, has no type, or has a directed type.
     */
    private static void requireBroadcast(P2pSignal signal)
    {
        if(signal == null || signal.type() == null || signal.type().isDirected())
        {
            throw new CryptographyException("A broadcast signal is not directed");
        }
    }

    /**
     * Decodes plaintext bytes into a peer-to-peer signal.
     *
     * @param plaintext The encoded plaintext signal bytes.
     * @return The decoded signal.
     * @throws CryptographyException If the plaintext does not contain a well-formed encoded call signal.
     */
    private static P2pSignal decode(byte[] plaintext)
    {
        try
        {
            return Capnp.decode(plaintext, P2pSignal.class, MAX_PLAINTEXT);
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed call signal", e);
        }
    }

    /**
     * Builds the additional authenticated data for sealing or opening a broadcast signal.
     *
     * @param scope The scope named by the broadcast envelope and signal.
     * @param callUuid The call UUID named by the broadcast envelope and signal.
     * @param epoch The scope key epoch used for the broadcast envelope.
     * @return The encoded additional authenticated data bytes.
     */
    private static byte[] broadcastAad(String scope, UUID callUuid, long epoch)
    {
        return LpWriter.label(DomainLabel.P2P_SEAL).str(scope).uuid(callUuid).integer(epoch).toByteArray();
    }

    /**
     * Builds the context bytes for sealing or opening a directed signal.
     *
     * @param scope The scope named by the directed envelope and signal.
     * @param callUuid The call UUID named by the directed envelope and signal.
     * @param toKey The receiving device's call key.
     * @return The encoded directed context bytes.
     */
    private static byte[] directedContext(String scope, UUID callUuid, TypedKey toKey)
    {
        return LpWriter.label(DomainLabel.P2P_DIRECT).str(scope).uuid(callUuid).key(toKey).toByteArray();
    }
}
