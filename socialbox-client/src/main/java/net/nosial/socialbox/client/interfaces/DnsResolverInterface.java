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

package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.client.objects.DnsAnswer;
import net.nosial.socialbox.client.enums.DnsSecurity;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.List;

public interface DnsResolverInterface
{
    /**
     * Returns the TXT records of a name, each with its strings concatenated.
     *
     * @param name The DNS name.
     * @return The TXT records, empty if the name has none.
     * @throws SocialboxException If the lookup fails.
     */
    List<String> resolveTxt(String name);

    /**
     * Returns the TXT records of a name with what DNSSEC says about them. It takes several lookups, so it is asked only for a
     * domain nothing is pinned for.
     *
     * @param name The DNS name.
     * @return The records, unchecked unless the resolver validates.
     * @throws SocialboxException If the lookup fails.
     */
    default DnsAnswer resolveSigned(String name)
    {
        return new DnsAnswer(this.resolveTxt(name), DnsSecurity.UNCHECKED);
    }
}
