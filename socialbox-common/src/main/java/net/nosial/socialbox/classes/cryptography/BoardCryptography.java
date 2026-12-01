package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardRecord;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

public final class BoardCryptography
{
    /**
     * Generates a random secret.
     *
     * @return The secret.
     */
    public static byte[] generateSecret()
    {
        return SpaceCryptography.generateSecret();
    }

    /**
     * Derives an epoch's member access key.
     *
     * @param nonce The board's creation nonce.
     * @param epoch The epoch.
     * @param memberSecret The member secret.
     * @return The key pair.
     */
    public static SigningKeyPair accessKey(byte[] nonce, long epoch, byte[] memberSecret)
    {
        return SpaceCryptography.accessKey(SpaceType.BOARD, nonce, epoch, memberSecret);
    }

    /**
     * Derives an epoch's administrator key.
     *
     * @param nonce The board's creation nonce.
     * @param epoch The epoch.
     * @param adminSecret The administrator secret.
     * @return The key pair.
     */
    public static SigningKeyPair adminKey(byte[] nonce, long epoch, byte[] adminSecret)
    {
        return SpaceCryptography.adminKey(SpaceType.BOARD, nonce, epoch, adminSecret);
    }

    /**
     * Derives the owner key.
     *
     * @param nonce The board's creation nonce.
     * @param ownerSecret The owner secret.
     * @return The key pair.
     */
    public static SigningKeyPair ownerKey(byte[] nonce, byte[] ownerSecret)
    {
        return SpaceCryptography.ownerKey(SpaceType.BOARD, nonce, ownerSecret);
    }

    /**
     * Derives an epoch's content key.
     *
     * @param nonce The board's creation nonce.
     * @param epoch The epoch.
     * @param memberSecret The member secret.
     * @return The key.
     */
    public static byte[] contentKey(byte[] nonce, long epoch, byte[] memberSecret)
    {
        return SpaceCryptography.contentKey(SpaceType.BOARD, nonce, epoch, memberSecret);
    }

    /**
     * Derives a private board's name from its creation nonce and first keys.
     *
     * @param domain The origin domain.
     * @param nonce The creation nonce.
     * @param accessKey The first epoch's access key.
     * @param adminKey The first epoch's administrator key.
     * @return The name, 64 hexadecimal digits.
     */
    public static String name(String domain, byte[] nonce, TypedKey accessKey, TypedKey adminKey)
    {
        return SpaceCryptography.name(SpaceType.BOARD, domain, nonce, accessKey, adminKey);
    }

    /**
     * Seals a record.
     *
     * @param contentKey The epoch's content key.
     * @param board The board.
     * @param epoch The epoch.
     * @param recordUuid The record's identifier.
     * @param record The record.
     * @return The sealed, padded record.
     */
    public static byte[] sealRecord(byte[] contentKey, BoardAddress board, long epoch, UUID recordUuid, BoardRecord record)
    {
        return SpaceCryptography.seal(contentKey, board, epoch, recordUuid, Codec.encode(Encoding.MSGPACK, record));
    }

    /**
     * Opens a record.
     *
     * @param contentKey The epoch's content key.
     * @param board The board.
     * @param epoch The epoch.
     * @param recordUuid The record's identifier.
     * @param sealed The sealed record.
     * @return The record.
     * @throws SocialboxException If it does not open or is malformed.
     */
    public static BoardRecord openRecord(byte[] contentKey, BoardAddress board, long epoch, UUID recordUuid, byte[] sealed)
    {
        byte[] plaintext = SpaceCryptography.open(contentKey, board, epoch, recordUuid, sealed);
        try
        {
            return Codec.decode(Encoding.MSGPACK, plaintext, BoardRecord.class);
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed board record", e);
        }
    }
}
