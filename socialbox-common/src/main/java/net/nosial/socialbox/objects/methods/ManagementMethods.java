package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementAccountInfo;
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
     *
     * The result is a list of account session records, including active and revoked sessions as represented in the
     * account log.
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
    public record ManagementCloseSessions(@Param("account") PeerAddress account) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementSetAccountStatus}.
     *
     * @param account The local account.
     * @param status Active or disabled.
     */
    public record ManagementSetAccountStatus(@Param("account") PeerAddress account,
                                             @Param("status") StandingStatus status) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDeleteAccount}.
     */
    public record ManagementDeleteAccount(@Param("account") PeerAddress account) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementSetVerified}.
     */
    public record ManagementSetVerified(@Param("account") PeerAddress account,
                                        @Param("verified") Boolean verified) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDeleteInformationField}.
     */
    public record ManagementDeleteInformationField(@Param("account") PeerAddress account,
                                                   @Param("field") InformationFieldName field) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementDeletePicture}.
     */
    public record ManagementDeletePicture(@Param("account") PeerAddress account) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code managementTransferBot}.
     *
     * @param bot The local bot.
     * @param owner The local account that owns it from now on.
     */
    public record ManagementTransferBot(@Param("bot") PeerAddress bot,
                                        @Param("owner") PeerAddress owner) implements MethodParametersInterface<Boolean>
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
    public record ManagementWithholdSpace(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space)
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
                                         @Param("item_uuid") UUID itemUuid) implements MethodParametersInterface<Boolean>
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
     */
    public record ManagementListLog(PageQuery page) implements MethodParametersInterface<Page<ManagementLogEntry>>
    {
    }
}
