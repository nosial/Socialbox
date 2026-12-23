package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A root secret generation as the account log describes it.
 *
 * @param number The generation number, starting at 1.
 * @param encryptionKey The account encryption key derived from the generation's vault secret.
 * @param rootCheck What shows a root secret to be this generation's.
 * @param members The signing keys of the sessions the generation includes.
 * @param signer The key that started the generation: the account key or a session key.
 * @param time When the generation started (ms).
 * @param chainFrom The generation whose root secret this one's link seals: the one before it, or an older one the account key
 *                  chose to step over generations that do not open (those are void).
 */
public record Generation(int number, TypedKey encryptionKey, byte[] rootCheck, List<TypedKey> members, TypedKey signer, long time, int chainFrom)
{
    /**
     * Returns whether the generation includes a session.
     *
     * @param signingKey The session's signing key.
     * @return True if included.
     */
    public boolean includes(TypedKey signingKey)
    {
        return this.members.contains(signingKey);
    }
}
