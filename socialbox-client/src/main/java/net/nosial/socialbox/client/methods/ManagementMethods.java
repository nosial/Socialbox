package net.nosial.socialbox.client.methods;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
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

public final class ManagementMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public ManagementMethods(SocialboxClient client)
    {
        super(client);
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
        return this.callBoolean(StandardMethod.MANAGEMENT_CLOSE_SESSIONS, parameters("account", account));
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
        return this.callBoolean(StandardMethod.MANAGEMENT_SET_ACCOUNT_STATUS, parameters("account", account, "status", status));
    }

    /**
     * Deletes an account with its bots and personal board.
     *
     * @param account The local account.
     * @return True once deleted.
     */
    public boolean deleteAccount(PeerAddress account)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_ACCOUNT, parameters("account", account));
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
        return this.callBoolean(StandardMethod.MANAGEMENT_SET_VERIFIED, parameters("account", account, "verified", verified));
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
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_INFORMATION_FIELD, parameters("account", account, "field", field));
    }

    /**
     * Removes an account's display picture.
     *
     * @param account The local account.
     * @return True if it had one.
     */
    public boolean deletePicture(PeerAddress account)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_DELETE_PICTURE, parameters("account", account));
    }

    /**
     * Hands a bot to another account. The bot's key files are revoked, and the new owner issues its own.
     *
     * @param bot The local bot.
     * @param owner The local account that owns it from now on.
     * @return True once handed over.
     */
    public boolean transferBot(PeerAddress bot, PeerAddress owner)
    {
        return this.callBoolean(StandardMethod.MANAGEMENT_TRANSFER_BOT, parameters("bot", bot, "owner", owner));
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
        return this.callBoolean(StandardMethod.MANAGEMENT_WITHHOLD_SPACE, parameters("space", space.toString()));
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
        return this.callBoolean(StandardMethod.MANAGEMENT_WITHHOLD_ITEM, parameters("space", space.toString(), "item_uuid", itemUuid));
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
     * Lists the actions the server's administrators took, newest first.
     *
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ManagementLogEntry> listLog(int page)
    {
        return this.call(StandardMethod.MANAGEMENT_LIST_LOG, parameters("page", page), new TypeReference<>() {});
    }
}
