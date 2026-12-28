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

package net.nosial.socialbox.server.classes;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotProfile;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.time.Duration;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

public final class BotPolicy
{
    private static final Cache<String, BotProfile> REMOTE = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofMinutes(5)).build();
    private static final Cache<UUID, Set<BotFeature>> LOCAL = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofSeconds(10)).build();
    private static final Set<BotFeature> INBOX_SEND_FEATURES = Set.of(BotFeature.INBOX, BotFeature.NOTIFICATIONS, BotFeature.DIRECT_CHATS);

    /**
     * What no bot calls, whatever its features and wherever it is from. Bots are found and added by people, so they
     * neither look around nor ask to be let in, own nothing, and have no password, second factor or account to erase.
     */
    private static final Set<StandardMethod> REFUSED = EnumSet.of(StandardMethod.BOARDS_LIST_DIRECTORY, StandardMethod.CHATS_LIST_DIRECTORY,
            StandardMethod.CHATS_REQUEST_JOIN, StandardMethod.INBOX_REQUEST, StandardMethod.CHATS_CREATE, StandardMethod.BOARDS_CREATE,
            StandardMethod.INVITATIONS_CREATE, StandardMethod.INVITATIONS_LIST, StandardMethod.INVITATIONS_DELETE, StandardMethod.INVITATIONS_GET_ALLOWANCE,
            StandardMethod.SETTINGS_SET_PASSWORD, StandardMethod.SETTINGS_SET_OTP, StandardMethod.SETTINGS_ERASE_ACCOUNT, StandardMethod.BOTS_CREATE,
            StandardMethod.BOTS_LIST, StandardMethod.BOTS_GET, StandardMethod.BOTS_UPDATE, StandardMethod.BOTS_ISSUE_KEY, StandardMethod.BOTS_REVOKE_KEY,
            StandardMethod.BOTS_DELETE, StandardMethod.BOTS_PRESS);

    /**
     * Returns the feature a method needs when a bot calls it, null for none.
     *
     * @param method The method.
     * @return The feature.
     */
    public static BotFeature featureOf(StandardMethod method)
    {
        FunctionSet set = method.getFunctionSet();
        String name = method.getName();
        return switch(set)
        {
            // Every account has a mailbox, which also carries grants and invitations. What a bot sends (inboxSend) and is
            // sent (accepts) is decided by the category of each delivery
            case INBOX -> null;
            case FILES -> BotFeature.FILES;
            case BOARDS -> BotFeature.BOARDS;
            case CHATS -> method == StandardMethod.CHATS_SIGNAL ? null : name.endsWith("Direct") || name.equals("chatsAck") || name.equals("chatsDeliver") ? BotFeature.DIRECT_CHATS : BotFeature.GROUPS;
            case PROXY -> BotFeature.REMOTE;
            case P2P -> BotFeature.CALLS;
            case BOTS -> method == StandardMethod.BOTS_PUT_PICTURE ? BotFeature.ALIASES : null;
            default -> null;
        };
    }

    /**
     * Returns whether a method is refused to every bot, whatever its features.
     *
     * @param method The method.
     * @return True if no bot calls it.
     */
    public static boolean isRefused(StandardMethod method)
    {
        return REFUSED.contains(method);
    }

    /**
     * Refuses a call no bot makes, and one a local bot's features do not allow.
     *
     * @param context The call.
     * @param method The method.
     */
    public static void requireFeature(RequestContext context, StandardMethod method)
    {
        SessionRow session = context.getSession();
        PeerAddress address = context.getAddress();
        if(address == null || !address.isBot())
        {
            return;
        }

        if(isRefused(method))
        {
            throw new SocialboxException(StandardError.BOT_REFUSED, "Bots do not call " + method.getName());
        }

        if(session.getAccountUuid() == null)
        {
            return;
        }

        BotFeature feature = featureOf(method);
        if(feature != null)
        {
            requireFeature(context, feature);
        }
        else if(method == StandardMethod.INBOX_SEND && Collections.disjoint(features(session.getAccountUuid()), INBOX_SEND_FEATURES))
        {
            throw new SocialboxException(StandardError.BOT_REFUSED, "The bot lacks every feature that sends");
        }
    }

    /**
     * Returns whether a local bot takes deliveries of a category. Mail needs its {@code inbox} feature and invitations,
     * which for a bot are those of direct chats, {@code direct_chats}. Notifications and system messages reach every bot,
     * since they tell it that a space invited it and what a user trusts it with.
     *
     * @param botUuid The bot.
     * @param category The category.
     * @return True if it does.
     */
    public static boolean accepts(UUID botUuid, InboxCategory category)
    {
        return switch(category)
        {
            case MESSAGE, SHARE -> features(botUuid).contains(BotFeature.INBOX);
            case INVITATION -> features(botUuid).contains(BotFeature.DIRECT_CHATS);
            default -> true;
        };
    }

    /**
     * Refuses a call of a local bot that lacks a feature, for methods whose feature depends on what they act on.
     *
     * @param context The call.
     * @param feature The feature the call needs.
     */
    public static void requireFeature(RequestContext context, BotFeature feature)
    {
        SessionRow session = context.getSession();
        PeerAddress address = context.getAddress();
        if(session.getAccountUuid() != null && address != null && address.isBot() && !features(session.getAccountUuid()).contains(feature))
        {
            throw new SocialboxException(StandardError.BOT_REFUSED, "The bot lacks the " + feature.getName() + " feature");
        }
    }

    /**
     * Returns a local bot's features, cached briefly.
     *
     * @param botUuid The bot.
     * @return The features.
     */
    public static Set<BotFeature> features(UUID botUuid)
    {
        return LOCAL.get(botUuid, BotManager::features);
    }

    /**
     * Forgets a local bot's cached features once its owner changed them.
     *
     * @param botUuid The bot.
     */
    public static void invalidate(UUID botUuid)
    {
        LOCAL.invalidate(botUuid);
    }

    /**
     * Refuses another server's bot signing in here, unless this server accepts other servers' bots and the bot's own
     * server lists its {@code remote} feature.
     *
     * @param address The bot.
     */
    public static void requireRemoteAllowed(PeerAddress address)
    {
        if(!address.isBot())
        {
            return;
        }

        if(!Configuration.getBotsConfiguration().acceptRemote())
        {
            throw new SocialboxException(StandardError.BOT_REFUSED, "This server does not serve other servers' bots");
        }

        BotProfile profile = profile(address);
        if(profile == null || !profile.has(BotFeature.REMOTE))
        {
            throw new SocialboxException(StandardError.BOT_REFUSED, "The bot may not visit other servers");
        }
    }

    /**
     * Returns whether a bot, local or of another domain, has a feature by its own server's word.
     *
     * @param address The bot.
     * @param feature The feature.
     * @return True if it has it; false for accounts that are not bots.
     */
    public static boolean has(PeerAddress address, BotFeature feature)
    {
        if(address != null && address.isBot() && ServerIdentity.isLocal(address))
        {
            AccountRow peer = AccountManager.getAccountByUsername(address.username());
            return peer != null && features(peer.uuid()).contains(feature);
        }

        BotProfile profile = address != null && address.isBot() ? profile(address) : null;
        return profile != null && profile.has(feature);
    }

    /**
     * Returns whether an author may speak for aliases. Hosts may, and so may bots whose own server
     * lists their {@code aliases} feature. Regular accounts never do.
     *
     * @param author The signed author.
     * @return True if allowed.
     */
    public static boolean mayUseAliases(PeerAddress author)
    {
        return author != null && (author.isHost() || has(author, BotFeature.ALIASES));
    }

    /**
     * Refuses content that speaks for an alias its author may not use, with FORBIDDEN.
     *
     * @param author The signed author.
     * @param alias The alias the content carries, null for none.
     */
    public static void requireAliasAllowed(PeerAddress author, Alias alias)
    {
        if(alias != null && !mayUseAliases(author))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, author != null && author.isBot() ? "The bot lacks the aliases feature" : "Only bots and hosts speak for aliases");
        }
    }

    /**
     * Returns who pays a caller's fan-out (mail to many recipients). The owner of a local bot pays for it, so an
     * owner's bots together are no bigger than one account; everyone else pays for themselves.
     *
     * @param address The caller.
     * @return The paying account.
     */
    public static Object payerOf(PeerAddress address)
    {
        if(address == null || !address.isBot() || !ServerIdentity.isLocal(address))
        {
            return address;
        }

        PeerAddress owner = OWNERS.get(address.toString(), ignored ->
        {
            var peer = AccountManager.getAccountByUsername(address.username());
            return peer == null ? null : BotManager.ownerOf(peer.uuid());
        });
        return owner == null ? address : owner;
    }

    private static final Cache<String, PeerAddress> OWNERS = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofMinutes(10)).build();

    /**
     * Returns the factor a bot's read and write budgets are multiplied by (1 for everyone else).
     *
     * @param address The caller.
     * @return The factor.
     */
    public static double rateScale(PeerAddress address)
    {
        if(address == null || !address.isBot())
        {
            return 1.0;
        }

        return ServerIdentity.isLocal(address) ? Configuration.getBotsConfiguration().rateScale() : Configuration.getBotsConfiguration().remoteRateScale();
    }

    /**
     * Returns a bot profile resolved from a peer address, cached by the address string.
     * Resolution failures, invalid addresses, unresolved peers, and accounts that do not expose a bot profile return null.
     *
     * @param address The peer address to resolve.
     * @return The resolved bot profile, or null if none is available.
     */
    private static BotProfile profile(PeerAddress address)
    {
        return REMOTE.get(address.toString(), ignored ->
        {
            try
            {
                Peer peer = PeerResolver.resolvePeer(null, address, null);
                return peer == null ? null : peer.bot();
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                return null;
            }
        });
    }
}
