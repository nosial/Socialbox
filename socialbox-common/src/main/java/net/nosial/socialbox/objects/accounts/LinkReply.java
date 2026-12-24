package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * What the linking device answers a new install, sealed to its one-time key.
 *
 * @param address The account.
 * @param accountId The account's id, which its log must have.
 * @param head The head of the account's log, which lists the new session.
 * @param passwordKey What the account's password is used together with, for signing in once.
 */
public record LinkReply(PeerAddress address, byte[] accountId, AccountLogHead head, byte[] passwordKey)
{
}
