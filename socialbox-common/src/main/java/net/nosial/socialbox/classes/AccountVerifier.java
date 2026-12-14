package net.nosial.socialbox.classes;

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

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
     * address's (section 5.9).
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
            // A log fetched at an address it later moved away from continues at the new address (section 5.9)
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
     * Requires a verified state to extend a pinned head (the same log, only grown).
     *
     * @param state The state.
     * @param pinSeq The pinned sequence number.
     * @param pinHash The pinned hash.
     * @throws SocialboxException With ACCOUNT_LOG_FORKED otherwise.
     */
    public static void requireExtends(AccountState state, long pinSeq, byte[] pinHash)
    {
        if(!state.extendsHead(pinSeq, pinHash) && !overridesPin(state, pinSeq, 0))
        {
            throw new VerificationException(VerificationException.Reason.LOG_FORKED, String.format("The account log of %s does not extend the head seen before", state.getAddress()));
        }
    }

    /**
     * How a newly fetched log relates to the one a verifier held (section 5.3).
     */
    public enum Fork
    {
        /** The same log, only grown. */
        EXTENDS,
        /** The recovery key replaced entries the account key signed, within the override window. */
        RECOVERED,
        /** Any other fork: the account is shown compromised. */
        EQUIVOCATION
    }

    /**
     * Decides between the log a verifier held and a newly fetched one, both verified, by the override rule: an entry
     * signed by the recovery key replaces one signed by the account key at the same seq when it is later and within
     * {@link ProtocolConstant#OVERRIDE_WINDOW} of it.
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
        boolean inWindow = replacing.time() > replaced.time() && replacing.time() - replaced.time() <= ProtocolConstant.OVERRIDE_WINDOW.getValue();
        return replacing.recovery() && !replaced.recovery() && inWindow ? Fork.RECOVERED : Fork.EQUIVOCATION;
    }

    /**
     * Returns whether a log overrides a pin a verifier kept without the entries it named. Such a verifier cannot check
     * the window against the replaced entry, so it takes a branch with an entry the recovery key signed at or before the
     * pinned seq. Only the recovery key, the one loss an account cannot undo, makes one. A verifier that
     * kept when it pinned the head, by its own clock, also needs that entry signed no earlier than the override window
     * before then, so a backdated branch cannot replace what it pinned long ago.
     *
     * @param state The verified state.
     * @param pinSeq The pinned seq.
     * @param pinned When the verifier pinned the head (ms), 0 if it did not keep it.
     * @return True if the state overrides the pin.
     */
    public static boolean overridesPin(AccountState state, long pinSeq, long pinned)
    {
        List<AccountState.Mark> marks = state.getMarks();
        for(int seq = 1; seq <= pinSeq && seq < marks.size(); seq++)
        {
            if(marks.get(seq).recovery() && marks.get(seq).time() >= pinned - ProtocolConstant.OVERRIDE_WINDOW.getValue())
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Verifies a standing statement: about the account (and session key, when one was asked for), current, and signed
     * by a key the caller trusts for the account's domain.
     *
     * @param standing The statement.
     * @param address The account it must be about.
     * @param sessionKey The session key it must be about, may be null.
     * @param maxClockSkew The allowed clock skew in milliseconds.
     * @param trustedHostKey Whether a key is a trusted host key of the account's domain.
     * @throws SocialboxException With STANDING_INVALID otherwise.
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
