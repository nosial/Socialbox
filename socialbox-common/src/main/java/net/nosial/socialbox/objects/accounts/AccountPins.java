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

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What a verifier keeps of an account log between two looks at it, the heads it held and when it first held each by its
 * own clock. The newest one is the pin that a newer log has to extend. The older ones tell which of the entries were held for the
 * whole override window and are final (core section 5.3).
 *
 * @param heads The heads, oldest first.
 * @param recoveryKey The hash of the recovery key at the newest head, null if it is not known.
 */
public record AccountPins(List<Held> heads, byte[] recoveryKey)
{
    private static final long SPACING = 86_400_000L;

    /**
     * A head and since when it is held.
     *
     * @param seq The head's seq.
     * @param hash Its hash.
     * @param since When the verifier first held it (ms, its own clock).
     */
    public record Held(long seq, byte[] hash, long since)
    {
    }

    /**
     * Normalizes a missing list.
     */
    public AccountPins
    {
        heads = heads == null ? List.of() : List.copyOf(heads);
    }

    /**
     * Pins a head that is all a verifier knows of a log.
     *
     * @param head The head, null for none.
     * @param now The verifier's time (ms).
     * @return The pins, null without a head.
     */
    public static AccountPins of(AccountLogHead head, long now)
    {
        return head == null || head.seq() < 0 ? null : new AccountPins(List.of(new Held(head.seq(), head.hash(), now)), null);
    }

    /**
     * Pins a log this verifier sees for the first time.
     *
     * @param state The verified log.
     * @param now The verifier's time (ms).
     * @return The pins.
     */
    public static AccountPins of(AccountState state, long now)
    {
        return new AccountPins(List.of(new Held(state.getSeq(), state.getHash(), now)), hash(state.getRecoveryKey()));
    }

    /**
     * Pins the newest head of a log the verifier accepted. Heads the log no longer holds were overridden and are dropped.
     *
     * @param state The verified log.
     * @param now The verifier's time (ms).
     * @return The new pins.
     */
    public AccountPins advance(AccountState state, long now)
    {
        return this.add(this.heads.stream().filter(held -> state.extendsHead(held.seq(), held.hash())).toList(), state.getHead(), hash(state.getRecoveryKey()), now);
    }

    /**
     * Pins a head that follows the newest one, for entries this verifier appended itself.
     *
     * @param head The head.
     * @param now The verifier's time (ms).
     * @return The new pins.
     */
    public AccountPins advance(AccountLogHead head, long now)
    {
        return this.add(this.heads, head, this.recoveryKey, now);
    }

    private AccountPins add(List<Held> kept, AccountLogHead head, byte[] key, long now)
    {
        List<Held> next = new ArrayList<>(kept);
        if(next.isEmpty() || head.seq() > next.getLast().seq())
        {
            // One head a day is enough, so an account that writes a lot does not grow what others keep of it
            if(next.size() > 1 && next.getLast().since() - next.get(next.size() - 2).since() < SPACING)
            {
                next.removeLast();
            }

            next.add(new Held(head.seq(), head.hash(), now));
        }

        while(next.size() > 1 && isSettled(next.get(1), now))
        {
            next.removeFirst();
        }

        return new AccountPins(next, key);
    }

    /**
     * Returns the pin a newer log has to extend.
     *
     * @return The newest head.
     */
    public AccountLogHead head()
    {
        return new AccountLogHead(this.heads.getLast().seq(), this.heads.getLast().hash());
    }

    /**
     * Returns the newest head held for the whole override window, up to which every entry is final without a receipt.
     *
     * @param now The verifier's time (ms).
     * @return The head, null if none was held that long.
     */
    public Held settled(long now)
    {
        return this.heads.reversed().stream().filter(held -> isSettled(held, now)).findFirst().orElse(null);
    }

    private static boolean isSettled(Held held, long now)
    {
        return now - held.since() >= ProtocolConstant.OVERRIDE_WINDOW.getValue();
    }

    /**
     * Returns the hash a recovery key is remembered by.
     *
     * @param key The key, may be null.
     * @return The hash, null for no key.
     */
    public static byte[] hash(TypedKey key)
    {
        return key == null ? null : Cryptography.hash(key.toString().getBytes(StandardCharsets.UTF_8));
    }
}
