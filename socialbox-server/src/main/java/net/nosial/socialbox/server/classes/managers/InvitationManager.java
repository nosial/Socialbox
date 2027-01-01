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

package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.objects.management.ManagementInvitationEntry;
import net.nosial.socialbox.objects.accounts.InvitationAllowance;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.Invitation;
import net.nosial.socialbox.objects.accounts.InvitationCreated;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.enums.InvitationPolicy;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

public final class InvitationManager
{
    private static final int CODE_LENGTH = 16;
    private static final long PERIOD = 30L * 86_400_000;
    private static final String ERROR_REFUSED = "The invitation code is not valid";
    private static final String OPEN = "(expires=0 OR expires>?) AND (max_uses=0 OR uses<max_uses)";

    /**
     * Creates an invitation.
     *
     * @param session The creator's session.
     * @param creator The creator, null for the server's operator, who has no account.
     * @param maxUses How many accounts may register with it, null for 1, 0 for any number.
     * @param expires When its code stops working in milliseconds, null for the server's lifetime, 0 for never.
     * @return The invitation and its code.
     * @throws SocialboxException With FEATURE_DISABLED if the server takes no invitations, FORBIDDEN if the account may
     *                            not create any or is too new, or LIMIT_EXCEEDED past its limits.
     */
    public static InvitationCreated create(SessionRow session, AccountRow creator, Long maxUses, Long expires)
    {
        if(!Configuration.getRegistrationConfiguration().invited())
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, "Registration is open here, so this server takes no invitations");
        }

        boolean administrator = isExempt(session);
        if(!mayCreate(session, creator))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "This account may not create invitations");
        }

        long now = System.currentTimeMillis();
        long available = administrator ? 0 : availableFrom(creator);
        if(available > now)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "This account is too new to invite", Map.of("available", available));
        }

        long uses = maxUses == null ? 1 : maxUses;
        long until = expires == null ? now + Configuration.getLimitsConfiguration().get(ServerLimit.INVITATIONS_LIFETIME) : expires;
        if(uses < 0 || (until != 0 && until <= now))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "An invitation expires in the future and has 0 or more uses");
        }

        long usesLimit = Configuration.getLimitsConfiguration().get(ServerLimit.INVITATIONS_MAX_USES);
        long admittedLimit = Configuration.getLimitsConfiguration().get(ServerLimit.INVITATIONS_MAX_ADMITTED);
        if(!administrator && ((usesLimit > 0 && (uses == 0 || uses > usesLimit)) || (admittedLimit > 0 && uses == 0)))
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Too many uses for one invitation", Map.of("limit", usesLimit > 0 ? usesLimit : admittedLimit));
        }

        byte[] code = Cryptography.randomBytes(CODE_LENGTH);
        Invitation invitation = new Invitation(Uuids.generate(), uses, 0, until, now);
        String owner = creator == null ? null : creator.uuid().toString();
        Supplier<Integer> insert = () ->
        {
            long openLimit = Configuration.getLimitsConfiguration().get(ServerLimit.INVITATIONS_MAX_OPEN);
            if(!administrator && DatabaseConnection.count("SELECT COUNT(*) FROM invitations WHERE account_uuid=? AND " + OPEN, owner, now) >= openLimit)
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Too many open invitations", Map.of("limit", openLimit));
            }

            Long remaining = administrator ? null : remaining(creator.uuid(), now);
            if(remaining != null && uses > remaining)
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The account invited as many people as it may for now", Map.of("limit", admittedLimit));
            }

            return DatabaseConnection.update("""
                    INSERT INTO invitations (uuid, account_uuid, code_hash, max_uses, expires, created)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, invitation.invitationUuid(), owner, hash(code), uses, until, now);
        };
        if(creator == null)
        {
            insert.get();
        }
        else
        {
            DatabaseConnection.withPeerLock(creator.uuid(), insert);
        }

        return new InvitationCreated(invitation, Totp.base32Encode(code));
    }

    /**
     * Returns what a session may still invite.
     *
     * @param session The session.
     * @param creator Its account, null for the server's operator.
     * @return The allowance.
     */
    public static InvitationAllowance allowance(SessionRow session, AccountRow creator)
    {
        long now = System.currentTimeMillis();
        boolean may = Configuration.getRegistrationConfiguration().invited() && mayCreate(session, creator);
        long open = DatabaseConnection.count("SELECT COUNT(*) FROM invitations WHERE account_uuid<=>? AND " + OPEN, creator == null ? null : creator.uuid(),
                now);
        if(isExempt(session))
        {
            return new InvitationAllowance(may, 0, open, 0, 0, null, 0);
        }

        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        long available = availableFrom(creator);
        long maxOpen = limits.get(ServerLimit.INVITATIONS_MAX_OPEN);
        Long remaining = remaining(creator.uuid(), now);
        Long started = DatabaseConnection.queryOne("SELECT started FROM invitation_counts WHERE account_uuid=? AND started>?",
                resultSet -> resultSet.getLong("started"), creator.uuid(), now - PERIOD);
        return new InvitationAllowance(may && available <= now && open < maxOpen && (remaining == null || remaining > 0), available, open, maxOpen,
                limits.get(ServerLimit.INVITATIONS_MAX_USES), remaining, started == null ? 0 : started + PERIOD);
    }

    /**
     * Returns whether the limits of ordinary accounts do not bind a session, as the operator's and those of
     * administrators who manage invitations.
     *
     * @param session The session.
     * @return True if they do not.
     */
    private static boolean isExempt(SessionRow session)
    {
        return Administrators.isOperator(session) || Administrators.has(session, ManagementPermission.INVITATIONS);
    }

    /**
     * Returns whether a session may create invitations under this server's policy.
     *
     * @param session The session.
     * @param creator Its account, null for the server itself.
     * @return True if it may.
     */
    private static boolean mayCreate(SessionRow session, AccountRow creator)
    {
        return mayCreate(Configuration.getRegistrationConfiguration().invitations(), Administrators.isOperator(session),
                Administrators.has(session, ManagementPermission.INVITATIONS), creator != null && creator.getAddress().isBot());
    }

    /**
     * Returns when an account is old enough to invite others.
     *
     * @param creator The account.
     * @return The time (ms), 0 if any age will do.
     */
    static long availableFrom(AccountRow creator)
    {
        long age = Configuration.getLimitsConfiguration().get(ServerLimit.INVITATIONS_MIN_AGE);
        return age == 0 ? 0 : creator.created() + age;
    }

    /**
     * Returns how many accounts registered with an account's invitations in its current period.
     *
     * @param accountUuid The account.
     * @return The count.
     */
    public static long admitted(UUID accountUuid)
    {
        Long admitted = DatabaseConnection.queryOne("SELECT admitted FROM invitation_counts WHERE account_uuid=? AND started>?",
                resultSet -> resultSet.getLong("admitted"), accountUuid, System.currentTimeMillis() - PERIOD);
        return admitted == null ? 0 : admitted;
    }

    /**
     * Returns how many uses an account may still give out, which its open invitations take from as well.
     *
     * @param accountUuid The account.
     * @param now The current time (ms).
     * @return The uses, null for any number.
     */
    private static Long remaining(UUID accountUuid, long now)
    {
        long limit = Configuration.getLimitsConfiguration().get(ServerLimit.INVITATIONS_MAX_ADMITTED);
        if(limit == 0)
        {
            return null;
        }

        long promised = DatabaseConnection.queryOne("""
                SELECT IFNULL(SUM(GREATEST(max_uses-uses, 0)), 0) AS promised
                FROM invitations
                WHERE account_uuid=? AND %s
                """.formatted(OPEN), resultSet -> resultSet.getLong("promised"), accountUuid, now);
        return Math.max(0, limit - admitted(accountUuid) - promised);
    }

    /**
     * Returns whether an invitation's creator may still bring accounts in, so a code ends with its creator's right to
     * invite.
     *
     * @param creator The creator, null for the server itself.
     * @return True if its codes work.
     */
    private static boolean mayAdmit(UUID creator)
    {
        if(creator == null)
        {
            return true;
        }

        AccountRow account = AccountManager.getAccount(creator);
        if(account == null || !account.isActive())
        {
            return false;
        }

        boolean administrator = Administrators.permissionsOf(account.username(), creator).contains(ManagementPermission.INVITATIONS);
        long limit = Configuration.getLimitsConfiguration().get(ServerLimit.INVITATIONS_MAX_ADMITTED);
        return mayCreate(Configuration.getRegistrationConfiguration().invitations(), false, administrator, account.getAddress().isBot()) &&
                (administrator || limit == 0 || admitted(creator) < limit);
    }

    /**
     * Lists the open invitations of every account and of the server, newest first.
     *
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<ManagementInvitationEntry> listAll(int page, int size)
    {
        return DatabaseConnection.queryPage("""
                SELECT invitations.*, accounts.username
                FROM invitations
                LEFT JOIN accounts ON accounts.uuid=invitations.account_uuid
                WHERE %s
                ORDER BY invitations.created DESC, invitations.uuid
                """.formatted(OPEN), resultSet ->
                new ManagementInvitationEntry(map(resultSet), resultSet.getString("username") == null ? null :
                        new PeerAddress(resultSet.getString("username"), ServerIdentity.getDomain())), page, size, System.currentTimeMillis());
    }

    /**
     * Deletes an invitation of any account or of the server.
     *
     * @param invitationUuid The invitation.
     * @return Its creator, the host for the server's own, null if there is no such invitation.
     */
    public static PeerAddress deleteAny(UUID invitationUuid)
    {
        PeerAddress creator = DatabaseConnection.queryOne("""
                SELECT accounts.username
                FROM invitations
                LEFT JOIN accounts ON accounts.uuid=invitations.account_uuid
                WHERE invitations.uuid=?
                """, resultSet -> resultSet.getString("username") == null ? PeerAddress.host(ServerIdentity.getDomain()) :
                new PeerAddress(resultSet.getString("username"), ServerIdentity.getDomain()), invitationUuid);
        return creator != null && DatabaseConnection.update("DELETE FROM invitations WHERE uuid=?", invitationUuid) > 0 ? creator : null;
    }

    /**
     * Lists an account's invitations, newest first.
     *
     * @param accountUuid The account, null for the server's operator.
     * @return The invitations.
     */
    public static List<Invitation> list(UUID accountUuid)
    {
        return DatabaseConnection.query("SELECT * FROM invitations WHERE account_uuid<=>? ORDER BY created DESC, uuid LIMIT ?", InvitationManager::map,
                accountUuid, ProtocolConstant.MAX_PAGE.getInt());
    }

    /**
     * Deletes one of an account's invitations, which ends its code and the claims of registrations under way.
     *
     * @param accountUuid The account, null for the server's operator.
     * @param invitationUuid The invitation.
     * @return True if it existed.
     */
    public static boolean delete(UUID accountUuid, UUID invitationUuid)
    {
        return DatabaseConnection.update("DELETE FROM invitations WHERE uuid=? AND account_uuid<=>?", invitationUuid, accountUuid) > 0;
    }

    /**
     * Returns whether a session may create invitations. The operator always may, administrators may unless only the
     * operator may, and other accounts but bots may only when everyone may.
     *
     * @param policy Who besides the operator may.
     * @param operator Whether the session is the server's operator.
     * @param administrator Whether it is an administrator who manages invitations.
     * @param bot Whether it is a bot.
     * @return True if it may.
     */
    public static boolean mayCreate(InvitationPolicy policy, boolean operator, boolean administrator, boolean bot)
    {
        return operator || (administrator && policy != InvitationPolicy.OPERATOR) || (policy == InvitationPolicy.EVERYONE && !bot);
    }

    /**
     * Returns whether a username registers only with an invitation. The administrators the configuration names never
     * need one, so a closed server can have its first accounts.
     *
     * @param username The username.
     * @return True if it needs one.
     */
    public static boolean isRequired(String username)
    {
        return Configuration.getRegistrationConfiguration().invited() && !Administrators.isListed(username);
    }

    /**
     * Returns whether an account holds its username. A registration that did not answer with an invitation yet holds
     * nothing, so nobody without a code keeps a name from anyone. Neither does a moved account whose log is not in yet,
     * because only the log shows the session belongs to the account.
     *
     * @param account The account.
     * @return True if the name is taken.
     */
    public static boolean holdsName(AccountRow account)
    {
        if(account.status() != AccountStatus.PENDING)
        {
            return true;
        }

        return (!isRequired(account.username()) || hasClaim(account.uuid())) && !AccountLogManager.getState(account).isEmpty();
    }

    /**
     * Returns whether a registration answered with an invitation that still stands.
     *
     * @param accountUuid The pending account.
     * @return True if it did.
     */
    public static boolean hasClaim(UUID accountUuid)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM invitation_claims WHERE account_uuid=?", accountUuid) > 0;
    }

    /**
     * Takes one use of the invitation a code belongs to for a registration under way, which holds its username from
     * then on.
     *
     * @param account The pending account.
     * @param code The entered code.
     * @throws SocialboxException With INCORRECT_ANSWER for any code that admits nobody, whatever the reason, or
     *                            NAME_TAKEN if a board or chat took the name meanwhile.
     */
    public static void claim(AccountRow account, String code)
    {
        byte[] hash = hash(decode(code));
        Spaces.claimName(account.username(), () ->
        {
            AccountRow current = AccountManager.getAccountByUsername(account.username());
            if(current == null || !current.uuid().equals(account.uuid()))
            {
                throw new SocialboxException(StandardError.SESSION_EXPIRED, "Another registration of this username took its place");
            }

            if(BoardManager.exists(account.username()) || ChatManager.exists(account.username()))
            {
                throw new SocialboxException(StandardError.NAME_TAKEN, "A board or chat uses this name");
            }

            Issued issued = DatabaseConnection.queryOne("SELECT uuid, account_uuid FROM invitations WHERE code_hash=?", InvitationManager::issued, hash);
            if(issued == null || !mayAdmit(issued.creator()))
            {
                throw new SocialboxException(StandardError.INCORRECT_ANSWER, ERROR_REFUSED);
            }

            String invitation = issued.invitation();
            DatabaseConnection.withRowLock(DatabaseTable.INVITATIONS, "uuid", invitation, () ->
            {
                long now = System.currentTimeMillis();
                boolean usable = DatabaseConnection.count("SELECT COUNT(*) FROM invitations WHERE uuid=? AND " + OPEN, invitation, now) > 0;
                if(!usable || !hasRoom(invitation, account.uuid(), now))
                {
                    throw new SocialboxException(StandardError.INCORRECT_ANSWER, ERROR_REFUSED);
                }

                return DatabaseConnection.update("REPLACE INTO invitation_claims (account_uuid, invitation_uuid, created) VALUES (?, ?, ?)", account.uuid(),
                        invitation, now);
            });
            AccountManager.updateStatus(account.uuid(), AccountStatus.PENDING);
            return null;
        });
    }

    /**
     * Counts the use of a registration that finished and forgets which invitation it was.
     *
     * @param account The account about to become active.
     * @return False if the registration needs an invitation and has none that stands, because it was deleted or
     * registrations that answered later used it up.
     */
    public static boolean redeem(AccountRow account)
    {
        Issued issued = DatabaseConnection.queryOne("""
                SELECT invitations.uuid, invitations.account_uuid
                FROM invitation_claims
                JOIN invitations ON invitations.uuid=invitation_claims.invitation_uuid
                WHERE invitation_claims.account_uuid=?
                """, InvitationManager::issued, account.uuid());
        if(issued == null)
        {
            return !isRequired(account.username());
        }

        String invitation = issued.invitation();
        return DatabaseConnection.withRowLock(DatabaseTable.INVITATIONS, "uuid", invitation, () ->
        {
            boolean room = hasRoom(invitation, account.uuid(), System.currentTimeMillis());
            // Gone if its invitation was deleted meanwhile
            boolean claimed = DatabaseConnection.update("DELETE FROM invitation_claims WHERE account_uuid=?", account.uuid()) > 0;
            if(room && claimed)
            {
                DatabaseConnection.update("UPDATE invitations SET uses=uses+1 WHERE uuid=?", invitation);
                if(issued.creator() != null)
                {
                    count(issued.creator(), System.currentTimeMillis());
                }
            }

            return (room && claimed) || !isRequired(account.username());
        });
    }

    /**
     * Counts an account that registered with someone's invitation, starting a new period when the last one is over.
     *
     * @param creator The account that invited it.
     * @param now The current time (ms).
     */
    private static void count(UUID creator, long now)
    {
        DatabaseConnection.update("""
                INSERT INTO invitation_counts (account_uuid, started, admitted)
                VALUES (?, ?, 1)
                ON DUPLICATE KEY UPDATE admitted=IF(started>?, admitted+1, 1), started=IF(started>?, started, VALUES(started))
                """, creator, now, now - PERIOD, now - PERIOD);
    }

    /**
     * Deletes invitations that admit nobody anymore, and registrations nobody finished within a day.
     *
     * @return How many were deleted.
     */
    public static int purge()
    {
        long now = System.currentTimeMillis();
        int removed = DatabaseConnection.update("""
                DELETE FROM invitations
                WHERE NOT (%s) AND NOT EXISTS (SELECT 1 FROM invitation_claims WHERE invitation_claims.invitation_uuid=invitations.uuid)
                """.formatted(OPEN), now);
        removed += DatabaseConnection.update("DELETE FROM invitation_counts WHERE started<=?", now - PERIOD);
        List<UUID> abandoned = DatabaseConnection.query("""
                SELECT uuid
                FROM accounts
                WHERE status=? AND registration_key IS NOT NULL AND updated<?
                LIMIT 1000
                """, resultSet -> DatabaseConnection.uuid(resultSet, "uuid"), AccountStatus.PENDING, now - 86_400_000L);
        for(UUID account : abandoned)
        {
            AccountManager.deleteAccount(account);
            AccountLogManager.invalidate(account);
        }

        return removed + abandoned.size();
    }

    /**
     * Returns whether an invitation has a use left beside its counted uses and the registrations under way. A claim
     * older than the pending timeout no longer holds its use.
     *
     * @param invitation The invitation, whose row is locked.
     * @param except The account asking, whose own claim does not count.
     * @param now The current time.
     * @return True if one is left.
     */
    private static boolean hasRoom(String invitation, UUID except, long now)
    {
        return DatabaseConnection.count("""
                SELECT COUNT(*)
                FROM invitations
                WHERE uuid=? AND (max_uses=0 OR uses + (
                    SELECT COUNT(*)
                    FROM invitation_claims
                    WHERE invitation_uuid=invitations.uuid AND account_uuid<>? AND created>?
                ) < max_uses)
                """, invitation, except, now - Configuration.getRegistrationConfiguration().pendingTimeout()) > 0;
    }

    /**
     * Reads an entered code, ignoring case, spaces and hyphens.
     *
     * @param code The code.
     * @return Its bytes.
     * @throws SocialboxException With INCORRECT_ANSWER if it is no code.
     */
    static byte[] decode(String code)
    {
        try
        {
            byte[] bytes = Totp.base32Decode(code.replaceAll("[\\s-]", ""));
            if(bytes.length == CODE_LENGTH)
            {
                return bytes;
            }
        }
        catch(IllegalArgumentException ignored)
        {
            // Refused below like any other wrong code
        }

        throw new SocialboxException(StandardError.INCORRECT_ANSWER, ERROR_REFUSED);
    }

    /**
     * Returns the hash an invitation's code is stored as.
     *
     * @param code The code.
     * @return The hash.
     */
    private static byte[] hash(byte[] code)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.INVITATION).lp(code).toByteArray());
    }

    /**
     * Whose invitation a code belongs to.
     *
     * @param invitation The invitation.
     * @param creator Its creator, null for the server itself.
     */
    private record Issued(String invitation, UUID creator)
    {
    }

    /**
     * Maps a row to an invitation and its creator.
     *
     * @param resultSet The row.
     * @return The invitation.
     * @throws SQLException If reading fails.
     */
    private static Issued issued(ResultSet resultSet) throws SQLException
    {
        String creator = resultSet.getString("account_uuid");
        return new Issued(resultSet.getString("uuid"), creator == null ? null : UUID.fromString(creator));
    }

    /**
     * Maps a row of {@code invitations}.
     *
     * @param resultSet The row.
     * @return The invitation.
     * @throws SQLException If reading fails.
     */
    private static Invitation map(ResultSet resultSet) throws SQLException
    {
        return new Invitation(DatabaseConnection.uuid(resultSet, "uuid"), resultSet.getLong("max_uses"), resultSet.getLong("uses"), resultSet.getLong("expires"),
                resultSet.getLong("created"));
    }
}
