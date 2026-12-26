package net.nosial.socialbox.server.enums;

import net.nosial.socialbox.server.methods.management.ManagementAnnounce;
import net.nosial.socialbox.server.methods.management.ManagementAcceptHostKeys;
import net.nosial.socialbox.server.methods.management.ManagementGetHostKeys;
import net.nosial.socialbox.server.methods.management.ManagementGetStatus;
import net.nosial.socialbox.server.methods.management.ManagementDeleteFactors;
import net.nosial.socialbox.server.methods.management.ManagementDeleteInvitation;
import net.nosial.socialbox.server.methods.management.ManagementListInvitations;
import net.nosial.socialbox.server.methods.management.ManagementSetRegistration;
import net.nosial.socialbox.server.methods.management.ManagementListAdministrators;
import net.nosial.socialbox.server.methods.management.ManagementDemote;
import net.nosial.socialbox.server.methods.management.ManagementPromote;
import net.nosial.socialbox.server.methods.invitations.InvitationsGetAllowance;
import java.util.stream.Stream;
import java.util.Map;
import java.util.List;
import java.util.EnumMap;
import net.nosial.socialbox.server.classes.rpc.MethodDefinition;
import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.server.methods.transparency.TransparencyGetHead;
import net.nosial.socialbox.enums.StandardMethod;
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
import net.nosial.socialbox.server.methods.management.ManagementListLog;
import net.nosial.socialbox.server.methods.bots.BotsCreate;
import net.nosial.socialbox.server.methods.bots.BotsDelete;
import net.nosial.socialbox.server.methods.bots.BotsGet;
import net.nosial.socialbox.server.methods.bots.BotsPress;
import net.nosial.socialbox.server.methods.bots.BotsPutPicture;
import net.nosial.socialbox.server.methods.bots.BotsSetRequirements;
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
import net.nosial.socialbox.server.methods.relationships.RelationshipsImport;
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
import net.nosial.socialbox.server.methods.provisioning.ProvisioningGet;
import net.nosial.socialbox.server.methods.provisioning.ProvisioningPut;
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
import net.nosial.socialbox.server.methods.inbox.InboxSendAlert;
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
import net.nosial.socialbox.server.methods.spaces.SpacesGetKeys;
import net.nosial.socialbox.server.methods.spaces.SpacesPutKeys;
import net.nosial.socialbox.server.methods.spaces.SpacesRekey;
import net.nosial.socialbox.server.methods.spaces.SpacesSetOwnerKey;
import net.nosial.socialbox.server.methods.sync.SyncGetKeyBox;
import net.nosial.socialbox.server.methods.sync.SyncGet;
import net.nosial.socialbox.server.methods.sync.SyncList;
import net.nosial.socialbox.server.methods.sync.SyncPut;
import net.nosial.socialbox.server.methods.verification.VerificationAuthenticateOtp;
import net.nosial.socialbox.server.methods.verification.VerificationAuthenticatePassword;
import net.nosial.socialbox.server.methods.verification.VerificationSolveProofOfWork;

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
    PEERS_RESOLVE(PeersResolve.class),
    PEERS_RESOLVE_MANY(PeersResolveMany.class),
    ACCOUNTS_GET_LOG(AccountsGetLog.class),
    TRANSPARENCY_GET_PROOF(TransparencyGetProof.class),
    TRANSPARENCY_GET_CONSISTENCY(TransparencyGetConsistency.class),
    TRANSPARENCY_GET_HEAD(TransparencyGetHead.class),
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
    INVITATIONS_GET_ALLOWANCE(InvitationsGetAllowance.class),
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
    RELATIONSHIPS_IMPORT(RelationshipsImport.class),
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
    SPACES_PUT_KEYS(SpacesPutKeys.class),
    SPACES_GET_KEYS(SpacesGetKeys.class),
    SPACES_REKEY(SpacesRekey.class),
    SPACES_DELETE_RECORDS(SpacesDeleteRecords.class),
    SPACES_SET_OWNER_KEY(SpacesSetOwnerKey.class),
    SPACES_SET_POLICY(SpacesSetPolicy.class),
    SPACES_GET_USAGE(SpacesGetUsage.class),
    SPACES_DELETE(SpacesDelete.class),
    SPACES_GET_STANDINGS(SpacesGetStandings.class),
    ACCOUNTS_GET_USAGE(AccountsGetUsage.class),
    ACCOUNTS_REQUEST_CLEANUP(AccountsRequestCleanup.class),
    PROVISIONING_PUT(ProvisioningPut.class),
    PROVISIONING_GET(ProvisioningGet.class),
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
    INBOX_SEND_ALERT(InboxSendAlert.class),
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
    BOTS_SET_REQUIREMENTS(BotsSetRequirements.class),
    BOTS_PUT_PICTURE(BotsPutPicture.class),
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
    MANAGEMENT_LIST_LOG(ManagementListLog.class),
    MANAGEMENT_BLOCK(ManagementBlock.class),
    MANAGEMENT_UNBLOCK(ManagementUnblock.class),
    MANAGEMENT_LIST_BLOCKS(ManagementListBlocks.class),
    MANAGEMENT_PROMOTE(ManagementPromote.class),
    MANAGEMENT_DEMOTE(ManagementDemote.class),
    MANAGEMENT_LIST_ADMINISTRATORS(ManagementListAdministrators.class),
    MANAGEMENT_SET_REGISTRATION(ManagementSetRegistration.class),
    MANAGEMENT_LIST_INVITATIONS(ManagementListInvitations.class),
    MANAGEMENT_DELETE_INVITATION(ManagementDeleteInvitation.class),
    MANAGEMENT_DELETE_FACTORS(ManagementDeleteFactors.class),
    MANAGEMENT_GET_STATUS(ManagementGetStatus.class),
    MANAGEMENT_GET_HOST_KEYS(ManagementGetHostKeys.class),
    MANAGEMENT_ACCEPT_HOST_KEYS(ManagementAcceptHostKeys.class),
    MANAGEMENT_ANNOUNCE(ManagementAnnounce.class),
    P2P_SIGNAL(P2pSignal.class),
    P2P_DELIVER_SIGNALS(P2pDeliverSignals.class),
    P2P_GET_CALL(P2pGetCall.class),
    P2P_GET_ICE_SERVERS(P2pGetIceServers.class);

    private static final Map<StandardMethod, MethodDefinition> DEFINITIONS = new EnumMap<>(StandardMethod.class);

    static
    {
        for(ServerMethod method : values())
        {
            DEFINITIONS.put(method.definition.getStandardMethod(), method.definition);
        }
    }

    private final MethodDefinition definition;

    /**
     * Registers an implementation.
     *
     * @param implementationClass The implementation class.
     */
    ServerMethod(Class<? extends MethodInterface<?, ?>> implementationClass)
    {
        try
        {
            this.definition = new MethodDefinition(implementationClass.getDeclaredConstructor().newInstance());
        }
        catch(ReflectiveOperationException e)
        {
            throw new IllegalStateException("Cannot instantiate " + implementationClass.getName(), e);
        }
    }

    /**
     * Returns the implementation and what it declares.
     *
     * @return The definition.
     */
    public MethodDefinition getDefinition()
    {
        return this.definition;
    }

    /**
     * Returns the implementation of a standard method, the server's own or one a plugin provides.
     *
     * @param method The method.
     * @return The definition, or null if nothing implements the method or its function set is disabled.
     */
    public static MethodDefinition of(StandardMethod method)
    {
        MethodDefinition definition = DEFINITIONS.get(method);
        if(definition == null)
        {
            definition = Plugins.getMethod(method);
        }

        return definition == null || !definition.isEnabled() ? null : definition;
    }

    /**
     * Returns whether the server itself implements a standard method.
     *
     * @param method The method.
     * @return True if it does, whether enabled or not.
     */
    public static boolean isImplemented(StandardMethod method)
    {
        return DEFINITIONS.containsKey(method);
    }

    /**
     * Returns every implementation, the server's own and then those plugins provide.
     *
     * @return The definitions, of disabled function sets too.
     */
    public static List<MethodDefinition> definitions()
    {
        return Stream.concat(DEFINITIONS.values().stream(), Plugins.getMethods().stream()).toList();
    }
}
