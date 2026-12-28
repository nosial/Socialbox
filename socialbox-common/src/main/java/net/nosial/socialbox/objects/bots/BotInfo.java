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

import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A bot as its owner manages it (bots function set).
 *
 * @param address The bot.
 * @param enabled The features its owner enabled.
 * @param features The features it has, those both enabled and allowed by its server.
 * @param commands The commands it answers.
 * @param keys The signing keys of its active sessions (its key files).
 * @param created When it was created (ms).
 * @param requirements What it asks for.
 */
public record BotInfo(PeerAddress address, List<BotFeature> enabled, List<BotFeature> features, List<BotCommand> commands, List<TypedKey> keys, long created, BotRequirements requirements)
{
}
