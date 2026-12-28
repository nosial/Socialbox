/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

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
