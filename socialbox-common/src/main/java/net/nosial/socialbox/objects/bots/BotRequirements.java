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

import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.objects.contacts.TrustGrant;

import java.util.List;

/**
 * What a bot asks for, shown when resolving it. It is a request and gives the bot nothing. Whoever adds the bot to a
 * space or trusts it decides what to give, and the bot compares what it got.
 *
 * @param permissions The administrator permissions it asks for in a space.
 * @param scopes The scopes it asks for in a user's trust grant, by name.
 */
public record BotRequirements(List<SpacePermission> permissions, List<String> scopes)
{
    public static final BotRequirements NONE = new BotRequirements(List.of(), List.of());

    /**
     * Normalizes the lists.
     */
    public BotRequirements
    {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
        scopes = scopes == null ? List.of() : List.copyOf(scopes);
    }

    /**
     * Returns whether the requirements have a sane shape, each permission and scope known by name and named once.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return !this.permissions.contains(SpacePermission.UNKNOWN) && this.permissions.stream().distinct().count() == this.permissions.size() &&
                this.scopes.size() <= TrustGrant.MAX_SCOPES && this.scopes.stream().distinct().count() == this.scopes.size() &&
                this.scopes.stream().allMatch(scope -> scope.matches("[a-z0-9_]{1," + TrustGrant.MAX_SCOPE + "}"));
    }
}
