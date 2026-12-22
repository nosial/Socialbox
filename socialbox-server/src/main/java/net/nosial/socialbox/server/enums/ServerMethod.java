package net.nosial.socialbox.server.enums;

import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.configuration.CapabilitiesConfiguration;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.methods.management.ManagementGetServer;
import net.nosial.socialbox.server.methods.management.ManagementListAccounts;
import net.nosial.socialbox.server.methods.management.ManagementGetAccount;
import net.nosial.socialbox.server.methods.management.ManagementListSessions;
import net.nosial.socialbox.server.methods.management.ManagementCloseSessions;
import net.nosial.socialbox.server.methods.management.ManagementSetAccountStatus;
import net.nosial.socialbox.server.methods.management.ManagementDeleteAccount;
import net.nosial.socialbox.server.methods.management.ManagementSetVerified;
import net.nosial.socialbox.server.methods.management.ManagementDeleteInformationField;
import net.nosial.socialbox.server.methods.management.ManagementDeletePicture;
import net.nosial.socialbox.server.methods.management.ManagementTransferBot;
import net.nosial.socialbox.server.methods.management.ManagementListSpaces;
import net.nosial.socialbox.server.methods.management.ManagementWithholdSpace;
import net.nosial.socialbox.server.methods.management.ManagementWithholdItem;
import net.nosial.socialbox.server.methods.management.ManagementListReports;
import net.nosial.socialbox.server.methods.management.ManagementGetReports;
import net.nosial.socialbox.server.methods.management.ManagementDeleteReports;
import net.nosial.socialbox.server.methods.management.ManagementListLog;
import net.nosial.socialbox.server.methods.bots.BotsCreate;
import net.nosial.socialbox.server.methods.bots.BotsDelete;
import net.nosial.socialbox.server.methods.bots.BotsGet;
import net.nosial.socialbox.server.methods.bots.BotsPress;
import net.nosial.socialbox.server.methods.bots.BotsIssueKey;
import net.nosial.socialbox.server.methods.bots.BotsList;
import net.nosial.socialbox.server.methods.bots.BotsRevokeKey;
import net.nosial.socialbox.server.methods.bots.BotsSetCommands;
import net.nosial.socialbox.server.methods.bots.BotsUpdate;
import net.nosial.socialbox.server.methods.chats.ChatsAck;
import net.nosial.socialbox.server.methods.chats.ChatsAdmitDirect;
import net.nosial.socialbox.server.methods.chats.ChatsAppend;
import net.nosial.socialbox.server.methods.chats.ChatsListChanges;
import net.nosial.socialbox.server.methods.chats.ChatsCloseDirect;
import net.nosial.socialbox.server.methods.chats.ChatsCreate;
import net.nosial.socialbox.server.methods.chats.ChatsDeliver;
import net.nosial.socialbox.server.methods.chats.ChatsDeliverSignal;
import net.nosial.socialbox.server.methods.chats.ChatsListDirectory;
import net.nosial.socialbox.server.methods.chats.ChatsDeleteRequest;
import net.nosial.socialbox.server.methods.chats.ChatsGetLog;
import net.nosial.socialbox.server.methods.chats.ChatsGetMessages;
import net.nosial.socialbox.server.methods.chats.ChatsListHistory;
import net.nosial.socialbox.server.methods.chats.ChatsJoin;
import net.nosial.socialbox.server.methods.chats.ChatsLeave;
import net.nosial.socialbox.server.methods.chats.ChatsListDirect;
import net.nosial.socialbox.server.methods.chats.ChatsListFiles;
import net.nosial.socialbox.server.methods.chats.ChatsListRequests;
import net.nosial.socialbox.server.methods.chats.ChatsListMembers;
import net.nosial.socialbox.server.methods.chats.ChatsRequestJoin;
import net.nosial.socialbox.server.methods.chats.ChatsOpenDirect;
import net.nosial.socialbox.server.methods.chats.ChatsResolve;
import net.nosial.socialbox.server.methods.chats.ChatsSend;
import net.nosial.socialbox.server.methods.chats.ChatsSendDirect;
import net.nosial.socialbox.server.methods.chats.ChatsSignal;
import net.nosial.socialbox.server.methods.accounts.AccountsAppendLog;
import net.nosial.socialbox.server.methods.accounts.AccountsImportLog;
import net.nosial.socialbox.server.methods.accounts.AccountsGetLog;
import net.nosial.socialbox.server.methods.transparency.TransparencyGetConsistency;
import net.nosial.socialbox.server.methods.transparency.TransparencyGetProof;
import net.nosial.socialbox.server.methods.blocks.BlocksList;
import net.nosial.socialbox.server.methods.blocks.BlocksPut;
import net.nosial.socialbox.server.methods.grants.GrantsList;
import net.nosial.socialbox.server.methods.grants.GrantsRevoke;
import net.nosial.socialbox.server.methods.relationships.RelationshipsCheck;
import net.nosial.socialbox.server.methods.accounts.AccountsGetUsage;
import net.nosial.socialbox.server.methods.accounts.AccountsRequestCleanup;
import net.nosial.socialbox.server.methods.peers.PeersResolveMany;
import net.nosial.socialbox.server.methods.inbox.InboxAck;
import net.nosial.socialbox.server.methods.proxy.ProxyOpen;
import net.nosial.socialbox.server.methods.p2p.P2pDeliverSignals;
import net.nosial.socialbox.server.methods.p2p.P2pGetCall;
import net.nosial.socialbox.server.methods.p2p.P2pGetIceServers;
import net.nosial.socialbox.server.methods.p2p.P2pSignal;
import net.nosial.socialbox.server.methods.pictures.PicturesGet;
import net.nosial.socialbox.server.methods.settings.SettingsDeletePicture;
import net.nosial.socialbox.server.methods.settings.SettingsGetReach;
import net.nosial.socialbox.server.methods.settings.SettingsEraseAccount;
import net.nosial.socialbox.server.methods.settings.SettingsCancelErase;
import net.nosial.socialbox.server.methods.settings.SettingsGetErase;
import net.nosial.socialbox.server.methods.invitations.InvitationsCreate;
import net.nosial.socialbox.server.methods.invitations.InvitationsDelete;
import net.nosial.socialbox.server.methods.invitations.InvitationsList;
import net.nosial.socialbox.server.methods.management.ManagementBlock;
import net.nosial.socialbox.server.methods.management.ManagementListBlocks;
import net.nosial.socialbox.server.methods.management.ManagementUnblock;
import net.nosial.socialbox.server.methods.verification.VerificationAnswerChallenge;
import net.nosial.socialbox.server.methods.verification.VerificationAnswerInvitation;
import net.nosial.socialbox.server.methods.settings.SettingsSetReach;
import net.nosial.socialbox.server.methods.settings.SettingsListSessions;
import net.nosial.socialbox.server.methods.boards.BoardsAppend;
import net.nosial.socialbox.server.methods.boards.BoardsListChanges;
import net.nosial.socialbox.server.methods.boards.BoardsCreate;
import net.nosial.socialbox.server.methods.boards.BoardsListDirectory;
import net.nosial.socialbox.server.methods.boards.BoardsListComments;
import net.nosial.socialbox.server.methods.boards.BoardsGetItems;
import net.nosial.socialbox.server.methods.boards.BoardsGetLog;
import net.nosial.socialbox.server.methods.boards.BoardsGetMyVotes;
import net.nosial.socialbox.server.methods.boards.BoardsListFiles;
import net.nosial.socialbox.server.methods.boards.BoardsListPosts;
import net.nosial.socialbox.server.methods.boards.BoardsResolve;
import net.nosial.socialbox.server.methods.boards.BoardsSend;
import net.nosial.socialbox.server.methods.boards.BoardsVote;
import net.nosial.socialbox.server.methods.sessions.SessionsClose;
import net.nosial.socialbox.server.methods.sessions.SessionsRefill;
import net.nosial.socialbox.server.methods.sessions.SessionsSetPush;
import net.nosial.socialbox.server.methods.reports.ReportsCreate;
import net.nosial.socialbox.server.methods.sessions.SessionsListMethods;
import net.nosial.socialbox.server.methods.accounts.AccountsGetSelf;
import net.nosial.socialbox.server.methods.server.ServerGetInfo;
import net.nosial.socialbox.server.methods.sessions.SessionsGetState;
import net.nosial.socialbox.server.methods.accounts.AccountsGetStanding;
import net.nosial.socialbox.server.methods.core.Ping;
import net.nosial.socialbox.server.methods.peers.PeersResolve;
import net.nosial.socialbox.server.methods.signatures.SignaturesVerify;
import net.nosial.socialbox.server.methods.documents.DocumentsAcceptCommunityGuidelines;
import net.nosial.socialbox.server.methods.documents.DocumentsAcceptPrivacyPolicy;
import net.nosial.socialbox.server.methods.documents.DocumentsAcceptTermsOfService;
import net.nosial.socialbox.server.methods.documents.DocumentsGetCommunityGuidelines;
import net.nosial.socialbox.server.methods.documents.DocumentsGetPrivacyPolicy;
import net.nosial.socialbox.server.methods.documents.DocumentsGetTermsOfService;
import net.nosial.socialbox.server.methods.files.FilesComplete;
import net.nosial.socialbox.server.methods.settings.SettingsSetPicture;
import net.nosial.socialbox.server.methods.spaces.SpacesDelete;
import net.nosial.socialbox.server.methods.spaces.SpacesGetUsage;
import net.nosial.socialbox.server.methods.spaces.SpacesSetPolicy;
import net.nosial.socialbox.server.methods.updates.UpdatesPoll;
import net.nosial.socialbox.server.methods.updates.UpdatesSet;
import net.nosial.socialbox.server.methods.updates.UpdatesSubscribe;
import net.nosial.socialbox.server.methods.updates.UpdatesUnsubscribe;
import net.nosial.socialbox.server.methods.files.FilesCreate;
import net.nosial.socialbox.server.methods.files.FilesRehost;
import net.nosial.socialbox.server.methods.files.FilesDelete;
import net.nosial.socialbox.server.methods.files.FilesListGrants;
import net.nosial.socialbox.server.methods.files.FilesGetUpload;
import net.nosial.socialbox.server.methods.files.FilesGrant;
import net.nosial.socialbox.server.methods.files.FilesList;
import net.nosial.socialbox.server.methods.files.FilesGetInfo;
import net.nosial.socialbox.server.methods.files.FilesOpen;
import net.nosial.socialbox.server.methods.files.FilesRevoke;
import net.nosial.socialbox.server.methods.inbox.InboxDeliver;
import net.nosial.socialbox.server.methods.inbox.InboxRequest;
import net.nosial.socialbox.server.methods.inbox.InboxDelete;
import net.nosial.socialbox.server.methods.inbox.InboxDismissAlerts;
import net.nosial.socialbox.server.methods.inbox.InboxGet;
import net.nosial.socialbox.server.methods.inbox.InboxListDeliveries;
import net.nosial.socialbox.server.methods.inbox.InboxGetSettings;
import net.nosial.socialbox.server.methods.inbox.InboxList;
import net.nosial.socialbox.server.methods.inbox.InboxSend;
import net.nosial.socialbox.server.methods.inbox.InboxSetSettings;
import net.nosial.socialbox.server.methods.settings.SettingsAddInformationField;
import net.nosial.socialbox.server.methods.settings.SettingsDeleteInformationField;
import net.nosial.socialbox.server.methods.settings.SettingsDeleteOtp;
import net.nosial.socialbox.server.methods.settings.SettingsDeletePassword;
import net.nosial.socialbox.server.methods.settings.SettingsGetInformationField;
import net.nosial.socialbox.server.methods.settings.SettingsListInformationFields;
import net.nosial.socialbox.server.methods.settings.SettingsCheckInformationField;
import net.nosial.socialbox.server.methods.settings.SettingsSetOtp;
import net.nosial.socialbox.server.methods.settings.SettingsSetPassword;
import net.nosial.socialbox.server.methods.settings.SettingsUpdateInformationField;
import net.nosial.socialbox.server.methods.settings.SettingsUpdateInformationPrivacy;
import net.nosial.socialbox.server.methods.settings.SettingsUpdatePassword;
import net.nosial.socialbox.server.methods.notifications.NotificationsListMuted;
import net.nosial.socialbox.server.methods.notifications.NotificationsMute;
import net.nosial.socialbox.server.methods.spaces.SpacesCreate;
import net.nosial.socialbox.server.methods.spaces.SpacesGetRecords;
import net.nosial.socialbox.server.methods.spaces.SpacesGetStandings;
import net.nosial.socialbox.server.methods.spaces.SpacesDeleteRecords;
import net.nosial.socialbox.server.methods.spaces.SpacesPutRecords;
import net.nosial.socialbox.server.methods.spaces.SpacesRekey;
import net.nosial.socialbox.server.methods.spaces.SpacesSetOwnerKey;
import net.nosial.socialbox.server.methods.sync.SyncGetKeyBox;
import net.nosial.socialbox.server.methods.sync.SyncGet;
import net.nosial.socialbox.server.methods.sync.SyncList;
import net.nosial.socialbox.server.methods.sync.SyncPut;
import net.nosial.socialbox.server.methods.verification.VerificationAuthenticateOtp;
import net.nosial.socialbox.server.methods.verification.VerificationAuthenticatePassword;
import net.nosial.socialbox.server.methods.verification.VerificationSolveProofOfWork;
import net.nosial.socialbox.server.objects.SessionRow;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public enum ServerMethod
{
    PING(Ping.class),
    SERVER_GET_INFO(ServerGetInfo.class),
    SESSIONS_LIST_METHODS(SessionsListMethods.class),
    ACCOUNTS_GET_SELF(AccountsGetSelf.class),
    SESSIONS_GET_STATE(SessionsGetState.class),
    SESSIONS_CLOSE(SessionsClose.class),
    SESSIONS_REFILL(SessionsRefill.class),
    SESSIONS_SET_PUSH(SessionsSetPush.class),
    REPORTS_CREATE(ReportsCreate.class),
    PEERS_RESOLVE(PeersResolve.class),
    PEERS_RESOLVE_MANY(PeersResolveMany.class),
    ACCOUNTS_GET_LOG(AccountsGetLog.class),
    TRANSPARENCY_GET_PROOF(TransparencyGetProof.class),
    TRANSPARENCY_GET_CONSISTENCY(TransparencyGetConsistency.class),
    SIGNATURES_VERIFY(SignaturesVerify.class),
    ACCOUNTS_GET_STANDING(AccountsGetStanding.class),
    DOCUMENTS_GET_TERMS_OF_SERVICE(DocumentsGetTermsOfService.class),
    DOCUMENTS_GET_PRIVACY_POLICY(DocumentsGetPrivacyPolicy.class),
    DOCUMENTS_GET_COMMUNITY_GUIDELINES(DocumentsGetCommunityGuidelines.class),
    DOCUMENTS_ACCEPT_TERMS_OF_SERVICE(DocumentsAcceptTermsOfService.class),
    DOCUMENTS_ACCEPT_PRIVACY_POLICY(DocumentsAcceptPrivacyPolicy.class),
    DOCUMENTS_ACCEPT_COMMUNITY_GUIDELINES(DocumentsAcceptCommunityGuidelines.class),
    SETTINGS_ADD_INFORMATION_FIELD(SettingsAddInformationField.class),
    SETTINGS_UPDATE_INFORMATION_FIELD(SettingsUpdateInformationField.class),
    SETTINGS_UPDATE_INFORMATION_PRIVACY(SettingsUpdateInformationPrivacy.class),
    SETTINGS_DELETE_INFORMATION_FIELD(SettingsDeleteInformationField.class),
    SETTINGS_GET_INFORMATION_FIELD(SettingsGetInformationField.class),
    SETTINGS_LIST_INFORMATION_FIELDS(SettingsListInformationFields.class),
    SETTINGS_CHECK_INFORMATION_FIELD(SettingsCheckInformationField.class),
    SETTINGS_SET_PICTURE(SettingsSetPicture.class),
    SETTINGS_DELETE_PICTURE(SettingsDeletePicture.class),
    PICTURES_GET(PicturesGet.class),
    SETTINGS_ERASE_ACCOUNT(SettingsEraseAccount.class),
    SETTINGS_CANCEL_ERASE(SettingsCancelErase.class),
    SETTINGS_GET_ERASE(SettingsGetErase.class),
    VERIFICATION_ANSWER_INVITATION(VerificationAnswerInvitation.class),
    INVITATIONS_CREATE(InvitationsCreate.class),
    INVITATIONS_LIST(InvitationsList.class),
    INVITATIONS_DELETE(InvitationsDelete.class),
    VERIFICATION_ANSWER_CHALLENGE(VerificationAnswerChallenge.class),
    SETTINGS_SET_PASSWORD(SettingsSetPassword.class),
    SETTINGS_UPDATE_PASSWORD(SettingsUpdatePassword.class),
    SETTINGS_DELETE_PASSWORD(SettingsDeletePassword.class),
    SETTINGS_SET_OTP(SettingsSetOtp.class),
    SETTINGS_DELETE_OTP(SettingsDeleteOtp.class),
    ACCOUNTS_APPEND_LOG(AccountsAppendLog.class),
    ACCOUNTS_IMPORT_LOG(AccountsImportLog.class),
    SETTINGS_GET_REACH(SettingsGetReach.class),
    SETTINGS_SET_REACH(SettingsSetReach.class),
    BLOCKS_PUT(BlocksPut.class),
    BLOCKS_LIST(BlocksList.class),
    GRANTS_REVOKE(GrantsRevoke.class),
    GRANTS_LIST(GrantsList.class),
    RELATIONSHIPS_CHECK(RelationshipsCheck.class),
    SETTINGS_LIST_SESSIONS(SettingsListSessions.class),
    VERIFICATION_AUTHENTICATE_PASSWORD(VerificationAuthenticatePassword.class),
    VERIFICATION_AUTHENTICATE_OTP(VerificationAuthenticateOtp.class),
    VERIFICATION_SOLVE_PROOF_OF_WORK(VerificationSolveProofOfWork.class),
    SYNC_PUT(SyncPut.class),
    SYNC_GET(SyncGet.class),
    SYNC_LIST(SyncList.class),
    SYNC_GET_KEY_BOX(SyncGetKeyBox.class),
    NOTIFICATIONS_MUTE(NotificationsMute.class),
    NOTIFICATIONS_LIST_MUTED(NotificationsListMuted.class),
    SPACES_CREATE(SpacesCreate.class),
    SPACES_PUT_RECORDS(SpacesPutRecords.class),
    SPACES_GET_RECORDS(SpacesGetRecords.class),
    SPACES_REKEY(SpacesRekey.class),
    SPACES_DELETE_RECORDS(SpacesDeleteRecords.class),
    SPACES_SET_OWNER_KEY(SpacesSetOwnerKey.class),
    SPACES_SET_POLICY(SpacesSetPolicy.class),
    SPACES_GET_USAGE(SpacesGetUsage.class),
    SPACES_DELETE(SpacesDelete.class),
    SPACES_GET_STANDINGS(SpacesGetStandings.class),
    ACCOUNTS_GET_USAGE(AccountsGetUsage.class),
    ACCOUNTS_REQUEST_CLEANUP(AccountsRequestCleanup.class),
    UPDATES_POLL(UpdatesPoll.class),
    UPDATES_SET(UpdatesSet.class),
    UPDATES_SUBSCRIBE(UpdatesSubscribe.class),
    UPDATES_UNSUBSCRIBE(UpdatesUnsubscribe.class),
    FILES_CREATE(FilesCreate.class),
    FILES_REHOST(FilesRehost.class),
    FILES_GET_UPLOAD(FilesGetUpload.class),
    FILES_COMPLETE(FilesComplete.class),
    FILES_OPEN(FilesOpen.class),
    FILES_GET_INFO(FilesGetInfo.class),
    FILES_DELETE(FilesDelete.class),
    FILES_LIST(FilesList.class),
    FILES_GRANT(FilesGrant.class),
    FILES_REVOKE(FilesRevoke.class),
    FILES_LIST_GRANTS(FilesListGrants.class),
    INBOX_SEND(InboxSend.class),
    INBOX_DELIVER(InboxDeliver.class),
    INBOX_REQUEST(InboxRequest.class),
    INBOX_DISMISS_ALERTS(InboxDismissAlerts.class),
    INBOX_LIST(InboxList.class),
    INBOX_GET(InboxGet.class),
    INBOX_DELETE(InboxDelete.class),
    INBOX_ACK(InboxAck.class),
    INBOX_LIST_DELIVERIES(InboxListDeliveries.class),
    INBOX_GET_SETTINGS(InboxGetSettings.class),
    INBOX_SET_SETTINGS(InboxSetSettings.class),
    BOARDS_RESOLVE(BoardsResolve.class),
    BOARDS_GET_LOG(BoardsGetLog.class),
    BOARDS_LIST_POSTS(BoardsListPosts.class),
    BOARDS_LIST_COMMENTS(BoardsListComments.class),
    BOARDS_GET_ITEMS(BoardsGetItems.class),
    BOARDS_GET_MY_VOTES(BoardsGetMyVotes.class),
    BOARDS_LIST_DIRECTORY(BoardsListDirectory.class),
    BOARDS_LIST_CHANGES(BoardsListChanges.class),
    BOARDS_CREATE(BoardsCreate.class),
    BOARDS_APPEND(BoardsAppend.class),
    BOARDS_SEND(BoardsSend.class),
    BOARDS_VOTE(BoardsVote.class),
    BOARDS_LIST_FILES(BoardsListFiles.class),
    CHATS_CREATE(ChatsCreate.class),
    CHATS_APPEND(ChatsAppend.class),
    CHATS_JOIN(ChatsJoin.class),
    CHATS_LEAVE(ChatsLeave.class),
    CHATS_SEND(ChatsSend.class),
    CHATS_LIST_HISTORY(ChatsListHistory.class),
    CHATS_GET_MESSAGES(ChatsGetMessages.class),
    CHATS_LIST_CHANGES(ChatsListChanges.class),
    CHATS_RESOLVE(ChatsResolve.class),
    CHATS_GET_LOG(ChatsGetLog.class),
    CHATS_LIST_DIRECTORY(ChatsListDirectory.class),
    CHATS_LIST_MEMBERS(ChatsListMembers.class),
    CHATS_LIST_FILES(ChatsListFiles.class),
    CHATS_SIGNAL(ChatsSignal.class),
    CHATS_REQUEST_JOIN(ChatsRequestJoin.class),
    CHATS_LIST_REQUESTS(ChatsListRequests.class),
    CHATS_DELETE_REQUEST(ChatsDeleteRequest.class),
    CHATS_OPEN_DIRECT(ChatsOpenDirect.class),
    CHATS_CLOSE_DIRECT(ChatsCloseDirect.class),
    CHATS_LIST_DIRECT(ChatsListDirect.class),
    CHATS_SEND_DIRECT(ChatsSendDirect.class),
    CHATS_DELIVER(ChatsDeliver.class),
    CHATS_DELIVER_SIGNAL(ChatsDeliverSignal.class),
    CHATS_ADMIT_DIRECT(ChatsAdmitDirect.class),
    CHATS_ACK(ChatsAck.class),
    PROXY_OPEN(ProxyOpen.class),
    BOTS_CREATE(BotsCreate.class),
    BOTS_LIST(BotsList.class),
    BOTS_GET(BotsGet.class),
    BOTS_UPDATE(BotsUpdate.class),
    BOTS_SET_COMMANDS(BotsSetCommands.class),
    BOTS_ISSUE_KEY(BotsIssueKey.class),
    BOTS_REVOKE_KEY(BotsRevokeKey.class),
    BOTS_PRESS(BotsPress.class),
    BOTS_DELETE(BotsDelete.class),
    MANAGEMENT_GET_SERVER(ManagementGetServer.class),
    MANAGEMENT_LIST_ACCOUNTS(ManagementListAccounts.class),
    MANAGEMENT_GET_ACCOUNT(ManagementGetAccount.class),
    MANAGEMENT_LIST_SESSIONS(ManagementListSessions.class),
    MANAGEMENT_CLOSE_SESSIONS(ManagementCloseSessions.class),
    MANAGEMENT_SET_ACCOUNT_STATUS(ManagementSetAccountStatus.class),
    MANAGEMENT_DELETE_ACCOUNT(ManagementDeleteAccount.class),
    MANAGEMENT_SET_VERIFIED(ManagementSetVerified.class),
    MANAGEMENT_DELETE_INFORMATION_FIELD(ManagementDeleteInformationField.class),
    MANAGEMENT_DELETE_PICTURE(ManagementDeletePicture.class),
    MANAGEMENT_TRANSFER_BOT(ManagementTransferBot.class),
    MANAGEMENT_LIST_SPACES(ManagementListSpaces.class),
    MANAGEMENT_WITHHOLD_SPACE(ManagementWithholdSpace.class),
    MANAGEMENT_WITHHOLD_ITEM(ManagementWithholdItem.class),
    MANAGEMENT_LIST_REPORTS(ManagementListReports.class),
    MANAGEMENT_GET_REPORTS(ManagementGetReports.class),
    MANAGEMENT_DELETE_REPORTS(ManagementDeleteReports.class),
    MANAGEMENT_LIST_LOG(ManagementListLog.class),
    MANAGEMENT_BLOCK(ManagementBlock.class),
    MANAGEMENT_UNBLOCK(ManagementUnblock.class),
    MANAGEMENT_LIST_BLOCKS(ManagementListBlocks.class),
    P2P_SIGNAL(P2pSignal.class),
    P2P_DELIVER_SIGNALS(P2pDeliverSignals.class),
    P2P_GET_CALL(P2pGetCall.class),
    P2P_GET_ICE_SERVERS(P2pGetIceServers.class);

    private static final Map<String, ServerMethod> BY_NAME = new HashMap<>();

    static
    {
        for(ServerMethod method : values())
        {
            BY_NAME.put(method.getName(), method);
        }
    }

    private final MethodInterface<?, ?> implementation;
    private final Class<Record> parameterType;
    private final RpcMethod declaration;
    private final Set<TransportType> transports;
    private final RateLimit[] rateLimits;
    private final RateClass rateClass;

    /**
     * Registers an implementation.
     *
     * @param implementationClass The implementation class.
     */
    @SuppressWarnings("unchecked")
    ServerMethod(Class<? extends MethodInterface<?, ?>> implementationClass)
    {
        this.declaration = implementationClass.getAnnotation(RpcMethod.class);
        if(this.declaration == null)
        {
            throw new IllegalStateException(implementationClass.getName() + " is not annotated with @RpcMethod");
        }

        try
        {
            this.implementation = implementationClass.getDeclaredConstructor().newInstance();
        }
        catch(ReflectiveOperationException e)
        {
            throw new IllegalStateException("Cannot instantiate " + implementationClass.getName(), e);
        }

        this.parameterType = (Class<Record>) resolveParameterType(implementationClass);
        Class<? extends Record> contract = RpcMethods.parameterClass(this.declaration.value());
        if(this.parameterType != contract)
        {
            throw new IllegalStateException(implementationClass.getName() + " takes " + this.parameterType.getName() +
                    ", but the parameter record of " + this.declaration.value() + " is " + contract.getName());
        }

        this.transports = toSet(TransportType.class, this.declaration.transports());
        this.rateLimits = implementationClass.getAnnotationsByType(RateLimit.class);
        this.rateClass = RateClass.of(this.getName(), false);
    }

    /**
     * Takes one call from each of the method's rate limits.
     *
     * @param context The request context.
     * @throws SocialboxException With RATE_LIMITED if a limit is exhausted.
     */
    public void acquireRateLimits(RequestContext context)
    {
        if(this.declaration.value() != StandardMethod.SESSIONS_REFILL)
        {
            RateLimiter.acquireClass(this.getName(), this.rateClass, context);
        }

        if(this.rateLimits.length > 0)
        {
            RateLimiter.acquire(this.getName(), this.rateLimits, context);
        }
    }

    /**
     * Returns the implementation of a standard method.
     *
     * @param method The method.
     * @return The implementation, or null if its function set is disabled.
     */
    public static ServerMethod of(StandardMethod method)
    {
        return fromMethodName(method.getName());
    }

    /**
     * Returns the implementation of a method name.
     *
     * @param methodName The RPC method name.
     * @return The method, or null if unknown.
     */
    public static ServerMethod fromMethodName(String methodName)
    {
        ServerMethod method = BY_NAME.get(methodName);
        return method == null || !method.isEnabled() ? null : method;
    }

    /**
     * Returns whether the function set the method belongs to is enabled on this server. Methods of function sets this server does not run
     * are unknown to the dispatcher.
     *
     * @return True if enabled.
     */
    public boolean isEnabled()
    {
        CapabilitiesConfiguration capabilities = Configuration.getCapabilitiesConfiguration();
        if(!capabilities.isEnabled(this.getFunctionSet()))
        {
            return false;
        }

        FunctionSet[] requires = this.declaration.requires();
        return requires.length == 0 || Arrays.stream(requires).anyMatch(capabilities::isEnabled);
    }

    /**
     * Returns the function set the method belongs to.
     *
     * @return The function set.
     */
    public FunctionSet getFunctionSet()
    {
        return this.declaration.value().getFunctionSet();
    }

    /**
     * Returns the standard method implemented.
     *
     * @return The standard method.
     */
    public StandardMethod getStandardMethod()
    {
        return this.declaration.value();
    }

    /**
     * Returns the simple name of the implementing class.
     *
     * @return The class name.
     */
    public String getImplementationName()
    {
        return this.implementation.getClass().getSimpleName();
    }

    /**
     * Returns the RPC method name.
     *
     * @return The method name.
     */
    public String getName()
    {
        return this.declaration.value().getName();
    }

    /**
     * Returns the transports the method is available on.
     *
     * @return The transports.
     */
    public Set<TransportType> getTransports()
    {
        return this.transports;
    }

    /**
     * Returns whether the session's identity may call the method. Every session may call methods without
     * authentication, otherwise local accounts may, and sessions of other domains when the method is external.
     * Management methods are open only to this server's administrators, and its operator has no account of its own.
     *
     * @param session The session.
     * @return True if allowed.
     */
    public boolean allowsSession(SessionRow session)
    {
        if(this.getFunctionSet() == FunctionSet.MANAGEMENT)
        {
            // Only this server's own administrators, never another domain's session, whatever the declaration says
            return Administrators.isAdministrator(session);
        }

        if(session.isHost() && ServerIdentity.isLocal(session.getAddress()))
        {
            return Administrators.isOperator(session) && (!this.declaration.requireAuthentication() || this.declaration.operator());
        }

        if(this.declaration.hostOnly())
        {
            return session.isHost();
        }

        if(!this.declaration.requireAuthentication())
        {
            return true;
        }

        return session.getAccountUuid() != null || (this.declaration.external() && session.isExternal());
    }

    /**
     * Returns whether the method is available on a transport.
     *
     * @param transport The transport.
     * @return True if available.
     */
    public boolean allowsTransport(TransportType transport)
    {
        return this.transports.contains(transport);
    }

    /**
     * Returns whether the session's authentication state allows the method.
     *
     * @param session The session.
     * @return True if allowed.
     */
    public boolean allowsState(SessionRow session)
    {
        if(session.hasFlag(SessionFlag.VER_INVITATION))
        {
            return !this.declaration.requireAuthentication() || this.getStandardMethod() == StandardMethod.VERIFICATION_ANSWER_INVITATION;
        }

        if(session.hasFlag(SessionFlag.LOG_IMPORT))
        {
            return !this.declaration.requireAuthentication() || this.getStandardMethod() == StandardMethod.ACCOUNTS_IMPORT_LOG;
        }

        return !this.declaration.requireAuthentication() || session.isAuthenticated() || session.hasAnyFlag(this.declaration.allowedFlags());
    }

    /**
     * Executes the method.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return The result.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Object execute(RequestContext context, Record parameters)
    {
        return ((MethodInterface) this.implementation).execute(context, (Record & MethodParametersInterface) parameters);
    }

    /**
     * Finds the parameter record type of an implementation.
     *
     * @param implementationClass The implementation class.
     * @return The parameter record type.
     */
    private static Class<?> resolveParameterType(Class<?> implementationClass)
    {
        for(Type type : implementationClass.getGenericInterfaces())
        {
            if(type instanceof ParameterizedType parameterized && parameterized.getRawType() == MethodInterface.class &&
                    parameterized.getActualTypeArguments()[0] instanceof Class<?> parameterClass)
            {
                return parameterClass;
            }
        }

        throw new IllegalStateException(implementationClass.getName() + " must implement MethodInterface with a parameter record");
    }

    /**
     * Copies an array into an enum set.
     *
     * @param type The enum type.
     * @param values The values.
     * @param <E> The enum type.
     * @return The set.
     */
    private static <E extends Enum<E>> Set<E> toSet(Class<E> type, E[] values)
    {
        Set<E> set = EnumSet.noneOf(type);
        set.addAll(Arrays.asList(values));
        return Set.copyOf(set);
    }
}
