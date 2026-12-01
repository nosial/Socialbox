package net.nosial.socialbox.classes;

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Standing;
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
    private AccountVerifier()
    {
    }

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
        return replay(AccountState.empty(address), source, Long.MAX_VALUE, null);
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
        while(state.getSeq() < until)
        {
            List<AccountLogEntry> page = source.page(state.getAddress(), state.getSeq());
            if(page == null || page.isEmpty())
            {
                break;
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
        if(!state.extendsHead(pinSeq, pinHash))
        {
            throw new VerificationException(VerificationException.Reason.LOG_FORKED, String.format("The account log of %s does not extend the head seen before",
                    state.getAddress()));
        }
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
            throw new VerificationException(VerificationException.Reason.STANDING_INVALID, String.format("%s vouches for a different account log",
                    standing.address().domain()));
        }
    }
}
