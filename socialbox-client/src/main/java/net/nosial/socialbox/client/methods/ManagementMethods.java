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

package net.nosial.socialbox.client.methods;

import java.util.Collection;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.objects.management.ManagementHostKeys;
import net.nosial.socialbox.objects.management.ManagementStatus;
import net.nosial.socialbox.objects.management.ManagementInvitationEntry;
import net.nosial.socialbox.objects.management.ManagementAdministrator;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementAccountInfo;
import net.nosial.socialbox.objects.management.ManagementBlockEntry;
import net.nosial.socialbox.objects.management.ManagementLogEntry;
import net.nosial.socialbox.objects.management.ManagementReportEntry;
import net.nosial.socialbox.objects.management.ManagementReportInfo;
import net.nosial.socialbox.objects.management.ManagementServerInfo;
import net.nosial.socialbox.objects.management.ManagementSpaceInfo;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class ManagementMethods extends AbstractMethods
{
    private static final String LOG_COLLECTION = FunctionSet.MANAGEMENT.collection("log");
    private static final String LOG_NEWEST = "newest";

    private final String reason;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public ManagementMethods(SocialboxClient client)
    {
        this(client, null);
    }

    private ManagementMethods(SocialboxClient client, String reason)
    {
        super(client);
        this.reason = reason;
    }

    /**
     * Returns these methods with a reason, which every change made through them records in the management log for the
     * other administrators. The account it concerns is never told.
     *
     * @param reason The reason.
     * @return The methods.
     */
    public ManagementMethods because(String reason)
    {
        return new ManagementMethods(this.client, reason);
    }

    /**
     * Returns whether this session administers its server, which its server tells it through sessionsListMethods
     * and never in its public server information.
     *
     * @return True if the management methods are open to it.
     */
    public boolean isAvailable()
    {
        return this.client.getAllowedMethods().containsKey(FunctionSet.MANAGEMENT.getName());
    }

    /**
     * Returns what the server holds.
     *
     * @return The summary.
     */
    public ManagementServerInfo getServer()
    {
        return this.call(StandardMethod.MANAGEMENT_GET_SERVER, null, ManagementServerInfo.class);
    }

    /**
     * Lists the server's accounts, newest first.
     *
     * @param query Text the username starts with, null for all.
     * @param status Only active or only disabled accounts, null for both.
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ManagementAccountInfo> listAccounts(String query, StandingStatus status, int page)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_ACCOUNTS, parameters("query", query, "status", status, "page", page), new TypeReference<>() {});
    }

    /**
     * Returns one account with its public profile fields and usage.
     *
     * @param account The local account.
     * @return The account.
     */
    public ManagementAccountInfo getAccount(PeerAddress account)
    {
        return this.call(StandardMethod.MANAGEMENT_GET_ACCOUNT, parameters("account", account), ManagementAccountInfo.class);
    }

    /**
     * Lists an account's sessions as its account log describes them.
     *
     * @param account The local account.
     * @return The sessions.
     */
    public List<AccountSession> listSessions(PeerAddress account)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_SESSIONS, parameters("account", account), new TypeReference<>() {});
    }

    /**
     * Closes every open session of an account.
     *
     * @param account The local account.
     * @return True once closed.
     */
    public boolean closeSessions(PeerAddress account)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_CLOSE_SESSIONS, parameters("account", account, "reason", this.reason));
    }

    /**
     * Disables an account, or makes a disabled one active again.
     *
     * @param account The local account.
     * @param status {@link StandingStatus#ACTIVE} or {@link StandingStatus#DISABLED}.
     * @return True if the status changed.
     */
    public boolean setAccountStatus(PeerAddress account, StandingStatus status)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_SET_ACCOUNT_STATUS, parameters("account", account, "status", status, "reason", this.reason));
    }

    /**
     * Deletes an account with its bots and personal board.
     *
     * @param account The local account.
     * @return True once deleted.
     */
    public boolean deleteAccount(PeerAddress account)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_ACCOUNT, parameters("account", account, "reason", this.reason));
    }

    /**
     * Sets or clears an account's verified flag.
     *
     * @param account The local account.
     * @param verified Whether it is verified.
     * @return True if the flag changed.
     */
    public boolean setVerified(PeerAddress account, boolean verified)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_SET_VERIFIED, parameters("account", account, "verified", verified, "reason", this.reason));
    }

    /**
     * Deletes a profile field of an account.
     *
     * @param account The local account.
     * @param field The field.
     * @return True if it had the field.
     */
    public boolean deleteInformationField(PeerAddress account, InformationFieldName field)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_INFORMATION_FIELD, parameters("account", account, "field", field, "reason", this.reason));
    }

    /**
     * Removes an account's display picture.
     *
     * @param account The local account.
     * @return True if it had one.
     */
    public boolean deletePicture(PeerAddress account)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_PICTURE, parameters("account", account, "reason", this.reason));
    }

    /**
     * Hands a bot to another account. The bot's key files are revoked, and the new owner issues its own.
     *
     * @param bot The local bot.
     * @param owner The local account that owns it from now on, or {@code host@domain} for the server itself.
     * @return True once handed over.
     */
    public boolean transferBot(PeerAddress bot, PeerAddress owner)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_TRANSFER_BOT, parameters("bot", bot, "owner", owner, "reason", this.reason));
    }

    /**
     * Lists the boards or group chats the server hosts.
     *
     * @param type {@link FunctionSet#BOARDS} or {@link FunctionSet#CHATS}.
     * @param privateSpaces Whether to list private spaces instead of public ones.
     * @param query Text the name contains, null for all, ignored for private spaces.
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ManagementSpaceInfo> listSpaces(FunctionSet type, boolean privateSpaces, String query, int page)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_SPACES, parameters("type", type.getName(), "private_spaces", privateSpaces, "query", query,
                "page", page), new TypeReference<>() {});
    }

    /**
     * Withholds a board or group chat the server hosts. This cannot be undone.
     *
     * @param space The space.
     * @return True once withheld.
     */
    public boolean withholdSpace(SpaceAddressInterface space)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_WITHHOLD_SPACE, parameters("space", space.toString(), "reason", this.reason));
    }

    /**
     * Withholds one item of a public board or one message of a public group chat.
     *
     * @param space The public board or group chat.
     * @param itemUuid The item or message.
     * @return True once withheld.
     */
    public boolean withholdItem(SpaceAddressInterface space, UUID itemUuid)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_WITHHOLD_ITEM, parameters("space", space.toString(), "item_uuid", itemUuid, "reason", this.reason));
    }

    /**
     * Lists the reported subjects, most recently reported first.
     *
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ManagementReportInfo> listReports(int page)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_REPORTS, parameters("page", page), new TypeReference<>() {});
    }

    /**
     * Returns the reports of one subject.
     *
     * @param subject The subject, as {@link ManagementReportInfo#subject()} names it.
     * @return The reports.
     */
    public List<ManagementReportEntry> getReports(String subject)
    {
        return this.call(StandardMethod.MANAGEMENT_GET_REPORTS, parameters("subject", subject), new TypeReference<>() {});
    }

    /**
     * Deletes the reports of one subject once handled.
     *
     * @param subject The subject.
     * @return True if it had reports.
     */
    public boolean deleteReports(String subject)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_REPORTS, parameters("subject", subject));
    }

    /**
     * Lists the actions the server's administrators took, newest first. Reading the first page checks the log.
     *
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ManagementLogEntry> listLog(int page)
    {
        return this.listLog(null, null, null, page);
    }

    /**
     * Lists the actions that match every given filter, newest first. Reading the first page checks that the log still
     * leads back, unchanged, to the newest entry this account checked before.
     *
     * @param actor The administrator who acted, null for all.
     * @param target The address, space or subject acted on, null for all.
     * @param method The management method, null for all.
     * @param page The page, from 1.
     * @return The page.
     * @throws VerificationException With INTEGRITY if an entry was changed or removed.
     */
    public Page<ManagementLogEntry> listLog(PeerAddress actor, String target, StandardMethod method, int page)
    {
        if(page <= 1)
        {
            this.checkLog();
        }

        Page<ManagementLogEntry> listed = this.fetchLog(actor, target, method, page);
        listed.items().forEach(this::requireIntact);
        return listed;
    }

    private Page<ManagementLogEntry> fetchLog(PeerAddress actor, String target, StandardMethod method, int page)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_LOG, parameters("actor", actor, "target", target, "method", method == null ? null : method.getName(),
                "page", page), new TypeReference<>() {});
    }

    /**
     * Walks the log back from its end to the newest entry checked before, or to its first one, and remembers its end. The
     * host has no account to remember it with, so it always walks to the first one.
     */
    private void checkLog()
    {
        boolean remembers = !this.client.getAddress().isHost();
        byte[] mark = remembers ? this.client.sync().get(LOG_COLLECTION, LOG_NEWEST) : null;
        LpReader reader = mark == null ? null : new LpReader(mark);
        long knownSeq = reader == null ? 0 : reader.integer();
        byte[] knownHash = reader == null ? new byte[Cryptography.KEY_LENGTH] : reader.lp();
        ManagementLogEntry newest = null;
        ManagementLogEntry last = null;
        for(int page = 1; ; page++)
        {
            Page<ManagementLogEntry> fetched = this.fetchLog(null, null, null, page);
            for(ManagementLogEntry entry : fetched.items())
            {
                if(last != null && entry.seq() >= last.seq())
                {
                    // New entries moved this one to the next page
                    continue;
                }

                this.requireIntact(entry);
                if(last != null && !last.follows(entry))
                {
                    throw broken();
                }

                newest = newest == null ? entry : newest;
                last = entry;
                if(entry.seq() <= knownSeq)
                {
                    break;
                }
            }

            if(!fetched.more() || (last != null && last.seq() <= knownSeq))
            {
                break;
            }
        }

        // What it leads to is the entry known, or the start of the log
        boolean leads = last == null ? knownSeq == 0 : knownSeq == 0 ? last.seq() == 1 && Arrays.equals(last.previous(), knownHash) :
                last.seq() == knownSeq && Arrays.equals(last.hash(), knownHash);
        if(!leads)
        {
            throw broken();
        }

        if(remembers && newest != null && newest.seq() > knownSeq)
        {
            this.client.sync().put(LOG_COLLECTION, LOG_NEWEST, new LpWriter().integer(newest.seq()).lp(newest.hash()).toByteArray());
        }
    }

    private void requireIntact(ManagementLogEntry entry)
    {
        if(!entry.isIntact(this.client.getDomain()))
        {
            throw broken();
        }
    }

    private static VerificationException broken()
    {
        return new VerificationException(VerificationException.Reason.INTEGRITY, "The server's management log was changed after the fact");
    }

    /**
     * Blocks an account of another domain, or a whole domain as its host.
     *
     * @param subject The account, or {@code host@domain}.
     * @param note A note for the other administrators, null for none.
     * @return False if it was blocked already.
     */
    public boolean block(PeerAddress subject, String note)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_BLOCK, parameters("subject", subject, "note", note));
    }

    /**
     * Lifts a block.
     *
     * @param subject The account, or {@code host@domain}.
     * @return True if it was blocked.
     */
    public boolean unblock(PeerAddress subject)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_UNBLOCK, parameters("subject", subject));
    }

    /**
     * Lists the server's blocks, newest first.
     *
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ManagementBlockEntry> listBlocks(int page)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_BLOCKS, parameters("page", page), new TypeReference<>() {});
    }

    /**
     * Makes a local account an administrator, or sets anew what a promoted one may do. A caller who was promoted
     * gives only permissions it holds, and changes nobody who may promote.
     *
     * @param account The local account.
     * @param permissions What it may do, at least one.
     * @return False if it had exactly these permissions.
     */
    public boolean promote(PeerAddress account, Collection<ManagementPermission> permissions)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_PROMOTE, parameters("account", account, "permissions", List.copyOf(permissions), "reason", this.reason));
    }

    /**
     * Ends the role of a promoted administrator.
     *
     * @param account The local account.
     * @return False if it had no such role.
     */
    public boolean demote(PeerAddress account)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DEMOTE, parameters("account", account, "reason", this.reason));
    }

    /**
     * Lists the server's administrators, its host included while it may administer.
     *
     * @return The administrators.
     */
    public List<ManagementAdministrator> listAdministrators()
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_ADMINISTRATORS, null, new TypeReference<>() {});
    }

    /**
     * Opens or closes registration and sets who may invite, in place of the server's configuration.
     *
     * @param registration Whether anyone may register, null to follow the configuration.
     * @param invitations Who may create invitations while registration is off ({@code operator}, {@code administrators}
     *                    or {@code everyone}), null to follow the configuration.
     * @return True if anything changed.
     */
    public boolean setRegistration(Boolean registration, String invitations)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_SET_REGISTRATION, parameters("registration", registration, "invitations", invitations));
    }

    /**
     * Lists the open invitations of every account and of the server, newest first.
     *
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ManagementInvitationEntry> listInvitations(int page)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_INVITATIONS, parameters("page", page), new TypeReference<>() {});
    }

    /**
     * Ends an invitation of any account.
     *
     * @param invitationUuid The invitation.
     * @return True if it existed.
     */
    public boolean deleteInvitation(UUID invitationUuid)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_INVITATION, parameters("invitation_uuid", invitationUuid));
    }

    /**
     * Deletes second factors an account lost. The account is warned at once, and still signs in only with its identity
     * file.
     *
     * @param account The local account.
     * @param password Whether to delete its password.
     * @param otp Whether to delete its one-time password.
     * @return True if it had any of them.
     */
    public boolean deleteFactors(PeerAddress account, boolean password, boolean otp)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_FACTORS, parameters("account", account, "password", password, "otp", otp, "reason", this.reason));
    }

    /**
     * Returns how the server is doing.
     *
     * @return The status.
     */
    public ManagementStatus getStatus()
    {
        return this.call(StandardMethod.MANAGEMENT_GET_STATUS, null, ManagementStatus.class);
    }

    /**
     * Returns the host keys the server knows for another domain and the ones the domain publishes.
     *
     * @param domain The domain.
     * @return The keys.
     */
    public ManagementHostKeys getHostKeys(String domain)
    {
        return this.call(StandardMethod.MANAGEMENT_GET_HOST_KEYS, parameters("domain", domain), ManagementHostKeys.class);
    }

    /**
     * Accepts the new host keys of a domain whose server started over, once an administrator knows that it did.
     *
     * @param domain The domain.
     * @param keys Every key it publishes, as {@link #getHostKeys(String)} showed them. Others are refused.
     * @return True once accepted.
     */
    public boolean acceptHostKeys(String domain, List<HostKeyFingerprint> keys)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_ACCEPT_HOST_KEYS, parameters("domain", domain, "keys", keys));
    }

    /**
     * Sends an announcement to every local account. A server takes one only now and then.
     *
     * @param title The title in plain text.
     * @param text The text in plain text.
     * @return True once it is on its way.
     */
    public boolean announce(String title, String text)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_ANNOUNCE, parameters("title", title, "text", text));
    }
}
