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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountPins;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class AccountVerifier
{
    /**
     * Pages of an account log after a sequence number.
     */
    @FunctionalInterface
    public interface LogSource
    {
        /**
         * Returns the next entries of a log.
         *
         * @param address The account.
         * @param after The last sequence number already known.
         * @return The following entries, empty at the end.
         */
        List<AccountLogEntry> page(PeerAddress address, long after);
    }

    /**
     * Replays an account log from the start, verifying every entry.
     *
     * @param address The account.
     * @param source Where the log comes from.
     * @return The verified state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if any entry is not valid.
     */
    public static AccountState replay(PeerAddress address, LogSource source)
    {
        return requireHeld(replay(AccountState.empty(address), source, Long.MAX_VALUE, null), address);
    }

    /**
     * Requires a log to have held the address it was fetched as, so no server passes one account's log off as another
     * address's.
     *
     * @param state The verified state.
     * @param address The address it was fetched as.
     * @return The state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID otherwise.
     */
    public static AccountState requireHeld(AccountState state, PeerAddress address)
    {
        if(!state.isEmpty() && !state.isKnownAddress(address))
        {
            throw new VerificationException(VerificationException.Reason.LOG_INVALID, String.format("The account log served for %s never held that address", address));
        }

        return state;
    }

    /**
     * Continues replaying an account log from a known state, verifying every entry.
     *
     * @param from The state to continue from.
     * @param source Where the log comes from.
     * @param until Stop once the state reaches this sequence number ({@link Long#MAX_VALUE} for the whole log).
     * @param collector Receives every verified page, may be null.
     * @return The verified state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if any entry is not valid.
     */
    public static AccountState replay(AccountState from, LogSource source, long until, Consumer<List<AccountLogEntry>> collector)
    {
        AccountState state = from;
        PeerAddress at = from.getAddress();
        while(state.getSeq() < until)
        {
            // A log fetched at an address it later moved away from continues at the new address
            if(state.isKnownAddress(at))
            {
                at = state.getAddress();
            }

            List<AccountLogEntry> page = source.page(at, state.getSeq());
            if(page == null || page.isEmpty())
            {
                break;
            }

            if(until != Long.MAX_VALUE && page.getLast() != null && page.getLast().seq() > until)
            {
                throw new VerificationException(VerificationException.Reason.LOG_INVALID, String.format("The account log of %s goes past its proved head", at));
            }

            state = state.apply(page);
            if(collector != null)
            {
                collector.accept(page);
            }
        }

        return state;
    }

    /**
     * Requires a verified state to extend the head this verifier pinned, or to override it as core section 5.3 allows.
     *
     * @param state The state.
     * @param pins What the verifier kept of the log.
     * @param now The verifier's time (ms).
     * @param receipts Fetches the override receipts of the log, asked only when a final entry was replaced.
     * @param trusted Whether a receipt's head is signed by a host key of its domain and agrees with the other heads the
     *                verifier holds of it.
     * @throws SocialboxException With ACCOUNT_LOG_FORKED otherwise.
     */
    public static void requireExtends(AccountState state, AccountPins pins, long now, Supplier<List<TransparencyProof>> receipts, Predicate<TransparencyHead> trusted)
    {
        if(!isAccepted(state, pins, now, receipts, trusted))
        {
            throw new VerificationException(VerificationException.Reason.LOG_FORKED, String.format("The account log of %s does not extend the head seen before", state.getAddress()));
        }
    }

    /**
     * How a newly fetched log relates to the one a verifier held.
     */
    public enum Fork
    {
        /** The same log, only grown. */
        EXTENDS,
        /** The recovery key replaced entries the account key signed. */
        RECOVERED,
        /** Any other fork: the account is shown compromised. */
        EQUIVOCATION
    }

    /**
     * Decides between the log a verifier held and a newly fetched one, both verified, by the override rule: an entry
     * signed by the recovery key replaces one signed by the account key at the same seq. Signed times are the signers' word, so
     * they decide nothing here. The home server measures {@link ProtocolConstant#OVERRIDE_WINDOW} by when it stored the entry.
     *
     * @param held The state the verifier held.
     * @param fetched The newly fetched state.
     * @return How they relate.
     */
    public static Fork resolve(AccountState held, AccountState fetched)
    {
        if(held.isEmpty() || fetched.extendsHead(held.getSeq(), held.getHash()))
        {
            return Fork.EXTENDS;
        }

        List<AccountState.Mark> old = held.getMarks();
        List<AccountState.Mark> now = fetched.getMarks();
        int n = 0;
        while(n < old.size() && n < now.size() && Arrays.equals(old.get(n).hash(), now.get(n).hash()))
        {
            n++;
        }

        if(n == 0 || n >= now.size() || n >= old.size())
        {
            return Fork.EQUIVOCATION;
        }

        AccountState.Mark replaced = old.get(n);
        AccountState.Mark replacing = now.get(n);
        return replacing.recovery() && !replaced.recovery() ? Fork.RECOVERED : Fork.EQUIVOCATION;
    }

    /**
     * Returns whether a verified log extends the pinned head, or replaces it with a branch the recovery key was allowed to
     * start. What the verifier held for less than the override window can still be replaced. An older entry is final
     * unless a receipt shows that the recovery came in time, or the recovery key it pinned moved the account, which that key can do at
     * any time. Signed times decide nothing, since an old recovery key could date a branch back.
     *
     * @param state The state.
     * @param pins What the verifier kept of the log.
     * @param now The verifier's time (ms).
     * @param receipts Fetches the override receipts of the log, asked only when a final entry was replaced.
     * @param trusted Whether a receipt's head is signed by a host key of its domain and agrees with the other heads the
     *                verifier holds of it.
     * @return True if the log is accepted.
     */
    public static boolean isAccepted(AccountState state, AccountPins pins, long now, Supplier<List<TransparencyProof>> receipts, Predicate<TransparencyHead> trusted)
    {
        AccountLogHead pinned = pins.head();
        if(state.extendsHead(pinned.seq(), pinned.hash()))
        {
            return true;
        }

        // The branch starts after the newest head both logs hold
        List<AccountState.Mark> marks = state.getMarks();
        int start = 1 + (int) pins.heads().reversed().stream().filter(held -> state.extendsHead(held.seq(), held.hash())).mapToLong(AccountPins.Held::seq).findFirst().orElse(0);
        while(start < marks.size() && start <= pinned.seq() && !marks.get(start).recovery())
        {
            start++;
        }

        if(start >= marks.size() || start > pinned.seq())
        {
            return false;
        }

        AccountPins.Held settled = pins.settled(now);
        if(settled == null || state.extendsHead(settled.seq(), settled.hash()) || marks.subList(start, marks.size()).stream().anyMatch(mark ->
                mark.type() == AccountLogEntryType.MOVE && mark.recovery() && Arrays.equals(AccountPins.hash(mark.recoveryKey()), pins.recoveryKey())))
        {
            return true;
        }

        int from = start;
        long latest = settled.since() + ProtocolConstant.OVERRIDE_WINDOW.getValue();
        return receipts.get().stream().anyMatch(receipt -> Transparency.verifyReceipt(receipt, state, from, latest) && trusted.test(receipt.head()));
    }

    /**
     * Verifies the validity of a standing statement for a given account, session, and host key.
     * Ensures that the standing statement corresponds to the correct account and session,
     * and that it is signed by a trusted host key. Additionally, ensures that the statement
     * respects the maximum allowed clock skew.
     *
     * @param standing The standing statement to verify.
     * @param address The expected account's address the standing statement should belong to.
     * @param sessionKey The session key associated with the standing statement.
     * @param maxClockSkew The maximum allowed clock skew, in milliseconds, for verifying the statement's timestamp.
     * @param trustedHostKey A predicate determining if the host key signing the statement is trusted.
     * @throws VerificationException If the standing statement does not belong to the expected account, is for an
     *                                incorrect session key, is signed using an untrusted host key, or if the timestamp
     *                                is invalid based on the maximum clock skew.
     */
    public static void verifyStanding(Standing standing, PeerAddress address, TypedKey sessionKey, long maxClockSkew, Predicate<TypedKey> trustedHostKey)
    {
        if(standing == null || !address.equals(standing.address()))
        {
            throw new VerificationException(VerificationException.Reason.STANDING_INVALID, "The standing statement is not about the expected account");
        }

        if(!Objects.equals(standing.sessionKey(), sessionKey))
        {
            throw new VerificationException(VerificationException.Reason.STANDING_INVALID, "The standing statement is not about the expected session");
        }

        if(!standing.verify(System.currentTimeMillis(), maxClockSkew) || !trustedHostKey.test(standing.hostKey()))
        {
            throw new VerificationException(VerificationException.Reason.STANDING_INVALID, "The standing statement is not signed by a host key of " + address.domain());
        }
    }

    /**
     * Returns whether standing statements show that a key was a session of an account at a time, for objects whose author's
     * account log is gone. A revoked session never comes back, so a key that was active in two statements was active in between.
     *
     * @param standings The statements, those of others ignored.
     * @param address The account.
     * @param sessionKey The key that signed.
     * @param time The signed time (ms).
     * @param trusted Whether the host key that signed a statement was a trusted one of the account's domain at the time.
     * @return True if they do.
     */
    public static boolean wasSession(List<Standing> standings, PeerAddress address, TypedKey sessionKey, long time, Predicate<Standing> trusted)
    {
        long now = System.currentTimeMillis();
        long margin = ProtocolConstant.MAX_STANDING_LIFETIME.getMaximum();
        long from = Long.MAX_VALUE;
        long to = Long.MIN_VALUE;
        for(Standing standing : standings)
        {
            if(standing != null && standing.isGood() && address.equals(standing.address()) && sessionKey.equals(standing.sessionKey()) &&
                    standing.issued() <= now + margin && standing.verifySignature() && trusted.test(standing))
            {
                from = Math.min(from, standing.issued());
                to = Math.max(to, standing.issued());
            }
        }

        return from != Long.MAX_VALUE && time >= from - margin && time <= to + margin;
    }

    /**
     * Requires a verified state to be the log head a standing vouches for.
     *
     * @param state The state.
     * @param standing The verified standing.
     * @throws SocialboxException With STANDING_INVALID otherwise.
     */
    public static void requireVouched(AccountState state, Standing standing)
    {
        if(state.getSeq() != standing.logSeq() || !Arrays.equals(state.getHash(), standing.logHash()))
        {
            throw new VerificationException(VerificationException.Reason.STANDING_INVALID, String.format("%s vouches for a different account log", standing.address().domain()));
        }
    }
}
