package net.nosial.socialbox.objects.bots;

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.server.HostKey;

import java.util.List;

/**
 * A bot's key file (bots function set), one session of the bot, which a bot program signs in with like any client.
 * The session is in the bot's account log, so signing in needs no further step; its key box carries the root secrets.
 * Saved as the portable file type {@code socialbox-bot}.
 *
 * @param address The bot.
 * @param signingKey The session's signing key, private.
 * @param kexKey The session's key exchange key, private.
 * @param hostKeys The bot's server's host keys, pinned on first use.
 * @param logHead The bot's account log head when the key was made.
 * @param created When it was made (ms).
 */
public record BotKey(PeerAddress address, String signingKey, String kexKey, List<HostKey> hostKeys, AccountLogHead logHead, long created)
{
}
