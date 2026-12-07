package net.nosial.socialbox.client.methods;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.files.AuthKeyFile;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotInfo;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.bots.BotProfile;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

public final class BotsMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public BotsMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Creates a bot.
     *
     * @param username Its username, ending in {@code bot}.
     * @param displayName Its display name, may be null.
     * @return The bot and its first key file.
     */
    public BotCreated create(String username, String displayName)
    {
        return this.call(StandardMethod.BOTS_CREATE, parameters("username", username, "display_name", displayName), BotCreated.class);
    }

    /**
     * Lists the account's bots.
     *
     * @return The bots.
     */
    public List<BotInfo> list()
    {
        return this.client.call(StandardMethod.BOTS_LIST, null, new TypeReference<>() {});
    }

    /**
     * Returns one of the account's bots.
     *
     * @param bot The bot.
     * @return The bot.
     */
    public BotInfo get(PeerAddress bot)
    {
        return this.call(StandardMethod.BOTS_GET, parameters("bot", bot), BotInfo.class);
    }

    /**
     * Enables a bot's features; the others are disabled.
     *
     * @param bot The bot.
     * @param features The features.
     * @return The bot.
     */
    public BotInfo setFeatures(PeerAddress bot, List<BotFeature> features)
    {
        return this.call(StandardMethod.BOTS_UPDATE, parameters("bot", bot, "features", features), BotInfo.class);
    }

    /**
     * Sets the commands a bot answers; its owner or the bot itself may.
     *
     * @param bot The bot.
     * @param commands The commands.
     * @return The bot's profile.
     */
    public BotProfile setCommands(PeerAddress bot, List<BotCommand> commands)
    {
        return this.call(StandardMethod.BOTS_SET_COMMANDS, parameters("bot", bot, "commands", commands), BotProfile.class);
    }

    /**
     * Makes a new key file for a bot.
     *
     * @param bot The bot.
     * @return The key file.
     */
    public BotKey issueKey(PeerAddress bot)
    {
        return this.call(StandardMethod.BOTS_ISSUE_KEY, parameters("bot", bot), BotKey.class);
    }

    /**
     * Revokes one of a bot's key files.
     *
     * @param bot The bot.
     * @param sessionKey The key file's session signing key.
     * @return True once revoked.
     */
    public boolean revokeKey(PeerAddress bot, TypedKey sessionKey)
    {
        return this.callBoolean(StandardMethod.BOTS_REVOKE_KEY, parameters("bot", bot, "session_key", sessionKey));
    }

    /**
     * Deletes a bot.
     *
     * @param bot The bot.
     * @return True once deleted.
     */
    public boolean delete(PeerAddress bot)
    {
        return this.callBoolean(StandardMethod.BOTS_DELETE, parameters("bot", bot));
    }

    /**
     * Returns the session a key file holds.
     *
     * @param key The key file.
     * @return The session's identity.
     */
    public static SessionIdentity identity(BotKey key)
    {
        return new SessionIdentity(key.address(), SigningKeyPair.fromPrivateString(key.signingKey()), KeyExchangeKeyPair.fromPrivateString(key.kexKey()));
    }

    /**
     * Saves a key file as a {@code socialbox/authkey} file of type {@code bot}.
     *
     * @param key The key file.
     * @param passphrase A passphrase to protect it, may be null.
     * @return The file's bytes.
     */
    public static byte[] export(BotKey key, String passphrase)
    {
        return AuthKeyFile.encode(AuthKeyFile.BOT, key, passphrase);
    }

    /**
     * Reads a key file saved with {@link #export(BotKey, String)}.
     *
     * @param bytes The file's bytes.
     * @param passphrase Its passphrase, may be null.
     * @return The key file.
     */
    public static BotKey load(byte[] bytes, String passphrase)
    {
        return AuthKeyFile.decode(bytes, AuthKeyFile.BOT, BotKey.class, passphrase);
    }
}
