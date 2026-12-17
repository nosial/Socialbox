package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.server.classes.Spaces;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotInfo;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.bots.BotProfile;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.configuration.BotsConfiguration;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.objects.AccountRow;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class BotManager
{
    private static final String ERROR_NOT_FOUND = "No such bot of this account";

    private record Row(UUID bot, UUID owner, String accountKey, Set<BotFeature> enabled, List<BotCommand> commands, long created)
    {
    }

    /**
     * Creates a bot for an account.
     *
     * @param owner The owning account, which may not be a bot.
     * @param username The bot's username, ending in {@code bot}.
     * @param displayName Its display name, may be null.
     * @return The bot and its first key file.
     */
    public static BotCreated create(AccountRow owner, String username, String displayName)
    {
        BotsConfiguration configuration = Configuration.getBotsConfiguration();
        if(owner.getAddress().isBot())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Bots do not own bots");
        }

        PeerAddress address = PeerAddress.parse(username + "@" + ServerIdentity.getDomain());
        if(!address.isBot() || address.isReserved())
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "A bot's username ends in \"bot\"");
        }

        if(DatabaseConnection.count("SELECT COUNT(*) FROM bots WHERE owner_account_uuid=?", owner.uuid().toString()) >= configuration.maxPerAccount())
        {
            throw new SocialboxException(StandardError.BOT_LIMIT_REACHED, "The account owns as many bots as this server allows");
        }

        // Names are case-insensitive, so NewsBot, newsbot and NeWsBoT are the same address, stored in lower case
        String folded = address.username();
        Spaces.requireNameFree(folded, address.domain());

        IdentityFile identity = IdentityFile.generate(address);
        AccountRow bot = AccountManager.createAccount(folded, identity.accountKeyPair().publicKey(), null);
        try
        {
            AccountLogManager.append(bot, List.of(identity.genesis()), (before, after) -> { });
            SessionIdentity session = SessionIdentity.generate(address);
            startGeneration(bot, identity, List.of(identity.addSession(AccountLogManager.getState(bot), session)), Set.of(), null);
            AccountManager.updateStatus(bot.uuid(), AccountStatus.ACTIVE);
            if(displayName != null && !displayName.isBlank())
            {
                InformationFieldManager.addField(bot.uuid(), InformationFieldName.DISPLAY_NAME, displayName.strip(), PrivacyState.PUBLIC);
            }

            long now = System.currentTimeMillis();
            DatabaseConnection.update("INSERT INTO bots (bot_account_uuid, owner_account_uuid, account_key, enabled, commands, created) VALUES (?, ?, ?, ?, ?, ?)",
                    bot.uuid().toString(), owner.uuid().toString(), seal(bot.uuid(), identity.accountKeyPair()), names(configuration.features()),
                    Codec.encode(Encoding.MSGPACK, List.of()), now);
            return new BotCreated(info(row(bot.uuid())), key(bot, session));
        }
        catch(RuntimeException e)
        {
            AccountManager.deleteAccount(bot.uuid());
            AccountLogManager.invalidate(bot.uuid());
            throw e;
        }
    }

    /**
     * Lists an account's bots.
     *
     * @param owner The account.
     * @return Its bots.
     */
    public static List<BotInfo> list(AccountRow owner)
    {
        return DatabaseConnection.query("SELECT * FROM bots WHERE owner_account_uuid=? ORDER BY created", BotManager::mapRow, owner.uuid().toString())
                .stream().map(BotManager::info).toList();
    }

    /**
     * Returns one of an account's bots.
     *
     * @param owner The account.
     * @param bot The bot.
     * @return The bot.
     */
    public static BotInfo get(AccountRow owner, PeerAddress bot)
    {
        return info(owned(owner, bot));
    }

    /**
     * Enables a bot's features; the server's allowance still applies on top.
     *
     * @param owner The owning account.
     * @param bot The bot.
     * @param enabled The features to enable, the others are disabled.
     * @return The bot.
     */
    public static BotInfo setFeatures(AccountRow owner, PeerAddress bot, List<BotFeature> enabled)
    {
        Row row = owned(owner, bot);
        DatabaseConnection.update("UPDATE bots SET enabled=? WHERE bot_account_uuid=?", names(enabled == null ? Set.of() : Set.copyOf(enabled)),
                row.bot().toString());
        BotPolicy.invalidate(row.bot());
        return info(row(row.bot()));
    }

    /**
     * Sets the commands a bot answers, as its owner or the bot itself.
     *
     * @param caller The calling account.
     * @param bot The bot.
     * @param commands The commands.
     * @return The bot's profile.
     */
    public static BotProfile setCommands(AccountRow caller, PeerAddress bot, List<BotCommand> commands)
    {
        AccountRow peer = AccountManager.getAccountByUsername(bot.username());
        Row row = peer == null ? null : row(peer.uuid());
        if(row == null || !(row.owner().equals(caller.uuid()) || row.bot().equals(caller.uuid())))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        List<BotCommand> list = commands == null ? List.of() : commands;
        if(list.size() > 100 || list.stream().anyMatch(command -> command == null || !command.isWellFormed()) ||
                list.stream().map(BotCommand::command).distinct().count() != list.size())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "At most 100 well formed commands, each named once");
        }

        DatabaseConnection.update("UPDATE bots SET commands=? WHERE bot_account_uuid=?", Codec.encode(Encoding.MSGPACK, list), row.bot().toString());
        return profile(row.bot());
    }

    /**
     * Makes a new key file for a bot, which adds a new session to its log and a new generation that includes it.
     *
     * @param owner The owning account.
     * @param bot The bot.
     * @return The key file.
     */
    public static BotKey issueKey(AccountRow owner, PeerAddress bot)
    {
        Row row = owned(owner, bot);
        AccountRow peer = AccountManager.getAccount(row.bot());
        IdentityFile identity = identity(row, peer.getAddress());
        SessionIdentity session = SessionIdentity.generate(peer.getAddress());
        DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState state = AccountLogManager.getState(peer);
            startGeneration(peer, identity, List.of(identity.addSession(state, session)), Set.of(), state);
            return null;
        });
        return key(peer, session);
    }

    /**
     * Revokes one of a bot's key files. Its session is revoked, and a new generation leaves it out.
     *
     * @param owner The owning account.
     * @param bot The bot.
     * @param sessionKey The key file's session signing key.
     * @return True once revoked.
     */
    public static boolean revokeKey(AccountRow owner, PeerAddress bot, TypedKey sessionKey)
    {
        Row row = owned(owner, bot);
        AccountRow peer = AccountManager.getAccount(row.bot());
        IdentityFile identity = identity(row, peer.getAddress());
        DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState state = AccountLogManager.getState(peer);
            AccountSession session = state.getSession(sessionKey);
            if(session == null || !session.isActive())
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "The bot has no such active key");
            }

            boolean last = state.getActiveSessions().size() <= 1;
            if(last)
            {
                SessionIdentity spare = SessionIdentity.generate(peer.getAddress());
                AccountLogEntry add = identity.addSession(state, spare);
                AccountState added = state.apply(add);
                startGeneration(peer, identity, List.of(add, identity.revokeSession(added, sessionKey, RelationshipManager.getHead(peer, true),
                        RelationshipManager.getHead(peer, false))), Set.of(sessionKey), state);
            }
            else
            {
                startGeneration(peer, identity, List.of(identity.revokeSession(state, sessionKey, RelationshipManager.getHead(peer, true),
                        RelationshipManager.getHead(peer, false))), Set.of(sessionKey), state);
            }

            return null;
        });

        SessionManager.closeSessionsOfIdentity(sessionKey);
        return true;
    }

    /**
     * Hands a bot to another local account (management function set). Every key file of the bot is revoked, so the
     * previous owner keeps nothing that acts as it, and a fresh session nobody sees keeps its generation alive. The new
     * owner then issues its own key files.
     *
     * @param bot The bot's account.
     * @param owner The account that owns it from now on, active and not a bot.
     * @throws SocialboxException With NOT_FOUND if the account is not a bot of this server, FORBIDDEN if the new owner
     *                             cannot own bots, BOT_LIMIT_REACHED if it owns as many as this server allows.
     */
    public static void transfer(AccountRow bot, AccountRow owner)
    {
        Row row = row(bot.uuid());
        if(row == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "The account is not a bot of this server");
        }

        if(owner.getAddress().isBot() || !owner.isActive())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only active accounts that are not bots own bots");
        }

        if(row.owner().equals(owner.uuid()))
        {
            return;
        }

        if(DatabaseConnection.count("SELECT COUNT(*) FROM bots WHERE owner_account_uuid=?", owner.uuid().toString()) >=
                Configuration.getBotsConfiguration().maxPerAccount())
        {
            throw new SocialboxException(StandardError.BOT_LIMIT_REACHED, "The account owns as many bots as this server allows");
        }

        IdentityFile identity = identity(row, bot.getAddress());
        List<TypedKey> keys = DatabaseConnection.withPeerLock(bot.uuid(), () ->
        {
            AccountState state = AccountLogManager.getState(bot);
            List<TypedKey> active = state.getActiveSessions().stream().map(AccountSession::signingKey).toList();
            AccountLogEntry add = identity.addSession(state, SessionIdentity.generate(bot.getAddress()));
            List<AccountLogEntry> entries = new ArrayList<>(List.of(add));
            AccountState current = state.apply(add);
            for(TypedKey key : active)
            {
                AccountLogEntry revoke = identity.revokeSession(current, key, RelationshipManager.getHead(bot, true), RelationshipManager.getHead(bot, false));
                entries.add(revoke);
                current = current.apply(revoke);
            }

            startGeneration(bot, identity, entries, Set.copyOf(active), state);
            return active;
        });
        keys.forEach(SessionManager::closeSessionsOfIdentity);
        DatabaseConnection.update("UPDATE bots SET owner_account_uuid=? WHERE bot_account_uuid=?", owner.uuid().toString(), bot.uuid().toString());
    }

    /**
     * Deletes every bot an account owns, before its server deletes the account, so no bot outlives its owner.
     *
     * @param owner The owning account.
     */
    public static void deleteOwnedBy(UUID owner)
    {
        for(UUID bot : DatabaseConnection.query("SELECT bot_account_uuid FROM bots WHERE owner_account_uuid=?", resultSet ->
                DatabaseConnection.uuid(resultSet, "bot_account_uuid"), owner.toString()))
        {
            SessionManager.closeSessionsOfAccount(bot);
            AccountManager.deleteAccount(bot);
            AccountLogManager.invalidate(bot);
        }
    }

    /**
     * Deletes a bot and its account.
     *
     * @param owner The owning account.
     * @param bot The bot.
     * @return True once deleted.
     */
    public static boolean delete(AccountRow owner, PeerAddress bot)
    {
        Row row = owned(owner, bot);
        AccountManager.deleteAccount(row.bot());
        AccountLogManager.invalidate(row.bot());
        return true;
    }

    /**
     * Returns a local bot's profile for resolving, with its features and commands but never its owner.
     *
     * @param botUuid The bot's account.
     * @return The profile, null if the account is not a bot of this server.
     */
    public static PeerAddress ownerOf(UUID botUuid)
    {
        Row row = row(botUuid);
        AccountRow owner = row == null ? null : AccountManager.getAccount(row.owner());
        return owner == null ? null : owner.getAddress();
    }

    /**
     * Returns a local bot's public profile.
     *
     * @param botUuid The bot's account.
     * @return The profile, or null if it is not a bot.
     */
    public static BotProfile profile(UUID botUuid)
    {
        Row row = row(botUuid);
        return row == null ? null : new BotProfile(List.copyOf(effective(row)), row.commands(), BotProfile.CUSTODY_SERVER);
    }

    /**
     * Returns the features a local bot has, which are those its owner enabled that this server allows.
     *
     * @param botUuid The bot's account.
     * @return The features, empty for an account that is not a bot.
     */
    public static Set<BotFeature> features(UUID botUuid)
    {
        Row row = row(botUuid);
        return row == null ? Set.of() : effective(row);
    }

    /**
     * Starts a new account generation for a bot and appends the drafted log entries and key boxes to the bot's account log.
     *
     * @param bot The bot account for which to start a new generation.
     * @param identity The bot identity containing the account and key-exchange key pairs used to sign and decrypt generation data.
     * @param preceding Log entries that must precede the new generation entries.
     * @param exclude Session or typed keys*/
    private static void startGeneration(AccountRow bot, IdentityFile identity, List<AccountLogEntry> preceding, Set<TypedKey> exclude, AccountState before)
    {
        PeerAddress address = bot.getAddress();
        AccountState current = before == null ? AccountLogManager.getState(bot) : before;
        byte[] previous = null;
        if(!current.getGenerations().isEmpty())
        {
            // The previous secret, read from the box sealed to the account kex key, which this server can open
            TypedKey accountKex = current.getAccountKexKey();
            previous = SyncCryptography.openKeyBox(current, SessionKeyManager.getBox(bot.uuid(), accountKex), identity.accountKexKeyPair()).getLast();
        }

        SyncCryptography.GenerationDraft draft = SyncCryptography.draftGeneration(address, current, preceding, exclude, previous, identity.accountKeyPair());
        AccountLogManager.append(bot, draft.entries(), draft.boxes(), draft.link(), (old, updated) -> { });
    }

    /**
     * Builds a portable bot key file for the given bot and session, including the bot address, the session private keys,
     * the current server host keys, the bot account log head, and the creation time.
     *
     * @param bot The bot account.
     * @param session The session identity whose signing and key-exchange private keys are written into the key file.
     * @return The bot key file for the session.
     */
    private static BotKey key(AccountRow bot, SessionIdentity session)
    {
        AccountState state = AccountLogManager.getState(bot);
        return new BotKey(bot.getAddress(), session.signingKeyPair().toPrivateString(), session.kexKeyPair().toPrivateString(),
                ServerIdentity.getServerInfo().keys(), state.getHead(), System.currentTimeMillis());
    }

    /**
     * Builds an identity file for a bot from its stored row and peer address.
     *
     * @param row The bot row containing the sealed account key and creation time.
     * @param address The bot's peer address.
     * @return The identity file containing the bot's address and signing key pair.
     */
    private static IdentityFile identity(Row row, PeerAddress address)
    {
        byte[] seed = Cryptography.unseal(ServerIdentity.getInternalKey(), Base64Url.decode(row.accountKey()), aad(row.bot()));
        SigningKeyPair keyPair = SigningKeyPair.fromPrivateString(new String(seed, StandardCharsets.UTF_8));
        return new IdentityFile(address, keyPair, row.created(), 0, null, List.of(), null);
    }

    /**
     * Seals a bot account signing key pair with the server's internal key, binding the sealed data to the bot identifier.
     *
     * @param bot The bot account identifier used as additional authenticated data.
     * @param accountKeyPair The bot account signing key pair to seal.
     * @return The Base64Url-encoded sealed account key data.
     */
    private static String seal(UUID bot, SigningKeyPair accountKeyPair)
    {
        return Base64Url.encode(Cryptography.seal(ServerIdentity.getInternalKey(), accountKeyPair.toPrivateString().getBytes(
                StandardCharsets.UTF_8), aad(bot)));
    }

    /**
     * Builds the additional authenticated data used for bot key sealing, scoped to the bot key domain and the bot account.
     *
     * @param bot The bot account UUID.
     * @return The encoded additional authenticated data.
     */
    private static byte[] aad(UUID bot)
    {
        return LpWriter.label(DomainLabel.BOT_KEY).uuid(bot).toByteArray();
    }

    /**
     * Returns the stored row for a local bot owned by the given account.
     *
     * @param owner The account that must own the bot.
     * @param bot The bot peer address to resolve.
     * @return The bot row.
     * @throws SocialboxException With NOT_FOUND if the bot is missing, non-local, unknown, or not owned by the account.
     */
    private static Row owned(AccountRow owner, PeerAddress bot)
    {
        AccountRow peer = bot == null || !ServerIdentity.isLocal(bot) ? null : AccountManager.getAccountByUsername(bot.username());
        Row row = peer == null ? null : row(peer.uuid());
        if(row == null || !row.owner().equals(owner.uuid()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        return row;
    }

    /**
     * Returns the stored row for a local bot account.
     *
     * @param bot The bot account UUID.
     * @return The bot row, or null if no bot exists for the account.
     */
    private static Row row(UUID bot)
    {
        return DatabaseConnection.queryOne("SELECT * FROM bots WHERE bot_account_uuid=?", BotManager::mapRow, bot.toString());
    }

    /**
     * Builds bot information from a stored bot row, including its address, enabled and effective features, commands,
     * active session signing keys, and creation time.
     *
     * @param row The stored bot row.
     * @return The bot information.
     */
    private static BotInfo info(Row row)
    {
        AccountRow peer = AccountManager.getAccount(row.bot());
        AccountState state = AccountLogManager.getState(peer);
        return new BotInfo(peer.getAddress(), List.copyOf(row.enabled()), List.copyOf(effective(row)), row.commands(),
                state.getActiveSessions().stream().map(AccountSession::signingKey).toList(), row.created());
    }

    /**
     * Returns the bot features that are both enabled on the stored row and allowed by the server configuration.
     *
     * @param row The stored bot row containing the enabled feature set.
     * @return The effective feature set for the bot.
     */
    private static Set<BotFeature> effective(Row row)
    {
        Set<BotFeature> features = EnumSet.noneOf(BotFeature.class);
        features.addAll(row.enabled());
        features.retainAll(Configuration.getBotsConfiguration().features());
        return features;
    }

    /**
     * Returns a comma-separated list of feature names, excluding unknown features and sorting the names alphabetically.
     *
     * @param features the set of bot features to convert to names
     * @return a comma-separated string of sorted feature names, excluding unknown features
     */
    private static String names(Set<BotFeature> features)
    {
        return features.stream().filter(feature -> feature != BotFeature.UNKNOWN).map(BotFeature::getName).sorted().collect(Collectors.joining(","));
    }

    /**
     * Maps the current row of the supplied result set to a row value.
     *
     * @param resultSet the result set positioned at the row to map
     * @return the mapped row containing bot account, owner account, account key, enabled features, commands, and creation time
     * @throws SQLException if a database access error occurs while reading values from the result set
     */
    private static Row mapRow(ResultSet resultSet) throws SQLException
    {
        String enabled = resultSet.getString("enabled");
        Set<BotFeature> features = EnumSet.noneOf(BotFeature.class);
        if(enabled != null)
        {
            Arrays.stream(enabled.split(",")).filter(name -> !name.isBlank()).map(name -> NamedEnumInterface.fromName(BotFeature.class, name))
                    .filter(feature -> feature != BotFeature.UNKNOWN).forEach(features::add);
        }

        byte[] commands = resultSet.getBytes("commands");
        List<BotCommand> list = commands == null ? List.of() : Arrays.asList(Codec.decode(Encoding.MSGPACK, commands, BotCommand[].class));
        return new Row(DatabaseConnection.uuid(resultSet, "bot_account_uuid"), DatabaseConnection.uuid(resultSet, "owner_account_uuid"),
                resultSet.getString("account_key"), features, List.copyOf(list), resultSet.getLong("created"));
    }
}
