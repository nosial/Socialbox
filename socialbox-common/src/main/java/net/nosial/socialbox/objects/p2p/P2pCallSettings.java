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

package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.p2p.P2pPolicy;

/**
 * A group call's settings, signed by whoever started the call or changed them.
 *
 * @param title The call's title, empty for none.
 * @param video Who may send video.
 * @param screen Who may share a screen.
 * @param speak Who may send audio.
 */
public record P2pCallSettings(String title, P2pPolicy video, P2pPolicy screen, P2pPolicy speak)
{
    public static final int MAX_TITLE = 300;

    /**
     * Returns whether the settings name a policy for every kind of media and a title within bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return (this.title == null || this.title.isEmpty() || Validate.text(this.title, MAX_TITLE)) && known(this.video) && known(this.screen) && known(this.speak);
    }

    /**
     * Returns whether a policy is present and known to this implementation.
     *
     * @param policy The policy to check.
     * @return True if the policy is not null and is not {@link P2pPolicy#UNKNOWN}.
     */
    private static boolean known(P2pPolicy policy)
    {
        return policy != null && policy != P2pPolicy.UNKNOWN;
    }
}
