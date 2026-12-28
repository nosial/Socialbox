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

package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum StandardMethod implements NamedEnumInterface
{
    /**
     * Checks that the server is reachable.
     */
    PING("ping"),

    /**
     * Returns the signed server information.
     */
    SERVER_GET_INFO("serverGetInfo"),

    /**
     * Lists the methods the session may call on the current transport.
     */
    SESSIONS_LIST_METHODS("sessionsListMethods"),

    /**
     * Returns the session's own peer with every information field.
     */
    ACCOUNTS_GET_SELF("accountsGetSelf"),

    /**
     * Returns the session state, flags and pending challenges.
     */
    SESSIONS_GET_STATE("sessionsGetState"),

    /**
     * Closes the session.
     */
    SESSIONS_CLOSE("sessionsClose"),

    /**
     * Resolves a local or remote peer and the information fields visible to the caller.
     */
    PEERS_RESOLVE("peersResolve"),

    /**
     * Resolves many peers in one call.
     */
    PEERS_RESOLVE_MANY("peersResolveMany"),

    /**
     * Returns a peer's account log, asking the peer's home server when remote.
     */
    ACCOUNTS_GET_LOG("accountsGetLog"),

    /**
     * Returns where a local account stands in this domain's transparency log, with its proofs.
     */
    TRANSPARENCY_GET_PROOF("transparencyGetProof"),

    /**
     * Returns the proof that this domain's transparency history of one size is a prefix of a larger one.
     */
    TRANSPARENCY_GET_CONSISTENCY("transparencyGetConsistency"),

    /**
     * Verifies a content signature made by one of a peer's sessions.
     */
    SIGNATURES_VERIFY("signaturesVerify"),

    /**
     * Returns a standing statement for a local account, signed by the host key.
     */
    ACCOUNTS_GET_STANDING("accountsGetStanding"),

    /**
     * Appends a signed entry to the account's blinded block list.
     */
    BLOCKS_PUT("blocksPut"),

    /**
     * Returns the account's own block list after a position, with the key its tags are made under.
     */
    BLOCKS_LIST("blocksList"),

    /**
     * Appends a signed revocation to the account's grant revocation list.
     */
    GRANTS_REVOKE("grantsRevoke"),

    /**
     * Returns the account's own grant revocation list after a position.
     */
    GRANTS_LIST("grantsList"),

    /**
     * Checks a trust grant of one of this server's accounts: signed by an active session and not revoked.
     */
    RELATIONSHIPS_CHECK("relationshipsCheck"),

    /**
     * Returns the terms of service.
     */
    DOCUMENTS_GET_TERMS_OF_SERVICE("documentsGetTermsOfService"),

    /**
     * Returns the privacy policy.
     */
    DOCUMENTS_GET_PRIVACY_POLICY("documentsGetPrivacyPolicy"),

    /**
     * Returns the community guidelines.
     */
    DOCUMENTS_GET_COMMUNITY_GUIDELINES("documentsGetCommunityGuidelines"),

    /**
     * Accepts the terms of service.
     */
    DOCUMENTS_ACCEPT_TERMS_OF_SERVICE("documentsAcceptTermsOfService"),

    /**
     * Accepts the privacy policy.
     */
    DOCUMENTS_ACCEPT_PRIVACY_POLICY("documentsAcceptPrivacyPolicy"),

    /**
     * Accepts the community guidelines.
     */
    DOCUMENTS_ACCEPT_COMMUNITY_GUIDELINES("documentsAcceptCommunityGuidelines"),

    /**
     * Adds an information field to the profile.
     */
    SETTINGS_ADD_INFORMATION_FIELD("settingsAddInformationField"),

    /**
     * Updates the value of an information field.
     */
    SETTINGS_UPDATE_INFORMATION_FIELD("settingsUpdateInformationField"),

    /**
     * Updates the privacy of an information field.
     */
    SETTINGS_UPDATE_INFORMATION_PRIVACY("settingsUpdateInformationPrivacy"),

    /**
     * Deletes an information field.
     */
    SETTINGS_DELETE_INFORMATION_FIELD("settingsDeleteInformationField"),

    /**
     * Sets the account's display picture.
     */
    SETTINGS_SET_PICTURE("settingsSetPicture"),

    /**
     * Removes the account's display picture.
     */
    SETTINGS_DELETE_PICTURE("settingsDeletePicture"),

    /**
     * Returns one information field.
     */
    SETTINGS_GET_INFORMATION_FIELD("settingsGetInformationField"),

    /**
     * Returns every information field.
     */
    SETTINGS_LIST_INFORMATION_FIELDS("settingsListInformationFields"),

    /**
     * Returns whether an information field is set.
     */
    SETTINGS_CHECK_INFORMATION_FIELD("settingsCheckInformationField"),

    /**
     * Sets the password second factor.
     */
    SETTINGS_SET_PASSWORD("settingsSetPassword"),

    /**
     * Changes the password second factor.
     */
    SETTINGS_UPDATE_PASSWORD("settingsUpdatePassword"),

    /**
     * Removes the password second factor.
     */
    SETTINGS_DELETE_PASSWORD("settingsDeletePassword"),

    /**
     * Sets up the one-time password second factor.
     */
    SETTINGS_SET_OTP("settingsSetOtp"),

    /**
     * Removes the one-time password second factor.
     */
    SETTINGS_DELETE_OTP("settingsDeleteOtp"),

    /**
     * Appends entries signed by the account key to the account log: adding and revoking sessions, publishing the
     * encryption key, rotating the account key.
     */
    ACCOUNTS_APPEND_LOG("accountsAppendLog"),

    /**
     * Lists the account's sessions as its account log describes them.
     */
    SETTINGS_LIST_SESSIONS("settingsListSessions"),

    /**
     * Answers the password challenge.
     */
    VERIFICATION_AUTHENTICATE_PASSWORD("verificationAuthenticatePassword"),

    /**
     * Answers the one-time password challenge.
     */
    VERIFICATION_AUTHENTICATE_OTP("verificationAuthenticateOtp"),

    /**
     * Answers the proof-of-work challenge.
     */
    VERIFICATION_SOLVE_PROOF_OF_WORK("verificationSolveProofOfWork"),

    /**
     * Applies sealed sync record writes atomically.
     */
    SYNC_PUT("syncPut"),

    /**
     * Returns sync records by id.
     */
    SYNC_GET("syncGet"),

    /**
     * Lists sync records changed after a cursor.
     */
    SYNC_LIST("syncList"),

    /**
     * Returns the newest key box sealed to the calling session or to the account kex key.
     */
    SYNC_GET_KEY_BOX("syncGetKeyBox"),

    /**
     * Unsubscribes the caller from notification threads this server sends (or subscribes again).
     */
    NOTIFICATIONS_MUTE("notificationsMute"),

    /**
     * Returns which of the given notification threads of this server the caller unsubscribed from.
     */
    NOTIFICATIONS_LIST_MUTED("notificationsListMuted"),

    /**
     * Creates a private space from its nonce and first keys (anonymous, with an administrator proof).
     */
    SPACES_CREATE("spacesCreate"),

    /**
     * Appends sealed records to a private space, with a member access proof.
     */
    SPACES_PUT_RECORDS("spacesPutRecords"),

    /**
     * Returns a private space's sealed records after a cursor, with a member access proof.
     */
    SPACES_GET_RECORDS("spacesGetRecords"),

    /**
     * Stores the key slots of a private space's next epoch, with an administrator or owner proof.
     */
    SPACES_PUT_KEYS("spacesPutKeys"),

    /**
     * Returns the key slots a member finds its secrets of the next epoch in, with a proof of the epoch it holds.
     */
    SPACES_GET_KEYS("spacesGetKeys"),

    /**
     * Moves a private space to new keys and stores the log entry that names them, with an administrator or owner proof.
     */
    SPACES_REKEY("spacesRekey"),

    /**
     * Deletes sealed records of a private space, with an administrator or owner proof.
     */
    SPACES_DELETE_RECORDS("spacesDeleteRecords"),

    /**
     * Replaces a private space's owner key, proving the current one.
     */
    SPACES_SET_OWNER_KEY("spacesSetOwnerKey"),

    /**
     * Sets a private space's Auto Cleanup (administrator or owner proof): content records older than it are removed.
     */
    SPACES_SET_POLICY("spacesSetPolicy"),

    /**
     * Reports a private space's usage to its administrators and owner (with a proof).
     */
    SPACES_GET_USAGE("spacesGetUsage"),

    /**
     * Deletes a private space for its owner (owner proof): it takes nothing more, and its content is removed.
     */
    SPACES_DELETE("spacesDelete"),

    /**
     * Reports quota usage: the account's stores and files, and the spaces of the server it owns.
     */
    ACCOUNTS_GET_USAGE("accountsGetUsage"),

    /**
     * Frees what the account's own server no longer holds for any of its active devices (scopes of
     * {@link CleanupScope}) and reports what was freed with the usage afterwards.
     */
    ACCOUNTS_REQUEST_CLEANUP("accountsRequestCleanup"),

    /**
     * Reads update streams after positions in one call (the account's journal, mailbox, sync store and direct chat
     * relay, and spaces of the server), answering at once.
     */
    UPDATES_POLL("updatesPoll"),

    /**
     * Chooses the update streams and event types the session follows by default and is pushed.
     */
    UPDATES_SET("updatesSet"),

    /**
     * Pushes update streams to the session's update listener, replaying what came after given positions first.
     */
    UPDATES_SUBSCRIBE("updatesSubscribe"),

    /**
     * Stops pushing update streams to the session.
     */
    UPDATES_UNSUBSCRIBE("updatesUnsubscribe"),

    /**
     * Refills the session's spent call budgets with a proof of work.
     */
    SESSIONS_REFILL("sessionsRefill"),

    /**
     * Sets or clears the endpoint that wakes the session while it does not listen.
     */
    SESSIONS_SET_PUSH("sessionsSetPush"),

    /**
     * Takes in the whole log of an account moving to this server, whose last {@code move} names the session's address.
     */
    ACCOUNTS_IMPORT_LOG("accountsImportLog"),

    /**
     * Returns whether the account can be found by anyone, and the key its reach passes are checked with.
     */
    SETTINGS_GET_REACH("settingsGetReach"),

    /**
     * Sets whether the account can be found by anyone, or replaces its reach key, which ends every pass made with the
     * old one.
     */
    SETTINGS_SET_REACH("settingsSetReach"),

    /**
     * Returns a display picture's bytes.
     */
    PICTURES_GET("picturesGet"),

    /**
     * Schedules the erasure of the account and everything this server holds of it, after the grace period. Needs the
     * account key's approval, the account's second factors and a session at least {@code erase_session_age} old.
     */
    SETTINGS_ERASE_ACCOUNT("settingsEraseAccount"),

    /**
     * Cancels the account's scheduled erasure. Any session of the account may.
     */
    SETTINGS_CANCEL_ERASE("settingsCancelErase"),

    /**
     * Returns when the account's scheduled erasure happens, 0 when none is scheduled.
     */
    SETTINGS_GET_ERASE("settingsGetErase"),

    /**
     * Answers the invitation step of a registration with an invitation code.
     */
    VERIFICATION_ANSWER_INVITATION("verificationAnswerInvitation"),

    /**
     * Creates an invitation, whose code admits accounts to a server with registration off.
     */
    INVITATIONS_CREATE("invitationsCreate"),

    /**
     * Lists the calling account's invitations.
     */
    INVITATIONS_LIST("invitationsList"),

    /**
     * Deletes one of the calling account's invitations, which ends its code.
     */
    INVITATIONS_DELETE("invitationsDelete"),

    /**
     * Answers an extension challenge of a session, or asks whether a task done elsewhere is finished.
     */
    VERIFICATION_ANSWER_CHALLENGE("verificationAnswerChallenge"),

    /**
     * Returns the statements that show whose session keys signed what a public space holds, for authors whose accounts are
     * gone.
     */
    SPACES_GET_STANDINGS("spacesGetStandings"),

    /**
     * Returns the newest signed transparency head a server holds, of its own domain or of another one.
     */
    TRANSPARENCY_GET_HEAD("transparencyGetHead"),

    /**
     * Takes in the block and revocation entries of an account that moved here, as its sessions signed them.
     */
    RELATIONSHIPS_IMPORT("relationshipsImport"),

    /**
     * Returns what the calling account may still invite.
     */
    INVITATIONS_GET_ALLOWANCE("invitationsGetAllowance"),

    /**
     * Puts a value into a mailbox two devices meet at to link one of them
     */
    PROVISIONING_PUT("provisioningPut"),

    /**
     * Takes the value out of a linking mailbox, once
     */
    PROVISIONING_GET("provisioningGet"),

    /**
     * Starts an upload: reserves quota for a file of a declared shape and returns an upload transfer.
     */
    FILES_CREATE("filesCreate", FunctionSet.FILES),

    /**
     * Returns the chunks an unfinished upload still misses and a fresh upload transfer, to resume it.
     */
    FILES_GET_UPLOAD("filesGetUpload", FunctionSet.FILES),

    /**
     * Completes an upload once every chunk is present; the file becomes immutable.
     */
    FILES_COMPLETE("filesComplete", FunctionSet.FILES),

    /**
     * Opens a file the session may read (its own, granted to it, or allowed by a container) and returns a download
     * transfer.
     */
    FILES_OPEN("filesOpen", FunctionSet.FILES),

    /**
     * Describes a file the session may read without opening it, with the items of a public space that reference it, so
     * a client resolves a file's hotlink.
     */
    FILES_GET_INFO("filesGetInfo", FunctionSet.FILES),

    /**
     * Deletes files; they stop being available to everyone at once.
     */
    FILES_DELETE("filesDelete", FunctionSet.FILES),

    /**
     * Lists the account's files as the server holds them, after a cursor.
     */
    FILES_LIST("filesList", FunctionSet.FILES),

    /**
     * Grants peers access to download a file.
     */
    FILES_GRANT("filesGrant", FunctionSet.FILES),

    /**
     * Revokes peers' access to a file.
     */
    FILES_REVOKE("filesRevoke", FunctionSet.FILES),

    /**
     * Lists the peers a file is granted to.
     */
    FILES_LIST_GRANTS("filesListGrants", FunctionSet.FILES),

    /**
     * Hosts a file the owner held before moving here again, under its existing uuid, so its chunks upload unchanged.
     */
    FILES_REHOST("filesRehost", FunctionSet.FILES),

    /**
     * Sends sealed deliveries: stores those for local accounts and queues the others for delivery.
     */
    INBOX_SEND("inboxSend", FunctionSet.INBOX),

    /**
     * Accepts sealed deliveries from another server's host session for local accounts.
     */
    INBOX_DELIVER("inboxDeliver", FunctionSet.INBOX),

    /**
     * Lists the mailbox's items (sealed keys and summaries) changed after a cursor.
     */
    INBOX_LIST("inboxList", FunctionSet.INBOX),

    /**
     * Returns the sealed bodies of mailbox items.
     */
    INBOX_GET("inboxGet", FunctionSet.INBOX),

    /**
     * Deletes mailbox items for good.
     */
    INBOX_DELETE("inboxDelete", FunctionSet.INBOX),

    /**
     * Records how far this device archived the mailbox; mail every active device archived may go after the account's
     * retention.
     */
    INBOX_ACK("inboxAck", FunctionSet.INBOX),

    /**
     * Lists the statuses and receipts of the account's outgoing deliveries after a cursor.
     */
    INBOX_LIST_DELIVERIES("inboxListDeliveries", FunctionSet.INBOX),

    /**
     * Returns which types of messages the account accepts.
     */
    INBOX_GET_SETTINGS("inboxGetSettings", FunctionSet.INBOX),

    /**
     * Changes which types of messages the account accepts.
     */
    INBOX_SET_SETTINGS("inboxSetSettings", FunctionSet.INBOX),

    /**
     * Asks a local account for first contact with the caller's contact pass, which its server seals into a request
     */
    INBOX_REQUEST("inboxRequest", FunctionSet.INBOX),

    /**
     * Dismisses device alerts on every device of the account, after one of them showed or read what they are about.
     */
    INBOX_DISMISS_ALERTS("inboxDismissAlerts", FunctionSet.INBOX),

    /**
     * Takes a private chat's alert for a local account from an anonymous session, with a scoped pass of the account
     */
    INBOX_SEND_ALERT("inboxSendAlert", FunctionSet.INBOX),

    /**
     * Returns what the origin server holds of a public or personal board.
     */
    BOARDS_RESOLVE("boardsResolve", FunctionSet.BOARDS),

    /**
     * Returns a public or personal board's signed log after a seq.
     */
    BOARDS_GET_LOG("boardsGetLog", FunctionSet.BOARDS),

    /**
     * Lists a board's posts, newest, top or hot first.
     */
    BOARDS_LIST_POSTS("boardsListPosts", FunctionSet.BOARDS),

    /**
     * Returns the comments of a post in the order they were written.
     */
    BOARDS_LIST_COMMENTS("boardsListComments", FunctionSet.BOARDS),

    /**
     * Returns posts and comments by identifier.
     */
    BOARDS_GET_ITEMS("boardsGetItems", FunctionSet.BOARDS),

    /**
     * Returns the caller's own votes on items.
     */
    BOARDS_GET_MY_VOTES("boardsGetMyVotes", FunctionSet.BOARDS),

    /**
     * Lists the server's listed community boards.
     */
    BOARDS_LIST_DIRECTORY("boardsListDirectory", FunctionSet.BOARDS),

    /**
     * Returns what changed on several boards of this server after cursors, for timelines.
     */
    BOARDS_LIST_CHANGES("boardsListChanges", FunctionSet.BOARDS),

    /**
     * Creates a community board from its signed CREATE entry.
     */
    BOARDS_CREATE("boardsCreate", FunctionSet.BOARDS),

    /**
     * Appends signed entries to a board's log: settings, roles, membership, bans and moderation.
     */
    BOARDS_APPEND("boardsAppend", FunctionSet.BOARDS),

    /**
     * Submits a signed post, comment, edit or deletion with its content.
     */
    BOARDS_SEND("boardsSend", FunctionSet.BOARDS),

    /**
     * Submits a signed vote.
     */
    BOARDS_VOTE("boardsVote", FunctionSet.BOARDS),

    /**
     * Lists the posts and comments of a public or personal board that carry files.
     */
    BOARDS_LIST_FILES("boardsListFiles", FunctionSet.BOARDS),

    /**
     * Creates a public group chat from its signed CREATE entry.
     */
    CHATS_CREATE("chatsCreate", FunctionSet.CHATS),

    /**
     * Appends signed governance entries to a public group chat's log.
     */
    CHATS_APPEND("chatsAppend", FunctionSet.CHATS),

    /**
     * Joins a public group chat (its roster).
     */
    CHATS_JOIN("chatsJoin", FunctionSet.CHATS),

    /**
     * Asks to join a public group chat that takes members by invitation.
     */
    CHATS_REQUEST_JOIN("chatsRequestJoin", FunctionSet.CHATS),

    /**
     * Lists the requests to join a public group chat, for those who manage its members.
     */
    CHATS_LIST_REQUESTS("chatsListRequests", FunctionSet.CHATS),

    /**
     * Dismisses a request to join a public group chat without inviting.
     */
    CHATS_DELETE_REQUEST("chatsDeleteRequest", FunctionSet.CHATS),

    /**
     * Leaves a public group chat.
     */
    CHATS_LEAVE("chatsLeave", FunctionSet.CHATS),

    /**
     * Sends a signed message (or edit, deletion, reaction) to a public group chat.
     */
    CHATS_SEND("chatsSend", FunctionSet.CHATS),

    /**
     * Returns a public group chat's messages before or after a position.
     */
    CHATS_LIST_HISTORY("chatsListHistory", FunctionSet.CHATS),

    /**
     * Returns messages of a public group chat by id.
     */
    CHATS_GET_MESSAGES("chatsGetMessages", FunctionSet.CHATS),

    /**
     * Returns what changed in public group chats after cursors: log entries and messages.
     */
    CHATS_LIST_CHANGES("chatsListChanges", FunctionSet.CHATS),

    /**
     * Returns what the origin holds of a public group chat.
     */
    CHATS_RESOLVE("chatsResolve", FunctionSet.CHATS),

    /**
     * Returns a public group chat's signed log.
     */
    CHATS_GET_LOG("chatsGetLog", FunctionSet.CHATS),

    /**
     * Lists the listed public group chats of this server.
     */
    CHATS_LIST_DIRECTORY("chatsListDirectory", FunctionSet.CHATS),

    /**
     * Lists a public group chat's members.
     */
    CHATS_LIST_MEMBERS("chatsListMembers", FunctionSet.CHATS),

    /**
     * Lists the file and media messages of a public group chat.
     */
    CHATS_LIST_FILES("chatsListFiles", FunctionSet.CHATS),

    /**
     * Sends an ephemeral signal (typing) to a chat; nothing is stored.
     */
    CHATS_SIGNAL("chatsSignal", FunctionSet.CHATS),

    /**
     * Registers a direct chat with a peer on the account's own server.
     */
    CHATS_OPEN_DIRECT("chatsOpenDirect", FunctionSet.CHATS),

    /**
     * Forgets a direct chat on the account's own server.
     */
    CHATS_CLOSE_DIRECT("chatsCloseDirect", FunctionSet.CHATS),

    /**
     * Lists the direct chats registered on the account's own server.
     */
    CHATS_LIST_DIRECT("chatsListDirect", FunctionSet.CHATS),

    /**
     * Sends sealed events of a direct chat: kept for the sender's devices and delivered to the peer's server.
     */
    CHATS_SEND_DIRECT("chatsSendDirect", FunctionSet.CHATS),

    /**
     * Accepts sealed direct chat events from another server's host for local accounts.
     */
    CHATS_DELIVER("chatsDeliver", FunctionSet.CHATS),

    /**
     * Accepts a sealed typing signal of a direct chat from another server's host for a local account; nothing is
     * stored.
     */
    CHATS_DELIVER_SIGNAL("chatsDeliverSignal", FunctionSet.CHATS),

    /**
     * Registers, for a local account, a direct chat a bot of another server's host opened with the account's trust
     * grant.
     */
    CHATS_ADMIT_DIRECT("chatsAdmitDirect", FunctionSet.CHATS),

    /**
     * Records how far this device stored the account's direct chat events, so the server can forget them.
     */
    CHATS_ACK("chatsAck", FunctionSet.CHATS),

    /**
     * Opens a tunnel through the home server to another Socialbox server, for the session's own end-to-end session
     * there (proxy).
     */
    PROXY_OPEN("proxyOpen", FunctionSet.PROXY),

    /**
     * Creates a bot owned by the calling account, with its first key file.
     */
    BOTS_CREATE("botsCreate", FunctionSet.BOTS),

    /**
     * Lists the calling account's bots.
     */
    BOTS_LIST("botsList", FunctionSet.BOTS),

    /**
     * Returns one of the calling account's bots.
     */
    BOTS_GET("botsGet", FunctionSet.BOTS),

    /**
     * Enables a bot's features.
     */
    BOTS_UPDATE("botsUpdate", FunctionSet.BOTS),

    /**
     * Sets the commands a bot answers (its owner or the bot itself).
     */
    BOTS_SET_COMMANDS("botsSetCommands", FunctionSet.BOTS),

    /**
     * Makes a new key file for a bot.
     */
    BOTS_ISSUE_KEY("botsIssueKey", FunctionSet.BOTS),

    /**
     * Revokes one of a bot's key files.
     */
    BOTS_REVOKE_KEY("botsRevokeKey", FunctionSet.BOTS),

    /**
     * Deletes a bot.
     */
    BOTS_DELETE("botsDelete", FunctionSet.BOTS),

    /**
     * Tells a bot that one of its buttons was pressed (any account, at the bot's server).
     */
    BOTS_PRESS("botsPress", FunctionSet.BOTS),

    /**
     * Sets what a bot asks for (its owner, or the bot itself).
     */
    BOTS_SET_REQUIREMENTS("botsSetRequirements", FunctionSet.BOTS),

    /**
     * Keeps a picture a bot shows with an alias (the bot itself).
     */
    BOTS_PUT_PICTURE("botsPutPicture", FunctionSet.BOTS),

    /**
     * Reports content, an account, a host or a link to the server that answers for it.
     */
    REPORTS_CREATE("reportsCreate", FunctionSet.REPORTS),

    /**
     * Returns what the server holds, for its administrators.
     */
    MANAGEMENT_GET_SERVER("managementGetServer", FunctionSet.MANAGEMENT),

    /**
     * Lists the server's registered accounts.
     */
    MANAGEMENT_LIST_ACCOUNTS("managementListAccounts", FunctionSet.MANAGEMENT),

    /**
     * Returns one local account, with its public profile fields and usage.
     */
    MANAGEMENT_GET_ACCOUNT("managementGetAccount", FunctionSet.MANAGEMENT),

    /**
     * Lists the sessions of a local account, as its account log describes them.
     */
    MANAGEMENT_LIST_SESSIONS("managementListSessions", FunctionSet.MANAGEMENT),

    /**
     * Closes every open session of a local account.
     */
    MANAGEMENT_CLOSE_SESSIONS("managementCloseSessions", FunctionSet.MANAGEMENT),

    /**
     * Disables a local account, or makes a disabled one active again.
     */
    MANAGEMENT_SET_ACCOUNT_STATUS("managementSetAccountStatus", FunctionSet.MANAGEMENT),

    /**
     * Deletes a local account and everything that belongs to it.
     */
    MANAGEMENT_DELETE_ACCOUNT("managementDeleteAccount", FunctionSet.MANAGEMENT),

    /**
     * Sets or clears a local account's verified flag.
     */
    MANAGEMENT_SET_VERIFIED("managementSetVerified", FunctionSet.MANAGEMENT),

    /**
     * Deletes a profile information field of a local account.
     */
    MANAGEMENT_DELETE_INFORMATION_FIELD("managementDeleteInformationField", FunctionSet.MANAGEMENT),

    /**
     * Deletes a local account's display picture.
     */
    MANAGEMENT_DELETE_PICTURE("managementDeletePicture", FunctionSet.MANAGEMENT),

    /**
     * Hands a local bot to another local account.
     */
    MANAGEMENT_TRANSFER_BOT("managementTransferBot", FunctionSet.MANAGEMENT),

    /**
     * Lists the boards or group chats the server hosts.
     */
    MANAGEMENT_LIST_SPACES("managementListSpaces", FunctionSet.MANAGEMENT),

    /**
     * Withholds a hosted board or group chat, which removes its content and keeps its log and name.
     */
    MANAGEMENT_WITHHOLD_SPACE("managementWithholdSpace", FunctionSet.MANAGEMENT),

    /**
     * Withholds one item of a public board or one message of a public group chat.
     */
    MANAGEMENT_WITHHOLD_ITEM("managementWithholdItem", FunctionSet.MANAGEMENT),

    /**
     * Lists the subjects reported to the server.
     */
    MANAGEMENT_LIST_REPORTS("managementListReports", FunctionSet.MANAGEMENT),

    /**
     * Returns the reports of one subject.
     */
    MANAGEMENT_GET_REPORTS("managementGetReports", FunctionSet.MANAGEMENT),

    /**
     * Deletes the reports of one subject once handled.
     */
    MANAGEMENT_DELETE_REPORTS("managementDeleteReports", FunctionSet.MANAGEMENT),

    /**
     * Lists the actions the server's administrators took.
     */
    MANAGEMENT_LIST_LOG("managementListLog", FunctionSet.MANAGEMENT),

    /**
     * Blocks an account of another domain, or a whole domain as its host.
     */
    MANAGEMENT_BLOCK("managementBlock", FunctionSet.MANAGEMENT),

    /**
     * Lifts a block.
     */
    MANAGEMENT_UNBLOCK("managementUnblock", FunctionSet.MANAGEMENT),

    /**
     * Lists the server's blocks.
     */
    MANAGEMENT_LIST_BLOCKS("managementListBlocks", FunctionSet.MANAGEMENT),

    /**
     * Makes a local account an administrator, or changes what a promoted one may do.
     */
    MANAGEMENT_PROMOTE("managementPromote", FunctionSet.MANAGEMENT),

    /**
     * Ends the role of a promoted administrator.
     */
    MANAGEMENT_DEMOTE("managementDemote", FunctionSet.MANAGEMENT),

    /**
     * Lists the server's administrators and what each may do.
     */
    MANAGEMENT_LIST_ADMINISTRATORS("managementListAdministrators", FunctionSet.MANAGEMENT),

    /**
     * Opens or closes registration and sets who may invite, in place of the configuration.
     */
    MANAGEMENT_SET_REGISTRATION("managementSetRegistration", FunctionSet.MANAGEMENT),

    /**
     * Lists the open invitations of every account.
     */
    MANAGEMENT_LIST_INVITATIONS("managementListInvitations", FunctionSet.MANAGEMENT),

    /**
     * Ends an invitation of any account.
     */
    MANAGEMENT_DELETE_INVITATION("managementDeleteInvitation", FunctionSet.MANAGEMENT),

    /**
     * Deletes second factors a local account lost.
     */
    MANAGEMENT_DELETE_FACTORS("managementDeleteFactors", FunctionSet.MANAGEMENT),

    /**
     * Returns how the server is doing.
     */
    MANAGEMENT_GET_STATUS("managementGetStatus", FunctionSet.MANAGEMENT),

    /**
     * Returns the host keys known for another domain and the ones it publishes.
     */
    MANAGEMENT_GET_HOST_KEYS("managementGetHostKeys", FunctionSet.MANAGEMENT),

    /**
     * Accepts the new host keys of a domain that started over.
     */
    MANAGEMENT_ACCEPT_HOST_KEYS("managementAcceptHostKeys", FunctionSet.MANAGEMENT),

    /**
     * Sends an announcement to every local account.
     */
    MANAGEMENT_ANNOUNCE("managementAnnounce", FunctionSet.MANAGEMENT),

    /**
     * Sends signals of a call to the devices of its scope.
     */
    P2P_SIGNAL("p2pSignal", FunctionSet.P2P),

    /**
     * Accepts direct chats' call signals from another server's host for local accounts.
     */
    P2P_DELIVER_SIGNALS("p2pDeliverSignals", FunctionSet.P2P),

    /**
     * Returns a scope's current group call.
     */
    P2P_GET_CALL("p2pGetCall", FunctionSet.P2P),

    /**
     * Returns the home server's STUN and TURN servers, with credentials.
     */
    P2P_GET_ICE_SERVERS("p2pGetIceServers", FunctionSet.P2P);


    private final String methodName;
    private final FunctionSet functionSet;

    /**
     * Creates a standard method with the specified RPC method name and assigns it to the core function set.
     *
     * @param methodName The RPC method name.
     */
    StandardMethod(String methodName)
    {
        this(methodName, FunctionSet.CORE);
    }

    /**
     * Creates a standard method with the specified RPC method name and function set.
     *
     * @param methodName The RPC method name.
     * @param functionSet The function set the method belongs to.
     */
    StandardMethod(String methodName, FunctionSet functionSet)
    {
        this.methodName = methodName;
        this.functionSet = functionSet;
    }

    /**
     * Returns the function set the method belongs to.
     *
     * @return The function set.
     */
    public FunctionSet getFunctionSet()
    {
        return this.functionSet;
    }

    /**
     * Returns the RPC method name.
     *
     * @return The method name.
     */
    @Override
    public String getName()
    {
        return this.methodName;
    }
}
