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

import java.util.stream.Collectors;
import java.util.HashMap;
import java.util.EnumSet;
import java.util.Comparator;
import java.util.Collections;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.ArrayList;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.objects.management.ManagementAdministrator;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementAccountInfo;
import net.nosial.socialbox.objects.management.ManagementLogEntry;
import net.nosial.socialbox.objects.management.ManagementServerInfo;
import net.nosial.socialbox.server.classes.configuration.CapabilitiesConfiguration;
import net.nosial.socialbox.server.classes.configuration.ManagementConfiguration;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Administrators
{
    private static final Logger log = LoggerFactory.getLogger(Administrators.class);
    private static final String ERROR_ROLE = "This administrator's role is not yours to change";
    private static volatile Map<UUID, Promotion> promoted = Map.of();

    /**
     * The role of a promoted administrator.
     *
     * @param account The account.
     * @param permissions What it may do.
     * @param promotedBy Who set the permissions last.
     * @param created When it was first promoted.
     * @param updated When its permissions last changed.
     */
    private record Promotion(PeerAddress account, Set<ManagementPermission> permissions, PeerAddress promotedBy, long created, long updated)
    {
    }

    /**
     * Loads the promoted administrators.
     */
    public static synchronized void load()
    {
        String domain = ServerIdentity.getDomain();
        Map<UUID, Promotion> loaded = new HashMap<>();
        DatabaseConnection.query("""
                SELECT administrators.*, accounts.username
                FROM administrators
                JOIN accounts ON accounts.uuid=administrators.account_uuid
                """, resultSet ->
        {
            Set<ManagementPermission> permissions = EnumSet.noneOf(ManagementPermission.class);
            for(String name : resultSet.getString("permissions").split(","))
            {
                permissions.add(ManagementPermission.valueOf(name));
            }

            return loaded.put(DatabaseConnection.uuid(resultSet, "account_uuid"), new Promotion(new PeerAddress(resultSet.getString("username"), domain),
                    Collections.unmodifiableSet(permissions), PeerAddress.parse(resultSet.getString("promoted_by")), resultSet.getLong("created"), resultSet.getLong("updated")));
        });
        promoted = Map.copyOf(loaded);
    }

    /**
     * Returns the accounts that hold a permission on this server, those the configuration names first.
     *
     * @param permission The permission, null for every administrator.
     * @return Their addresses, empty if there are none.
     */
    public static List<PeerAddress> addresses(ManagementPermission permission)
    {
        return list().stream().filter(administrator -> !administrator.address().isHost() && (permission == null || administrator.permissions().contains(permission)))
                .map(ManagementAdministrator::address).toList();
    }

    /**
     * Lists the administrators, which are the host while it may administer, those the configuration names, and those promoted.
     *
     * @return The administrators.
     */
    public static List<ManagementAdministrator> list()
    {
        String domain = ServerIdentity.getDomain();
        ManagementConfiguration configuration = Configuration.getManagementConfiguration();
        List<ManagementPermission> every = List.copyOf(ManagementPermission.ALL);
        List<ManagementAdministrator> administrators = new ArrayList<>();
        if(configuration.hostSignIn() && configuration.hostManagement())
        {
            administrators.add(new ManagementAdministrator(PeerAddress.host(domain), every, true, null, 0, 0));
        }

        configuration.administrators().stream().sorted().forEach(username ->
                administrators.add(new ManagementAdministrator(new PeerAddress(username, domain), every, true, null, 0, 0)));
        promoted.values().stream().filter(promotion -> !isListed(promotion.account().username())).sorted(Comparator.comparingLong(Promotion::created))
                .forEach(promotion -> administrators.add(new ManagementAdministrator(promotion.account(), List.copyOf(promotion.permissions()), false,
                        promotion.promotedBy(), promotion.created(), promotion.updated())));
        return administrators;
    }

    /**
     * Returns whether an account was promoted over the protocol.
     *
     * @param accountUuid The account.
     * @return True if it was.
     */
    public static boolean isPromoted(UUID accountUuid)
    {
        return promoted.containsKey(accountUuid);
    }

    /**
     * Returns what an account may do as an administrator, whatever session it uses.
     *
     * @param username The account's username.
     * @param accountUuid The account.
     * @return Its permissions, empty if it is no administrator.
     */
    public static Set<ManagementPermission> permissionsOf(String username, UUID accountUuid)
    {
        if(isListed(username))
        {
            return ManagementPermission.ALL;
        }

        Promotion promotion = accountUuid == null ? null : promoted.get(accountUuid);
        return promotion == null ? Set.of() : promotion.permissions();
    }

    /**
     * Promotes a local account, or sets anew what a promoted one may do. It counts from the account's next call.
     *
     * @param actor The administrator's session.
     * @param address The account.
     * @param permissions What it may do.
     * @param reason Why, null if not said.
     * @return False if it had exactly these permissions.
     * @throws SocialboxException With NOT_FOUND if there is no such account, RPC_INVALID_ARGUMENTS if it is a bot or
     *                            not active or no permission is given, or FORBIDDEN if the actor may not.
     */
    public static synchronized boolean promote(SessionRow actor, PeerAddress address, Collection<ManagementPermission> permissions, String reason)
    {
        AccountRow account = requireAccount(address);
        if(permissions.isEmpty() || !ManagementPermission.ALL.containsAll(permissions))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "An administrator needs at least one known permission");
        }

        if(account.getAddress().isBot() || account.status() != AccountStatus.ACTIVE)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Only active accounts that are no bots administer a server");
        }

        Set<ManagementPermission> wanted = EnumSet.copyOf(permissions);
        Set<ManagementPermission> current = requireChangeable(actor, account, wanted);
        if(current.equals(wanted))
        {
            return false;
        }

        long now = System.currentTimeMillis();
        String names = wanted.stream().map(Enum::name).collect(Collectors.joining(","));
        roleChanged(actor, StandardMethod.MANAGEMENT_PROMOTE, account, names.toLowerCase(Locale.ROOT), reason,
                () -> DatabaseConnection.update("""
                        INSERT INTO administrators (account_uuid, permissions, promoted_by, created, updated)
                        VALUES (?, ?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE permissions=VALUES(permissions), promoted_by=VALUES(promoted_by), updated=VALUES(updated)
                        """, account.uuid(), names, actor.getAddress(), now, now));
        return true;
    }

    /**
     * Ends the role of a promoted administrator, from its next call on.
     *
     * @param actor The administrator's session.
     * @param address The account.
     * @param reason Why, null if not said.
     * @return False if it had no role.
     * @throws SocialboxException With NOT_FOUND if there is no such account, or FORBIDDEN if the actor may not.
     */
    public static synchronized boolean demote(SessionRow actor, PeerAddress address, String reason)
    {
        AccountRow account = requireAccount(address);
        if(requireChangeable(actor, account, Set.of()).isEmpty())
        {
            return false;
        }

        roleChanged(actor, StandardMethod.MANAGEMENT_DEMOTE, account, null, reason,
                () -> DatabaseConnection.update("DELETE FROM administrators WHERE account_uuid=?", account.uuid()));
        return true;
    }

    /**
     * Ends the role of an account that is deleted or moved away.
     *
     * @param accountUuid The account.
     */
    public static void forget(UUID accountUuid)
    {
        if(!isPromoted(accountUuid))
        {
            return;
        }

        DatabaseConnection.update("DELETE FROM administrators WHERE account_uuid=?", accountUuid);
        DatabaseConnection.afterCommit(() ->
        {
            load();
            AccountManager.invalidate(accountUuid);
        });
    }

    /**
     * Changes an administrator's role, records it in the audit log and notifies the account.
     *
     * @param actor The session that changes it.
     * @param method The method it called.
     * @param account The account whose role changes.
     * @param detail What the log says of the change.
     * @param reason The reason given, may be null.
     * @param change Makes the change, in one transaction with its log entry.
     */
    private static void roleChanged(SessionRow actor, StandardMethod method, AccountRow account, String detail, String reason, Runnable change)
    {
        DatabaseConnection.transaction(() ->
        {
            change.run();
            audit(actor, method.getName(), account.getAddress().toString(), detail, reason);
        });
        load();
        AccountManager.invalidate(account.uuid());
        Notifications.notify(account.getAddress(), List.of(), NotificationCategory.ACCOUNT_ADMINISTRATOR.getName(), NotificationCategory.ACCOUNT_ADMINISTRATOR,
                null, null, null, null, null);
    }

    /**
     * Requires that an administrator may set another account's permissions.
     *
     * @param actor The administrator's session.
     * @param account The other account.
     * @param wanted The permissions it shall have.
     * @return The account's current permissions.
     * @throws SocialboxException With FORBIDDEN if it may not.
     */
    private static Set<ManagementPermission> requireChangeable(SessionRow actor, AccountRow account, Set<ManagementPermission> wanted)
    {
        Set<ManagementPermission> current = permissionsOf(account.username(), account.uuid());
        boolean configured = isOperator(actor) || isListed(actor.getAddress().username());
        if(account.uuid().equals(actor.getAccountUuid()) || isListed(account.username()) || !mayChange(configured, permissionsOf(actor), current, wanted))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_ROLE);
        }

        return current;
    }

    /**
     * Decides whether an administrator may change someone's permissions. The host and those the configuration names may
     * always. A promoted one needs the permission to promote, adds only what it holds itself, and leaves everyone alone
     * who may promote too, so promoted administrators cannot push each other out.
     *
     * @param configured Whether the actor is the host or named by the configuration.
     * @param actor What the actor may do.
     * @param current What the other account may do now.
     * @param wanted What it shall do.
     * @return True if allowed.
     */
    static boolean mayChange(boolean configured, Set<ManagementPermission> actor, Set<ManagementPermission> current, Set<ManagementPermission> wanted)
    {
        return actor.contains(ManagementPermission.PROMOTE) && (configured || (!current.contains(ManagementPermission.PROMOTE) &&
                wanted.stream().allMatch(permission -> current.contains(permission) || actor.contains(permission))));
    }

    /**
     * Returns whether the configuration names a local username as an administrator.
     *
     * @param username The username.
     * @return True if listed.
     */
    public static boolean isListed(String username)
    {
        return username != null && Configuration.getManagementConfiguration().administrators().contains(username);
    }

    /**
     * Returns whether a session is this server's operator, who signed in as {@code host@domain} with its current host
     * key. The key and the setting that lets the host sign in are compared on every call, so a stored session ends with either.
     *
     * @param session The session.
     * @return True for the operator's session.
     */
    public static boolean isOperator(SessionRow session)
    {
        return session != null && session.isHost() && Configuration.getManagementConfiguration().hostSignIn() && session.isAuthenticated() && !session.isClosed() &&
                ServerIdentity.isLocal(session.getAddress()) && ServerIdentity.getHostKeyPair().publicKey().equals(session.getIdentityKey());
    }

    /**
     * Returns whether a session may use the management function set at all.
     *
     * @param session The session.
     * @return True for an administrator's session.
     */
    public static boolean isAdministrator(SessionRow session)
    {
        return !permissionsOf(session).isEmpty();
    }

    /**
     * Returns whether a session administers this server with a permission.
     *
     * @param session The session.
     * @param permission The permission.
     * @return True if it does.
     */
    public static boolean has(SessionRow session, ManagementPermission permission)
    {
        return permissionsOf(session).contains(permission);
    }

    /**
     * Returns what a session may do as an administrator. It must be an authenticated, open session of an active local
     * account that the configuration names or an administrator promoted, which is not a bot, and it must have signed in
     * with every second factor the configuration requires. A factor counts only when it was set before the session
     * started, because only then did signing in ask for it. The operator's session, which holds the host key, needs none of this.
     *
     * @param session The session.
     * @return The permissions, empty for everyone else.
     */
    public static Set<ManagementPermission> permissionsOf(SessionRow session)
    {
        ManagementConfiguration configuration = Configuration.getManagementConfiguration();
        if(isOperator(session))
        {
            return configuration.hostManagement() ? ManagementPermission.ALL : Set.of();
        }

        // The cheap checks come first, so the sessions of everyone else never reach the database
        if(session == null || session.getAccountUuid() == null || !session.isAuthenticated() || session.isClosed() || session.getAddress() == null)
        {
            return Set.of();
        }

        Set<ManagementPermission> permissions = permissionsOf(session.getAddress().username(), session.getAccountUuid());
        if(permissions.isEmpty())
        {
            return permissions;
        }

        AccountRow account = AccountManager.getAccount(session.getAccountUuid());
        long[] factors = configuration.requirePassword() || configuration.requireOtp() ? factorTimes(session.getAccountUuid()) : new long[2];
        return qualifies(account, session.getCreated(), configuration.requirePassword(), factors[0], configuration.requireOtp(), factors[1]) ? permissions : Set.of();
    }

    /**
     * Decides whether an administrator's session qualifies as an administrator's, from what was looked up.
     *
     * @param account The session's account, null if it no longer exists.
     * @param sessionCreated When the session started, in milliseconds.
     * @param requirePassword Whether a password is required.
     * @param passwordSet When the password was set, 0 if there is none.
     * @param requireOtp Whether a one-time password is required.
     * @param otpSet When the one-time password was set, 0 if there is none.
     * @return True if it qualifies.
     */
    static boolean qualifies(AccountRow account, long sessionCreated, boolean requirePassword, long passwordSet, boolean requireOtp, long otpSet)
    {
        if(account == null || account.status() != AccountStatus.ACTIVE || PeerAddress.isBotUsername(account.username()))
        {
            return false;
        }

        return factorCounts(requirePassword, passwordSet, sessionCreated) && factorCounts(requireOtp, otpSet, sessionCreated);
    }

    /**
     * Returns whether a second factor satisfies the requirement for a session.
     *
     * @param required Whether the factor is required.
     * @param set When the factor was set, or 0 if it is not set.
     * @param sessionCreated When the session started, in milliseconds.
     * @return True if the factor is not required, or if it was set before the session started.
     */
    private static boolean factorCounts(boolean required, long set, long sessionCreated)
    {
        return !required || (set > 0 && set < sessionCreated);
    }

    /**
     * Returns when an account's authentication factors were last updated.
     *
     * @param accountUuid The account UUID.
     * @return The update times in milliseconds, with the password time at index 0 and the one-time password time at index 1;
     *         an entry is 0 if that factor is not set.
     */
    private static long[] factorTimes(UUID accountUuid)
    {
        long[] times = new long[2];
        DatabaseConnection.query("SELECT type, updated FROM authentication_factors WHERE account_uuid=?", resultSet ->
        {
            times["password".equals(resultSet.getString("type")) ? 0 : 1] = resultSet.getLong("updated");
            return null;
        }, accountUuid);
        return times;
    }

    /**
     * Returns the local account a management call acts on, refusing anything an administrator may not touch. The
     * account must exist on this server and finished registering. It must be neither the caller's own account nor
     * another administrator's, so one administrator cannot lock out the others. A promoted one is demoted first.
     *
     * @param actor The administrator's session.
     * @param address The account's address.
     * @return The account.
     * @throws SocialboxException With NOT_FOUND if there is no such local account, FORBIDDEN if it is the caller's or another administrator's.
     */
    public static AccountRow requireTarget(SessionRow actor, PeerAddress address)
    {
        AccountRow account = requireAccount(address);
        if(account.uuid().equals(actor.getAccountUuid()) || !permissionsOf(account.username(), account.uuid()).isEmpty())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "No administrator acts on another one's account");
        }

        return account;
    }

    /**
     * Returns a local account that finished registering, which administrators may look at.
     *
     * @param address The account's address.
     * @return The account.
     * @throws SocialboxException With NOT_FOUND if there is no such local account.
     */
    public static AccountRow requireAccount(PeerAddress address)
    {
        AccountRow account = address == null || !ServerIdentity.getDomain().equals(address.domain()) || address.isHost() ? null : AccountManager.getAccountByUsername(address.username());
        if(account == null || account.status() == AccountStatus.PENDING)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such account on this server");
        }

        return account;
    }

    /**
     * Records an administrator's action in the management log, which every administrator can read.
     *
     * @param actor The administrator's session.
     * @param method The management method.
     * @param target What it acted on.
     * @param detail What it changed, null if the method says it all.
     */
    public static void audit(SessionRow actor, String method, String target, String detail)
    {
        audit(actor, method, target, detail, null);
    }

    /**
     * Records an administrator's action with the reason they gave. Call it in the transaction of the change, so neither
     * stands without the other. Entries follow one another in a chain, so they are written one at a time.
     *
     * @param actor The administrator's session.
     * @param method The management method.
     * @param target What it acted on.
     * @param detail What it changed, null if the method says it all.
     * @param reason Why, null if they did not say.
     */
    public static void audit(SessionRow actor, String method, String target, String detail, String reason)
    {
        log.info("Administrator {} called {} on {}{}", actor.getAddress(), method, target, detail == null ? "" : " (" + detail + ")");
        String domain = ServerIdentity.getDomain();
        // The row that is always there stands for the log, whose end cannot be locked while it is empty
        DatabaseConnection.withRowLock(DatabaseTable.DATABASE_METADATA, "name", "domain", () ->
        {
            ManagementLogEntry last = DatabaseConnection.queryOne("SELECT * FROM management_log ORDER BY seq DESC LIMIT 1 FOR UPDATE", Administrators::entry);
            ManagementLogEntry entry = ManagementLogEntry.create(domain, last == null ? 1 : last.seq() + 1, last == null ? new byte[32] : last.hash(), Uuids.generate(),
                    actor.getAddress(), method, target, detail, reason, System.currentTimeMillis());
            return DatabaseConnection.update("""
                    INSERT INTO management_log (seq, previous, hash, uuid, actor, method, target, detail, reason, created)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, entry.seq(), entry.previous(), entry.hash(), entry.entryUuid(), entry.actor(), method, target, detail, reason, entry.created());
        });
    }

    /**
     * Maps a row of the audit log.
     *
     * @param resultSet The row.
     * @return The entry.
     * @throws SQLException If reading fails.
     */
    private static ManagementLogEntry entry(ResultSet resultSet) throws SQLException
    {
        return new ManagementLogEntry(DatabaseConnection.uuid(resultSet, "uuid"), PeerAddress.parse(resultSet.getString("actor")), resultSet.getString("method"),
                resultSet.getString("target"), resultSet.getString("detail"), resultSet.getLong("created"), resultSet.getString("reason"), resultSet.getLong("seq"),
                resultSet.getBytes("previous"), resultSet.getBytes("hash"));
    }

    /**
     * Lists the management log, newest first.
     *
     * @param actor Only the actions of this administrator, null for all.
     * @param target Only the actions on this target, null for all.
     * @param method Only this method, null for all.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<ManagementLogEntry> log(PeerAddress actor, String target, String method, int page, int size)
    {
        String by = actor == null ? null : actor.toString();
        return DatabaseConnection.queryPage("""
                SELECT *
                FROM management_log
                WHERE (? IS NULL OR actor=?) AND (? IS NULL OR target=?) AND (? IS NULL OR method=?)
                ORDER BY seq DESC
                """, Administrators::entry, page, size, by, by, target, target, method, method);
    }

    /**
     * Returns what this server holds. Function sets it does not run count 0, and so do reports, which plugins hold.
     *
     * @return The summary.
     */
    public static ManagementServerInfo serverInfo()
    {
        CapabilitiesConfiguration capabilities = Configuration.getCapabilitiesConfiguration();
        Map<AccountStatus, Long> accounts = AccountManager.countByStatus();
        boolean files = capabilities.isEnabled(FunctionSet.FILES);
        boolean boards = capabilities.isEnabled(FunctionSet.BOARDS);
        boolean chats = capabilities.isEnabled(FunctionSet.CHATS);
        return new ManagementServerInfo(ServerIdentity.getDomain(), capabilities.asList().stream().map(FunctionSet::getName).toList(), addresses(null),
                accounts.get(AccountStatus.ACTIVE), accounts.get(AccountStatus.PENDING), accounts.get(AccountStatus.DISABLED),
                DatabaseConnection.count("SELECT COUNT(*) FROM bots"),
                DatabaseConnection.count("SELECT COUNT(*) FROM sessions WHERE account_uuid IS NOT NULL"),
                files ? DatabaseConnection.count("SELECT COUNT(*) FROM files WHERE status=?", FileStatus.COMPLETE.getName()) : 0,
                files ? DatabaseConnection.queryOne("SELECT IFNULL(SUM(sealed_size), 0) AS bytes FROM files WHERE status=?",
                        resultSet -> resultSet.getLong("bytes"), FileStatus.COMPLETE.getName()) : 0,
                boards ? DatabaseConnection.count("SELECT COUNT(*) FROM boards WHERE type<>?", BoardType.PRIVATE.getName()) : 0,
                chats ? DatabaseConnection.count("SELECT COUNT(*) FROM chats") : 0,
                boards || chats ? DatabaseConnection.count("SELECT COUNT(*) FROM spaces") : 0,
                0,
                Configuration.getRegistrationConfiguration().enabled(),
                Configuration.getRegistrationConfiguration().invitations().getName(),
                DatabaseConnection.count("SELECT COUNT(*) FROM server_blocks"), Configuration.isRegistrationOverridden());
    }

    /**
     * Returns how administrators see a local account. Private profile fields are never shown.
     *
     * @param account The account.
     * @param detailed Whether to include its public profile fields and usage, which listings leave out.
     * @return The account.
     */
    public static ManagementAccountInfo accountInfo(AccountRow account, boolean detailed)
    {
        PeerAddress address = account.getAddress();
        return new ManagementAccountInfo(address, account.uuid(), account.status().toStandingStatus(), account.flags().stream().sorted().toList(),
                detailed ? InformationFieldManager.getFields(account.uuid()).stream().filter(field -> field.privacy() == PrivacyState.PUBLIC).toList() : List.of(),
                address.isBot() ? BotManager.ownerOf(account.uuid()) : null, SessionManager.countOpen(account.uuid()),
                detailed ? Usage.local(account.uuid(), address) : List.of(), account.created(), account.updated(), InvitationManager.admitted(account.uuid()));
    }
}
