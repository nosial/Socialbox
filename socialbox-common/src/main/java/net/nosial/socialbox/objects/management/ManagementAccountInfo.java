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

import net.nosial.socialbox.enums.PeerFlag;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;
import java.util.UUID;

/**
 * A local account, as its server's administrators see it. Private profile fields are never shown, and listings leave
 * out the profile and the usage.
 *
 * @param address The account's address.
 * @param accountUuid The account's identifier.
 * @param status Whether it is active or disabled.
 * @param flags Its peer flags.
 * @param information Its public profile fields.
 * @param owner The account owning it when it is a bot, null otherwise.
 * @param sessions Its open sessions.
 * @param usage Its usage against its limits.
 * @param created When it was created, in milliseconds.
 * @param updated When it last changed, in milliseconds.
 * @param admitted How many accounts registered with its invitations in the current period.
 */
public record ManagementAccountInfo(PeerAddress address, UUID accountUuid, StandingStatus status, List<PeerFlag> flags,
                                    List<InformationField> information, PeerAddress owner, long sessions, List<UsageEntry> usage,
                                    long created, long updated, long admitted)
{
}
