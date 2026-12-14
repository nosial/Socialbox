package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.CleanupScope;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.CleanupResult;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.objects.SignatureVerification;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.FactorAuthorization;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.ReachSettings;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.contacts.RelationshipPage;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.rpc.CapabilityIndex;
import net.nosial.socialbox.objects.server.ServerDocument;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.RootLink;
import net.nosial.socialbox.objects.sync.SyncChange;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.sync.SyncWrite;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdateSelection;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CoreMethods
{
    /**
     * The parameters of {@code documentsAcceptCommunityGuidelines}, which takes none.
     */
    public record DocumentsAcceptCommunityGuidelines() implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code documentsAcceptPrivacyPolicy}, which takes none.
     */
    public record DocumentsAcceptPrivacyPolicy() implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code documentsAcceptTermsOfService}, which takes none.
     */
    public record DocumentsAcceptTermsOfService() implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code accountsImportLog}: a page of the log of an account moving to this server,
     * following what was taken in so far, from the genesis on.
     *
     * @param entries The entries.
     * @param boxes The key boxes of a generation the page ends with, may be absent.
     * @param link The root chain link of that generation, may be absent.
     */
    public record AccountsImportLog(
            @Param(value = "entries", maxItems = AccountsAppendLog.MAX_ENTRIES) List<AccountLogEntry> entries,
            @Param(value = "boxes", required = false, maxItems = AccountLogEntry.MAX_MEMBERS + 1) List<KeyBox> boxes,
            @Param(value = "link", required = false) RootLink link)
            implements MethodParametersInterface<AccountLogHead>
    {
    }

    /**
     * The parameters of {@code accountsAppendLog}.
     *
     * @param entries The entries, which must follow the current head of the log.
     * @param boxes The key boxes of the generation the entries start, one per included session and one for the account kex key.
     * @param link The root chain link of the generation, which is the previous generation's root secret sealed under
     *             the new one; required with every generation after the first.
     */
    public record AccountsAppendLog(
            @Param(value = "entries", maxItems = MAX_ENTRIES) List<AccountLogEntry> entries,
            @Param(value = "boxes", required = false, maxItems = AccountLogEntry.MAX_MEMBERS + 1) List<KeyBox> boxes,
            @Param(value = "link", required = false) RootLink link)
            implements MethodParametersInterface<AccountLogHead>
    {
        /**
         * The most entries one call appends.
         */
        public static final int MAX_ENTRIES = 16;
    }

    /**
     * The parameters of {@code blocksList}.
     *
     * @param after The position of the last entry already held, omitted for the whole list.
     * @param limit The page size.
     */
    public record BlocksList(@Param(value = "after", required = false, min = -1) Long after,
                             @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<RelationshipPage>
    {
    }

    /**
     * The parameters of {@code blocksPut}.
     *
     * @param entry The signed entry, following the list's head.
     */
    public record BlocksPut(@Param("entry") RelationshipEntry entry)
            implements MethodParametersInterface<RelationshipHead>
    {
    }

    /**
     * The parameters of {@code sessionsClose}, which takes none.
     */
    public record SessionsClose() implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code sessionsRefill}.
     *
     * @param solution The solution of the refill challenge a {@code RATE_LIMITED} refusal carried.
     */
    public record SessionsRefill(@Param("solution") long solution)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code sessionsSetPush}.
     *
     * @param endpoint The https URL that wakes the session while it does not listen, null to clear it.
     */
    public record SessionsSetPush(@Param(value = "endpoint", required = false) String endpoint)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code accountsGetLog}.
     *
     * @param peer The account.
     * @param after The seq after which to start, absent for the whole log.
     * @param pass A reach pass of the account, needed while it is not discoverable (section 14.3a), may be absent.
     * @param known A head of the account's log the caller holds already, which serves as well as a pass, may be absent.
     * @param sessionKey A session key the account's log lists, which serves as well as a pass, may be absent.
     */
    public record AccountsGetLog(@Param("peer") PeerAddress peer,
                                 @Param(value = "after", required = false, min = -1) Long after,
                                 @Param(value = "pass", required = false) ReachPass pass,
                                 @Param(value = "known", required = false) AccountLogHead known,
                                 @Param(value = "session_key", required = false) TypedKey sessionKey)
            implements MethodParametersInterface<List<AccountLogEntry>>
    {
    }

    /**
     * The parameters of {@code sessionsListMethods}, which takes none.
     */
    public record SessionsListMethods() implements MethodParametersInterface<Map<String, List<String>>>
    {
    }

    /**
     * The parameters of {@code documentsGetCommunityGuidelines}, which takes none.
     */
    public record DocumentsGetCommunityGuidelines() implements MethodParametersInterface<ServerDocument>
    {
    }

    /**
     * The parameters of {@code documentsGetPrivacyPolicy}, which takes none.
     */
    public record DocumentsGetPrivacyPolicy() implements MethodParametersInterface<ServerDocument>
    {
    }

    /**
     * The parameters of {@code accountsGetSelf}, which takes none.
     */
    public record AccountsGetSelf() implements MethodParametersInterface<Peer>
    {
    }

    /**
     * The parameters of {@code serverGetInfo}, which takes none.
     */
    public record ServerGetInfo() implements MethodParametersInterface<ServerInfo>
    {
    }

    /**
     * The parameters of {@code sessionsGetState}, which takes none.
     */
    public record SessionsGetState() implements MethodParametersInterface<SessionInfo>
    {
    }

    /**
     * The parameters of {@code accountsGetStanding}.
     *
     * @param peer The account.
     * @param sessionKey A session key of the account to ask about. The standing then says SESSION_EXPIRED once this
     *                   server no longer serves that session.
     *                   A key the account's log lists serves as well as a pass.
     * @param pass A reach pass of the account, needed while it is not discoverable, may be absent.
     * @param known A head of the account's log the caller holds already, which serves as well as a pass, may be absent.
     */
    public record AccountsGetStanding(@Param("peer") PeerAddress peer,
                                      @Param(value = "session_key", required = false) TypedKey sessionKey,
                                      @Param(value = "pass", required = false) ReachPass pass,
                                      @Param(value = "known", required = false) AccountLogHead known)
            implements MethodParametersInterface<Standing>
    {
    }

    /**
     * The parameters of {@code documentsGetTermsOfService}, which takes none.
     */
    public record DocumentsGetTermsOfService() implements MethodParametersInterface<ServerDocument>
    {
    }

    /**
     * The parameters of {@code spacesGetUsage}, which takes none.
     */
    public record AccountsGetUsage() implements MethodParametersInterface<List<UsageEntry>>
    {
    }

    /**
     * The parameters of {@code grantsList}.
     *
     * @param after The position of the last entry already held, omitted for the whole list.
     * @param limit The page size.
     */
    public record GrantsList(@Param(value = "after", required = false, min = -1) Long after,
                             @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<RelationshipPage>
    {
    }

    /**
     * The parameters of {@code grantsRevoke}.
     *
     * @param entry The signed revocation, following the list's head.
     */
    public record GrantsRevoke(@Param("entry") RelationshipEntry entry)
            implements MethodParametersInterface<RelationshipHead>
    {
    }

    /**
     * The parameters of {@code notificationsListMuted}.
     *
     * @param threadUuids The thread ids.
     */
    public record NotificationsListMuted(@Param(value = "thread_uuids", maxItems = 1000) List<UUID> threadUuids)
            implements MethodParametersInterface<List<UUID>>
    {
    }

    /**
     * The parameters of {@code notificationsMute}.
     *
     * @param threadUuids The thread ids.
     * @param muted Whether to unsubscribe (false subscribes again).
     */
    public record NotificationsMute(@Param(value = "thread_uuids", maxItems = 1000) List<UUID> threadUuids,
                                    @Param("muted") boolean muted) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code ping}, which takes none.
     */
    public record Ping() implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code relationshipsCheck}.
     *
     * @param grant The grant.
     */
    public record RelationshipsCheck(@Param("grant") TrustGrant grant)
            implements MethodParametersInterface<GrantCheck>
    {
    }

    /**
     * The parameters of {@code accountsRequestCleanup}.
     *
     * @param scopes What to clean up; omitted or empty for every scope. Unknown scopes are ignored.
     */
    public record AccountsRequestCleanup(@Param(value = "scopes", required = false, maxItems = 16) List<CleanupScope> scopes) implements MethodParametersInterface<CleanupResult>
    {
    }

    /**
     * The parameters of {@code peersResolve}.
     *
     * @param peer The peer to resolve.
     * @param pass A reach pass of the peer, needed while it is not discoverable, may be absent.
     */
    public record PeersResolve(@Param("peer") PeerAddress peer, @Param(value = "pass", required = false) ReachPass pass) implements MethodParametersInterface<Peer>
    {
    }

    /**
     * The parameters of {@code peersResolveMany}.
     *
     * @param peers The peers, at most 100.
     * @param passes Their reach passes, by position, an empty pass for none; may be absent.
     */
    public record PeersResolveMany(@Param(value = "peers", maxItems = 100) List<PeerAddress> peers,
                                   @Param(value = "passes", required = false, maxItems = 100) List<ReachPass> passes)
            implements MethodParametersInterface<List<Peer>>
    {
    }

    /**
     * The parameters of {@code settingsAddInformationField}.
     *
     * @param field The field.
     * @param value The value.
     * @param privacy The privacy, absent for the field's default.
     */
    public record SettingsAddInformationField(@Param("field") InformationFieldName field,
                                              @Param("value") String value,
                                              @Param(value = "privacy", required = false) PrivacyState privacy)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsDeleteInformationField}.
     *
     * @param field The field.
     */
    public record SettingsDeleteInformationField(@Param("field") InformationFieldName field)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsDeleteOtp}.
     *
     * @param code A current one-time code.
     * @param password The password authenticator, required when the account has a password.
     * @param authorization The account key's approval, required after registration.
     */
    public record SettingsDeleteOtp(@Param("code") String code,
                                    @Param(value = "password", required = false) String password,
                                    @Param(value = "authorization", required = false) FactorAuthorization authorization)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsDeletePassword}.
     *
     * @param password The current password authenticator.
     * @param authorization The account key's approval, required after registration.
     */
    public record SettingsDeletePassword(@Param("password") String password,
                                         @Param(value = "authorization", required = false) FactorAuthorization authorization)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsDeletePicture}, which takes none.
     */
    public record SettingsDeletePicture() implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsGetInformationField}.
     *
     * @param field The field.
     */
    public record SettingsGetInformationField(@Param("field") InformationFieldName field)
            implements MethodParametersInterface<InformationField>
    {
    }

    /**
     * The parameters of {@code settingsCheckInformationField}.
     *
     * @param field The field.
     */
    public record SettingsCheckInformationField(@Param("field") InformationFieldName field)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsListInformationFields}, which takes none.
     */
    public record SettingsListInformationFields() implements MethodParametersInterface<List<InformationField>>
    {
    }

    /**
     * The parameters of {@code settingsListSessions}, which takes none.
     */
    public record SettingsListSessions() implements MethodParametersInterface<List<AccountSession>>
    {
    }

    /**
     * The parameters of {@code settingsSetOtp}.
     *
     * @param password The password authenticator, required when the account has a password.
     * @param authorization The account key's approval, required after registration.
     */
    public record SettingsSetOtp(@Param(value = "password", required = false) String password,
                                 @Param(value = "authorization", required = false) FactorAuthorization authorization)
            implements MethodParametersInterface<String>
    {
    }

    /**
     * The parameters of {@code settingsSetPassword}.
     *
     * @param password The password authenticator (base64url).
     * @param authorization The account key's approval, required after registration.
     */
    public record SettingsSetPassword(@Param("password") String password,
                                      @Param(value = "authorization", required = false) FactorAuthorization authorization)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsGetReach}, which takes none.
     */
    public record SettingsGetReach() implements MethodParametersInterface<ReachSettings>
    {
    }

    /**
     * The parameters of {@code settingsSetReach}.
     *
     * @param key A new reach key of 32 bytes, which ends every pass made with the old one, may be absent. An account
     *            moving keeps its passes by setting the key it had.
     * @param discoverable Whether anyone may resolve the account and write to it without a pass, may be absent.
     */
    public record SettingsSetReach(@Param(value = "key", required = false, maxLength = ReachPass.LENGTH) byte[] key,
                                   @Param(value = "discoverable", required = false) Boolean discoverable) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsSetPicture}.
     *
     * @param picture The file's reference, with its key.
     */
    public record SettingsSetPicture(@Param("picture") FileReference picture)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsUpdateInformationField}.
     *
     * @param field The field.
     * @param value The new value.
     */
    public record SettingsUpdateInformationField(@Param("field") InformationFieldName field,
                                                 @Param("value") String value)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsUpdateInformationPrivacy}.
     *
     * @param field The field.
     * @param privacy The new privacy.
     */
    public record SettingsUpdateInformationPrivacy(@Param("field") InformationFieldName field,
                                                   @Param("privacy") PrivacyState privacy)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code settingsUpdatePassword}.
     *
     * @param password The new password authenticator.
     * @param existingPassword The current password authenticator.
     * @param authorization The account key's approval, required after registration.
     */
    public record SettingsUpdatePassword(@Param("password") String password,
                                         @Param("existing_password") String existingPassword,
                                         @Param(value = "authorization", required = false) FactorAuthorization authorization)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code spacesCreate}.
     *
     * @param space The space.
     * @param nonce The creation nonce.
     * @param accessKey The first access key.
     * @param adminKey The first administrator key.
     * @param ownerKey The owner key.
     * @param proof The proof, made with the administrator key.
     */
    public record SpacesCreate(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                               @Param(value = "nonce", maxLength = 16) byte[] nonce,
                               @Param("access_key") TypedKey accessKey,
                               @Param("admin_key") TypedKey adminKey,
                               @Param("owner_key") TypedKey ownerKey,
                               @Param("proof") SpaceProof proof) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code spacesDelete}.
     *
     * @param space The space.
     * @param proof The proof, made with the owner key.
     */
    public record SpacesDelete(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                               @Param("proof") SpaceProof proof) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code spacesDeleteRecords}.
     *
     * @param space The space.
     * @param recordUuids The records.
     * @param proof The proof, made with the current administrator key or the owner key.
     */
    public record SpacesDeleteRecords(
            @Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
            @Param(value = "record_uuids", maxItems = 256) List<UUID> recordUuids,
            @Param("proof") SpaceProof proof)
            implements MethodParametersInterface<Integer>
    {
    }

    /**
     * The parameters of {@code spacesGetRecords}.
     *
     * @param space The space.
     * @param after The cursor, 0 or omitted for the start.
     * @param limit The page size, omitted for the server's.
     * @param proof The access proof.
     */
    public record SpacesGetRecords(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                                   @Param(value = "after", required = false) Long after,
                                   @Param(value = "limit", required = false) Integer limit,
                                   @Param("proof") SpaceProof proof)
            implements MethodParametersInterface<CursorPage<SealedRecord>>
    {
    }

    /**
     * The parameters of {@code spacesGetUsage}.
     */
    public record SpacesGetUsage(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                                 @Param("proof") SpaceProof proof)
            implements MethodParametersInterface<UsageEntry>
    {
    }

    /**
     * The parameters of {@code spacesPutRecords}.
     *
     * @param space The space.
     * @param records The sealed records.
     * @param proof The access proof.
     */
    public record SpacesPutRecords(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                                   @Param(value = "records", maxItems = 32) List<SealedRecord> records,
                                   @Param("proof") SpaceProof proof)
            implements MethodParametersInterface<List<SealedRecord>>
    {
    }

    /**
     * The parameters of {@code spacesRekey}.
     *
     * @param space The space.
     * @param epoch The next epoch.
     * @param accessKey Its access key.
     * @param adminKey Its administrator key.
     * @param proof The proof, made with the current administrator key or the owner key.
     */
    public record SpacesRekey(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                              @Param("epoch") long epoch,
                              @Param("access_key") TypedKey accessKey,
                              @Param("admin_key") TypedKey adminKey,
                              @Param("proof") SpaceProof proof) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code spacesSetOwnerKey}.
     *
     * @param space The space.
     * @param ownerKey The new owner key.
     * @param proof The proof, made with the current owner key.
     */
    public record SpacesSetOwnerKey(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                                    @Param("owner_key") TypedKey ownerKey,
                                    @Param("proof") SpaceProof proof)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code spacesSetPolicy}.
     *
     * @param space The space.
     * @param cleanup The Auto Cleanup (ms), 0 for none.
     * @param pictureUuid The container file that is the space's picture, null for none.
     * @param proof The administrator or owner proof.
     */
    public record SpacesSetPolicy(@Param(value = "space", maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                                  @Param("cleanup") long cleanup,
                                  @Param(value = "picture_uuid", required = false) UUID pictureUuid,
                                  @Param("proof") SpaceProof proof) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code syncGetKeyBox}.
     *
     * @param account Whether to return the box sealed to the account kex key instead of the session's own.
     */
    public record SyncGetKeyBox(@Param(value = "account", required = false) Boolean account)
            implements MethodParametersInterface<KeyBox>
    {
    }

    /**
     * The parameters of {@code syncGet}.
     *
     * @param recordIds The record identifiers.
     */
    public record SyncGet(@Param(value = "record_ids", maxItems = 256) List<byte[]> recordIds)
            implements MethodParametersInterface<List<SyncRecord>>
    {
    }

    /**
     * The parameters of {@code syncList}.
     *
     * @param after The cursor, which is the modseq of the last change the client applied, 0 or omitted for everything.
     * @param limit The page size.
     */
    public record SyncList(@Param(value = "after", required = false, min = 0) Long after,
                           @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<CursorPage<SyncRecord>>
    {
    }

    /**
     * The parameters of {@code syncPut}.
     *
     * @param writes The writes.
     */
    public record SyncPut(@Param(value = "writes", maxItems = 256) List<SyncWrite> writes)
            implements MethodParametersInterface<List<SyncChange>>
    {
    }

    /**
     * The parameters of {@code transparencyGetConsistency}.
     *
     * @param from The smaller size.
     * @param to The larger size.
     */
    public record TransparencyGetConsistency(@Param(value = "from", min = 1) Long from,
                                             @Param(value = "to", min = 1) Long to)
            implements MethodParametersInterface<List<byte[]>>
    {
    }

    /**
     * The parameters of {@code transparencyGetProof}.
     *
     * @param peer The account, of this server.
     * @param knownSize The history size the caller last saw of this domain, absent for none.
     * @param pass A reach pass of the account, needed while it is not discoverable, may be absent.
     * @param known A head of the account's log the caller holds already, which serves as well as a pass, may be absent.
     */
    public record TransparencyGetProof(@Param("peer") PeerAddress peer,
                                       @Param(value = "known_size", required = false, min = 0) Long knownSize,
                                       @Param(value = "pass", required = false) ReachPass pass,
                                       @Param(value = "known", required = false) AccountLogHead known)
            implements MethodParametersInterface<TransparencyProof>
    {
    }

    /**
     * The parameters of {@code updatesPoll}.
     */
    public record UpdatesPoll(
            @Param(value = "streams", required = false, maxItems = 1_000) List<UpdateCursor> streams,
            @Param(value = "types", required = false, maxItems = 64) List<String> types,
            @Param(value = "limit", required = false) Integer limit)
            implements MethodParametersInterface<UpdateBatch>
    {
    }

    /**
     * The parameters of {@code updatesSet}.
     */
    public record UpdatesSet(@Param(value = "streams", required = false, maxItems = 100_000) List<String> streams,
                             @Param(value = "types", required = false, maxItems = 64) List<String> types)
            implements MethodParametersInterface<UpdateSelection>
    {
    }

    /**
     * The parameters of {@code updatesSubscribe}.
     */
    public record UpdatesSubscribe(
            @Param(value = "listener") CapabilityIndex listener,
            @Param(value = "streams", required = false, maxItems = 1_000) List<UpdateCursor> streams,
            @Param(value = "types", required = false, maxItems = 64) List<String> types)
            implements MethodParametersInterface<UpdateBatch>
    {
    }

    /**
     * The parameters of {@code updatesUnsubscribe}.
     */
    public record UpdatesUnsubscribe(
            @Param(value = "streams", required = false, maxItems = 1_000) List<String> streams)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code verificationAuthenticateOtp}.
     *
     * @param code The code from the authenticator app.
     */
    public record VerificationAuthenticateOtp(@Param("code") String code)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code verificationAuthenticatePassword}.
     *
     * @param password The password authenticator.
     */
    public record VerificationAuthenticatePassword(@Param("password") String password)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code verificationSolveProofOfWork}.
     *
     * @param solution The solution.
     */
    public record VerificationSolveProofOfWork(@Param("solution") long solution)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code signaturesVerify}.
     *
     * @param peer The author.
     * @param sessionKey The signing key of the session that signed.
     * @param signature The signature.
     * @param sha256 The SHA-256 hash of the content.
     * @param time When the content was signed (ms), absent if not stated.
     */
    public record SignaturesVerify(@Param("peer") PeerAddress peer,
                                            @Param("session_key") TypedKey sessionKey,
                                            @Param("signature") byte[] signature,
                                            @Param("sha256") byte[] sha256,
                                            @Param(value = "time", required = false) Long time)
            implements MethodParametersInterface<SignatureVerification>
    {
    }
}
