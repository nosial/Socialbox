package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * What a new install asks of a device that holds the identity file, so that device adds it to the account.
 *
 * @param identityKey The signing key of the new session.
 * @param kexKey The key exchange key of the new session, which its key boxes are sealed to.
 * @param replyKey The one-time key the answer is sealed to.
 * @param replyMailbox The mailbox the answer goes to.
 */
public record LinkRequest(TypedKey identityKey, TypedKey kexKey, TypedKey replyKey, UUID replyMailbox)
{
}
