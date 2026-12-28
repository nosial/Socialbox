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

package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.encoding.LpWriter;

/**
 * What the author of a sealed object saw when it signed: its own account log head, the
 * recipient's head as the author holds it pinned, and the newest transparency heads the author saw of both domains.
 * The recipient compares each with its own view, so a server that shows the two parties different logs, or a domain
 * that shows them different transparency histories, is caught as soon as one object passes between them.
 *
 * @param author The author's own account log head.
 * @param peer The recipient's account log head as the author holds it, null if the author holds none.
 * @param authorSize The history size of the author's domain the author last saw, 0 for none.
 * @param authorRoot That history's root, null for none.
 * @param peerSize The history size of the recipient's domain the author last saw, 0 for none.
 * @param peerRoot That history's root, null for none.
 */
public record Witness(AccountLogHead author, AccountLogHead peer, long authorSize, byte[] authorRoot, long peerSize, byte[] peerRoot)
{
    /**
     * Writes the witness into signed bytes, or its absence.
     *
     * @param writer The writer.
     * @param witness The witness, may be null.
     * @return The writer.
     */
    public static LpWriter writeTo(LpWriter writer, Witness witness)
    {
        writer.bool(witness != null);
        if(witness == null)
        {
            return writer;
        }

        return writer.integer(witness.author.seq()).lp(witness.author.hash()).integer(witness.peer == null ? -1 : witness.peer.seq())
                .lp(witness.peer == null ? null : witness.peer.hash()).integer(witness.authorSize).lp(witness.authorRoot).integer(witness.peerSize)
                .lp(witness.peerRoot);
    }

    /**
     * Returns whether the witness has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.author != null && this.author.hash() != null && this.author.seq() >= 0 && this.authorSize >= 0 && this.peerSize >= 0 &&
                (this.authorSize == 0) == (this.authorRoot == null) && (this.peerSize == 0) == (this.peerRoot == null);
    }
}
