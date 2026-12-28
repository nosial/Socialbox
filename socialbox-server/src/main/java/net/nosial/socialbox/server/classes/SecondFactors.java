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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.PasswordAuthenticator;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.FactorAuthorization;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.classes.configuration.AccountsConfiguration;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.classes.managers.OtpManager;
import net.nosial.socialbox.server.classes.managers.PasswordManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

public final class SecondFactors
{
    private static final Logger log = LoggerFactory.getLogger(SecondFactors.class);

    private static final String ERROR_PASSWORD = "The password is incorrect";
    private static final String ERROR_OTP = "The one-time password is incorrect or was already used";
    private static final String ERROR_LOCKED = "Too many failed attempts; the session was closed";
    private static final String ERROR_LOCKED_OUT = "Too many failed attempts; try again later";
    private static final String ERROR_ACCOUNT_KEY = "Changing a second factor needs the identity file";
    private static final long FAILURE_MEMORY = Duration.ofHours(1).toMillis();
    private static final String ENTRY = "attempts";
    private static final StoreMap<Attempts> ATTEMPTS = TransientStore.map("second_factor_attempts", Attempts.class);
    private static final Object GUARD = new Object();

    /**
     * The failed attempts at one factor.
     *
     * @param failures Failures in a row since the last lockout or right answer.
     * @param lastFailure When the last failure happened (ms).
     * @param lockedUntil Until when the factor is locked (ms), 0 if it never was.
     * @param strikes How many lockouts the factor had, for doubling.
     */
    public record Attempts(int failures, long lastFailure, long lockedUntil, int strikes)
    {
    }

    /**
     * Requires the account key's approval of a change to a second factor. A registering session sets its factors
     * without it, since its account is not active yet. Afterwards only the account key may change them, as only it adds
     * sessions, so a stolen session file cannot add a factor its owner does not know and lock the owner out of new
     * devices.
     *
     * @param context The request context.
     * @param method The method being called.
     * @param value The new value the call sets (the new password's public key), null for none.
     * @param authorization The approval, may be null.
     * @throws SocialboxException With FORBIDDEN if it is missing or does not approve exactly this.
     */
    public static void requireAccountKey(RequestContext context, StandardMethod method, byte[] value, FactorAuthorization authorization)
    {
        if(!context.getSession().hasFlag(SessionFlag.REGISTRATION_REQUIRED))
        {
            requireApproval(context, method, value, authorization, AccountLogManager.getState(context.requireAccount()).getAccountKey());
        }
    }

    /**
     * Requires the recovery key's approval of deleting the password. Someone who recovered the account has a new account
     * key, so no answer for the old password can be made any more. The recovery key already outranks the account key.
     *
     * @param context The request context.
     * @param authorization The approval, may be null.
     * @throws SocialboxException With FORBIDDEN if it is missing or does not approve exactly this.
     */
    public static void requireRecoveryKey(RequestContext context, FactorAuthorization authorization)
    {
        requireApproval(context, StandardMethod.SETTINGS_DELETE_PASSWORD, null, authorization, AccountLogManager.getState(context.requireAccount()).getRecoveryKey());
    }

    /**
     * Requires an approval of a change to a second factor. The approval must be signed by the account key or recovery key.
     *
     * @param context The request context.
     * @param method The method being called.
     * @param value The new value the call sets (the new password's public key), null for none.
     * @param authorization The approval, may be null.
     * @param key The key that must have signed it, may be null.
     * @throws SocialboxException With FORBIDDEN if it is missing or does not approve exactly this.
     */
    private static void requireApproval(RequestContext context, StandardMethod method, byte[] value, FactorAuthorization authorization, TypedKey key)
    {
        if(authorization == null || key == null || !authorization.approves(context.requireAccount().getAddress(), method, context.getSession().getUuid(), value, key,
                System.currentTimeMillis(), ProtocolConstant.ACTION_TIME_WINDOW.getValue()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_ACCOUNT_KEY);
        }
    }

    /**
     * Requires the account's password.
     *
     * @param context The request context.
     * @param accountUuid The account.
     * @param method The method being called, which the answer names.
     * @param proof The password's signature over the session, may be null.
     * @throws SocialboxException With INCORRECT_ANSWER if it does not match, FORBIDDEN once the session is closed.
     */
    public static void requirePassword(RequestContext context, UUID accountUuid, StandardMethod method, byte[] proof)
    {
        requireUnlocked("password/" + accountUuid);
        TypedKey key = PasswordManager.getKey(accountUuid);
        boolean valid = proof != null && key != null && Cryptography.verify(key, PasswordAuthenticator.tbs(ServerIdentity.getDomain(), method.getName(),
                context.getSession().getUuid(), context.getSession().getIdentityKey()), proof);
        check(context, "password/" + accountUuid, valid, ERROR_PASSWORD);
    }

    /**
     * Requires the account's password if it has one.
     *
     * @param context The request context.
     * @param accountUuid The account.
     * @param method The method being called, which the answer names.
     * @param proof The password's signature over the session, may be null.
     * @throws SocialboxException With INCORRECT_ANSWER if it does not match, FORBIDDEN once the session is closed.
     */
    public static void requirePasswordIfSet(RequestContext context, UUID accountUuid, StandardMethod method, byte[] proof)
    {
        if(PasswordManager.hasPassword(accountUuid))
        {
            requirePassword(context, accountUuid, method, proof);
        }
    }

    /**
     * Requires a current one-time code. Each code is accepted once.
     *
     * @param context The request context.
     * @param accountUuid The account.
     * @param code The code, may be null.
     * @throws SocialboxException With INCORRECT_ANSWER if it does not match, FORBIDDEN once the session is closed.
     */
    public static void requireOtp(RequestContext context, UUID accountUuid, String code)
    {
        requireUnlocked("otp/" + accountUuid);
        check(context, "otp/" + accountUuid, code != null && OtpManager.verify(accountUuid, code), ERROR_OTP);
    }

    /**
     * Records the outcome of a check.
     *
     * @param context The request context.
     * @param key What was checked.
     * @param valid Whether the answer was right.
     * @param error The message of a wrong answer.
     */
    private static void check(RequestContext context, String key, boolean valid, String error)
    {
        if(valid)
        {
            ATTEMPTS.remove(key, ENTRY);
            return;
        }

        if(recordFailure(key, System.currentTimeMillis()))
        {
            SessionManager.closeSession(context.getSession());
            log.warn("Locked {} after {} wrong answers and closed session {}", key, Configuration.getAccountsConfiguration().factorMaxFailures(), context.getSession().getUuid());
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_LOCKED);
        }

        throw new SocialboxException(StandardError.INCORRECT_ANSWER, error);
    }

    /**
     * Logs a change of an account's second factor, never its value, and tells the account's sessions of it.
     *
     * @param account The account.
     * @param change What happened, for example {@code set the password}.
     */
    public static void changed(AccountRow account, String change)
    {
        log.info("{} ({}) {}", account.getAddress(), account.uuid(), change);
        ProfileNotices.settingsChanged(account.uuid());
    }

    /**
     * Forgets the wrong answers to an account's second factor, once the factor itself is gone.
     *
     * @param factor The factor, {@code password} or {@code otp}.
     * @param accountUuid The account.
     */
    public static void forget(String factor, UUID accountUuid)
    {
        ATTEMPTS.remove(factor + "/" + accountUuid, ENTRY);
    }

    /**
     * Refuses a check while its factor is locked out, before anything is verified or consumed.
     *
     * @param key What is checked.
     * @throws SocialboxException With RATE_LIMITED and {@code data.retry_after} while locked out.
     */
    private static void requireUnlocked(String key)
    {
        Attempts attempts = ATTEMPTS.get(key, ENTRY);
        long wait = attempts == null ? 0 : attempts.lockedUntil() - System.currentTimeMillis();
        if(wait > 0)
        {
            throw new SocialboxException(StandardError.RATE_LIMITED, ERROR_LOCKED_OUT, Map.of(SocialboxException.RETRY_AFTER, Math.max(1, (wait + 999) / 1000)));
        }
    }

    /**
     * Counts a failure, and locks the factor out once {@code accounts.factor_max_failures} are in a row.
     *
     * @param key What was checked.
     * @param now The current time.
     * @return Whether this failure locked the factor out.
     */
    private static boolean recordFailure(String key, long now)
    {
        synchronized(GUARD)
        {
            Attempts previous = ATTEMPTS.get(key, ENTRY);
            Attempts next = next(previous, now);
            ATTEMPTS.put(key, ENTRY, next, now + (next.strikes() > 0 ? strikeMemory() : FAILURE_MEMORY));
            return next.strikes() != (previous == null ? 0 : previous.strikes());
        }
    }

    /**
     * Returns how long lockouts are remembered, which outlasts the longest one so that it cannot be forgotten early.
     *
     * @return The memory (ms).
     */
    private static long strikeMemory()
    {
        return Math.max(Duration.ofDays(2).toMillis(), 2 * Configuration.getAccountsConfiguration().factorMaxLockout());
    }

    /**
     * Returns the attempts after one more failure.
     *
     * @param previous The attempts so far, null for none.
     * @param now The current time.
     * @return The new attempts; a lockout, doubling with each one, once failures reach {@code accounts.factor_max_failures}.
     */
    static Attempts next(Attempts previous, long now)
    {
        AccountsConfiguration accounts = Configuration.getAccountsConfiguration();
        boolean recent = previous != null && now - previous.lastFailure() < FAILURE_MEMORY;
        int failures = (recent ? previous.failures() : 0) + 1;
        int strikes = previous == null ? 0 : previous.strikes();
        long lockedUntil = previous == null ? 0 : previous.lockedUntil();
        if(failures >= accounts.factorMaxFailures())
        {
            strikes++;
            lockedUntil = now + Math.min(accounts.factorMaxLockout(), accounts.factorLockout() << Math.min(strikes - 1, 16));
            failures = 0;
        }

        return new Attempts(failures, now, lockedUntil, strikes);
    }
}
