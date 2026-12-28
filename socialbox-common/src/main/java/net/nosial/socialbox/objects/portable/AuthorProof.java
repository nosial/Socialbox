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

package net.nosial.socialbox.objects.portable;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * What a portable file carries so its content's authorship checks offline: the author's account log as the exporter
 * saw it, from the genesis entry. Replaying it proves which session keys the account listed and when they were revoked;
 * a signature by one of them, made while it was not revoked, is the author's. A reader that later sees a longer log
 * (with a revocation the file does not show) trusts the longer one.
 *
 * @param address The author.
 * @param entries The author's account log, oldest first.
 */
public record AuthorProof(PeerAddress address, List<AccountLogEntry> entries)
{
    /**
     * Normalizes the entries.
     */
    public AuthorProof
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    /**
     * Replays the log, verifying every entry.
     *
     * @return The author's account state as the log shows it, null if the log is not valid.
     */
    public AccountState state()
    {
        try
        {
            AccountState state = AccountState.replay(this.address, this.entries);
            return state.getSeq() < 0 || !state.isKnownAddress(this.address) ? null : state;
        }
        catch(SocialboxException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Returns whether a key was a session of the author, not revoked, at a time.
     *
     * @param signer The signing key.
     * @param time When it signed (ms).
     * @return True if the log vouches for it.
     */
    public boolean vouches(TypedKey signer, long time)
    {
        AccountState state = this.state();
        AccountSession session = state == null ? null : state.getSession(signer);
        return session != null && session.vouchesFor(time, System.currentTimeMillis());
    }

    /**
     * Returns whether the proofs a portable file carries vouch for a signature: its signer was a session of its
     * author when it signed.
     *
     * @param proofs The file's author proofs.
     * @param author The author.
     * @param signer The signing key.
     * @param time When it signed (ms).
     * @return True if a proof vouches for it.
     */
    public static boolean vouches(List<AuthorProof> proofs, PeerAddress author, TypedKey signer, long time)
    {
        AuthorProof proof = of(proofs, author);
        return proof != null && proof.vouches(signer, time);
    }

    /**
     * Returns the proof of an author among several.
     *
     * @param proofs The proofs.
     * @param author The author.
     * @return The proof, null if none.
     */
    public static AuthorProof of(List<AuthorProof> proofs, PeerAddress author)
    {
        return proofs == null || author == null ? null : proofs.stream().filter(proof -> author.equals(proof.address())).findFirst().orElse(null);
    }
}
