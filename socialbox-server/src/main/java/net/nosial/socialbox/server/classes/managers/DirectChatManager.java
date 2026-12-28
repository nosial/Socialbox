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

package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.server.classes.PeerResolver;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.DirectChatInfo;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectPull;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.ChatDelivery;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.DeviceAcks;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.Outbox;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.StoreQueue;
import net.nosial.socialbox.server.classes.stores.StoreStream;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DirectChatManager
{
    public static final String ERROR_NOT_FOUND = "No such direct chat";
    private static final String ERROR_SHAPE = "Envelopes are padded sealed values of registered chats, within max_content_size";
    private static final int PURGE_BATCH = 5_000;
    private static final Object[] LOCKS = new Object[64];
    private static final StoreStream<Relayed> RELAY = TransientStore.stream("chat_relay", Relayed.class);
    private static final StoreMap<Boolean> SEEN = TransientStore.map("chat_seen", Boolean.class);
    private static final StoreMap<Boolean> SILENT = TransientStore.map("chat_silent", Boolean.class);
    public static final StoreQueue<OutboundEnvelope> OUTBOUND = TransientStore.queue("chat_outbound", OutboundEnvelope.class);
    private static final Cache<String, Set<String>> HELD = Caffeine.newBuilder().maximumSize(50_000).expireAfterWrite(Duration.ofDays(1)).build();
    private static final int MAX_HELD = 64;

    static
    {
        for(int i = 0; i < LOCKS.length; i++)
        {
            LOCKS[i] = new Object();
        }
    }

    /**
     * A relayed event.
     *
     * @param chatUuid The chat.
     * @param eventUuid The event.
     * @param epoch The epoch of the chat key it is sealed under.
     * @param sealed The sealed, padded event.
     * @param created When it arrived.
     */
    public record Relayed(UUID chatUuid, UUID eventUuid, long epoch, byte[] sealed, long created)
    {
    }

    /**
     * An event waiting for its peer's server.
     *
     * @param senderUuid The local account that sent it.
     * @param recipient The recipient.
     * @param envelope The sealed envelope.
     * @param attempts The delivery attempts made.
     * @param expires When it is given up.
     */
    public record OutboundEnvelope(UUID senderUuid, PeerAddress recipient, ChatEnvelope envelope, int attempts, long expires)
    {
    }

    /**
     * Returns the lock of an account's relay.
     *
     * @param accountUuid The account.
     * @return The lock.
     */
    private static Object lock(UUID accountUuid)
    {
        return LOCKS[Math.floorMod(accountUuid.hashCode(), LOCKS.length)];
    }

    /**
     * Registers a direct chat with a peer for an account, keeping one conversation per pair. A chat the account
     * starts (not one it accepts) with a peer it already has a registered chat with, for the same alias, is refused
     * with CONFLICT and the existing {@code chat_uuid} in the error's data.
     *
     * @param account The account.
     * @param chatUuid The chat.
     * @param peer The other account.
     * @param aliasKey The key of the alias the bot speaks for in the chat ({@link Alias#key}), null for none.
     * @param grant The peer's trust grant to the account, null for none.
     * @param accept Whether the account answers the peer's invitation (the peer started the chat).
     * @return The chat registered.
     */
    public static UUID open(AccountRow account, UUID chatUuid, PeerAddress peer, String aliasKey, TrustGrant grant, boolean accept)
    {
        if(!Uuids.isValid(chatUuid) || peer == null || peer.isHost() || peer.equals(account.getAddress()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A direct chat is a UUID and another account");
        }

        if(aliasKey != null && !Alias.isKey(aliasKey))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "An alias is named by its key");
        }

        PeerAddress self = account.getAddress();
        if(accept)
        {
            if(aliasKey != null && !peer.isBot())
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "Only bots speak for aliases");
            }

            synchronized(lock(account.uuid()))
            {
                register(account.uuid(), chatUuid, peer, aliasKey, false);
            }

            return chatUuid;
        }

        if(aliasKey != null && !BotPolicy.has(self, BotFeature.ALIASES))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, self.isBot() ? "The bot lacks the aliases feature" : "Only bots speak for aliases");
        }

        if(self.isBot() && grant == null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "A bot starts chats only with users who handed it a grant");
        }

        if(grant != null && (!self.isBot() || !grant.isWellFormed() || !self.equals(grant.grantee()) || !peer.equals(grant.grantor()) || !PeerResolver.givenToCurrent(self, grant.issued())))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The grant does not let this bot open chats with the peer");
        }

        boolean trusted = grant != null && grant.has(TrustScope.CHATS);
        if(aliasKey != null && !trusted)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "A chat speaking for an alias needs the peer's trust (a grant with the chats scope)");
        }

        requireUnique(account.uuid(), chatUuid, peer, aliasKey);
        requireRoom(account.uuid());
        if(grant != null && !trusted)
        {
            GrantCheck check = ServerIdentity.isLocal(peer) ? RelationshipManager.check(grant) :
                    Federation.withExternal(peer.domain(), client -> client.contacts().checkRelationship(grant));
            if(check == null || check.status() != GrantStatus.VALID)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "The peer's grant does not hold");
            }
        }
        else if(trusted)
        {
            if(ServerIdentity.isLocal(peer))
            {
                admit(peer, self, chatUuid, aliasKey, grant);
            }
            else
            {
                Federation.withExternal(peer.domain(), client -> client.host().chatsAdmitDirect(peer, self, chatUuid, aliasKey, grant));
            }
        }

        synchronized(lock(account.uuid()))
        {
            requireUnique(account.uuid(), chatUuid, peer, aliasKey);
            register(account.uuid(), chatUuid, peer, aliasKey, false);
        }

        return chatUuid;
    }

    /**
     * Registers a direct chat a bot opened for a local account that trusts it. The account's grant to the bot (scope
     * {@code chats}) is checked here, against the account's log and revocation list, and the chat is registered for
     * the account at once, one per alias. A peer the account blocked is answered as if admitted, and nothing is kept.
     *
     * @param recipient The local account, the grantor.
     * @param sender The bot, the grantee.
     * @param chatUuid The chat.
     * @param aliasKey The alias's key, null for none.
     * @param grant The grant.
     * @throws SocialboxException FORBIDDEN if the grant does not hold, CONFLICT (with the chat's {@code chat_uuid}) if
     *                            the account has a chat with the bot for that alias already.
     */
    public static void admit(PeerAddress recipient, PeerAddress sender, UUID chatUuid, String aliasKey, TrustGrant grant)
    {
        if(!Uuids.isValid(chatUuid) || sender == null || !sender.isBot() || recipient == null ||
                (aliasKey != null && !Alias.isKey(aliasKey)))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A bot's chat is a UUID, a bot and a local account");
        }

        AccountRow account = AccountManager.getAccountByUsername(recipient.username());
        if(account == null || account.status() != AccountStatus.ACTIVE || grant == null || !recipient.equals(grant.grantor()) || !sender.equals(grant.grantee()) ||
                !grant.has(TrustScope.CHATS) || !PeerResolver.givenToCurrent(sender, grant.issued()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "No grant of the account lets this bot open chats with it");
        }

        GrantCheck check = RelationshipManager.check(grant);
        if(check.status() != GrantStatus.VALID)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The account's grant is " + check.status().name().toLowerCase(Locale.ROOT),
                    Map.of("status", check.status().name().toLowerCase(Locale.ROOT)));
        }

        if(RelationshipManager.isBlocked(account, sender))
        {
            SILENT.put(account.uuid().toString(), chatUuid + "/" + sender, Boolean.TRUE, System.currentTimeMillis() +
                    Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_RELAY_RETENTION));
            return;
        }

        synchronized(lock(account.uuid()))
        {
            requireUnique(account.uuid(), chatUuid, sender, aliasKey);
            if(aliasKey != null && DatabaseConnection.count("SELECT COUNT(*) FROM direct_chats WHERE account_uuid=? AND peer=? AND alias_key IS NOT NULL",
                    account.uuid().toString(), sender.toString()) >= Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_MAX_BOT_ALIASES))
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The bot has as many alias chats with the account as this server allows");
            }

            register(account.uuid(), chatUuid, sender, aliasKey, false);
        }

        UpdateHub.changed(account.uuid(), UpdateStreams.DIRECT);
    }


    /**
     * Refuses a second chat with a peer for the same alias, naming the chat registered already.
     *
     * @param accountUuid The account.
     * @param chatUuid The chat to register.
     * @param peer The peer.
     * @param aliasKey The key of the alias, null without one.
     * @throws SocialboxException With CONFLICT if there is another.
     */
    private static void requireUnique(UUID accountUuid, UUID chatUuid, PeerAddress peer, String aliasKey)
    {
        UUID existing = DatabaseConnection.queryOne("SELECT chat_uuid FROM direct_chats WHERE account_uuid=? AND peer=? AND " +
                (aliasKey == null ? "alias_key IS NULL" : "alias_key=?") + " ORDER BY created LIMIT 1", resultSet -> DatabaseConnection.uuid(resultSet,
                "chat_uuid"), aliasKey == null ? new Object[]{accountUuid.toString(), peer.toString()} : new Object[]{accountUuid.toString(), peer.toString(), aliasKey});
        if(existing != null && !existing.equals(chatUuid))
        {
            throw new SocialboxException(StandardError.CONFLICT, "A chat with the peer is registered already", Map.of("chat_uuid", existing.toString()));
        }
    }

    /**
     * Refuses a chat past the account's limit.
     *
     * @param accountUuid The account.
     * @throws SocialboxException With LIMIT_EXCEEDED if it has no room.
     */
    private static void requireRoom(UUID accountUuid)
    {
        if(DatabaseConnection.count("SELECT COUNT(*) FROM direct_chats WHERE account_uuid=?", accountUuid.toString()) >=
                Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_MAX_DIRECT))
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The account has as many direct chats as this server allows");
        }
    }

    /**
     * Stores a registration; one that exists already is kept.
     *
     * @param accountUuid The account.
     * @param chatUuid The chat.
     * @param peer The peer.
     * @param aliasKey The key of the alias, null without one.
     * @param roomChecked Whether the account's limit was checked already.
     * @throws SocialboxException With CONFLICT if the chat is registered with another peer, LIMIT_EXCEEDED if the
     * account has no room.
     */
    private static void register(UUID accountUuid, UUID chatUuid, PeerAddress peer, String aliasKey, boolean roomChecked)
    {
        String existing = DatabaseConnection.queryOne("SELECT peer FROM direct_chats WHERE account_uuid=? AND chat_uuid=?", resultSet ->
                resultSet.getString("peer"), accountUuid.toString(), chatUuid);
        if(existing != null)
        {
            if(!existing.equals(peer.toString()))
            {
                throw new SocialboxException(StandardError.CONFLICT, "The chat is registered with another account");
            }

            return;
        }

        if(!roomChecked)
        {
            requireRoom(accountUuid);
        }

        DatabaseConnection.update("INSERT IGNORE INTO direct_chats (account_uuid, chat_uuid, peer, alias_key, created) VALUES (?, ?, ?, ?, ?)",
                accountUuid.toString(), chatUuid, peer.toString(), aliasKey, System.currentTimeMillis());
    }

    /**
     * Forgets a direct chat, so nothing more is accepted for it.
     *
     * @param accountUuid The account.
     * @param chatUuid The chat.
     * @return True if it was registered.
     */
    public static boolean close(UUID accountUuid, UUID chatUuid)
    {
        return DatabaseConnection.update("DELETE FROM direct_chats WHERE account_uuid=? AND chat_uuid=?", accountUuid.toString(), chatUuid) > 0;
    }

    /**
     * Lists an account's registered direct chats.
     *
     * @param accountUuid The account.
     * @return The chats.
     */
    public static List<DirectChatInfo> list(UUID accountUuid)
    {
        return DatabaseConnection.query("SELECT chat_uuid, peer, created FROM direct_chats WHERE account_uuid=? ORDER BY created", resultSet ->
                new DirectChatInfo(DatabaseConnection.uuid(resultSet, "chat_uuid"), PeerAddress.parse(resultSet.getString("peer")), resultSet.getLong("created")),
                accountUuid.toString());
    }

    /**
     * Returns the peer an account registered a chat with.
     *
     * @param accountUuid The account.
     * @param chatUuid The chat.
     * @return The peer, null if the chat is not registered.
     */
    public static PeerAddress peerOf(UUID accountUuid, UUID chatUuid)
    {
        String peer = DatabaseConnection.queryOne("SELECT peer FROM direct_chats WHERE account_uuid=? AND chat_uuid=?", resultSet -> resultSet.getString("peer"),
                accountUuid.toString(), chatUuid);
        return peer == null ? null : PeerAddress.parse(peer);
    }

    /**
     * Checks everything a server can see of an envelope.
     *
     * @param envelope The envelope.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if malformed.
     */
    public static void requireWellFormed(ChatEnvelope envelope)
    {
        if(envelope == null || !Uuids.isValid(envelope.chatUuid()) || !Uuids.isValid(envelope.eventUuid()) || envelope.epoch() < 1 || envelope.sealed() == null ||
                !SyncCryptography.isWellFormedSealedValue(envelope.sealed().length, ProtocolConstant.MAX_CONTENT_SIZE.getInt()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_SHAPE);
        }
    }

    // The relay

    /**
     * Stores an envelope in an account's relay and pushes it to the account's live connections. An event already
     * stored is not stored again.
     *
     * @param accountUuid The account.
     * @param envelope The envelope.
     * @param own Whether one of the account's own sessions sent it, which is no reason to wake the others at high
     *            urgency.
     * @return True if it was new.
     */
    public static boolean relay(UUID accountUuid, ChatEnvelope envelope, boolean own)
    {
        String owner = accountUuid.toString();
        String key = envelope.chatUuid() + "/" + envelope.eventUuid();
        synchronized(lock(accountUuid))
        {
            if(RELAY.get(owner, key) != null)
            {
                return false;
            }

            RELAY.put(owner, key, new Relayed(envelope.chatUuid(), envelope.eventUuid(), envelope.epoch(), envelope.sealed(), System.currentTimeMillis()));
        }

        UpdateHub.changed(accountUuid, UpdateStreams.DIRECT, !own);
        return true;
    }

    /**
     * Returns an account's relay after a position.
     *
     * @param accountUuid The account.
     * @param after The position, 0 for everything held.
     * @param limit The page size.
     * @return The page; its floor tells a device that fell behind to catch up from another device.
     */
    public static DirectPull pull(UUID accountUuid, long after, int limit)
    {
        String owner = accountUuid.toString();
        long floor = RELAY.floor(owner);
        List<StoreStream.Entry<Relayed>> entries = RELAY.after(owner, Math.max(after, floor), limit + 1);
        boolean more = entries.size() > limit;
        List<ChatEnvelope> page = new ArrayList<>(Math.min(entries.size(), limit));
        long maxBytes = Configuration.getLimitsConfiguration().getPageBytes();
        long bytes = 0;
        for(int i = 0; i < entries.size() && i < limit; i++)
        {
            Relayed relayed = entries.get(i).value();
            bytes += 128L + relayed.sealed().length;
            if(i > 0 && bytes > maxBytes)
            {
                more = true;
                break;
            }

            page.add(new ChatEnvelope(relayed.chatUuid(), relayed.eventUuid(), relayed.epoch(), relayed.sealed(), entries.get(i).seq()));
        }

        long cursor = page.isEmpty() ? Math.min(Math.max(after, floor), Math.max(floor, RELAY.last(owner))) : page.getLast().seq();
        return new DirectPull(List.copyOf(page), cursor, more, floor);
    }

    /**
     * Returns an account's newest relay position, for long-polls.
     *
     * @param accountUuid The account.
     * @return The position.
     */
    public static long head(UUID accountUuid)
    {
        return RELAY.last(accountUuid.toString());
    }

    /**
     * Returns how many bytes an account's relay holds.
     *
     * @param accountUuid The account.
     * @return The bytes.
     */
    public static long bytes(UUID accountUuid)
    {
        return RELAY.bytes(accountUuid.toString());
    }

    /**
     * Records how far a device stored its account's relay.
     *
     * @param deviceUuid The device.
     * @param accountUuid The account.
     * @param seq The position.
     */
    public static void ack(UUID deviceUuid, UUID accountUuid, long seq)
    {
        DeviceAcks.ack(deviceUuid, accountUuid, DeviceAcks.CHAT, Math.min(seq, RELAY.last(accountUuid.toString())));
    }

    /**
     * Purges from relays what every active device of the account stored, and whatever is past the retention or the
     * size limit.
     *
     * @return The accounts whose relay was trimmed.
     */
    public static int purge()
    {
        long now = System.currentTimeMillis();
        long retention = Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_RELAY_RETENTION);
        long maxBytes = Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_RELAY_MAX_BYTES);
        int trimmed = 0;
        for(String account : RELAY.owners())
        {
            long floor = RELAY.floor(account);
            long head = RELAY.last(account);
            if(head <= floor)
            {
                continue;
            }

            Long acked = DeviceAcks.stored(account, DeviceAcks.CHAT);
            long through = Math.max(floor, acked == null ? 0 : Math.min(acked, head));
            long bytes = RELAY.bytes(account);
            long excess = bytes > maxBytes ? bytes - maxBytes * 9 / 10 : 0;
            for(StoreStream.Entry<Relayed> entry : (Iterable<StoreStream.Entry<Relayed>>) RELAY.scan(account, through, PURGE_BATCH, null)::iterator)
            {
                if(excess > 0)
                {
                    excess -= entry.value().sealed().length;
                    through = entry.seq();
                    continue;
                }

                if(entry.value().created() < now - retention)
                {
                    through = entry.seq();
                    continue;
                }

                break;
            }

            if(through > floor)
            {
                RELAY.trim(account, through);
                trimmed++;
            }
        }

        return trimmed;
    }

    /**
     * Drops, when the account asks, everything of its relay every active device stored, without waiting for
     * maintenance. Events a device has not acknowledged stay.
     *
     * @param accountUuid The account.
     * @return The bytes and events freed.
     */
    public static long[] release(UUID accountUuid)
    {
        String account = accountUuid.toString();
        long floor = RELAY.floor(account);
        Long acked = DeviceAcks.stored(account, DeviceAcks.CHAT);
        long through = acked == null ? floor : Math.min(acked, RELAY.last(account));
        if(through <= floor)
        {
            return new long[]{0, 0};
        }

        long bytes = RELAY.bytes(account);
        long events = RELAY.count(account);
        RELAY.trim(account, through);
        return new long[]{Math.max(0, bytes - RELAY.bytes(account)), Math.max(0, events - RELAY.count(account))};
    }

    /**
     * Sends a local account's envelopes. Each is stored in the sender's own relay (for its other devices) and routed
     * to the peer, stored at once for a local peer that registered the chat, or queued for the peer's server.
     *
     * @param sender The sending account.
     * @param envelopes The envelopes.
     * @return The outcome of each.
     */
    public static List<DirectChatResult> send(AccountRow sender, List<ChatEnvelope> envelopes)
    {
        List<DirectChatResult> results = new ArrayList<>(envelopes.size());
        boolean queued = false;
        for(ChatEnvelope envelope : envelopes)
        {
            requireWellFormed(envelope);
            PeerAddress peer = peerOf(sender.uuid(), envelope.chatUuid());
            if(peer == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
            }

            relay(sender.uuid(), envelope, true);
            if(ServerIdentity.isLocal(peer))
            {
                DirectChatResult local = deliverLocally(envelope, peer, sender.getAddress());
                if(local.delivered() || Outbox.isPermanent(
                        CodedEnumInterface.fromCode(StandardError.class, local.error())))
                {
                    results.add(local);
                    continue;
                }
            }

            long now = System.currentTimeMillis();
            OUTBOUND.put(peer.domain(), sender.uuid() + "/" + envelope.eventUuid(), new OutboundEnvelope(sender.uuid(), peer, envelope, 0,
                    now + Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_RELAY_RETENTION)), now);
            results.add(new DirectChatResult(envelope.eventUuid(), false, 0, null));
            queued = true;
        }

        if(queued)
        {
            ChatDelivery.wake();
        }

        return results;
    }

    /**
     * Deletes everything this server relays for an account that is being erased, waiting outgoing events included.
     *
     * @param accountUuid The account.
     */
    public static void erase(UUID accountUuid)
    {
        String owner = accountUuid.toString();
        RELAY.trim(owner, RELAY.last(owner));
        SEEN.drop(owner);
        SILENT.drop(owner);
        OUTBOUND.removeKeys(key -> key.startsWith(owner + "/"));
    }

    /**
     * Remembers an event the peer refused with CHAT_NOT_READY, so it goes out again as soon as the peer writes in the
     * chat rather than after its backoff.
     *
     * @param sender The local account that sent it.
     * @param chatUuid The chat.
     * @param key The event's key in {@link #OUTBOUND}.
     */
    public static void awaitPeer(String sender, UUID chatUuid, String key)
    {
        Set<String> keys = HELD.get(sender + "/" + chatUuid, ignored -> ConcurrentHashMap.newKeySet());
        if(keys.size() < MAX_HELD)
        {
            keys.add(key);
        }
    }

    /**
     * Makes the events that waited for a peer to set up a chat due now, because an event of the peer shows it did.
     *
     * @param accountUuid The account.
     * @param chatUuid The chat.
     * @param domain The peer's domain.
     */
    private static void releaseHeld(UUID accountUuid, UUID chatUuid, String domain)
    {
        Set<String> keys = HELD.asMap().remove(accountUuid + "/" + chatUuid);
        if(keys == null)
        {
            return;
        }

        for(String key : keys)
        {
            StoreQueue.Item<OutboundEnvelope> item = OUTBOUND.get(domain, key);
            if(item != null)
            {
                OUTBOUND.put(domain, key, item.value(), System.currentTimeMillis());
            }
        }

        ChatDelivery.wake();
    }

    /**
     * Stores an envelope for a local recipient, if the recipient registered the chat with the sender.
     *
     * @param envelope The envelope, already checked for its shape.
     * @param recipient The local recipient.
     * @param sender The account that sent it.
     * @return The outcome.
     */
    public static DirectChatResult deliverLocally(ChatEnvelope envelope, PeerAddress recipient, PeerAddress sender)
    {
        AccountRow peer = AccountManager.getAccountByUsername(recipient.username());
        if(peer == null || !peer.isActive())
        {
            return new DirectChatResult(envelope.eventUuid(), false, StandardError.RECIPIENT_NOT_FOUND.getCode(), "No such account");
        }

        PeerAddress registered = peerOf(peer.uuid(), envelope.chatUuid());
        if(registered == null)
        {
            if(SILENT.get(peer.uuid().toString(), envelope.chatUuid() + "/" + sender) != null)
            {
                return new DirectChatResult(envelope.eventUuid(), true, 0, null);
            }

            return new DirectChatResult(envelope.eventUuid(), false, StandardError.CHAT_NOT_READY.getCode(), "The recipient has not set up this chat yet");
        }

        if(!registered.equals(sender))
        {
            return new DirectChatResult(envelope.eventUuid(), false, StandardError.RECIPIENT_REJECTED.getCode(),
                    "The recipient takes no such chat with the sender");
        }

        if(SEEN.get(peer.uuid().toString(), envelope.chatUuid() + "/" + envelope.eventUuid()) != null)
        {
            return new DirectChatResult(envelope.eventUuid(), true, 0, null);
        }

        long share = Math.max(1, Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_RELAY_MAX_BYTES) / 8 / 1024);

        try
        {
            RateLimiter.acquire("relay/" + peer.uuid() + "/" + sender, (int) Math.min(Integer.MAX_VALUE, share),
                    86_400, Math.min(Integer.MAX_VALUE, envelope.sealed().length / 1024 + 1));
        }
        catch(SocialboxException e)
        {
            return new DirectChatResult(envelope.eventUuid(), false, StandardError.RATE_LIMITED.getCode(),
                    "The sender used its share of the recipient's relay today");
        }

        releaseHeld(peer.uuid(), envelope.chatUuid(), sender.domain());
        boolean blocked = RelationshipManager.isBlocked(peer, sender);
        TransientStore.atomically(() ->
        {
            if(!blocked)
            {
                relay(peer.uuid(), envelope, false);
            }

            SEEN.put(peer.uuid().toString(), envelope.chatUuid() + "/" + envelope.eventUuid(), Boolean.TRUE,
                    System.currentTimeMillis() + ProtocolConstant.CHATS_DEDUP_WINDOW.getValue());
        });

        return new DirectChatResult(envelope.eventUuid(), true, 0, null);
    }
}
