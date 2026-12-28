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

package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.objects.management.ManagementHostKeys;
import net.nosial.socialbox.objects.management.ManagementStatus;
import net.nosial.socialbox.objects.management.ManagementInvitationEntry;
import net.nosial.socialbox.objects.management.ManagementAdministrator;
import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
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

import java.util.List;
import java.util.UUID;

public final class ManagementMethods
{
    public static final int MAX_SUBJECT_LENGTH = 400;
    public static final int MAX_NOTE_LENGTH = 500;
    public static final int MAX_METHOD_LENGTH = 64;
    public static final int MAX_ANNOUNCEMENT_TITLE = 200;
    public static final int MAX_ANNOUNCEMENT_TEXT = 1_500;
    public static final int MAX_HOST_KEYS = 16;

    /**
     * The parameters of {@code managementGetServer}.
     */
    public record ManagementGetServer() implements MethodParametersInterface<ManagementServerInfo>
    {
    }

    /**
     * The parameters of {@code managementListAccounts}.
     *
     * @param query Text the username starts with, omitted for all.
     * @param status Only active or only disabled accounts, omitted for both.
     * @param page The page.
     */
    public record ManagementListAccounts(@Param(value = "query", required = false, maxLength = Validate.MAX_USERNAME_LENGTH) String query,
                                         @Param(value = "status", required = false) StandingStatus status,
                                         PageQuery page) implements MethodParametersInterface<Page<ManagementAccountInfo>>
    {
    }

    /**
     * Parameters for the management RPC method that retrieves administrator-visible information about a local account.
     * The request identifies the account by its peer address and returns its management account information.
     */
    public record ManagementGetAccount(@Param("account") PeerAddress account) implements MethodParametersInterface<ManagementAccountInfo>
    {
    }

    /**
     * Parameters for the management RPC method that lists the sessions recorded for an account.
     */
    public record ManagementListSessions(@Param("account") PeerAddress account) implements MethodParametersInterface<List<AccountSession>>
    {
    }

    /**
     * Parameters for the management RPC method that closes active sessions for an account.
     * The method returns a {@link Boolean} indicating whether the sessions were closed.
     *
     * @param account The account whose active sessions are to be closed.
     */
    public record ManagementCloseSessions(@Param("account") PeerAddress account,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementSetAccountStatus}.
     *
     * @param account The local account.
     * @param status Active or disabled.
     */
    public record ManagementSetAccountStatus(@Param("account") PeerAddress account,
                                             @Param("status") StandingStatus status,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDeleteAccount}.
     */
    public record ManagementDeleteAccount(@Param("account") PeerAddress account,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementSetVerified}.
     */
    public record ManagementSetVerified(@Param("account") PeerAddress account,
                                        @Param("verified") Boolean verified,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDeleteInformationField}.
     */
    public record ManagementDeleteInformationField(@Param("account") PeerAddress account,
                                                   @Param("field") InformationFieldName field,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDeletePicture}.
     */
    public record ManagementDeletePicture(@Param("account") PeerAddress account,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementTransferBot}.
     *
     * @param bot The local bot.
     * @param owner The local account that owns it from now on, or {@code host@domain} for the server itself.
     */
    public record ManagementTransferBot(@Param("bot") PeerAddress bot,
                                        @Param("owner") PeerAddress owner,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementListSpaces}.
     *
     * @param type The function set whose spaces are listed, {@code boards} or {@code chats}.
     * @param privateSpaces Whether to list its private spaces instead of its public ones.
     * @param query Text the name contains, omitted for all. Private spaces are listed without it.
     * @param page The page.
     */
    public record ManagementListSpaces(@Param(value = "type", maxLength = 16) String type,
                                       @Param(value = "private_spaces", required = false) Boolean privateSpaces,
                                       @Param(value = "query", required = false, maxLength = 100) String query,
                                       PageQuery page) implements MethodParametersInterface<Page<ManagementSpaceInfo>>
    {
    }

    /**
     * The parameters of {@code managementWithholdSpace}.
     */
    public record ManagementWithholdSpace(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementWithholdItem}.
     *
     * @param space The public board or group chat.
     * @param itemUuid The board item or chat message.
     */
    public record ManagementWithholdItem(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                                         @Param("item_uuid") UUID itemUuid,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementListReports}.
     *
     * @param page The paging parameters for the reports listing.
     */
    public record ManagementListReports(PageQuery page) implements MethodParametersInterface<Page<ManagementReportInfo>>
    {
    }

    /**
     * The parameters of {@code managementGetReports}, which retrieves the reports submitted for a subject.
     *
     * @param subject The reported subject whose management reports are requested. The value is bound to the
     *                {@code subject} request parameter and must not exceed {@code MAX_SUBJECT_LENGTH}.
     */
    public record ManagementGetReports(@Param(value = "subject", maxLength = MAX_SUBJECT_LENGTH) String subject)
            implements MethodParametersInterface<List<ManagementReportEntry>>
    {
    }

    /**
     * The parameters of {@code managementDeleteReports}.
     *
     * @param subject The report subject whose reports are to be deleted.
     */
    public record ManagementDeleteReports(@Param(value = "subject", maxLength = MAX_SUBJECT_LENGTH) String subject)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementListLog}.
     * The method returns a page of management log entries, using the supplied paging parameters.
     *
     * @param actor Only the actions of this administrator, omitted for all.
     * @param target Only the actions on this address, space or subject, omitted for all.
     * @param method Only this method, omitted for all.
     * @param page The page.
     */
    public record ManagementListLog(@Param(value = "actor", required = false) PeerAddress actor,
                                    @Param(value = "target", required = false, maxLength = MAX_SUBJECT_LENGTH) String target,
                                    @Param(value = "method", required = false, maxLength = MAX_METHOD_LENGTH) String method,
                                    PageQuery page) implements MethodParametersInterface<Page<ManagementLogEntry>>
    {
    }

    /**
     * The parameters of {@code managementBlock}.
     *
     * @param subject The account of another domain, or {@code host@domain} for the whole domain.
     * @param note A note for the other administrators, omitted for none.
     */
    public record ManagementBlock(@Param("subject") PeerAddress subject,
                                  @Param(value = "note", required = false, maxLength = MAX_NOTE_LENGTH) String note)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementUnblock}.
     *
     * @param subject The blocked account or {@code host@domain}.
     */
    public record ManagementUnblock(@Param("subject") PeerAddress subject) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementListBlocks}.
     *
     * @param page The page.
     */
    public record ManagementListBlocks(PageQuery page) implements MethodParametersInterface<Page<ManagementBlockEntry>>
    {
    }

    /**
     * The parameters of {@code managementPromote}. For an administrator promoted before, it sets their permissions anew.
     *
     * @param account The local account.
     * @param permissions What it may do, at least one.
     * @param reason Why, for the other administrators, omitted for none.
     */
    public record ManagementPromote(@Param("account") PeerAddress account, @Param("permissions") List<ManagementPermission> permissions,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDemote}.
     *
     * @param account The promoted administrator.
     * @param reason Why, for the other administrators, omitted for none.
     */
    public record ManagementDemote(@Param("account") PeerAddress account,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementListAdministrators}.
     */
    public record ManagementListAdministrators() implements MethodParametersInterface<List<ManagementAdministrator>>
    {
    }

    /**
     * The parameters of {@code managementSetRegistration}. What is omitted follows the server's configuration again.
     *
     * @param registration Whether anyone may register, omitted for the configured choice.
     * @param invitations Who may create invitations while registration is off, omitted for the configured choice.
     */
    public record ManagementSetRegistration(@Param(value = "registration", required = false) Boolean registration,
                                            @Param(value = "invitations", required = false, maxLength = 16) String invitations)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementListInvitations}.
     *
     * @param page The page.
     */
    public record ManagementListInvitations(PageQuery page) implements MethodParametersInterface<Page<ManagementInvitationEntry>>
    {
    }

    /**
     * The parameters of {@code managementDeleteInvitation}.
     *
     * @param invitationUuid The invitation of any account or of the server.
     */
    public record ManagementDeleteInvitation(@Param("invitation_uuid") UUID invitationUuid) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDeleteFactors}.
     *
     * @param account The local account.
     * @param password Whether to delete its password.
     * @param otp Whether to delete its one-time password.
     * @param reason Why, for the other administrators, omitted for none.
     */
    public record ManagementDeleteFactors(@Param("account") PeerAddress account, @Param("password") Boolean password, @Param("otp") Boolean otp,
            @Param(value = "reason", required = false, maxLength = MAX_NOTE_LENGTH) String reason) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementGetStatus}.
     */
    public record ManagementGetStatus() implements MethodParametersInterface<ManagementStatus>
    {
    }

    /**
     * The parameters of {@code managementGetHostKeys}.
     *
     * @param domain Another server's domain.
     */
    public record ManagementGetHostKeys(@Param(value = "domain", maxLength = Validate.MAX_ADDRESS_LENGTH) String domain)
            implements MethodParametersInterface<ManagementHostKeys>
    {
    }

    /**
     * The parameters of {@code managementAcceptHostKeys}.
     *
     * @param domain Another server's domain.
     * @param keys The fingerprints of every key it publishes, as they were shown.
     */
    public record ManagementAcceptHostKeys(@Param(value = "domain", maxLength = Validate.MAX_ADDRESS_LENGTH) String domain,
                                           @Param("keys") List<HostKeyFingerprint> keys) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementAnnounce}.
     *
     * @param title The title in plain text.
     * @param text The text in plain text.
     */
    public record ManagementAnnounce(@Param(value = "title", maxLength = MAX_ANNOUNCEMENT_TITLE) String title,
                                     @Param(value = "text", maxLength = MAX_ANNOUNCEMENT_TEXT) String text) implements MethodParametersInterface<Boolean>
    {
    }
}
