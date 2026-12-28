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

package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;

/**
 * What a server holds, as its administrators see it. Counts of function sets the server does not run are 0.
 *
 * @param domain The server's domain.
 * @param capabilities The function sets it runs, as its server information lists them.
 * @param administrators Its administrators, those its configuration names first.
 * @param accounts The active accounts, bots included.
 * @param pendingAccounts The registrations not finished yet.
 * @param disabledAccounts The disabled accounts.
 * @param bots The bots.
 * @param sessions The open sessions of local accounts.
 * @param files The completed files.
 * @param fileBytes The bytes of the completed files.
 * @param boards The public and personal boards.
 * @param chats The public group chats.
 * @param privateSpaces The private boards and group chats.
 * @param reports The reported subjects.
 * @param registration Whether anyone may register; when off, invitation codes admit people.
 * @param invitations Who besides the operator may create invitation codes: {@code operator}, {@code administrators} or
 *                    {@code everyone}.
 * @param blocks The accounts and domains the server blocks.
 * @param registrationSet Whether an administrator set registration or who may invite, in place of the configuration.
 */
public record ManagementServerInfo(String domain, List<String> capabilities, List<PeerAddress> administrators, long accounts, long pendingAccounts,
                                   long disabledAccounts, long bots, long sessions, long files, long fileBytes, long boards, long chats,
                                   long privateSpaces, long reports, boolean registration, String invitations, long blocks, boolean registrationSet)
{
}
