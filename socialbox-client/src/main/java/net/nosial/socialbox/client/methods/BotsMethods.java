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
import net.nosial.socialbox.objects.bots.BotRequirements;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;
import java.util.UUID;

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
    public BotInfo update(PeerAddress bot, List<BotFeature> features)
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
     * Sets what a bot asks for; its owner or the bot itself may. It gives the bot nothing. Clients offer it when the bot
     * is added to a space or trusted.
     *
     * @param bot The bot.
     * @param requirements The space permissions and trust scopes it asks for.
     * @return The bot's profile.
     */
    public BotProfile setRequirements(PeerAddress bot, BotRequirements requirements)
    {
        return this.call(StandardMethod.BOTS_SET_REQUIREMENTS, parameters("bot", bot, "requirements", requirements), BotProfile.class);
    }

    /**
     * Keeps a picture this bot shows with an alias. The same image gives the same picture, so it may be put again.
     *
     * @param image A prepared still, a bare square JPEG XL codestream of at most 256 pixels and 32 KiB.
     * @return The picture, for {@link net.nosial.socialbox.objects.Alias#withPicture}.
     * @throws SocialboxException With PICTURE_INVALID if the image breaks a rule (its header is checked before it is sent).
     */
    public Picture putPicture(byte[] image)
    {
        PictureProblem problem = Pictures.checkAliasImage(image);
        if(problem != null)
        {
            throw PicturesMethods.refusal(problem);
        }

        return this.call(StandardMethod.BOTS_PUT_PICTURE, parameters("image", image), Picture.class);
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
     * Presses a button of a bot's content. The press goes to the bot's own server, as this account, and only ever to
     * the content's verified author, so a client passes the signer it verified and never an alias or an address the
     * content names. Mail names only the message, a direct chat its chat, and a public group chat or board its space. A
     * chat message or board item also names its signed content hash as shown (of its newest edit), which the bot checks
     * against its own content, so only someone who read it can press.
     *
     * @param bot The content's author, a bot or a host. A host's presses reach its server's plugins.
     * @param action The button's {@code action}.
     * @param messageUuid The mail, chat message or board item the button is on.
     * @param chatUuid The direct chat, null otherwise.
     * @param space The public group chat or board, null otherwise.
     * @param contentSha256 The signed {@code content_sha256} of the chat message or board item shown, null for mail.
     * @return True once the bot's server took it, whatever the bot makes of it.
     */
    public boolean press(PeerAddress bot, String action, UUID messageUuid, UUID chatUuid, String space, byte[] contentSha256)
    {
        if(!bot.isBot() && !bot.isHost())
        {
            throw new IllegalArgumentException("Only the buttons of bots and hosts are pressed");
        }

        return Boolean.TRUE.equals(this.client.forDomain(bot.domain()).call(StandardMethod.BOTS_PRESS, parameters("bot", bot, "action", action,
                "message_uuid", messageUuid, "chat_uuid", chatUuid, "space", space, "content_sha256", contentSha256), Boolean.class));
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
