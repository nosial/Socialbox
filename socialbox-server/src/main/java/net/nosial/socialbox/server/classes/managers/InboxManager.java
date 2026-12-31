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

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxBody;
import net.nosial.socialbox.objects.inbox.InboxChange;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.InboxReceipt;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.Alerts;
import net.nosial.socialbox.server.classes.Configuration;
import com.github.benmanes.caffeine.cache.Cache;
import net.nosial.socialbox.server.classes.Caches;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.DeviceAcks;
import net.nosial.socialbox.server.classes.Outbox;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.StoreQueue;
import net.nosial.socialbox.server.classes.stores.StoreStream;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public final class InboxManager
{
    private static final String ERROR_SHAPE = "Deliveries must have the shape of sealed inbox deliveries within the size limits";
    private static final String ERROR_GENERATION = "The delivery is sealed to a generation the recipient does not have";
    private static final String ERROR_QUOTA = "The recipient's mailbox is full";
    private static final String ERROR_ORIGIN_SHARE = "Mail from this domain fills as much of the recipient's mailbox as this server allows";
    private static final Object[] LOCKS = new Object[64];
    private static final int PURGE_PAGE = 256;
    private static final StoreStream<StoredItem> ITEMS = TransientStore.stream("inbox_items", StoredItem.class);
    private static final StoreMap<byte[]> BODIES = TransientStore.map("inbox_bodies", byte[].class);
    private static final StoreMap<String> DELIVERIES = TransientStore.map("inbox_deliveries", String.class);
    private static final StoreMap<Accepted> BLOCKED = TransientStore.map("inbox_blocked", Accepted.class);
    private static final StoreStream<PendingPurge> PURGES = TransientStore.stream("inbox_purges", PendingPurge.class);
    private static final StoreMap<Long> PURGED = TransientStore.map("inbox_purged", Long.class);
    public static final StoreQueue<QueuedDelivery> OUTBOUND = TransientStore.queue("inbox_outbound", QueuedDelivery.class);
    private static final StoreMap<DeliveryResult> RESULTS = TransientStore.map("inbox_results", DeliveryResult.class);
    private static final StoreMap<OriginUsage> ORIGINS = TransientStore.map("inbox_origins", OriginUsage.class);
    private static final Cache<UUID, InboxSettings> SETTINGS = Caches.createIdle();

    static
    {
        for(int i = 0; i < LOCKS.length; i++)
        {
            LOCKS[i] = new Object();
        }
    }

    /**
     * Checks everything a server can see of a delivery before it does any work for it.
     *
     * @param delivery The delivery.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if malformed.
     */
    public static void requireWellFormed(Delivery delivery)
    {
        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        if(delivery == null || !Uuids.isValid(delivery.deliveryUuid()) || delivery.recipient() == null ||
                delivery.recipient().isHost() || delivery.generation() < 1 || delivery.key() == null || !delivery.key().isWellFormed() ||
                !delivery.recipient().equals(delivery.key().recipient()) || delivery.key().wrappedKey().length != Delivery.SEALED_KEY_LENGTH ||
                delivery.summary() == null || !SyncCryptography.isWellFormedSealedValue(delivery.summary().length, limits.getInt(ProtocolConstant.INBOX_MAX_SUMMARY_SIZE)) ||
                delivery.body() == null || !SyncCryptography.isWellFormedSealedValue(delivery.body().length, ProtocolConstant.MAX_CONTENT_SIZE.getInt()) ||
                delivery.category() == null || delivery.category() == InboxCategory.UNKNOWN ||
                (delivery.category() == InboxCategory.ALERT && (delivery.bot() || delivery.size() > Delivery.MAX_ALERT_SIZE)))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_SHAPE);
        }
    }

    /**
     * Returns which categories of messages an account accepts.
     *
     * @param accountUuid The account.
     * @return The settings; everything for an account that never changed them.
     */
    public static InboxSettings getSettings(UUID accountUuid)
    {
        return SETTINGS.get(accountUuid, InboxManager::loadSettings);
    }

    /**
     * Loads an account's inbox settings.
     *
     * @param accountUuid The account.
     * @return The settings, the default ones if it never set any.
     */
    private static InboxSettings loadSettings(UUID accountUuid)
    {
        InboxSettings settings = DatabaseConnection.queryOne("SELECT inbox_accept, inbox_retention FROM account_state WHERE account_uuid=? AND inbox_accept IS NOT NULL",
                resultSet -> InboxSettings.fromBits(resultSet.getInt("inbox_accept"), resultSet.getLong("inbox_retention")), accountUuid);
        return settings == null ? InboxSettings.DEFAULT : settings;
    }

    /**
     * Changes which categories of messages an account accepts. Deliveries already in the mailbox stay.
     *
     * @param accountUuid The account.
     * @param settings The new settings.
     * @return The settings as stored, the retention clamped to this server's bounds.
     */
    public static InboxSettings setSettings(UUID accountUuid, InboxSettings settings)
    {
        long now = System.currentTimeMillis();
        long retention = settings.retention() <= 0 ? 0 : Math.clamp(settings.retention(), Configuration.getLimitsConfiguration().get(ServerLimit.CLEANUP_MIN),
                ProtocolConstant.INBOX_MAX_RETENTION.getValue());
        DatabaseConnection.update("""
                INSERT INTO account_state (account_uuid, inbox_accept, inbox_retention, updated)
                VALUES (?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE inbox_accept=VALUES(inbox_accept), inbox_retention=VALUES(inbox_retention), updated=VALUES(updated)
                """, accountUuid, settings.toBits(), retention, now);
        SETTINGS.invalidate(accountUuid);
        DatabaseConnection.afterCommit(() -> SETTINGS.invalidate(accountUuid));
        return new InboxSettings(settings.message(), settings.share(), settings.invitation(), settings.notification(), retention, settings.bots());
    }

    /**
     * Stores a delivery in a local mailbox. A delivery already accepted is not stored again; the answer is the same.
     *
     * @param recipient The recipient's account.
     * @param delivery The delivery, already checked by {@link #requireWellFormed(Delivery)}.
     * @param origin The domain that delivered it.
     * @param own Whether it is the account's own copy of what it sends, which its incoming settings never refuse.
     * @param sender The sender when this server knows it (one of its own accounts), null when it is sealed. A sender
     *               the recipient blocked gets the answer of an accepted delivery, and nothing is stored.
     * @return The accepted delivery.
     * @throws SocialboxException With RECIPIENT_NOT_FOUND, RECIPIENT_REJECTED, QUOTA_EXCEEDED or RPC_INVALID_ARGUMENTS.
     */
    public static Accepted accept(AccountRow recipient, Delivery delivery, String origin, boolean own, PeerAddress sender)
    {
        if(!recipient.isActive())
        {
            throw new SocialboxException(StandardError.RECIPIENT_NOT_FOUND, "No such recipient");
        }

        InboxSettings settings = own ? null : getSettings(recipient.uuid());
        if(!own && (!settings.accepts(delivery.category()) || (recipient.getAddress().isBot() && !BotPolicy.accepts(recipient.uuid(), delivery.category()))))
        {
            throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "The recipient does not accept " + delivery.category().getName() + " messages");
        }

        if(!own && delivery.bot() && (!settings.bots() || (!ServerIdentity.getDomain().equals(origin) &&
                !Configuration.getBotsConfiguration().acceptRemote())))
        {
            throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "The recipient does not accept mail from bots");
        }

        Generation generation = AccountLogManager.getState(recipient).getGeneration(delivery.generation());
        if(generation == null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_GENERATION);
        }

        String owner = recipient.uuid().toString();
        boolean alert = delivery.category() == InboxCategory.ALERT;
        synchronized(lock(recipient.uuid()))
        {
            String accepted = DELIVERIES.get(owner, origin + "/" + delivery.deliveryUuid());
            if(accepted != null)
            {
                if(alert)
                {
                    return new Accepted(UUID.fromString(accepted), 0, Uuids.time(UUID.fromString(accepted)), false);
                }

                StoreStream.Entry<StoredItem> existing = ITEMS.get(owner, accepted);
                if(existing != null)
                {
                    return new Accepted(existing.value().itemUuid(), existing.seq(), existing.value().received(), false);
                }
            }

            Accepted answered = sender == null ? null : BLOCKED.get(owner, sender + "/" + delivery.deliveryUuid());
            if(answered != null)
            {
                return answered;
            }

            boolean blocked = !own && RelationshipManager.isBlocked(recipient, sender);
            boolean foreign = !own && !ServerIdentity.getDomain().equals(origin);
            if(!alert)
            {
                makeRoom(recipient, delivery, origin, foreign, blocked);
            }

            UUID itemUuid = Uuids.generate();
            long now = System.currentTimeMillis();
            if(blocked)
            {
                Accepted answer = new Accepted(itemUuid, 0, now, false);
                BLOCKED.put(owner, sender + "/" + delivery.deliveryUuid(), answer, now + 2 * ProtocolConstant.INBOX_DELIVERY_LIFETIME.getValue());
                return answer;
            }

            if(alert)
            {
                return new Accepted(itemUuid, TransientStore.atomically(() ->
                {
                    DELIVERIES.put(owner, origin + "/" + delivery.deliveryUuid(), itemUuid.toString(), now + 2 * ProtocolConstant.INBOX_DELIVERY_LIFETIME.getValue());
                    return Alerts.add(recipient.uuid(), itemUuid, delivery, origin);
                }), now, true);
            }

            long modseq = TransientStore.atomically(() ->
            {
                BODIES.put(owner, itemUuid.toString(), delivery.body(), 0);
                long position = ITEMS.put(owner, itemUuid.toString(), new StoredItem(itemUuid, delivery.deliveryUuid(), delivery.generation(),
                        delivery.key().encapsulation(), delivery.key().wrappedKey(), delivery.summary(), delivery.body().length, delivery.size(),
                        origin, delivery.category(), delivery.bot(), now, false, false, delivery.pass() == null ? null : delivery.pass().passUuid(),
                        delivery.pass() == null ? null : delivery.pass().scope()));
                DELIVERIES.put(owner, origin + "/" + delivery.deliveryUuid(), itemUuid.toString(),
                        now + 2 * ProtocolConstant.INBOX_DELIVERY_LIFETIME.getValue());
                if(foreign)
                {
                    OriginUsage held = ORIGINS.get(owner, origin);
                    ORIGINS.put(owner, origin, new OriginUsage((held == null ? 0 : held.items()) + 1, (held == null ? 0 : held.bytes()) + delivery.size()), 0);
                }

                return position;
            });

            return new Accepted(itemUuid, modseq, now, true);
        }
    }

    /**
     * Makes room for a delivery in a mailbox, or refuses it.
     *
     * @param recipient The recipient's account.
     * @param delivery The delivery.
     * @param origin The domain that delivered it.
     * @param foreign Whether that is another domain, which is held to its share.
     * @param blocked Whether the recipient blocked the sender. Nothing is then let go for it.
     * @throws SocialboxException With QUOTA_EXCEEDED if there is no room.
     */
    private static void makeRoom(AccountRow recipient, Delivery delivery, String origin, boolean foreign, boolean blocked)
    {
        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        String owner = recipient.uuid().toString();
        long maxItems = limits.get(ServerLimit.INBOX_MAX_ITEMS);
        long maxBytes = limits.get(ServerLimit.INBOX_MAX_BYTES);
        OriginUsage usage = foreign ? ORIGINS.get(owner, origin) : null;
        if(usage != null && (ITEMS.count(owner) * 2L > maxItems || ITEMS.bytes(owner) * 2 > maxBytes))
        {
            int share = Configuration.getInboxConfiguration().maxOriginShare();
            if((usage.items() + 1) * 100 > maxItems * share || (usage.bytes() + delivery.size()) * 100 > maxBytes * share)
            {
                throw SocialboxException.limit(StandardError.QUOTA_EXCEEDED, ERROR_ORIGIN_SHARE, maxBytes * share / 100);
            }
        }

        if(ITEMS.count(owner) + 1 > maxItems || ITEMS.bytes(owner) + delivery.size() > maxBytes)
        {
            List<StoreStream.Entry<StoredItem>> victims = roomVictims(recipient.uuid(), delivery.size(), limits);
            long freedBytes = 0;
            for(StoreStream.Entry<StoredItem> victim : victims)
            {
                freedBytes += victim.value().size();
            }

            boolean fits = ITEMS.count(owner) - victims.size() + 1 <= maxItems && ITEMS.bytes(owner) - freedBytes + delivery.size() <= maxBytes;
            List<StoreStream.Entry<StoredItem>> notification = fits || delivery.category() != InboxCategory.NOTIFICATION ? List.of() :
                    oldestNotification(recipient.uuid(), origin);
            if(!fits && notification.isEmpty())
            {
                throw SocialboxException.limit(StandardError.QUOTA_EXCEEDED, ERROR_QUOTA, maxBytes);
            }

            if(!blocked)
            {
                forget(recipient.uuid(), victims);
                if(!notification.isEmpty())
                {
                    forget(recipient.uuid(), notification);
                }
            }
        }
    }

    /**
     * Returns the mailbox's current position, which is its newest modseq.
     *
     * @param accountUuid The account.
     * @return The position.
     */
    public static long head(UUID accountUuid)
    {
        return ITEMS.last(accountUuid.toString());
    }

    /**
     * Returns how much of the mailbox an account uses.
     *
     * @param accountUuid The account.
     * @return The items and their bytes.
     */
    public static long[] usage(UUID accountUuid)
    {
        return new long[]{ITEMS.count(accountUuid.toString()), ITEMS.bytes(accountUuid.toString())};
    }

    /**
     * Lists the mailbox's items changed after a cursor, oldest change first, tombstones included, without bodies. A
     * cursor older than the newest purged tombstone is answered with {@code reset}.
     *
     * @param accountUuid The account.
     * @param after The cursor (a modseq), 0 for everything.
     * @param limit The page size.
     * @return The page.
     */
    public static CursorPage<InboxItem> list(UUID accountUuid, long after, int limit)
    {
        String owner = accountUuid.toString();
        Long purged = PURGED.get(owner, "");
        if(after > 0 && purged != null && after < purged)
        {
            return new CursorPage<>(List.of(), 0, false, true);
        }

        AccountRow peer = AccountManager.getAccount(accountUuid);
        List<InboxItem> rows = new ArrayList<>();
        for(StoreStream.Entry<StoredItem> entry : ITEMS.after(owner, after, limit + 1))
        {
            rows.add(toItem(entry, peer));
        }

        long head = ITEMS.last(owner);
        if(rows.isEmpty() && after > head)
        {
            return new CursorPage<>(List.of(), 0, false, true);
        }

        return CursorPage.of(rows, after, limit, InboxItem::modseq, item -> 512L + (item.summary() == null ? 0 : item.summary().length), Configuration.getLimitsConfiguration().getPageBytes());
    }

    /**
     * Returns the sealed bodies of items. Unknown and deleted items are left out.
     *
     * @param accountUuid The account.
     * @param itemUuids The items.
     * @return The bodies.
     */
    public static List<InboxBody> getBodies(UUID accountUuid, List<UUID> itemUuids)
    {
        List<InboxBody> bodies = new ArrayList<>(itemUuids.size());
        for(UUID itemUuid : itemUuids)
        {
            byte[] body = BODIES.get(accountUuid.toString(), itemUuid.toString());
            if(body != null)
            {
                bodies.add(new InboxBody(itemUuid, body));
            }
        }

        return bodies;
    }

    /**
     * Deletes items for good. Their sealed data is dropped and a tombstone keeps their place in the change sequence
     * until every session has seen it.
     *
     * @param accountUuid The account.
     * @param itemUuids The items.
     * @return The changes, one per deleted item.
     */
    public static List<InboxChange> delete(UUID accountUuid, List<UUID> itemUuids)
    {
        String owner = accountUuid.toString();
        List<InboxChange> changes = new ArrayList<>();
        synchronized(lock(accountUuid))
        {
            for(UUID itemUuid : itemUuids)
            {
                StoreStream.Entry<StoredItem> entry = ITEMS.get(owner, itemUuid.toString());
                if(entry == null || entry.value().deleted())
                {
                    continue;
                }

                StoredItem item = entry.value();
                long modseq = TransientStore.atomically(() ->
                {
                    BODIES.remove(owner, itemUuid.toString());
                    releaseOrigin(owner, item);
                    long position = ITEMS.put(owner, itemUuid.toString(), new StoredItem(itemUuid, item.deliveryUuid(), item.generation(), null, null,
                            null, 0, 0, item.origin(), item.category(), item.bot(), item.received(), true, false, null, null));
                    PURGES.append(owner, new PendingPurge(itemUuid, System.currentTimeMillis() + tombstoneRetention()));
                    return position;
                });
                changes.add(new InboxChange(itemUuid, modseq));
            }
        }

        return changes;
    }

    /**
     * Forgets items the server no longer has to hold. Unlike a deletion, no tombstone is written, so devices keep
     * the copies they stored. Only items every active device acknowledged are forgotten.
     *
     * @param accountUuid The account.
     * @param entries The items.
     * @return How many were forgotten.
     */
    private static int forget(UUID accountUuid, List<StoreStream.Entry<StoredItem>> entries)
    {
        String owner = accountUuid.toString();
        int forgotten = 0;
        synchronized(lock(accountUuid))
        {
            for(StoreStream.Entry<StoredItem> entry : entries)
            {
                StoredItem item = entry.value();
                if(item.deleted() || ITEMS.get(owner, item.itemUuid().toString()) == null)
                {
                    continue;
                }

                TransientStore.atomically(() ->
                {
                    BODIES.remove(owner, item.itemUuid().toString());
                    releaseOrigin(owner, item);
                    long modseq = ITEMS.put(owner, item.itemUuid().toString(), new StoredItem(item.itemUuid(), item.deliveryUuid(), item.generation(),
                            null, null, null, 0, 0, item.origin(), item.category(), item.bot(), item.received(), true, true, null, null));
                    PURGES.append(owner, new PendingPurge(item.itemUuid(), System.currentTimeMillis() + tombstoneRetention()));
                });
                forgotten++;
            }
        }

        return forgotten;
    }

    /**
     * Takes a live item out of its domain's share of the mailbox, as it is deleted or let go.
     *
     * @param owner The mailbox.
     * @param item The item, before it changes.
     */
    private static void releaseOrigin(String owner, StoredItem item)
    {
        OriginUsage held = item.origin() == null ? null : ORIGINS.get(owner, item.origin());
        if(held == null)
        {
            return;
        }

        if(held.items() <= 1)
        {
            ORIGINS.remove(owner, item.origin());
        }
        else
        {
            ORIGINS.put(owner, item.origin(), new OriginUsage(held.items() - 1, Math.max(0, held.bytes() - item.size())), 0);
        }
    }

    /**
     * Records how far a device of an account stored the mailbox.
     *
     * @param deviceUuid The device.
     * @param accountUuid The account.
     * @param position The modseq it stored through.
     */
    public static void ack(UUID deviceUuid, UUID accountUuid, long position)
    {
        DeviceAcks.ack(deviceUuid, accountUuid, DeviceAcks.INBOX, Math.min(position, ITEMS.last(accountUuid.toString())));
    }

    /**
     * Forgets mail every active device of its account stored and that is older than the account's retention. The
     * devices keep their copies. Accounts that keep mail until deleted (retention 0) are left alone.
     *
     * @return The items removed.
     */
    public static int expire()
    {
        long now = System.currentTimeMillis();
        int removed = 0;
        for(String owner : ITEMS.owners())
        {
            UUID accountUuid = UUID.fromString(owner);
            long retention = getSettings(accountUuid).retention();
            Long stored = retention <= 0 ? null : DeviceAcks.stored(owner, DeviceAcks.INBOX);
            if(stored == null || stored <= 0)
            {
                continue;
            }

            List<StoreStream.Entry<StoredItem>> items = new ArrayList<>();
            for(StoreStream.Entry<StoredItem> entry : ITEMS.after(owner, 0, 1000, item -> !item.deleted()))
            {
                if(entry.seq() > stored)
                {
                    break;
                }

                if(entry.value().received() < now - retention)
                {
                    items.add(entry);
                }
            }

            removed += forget(accountUuid, items);
        }

        return removed;
    }

    /**
     * Returns the mail to let go of to make room for a delivery. It is the oldest mail every active device archived,
     * until the mailbox is back under nine tenths of its limits. Nothing is changed; the caller forgets them.
     *
     * @param accountUuid The account.
     * @param size The delivery's size.
     * @param limits The limits.
     * @return The items to forget, oldest first.
     */
    private static List<StoreStream.Entry<StoredItem>> roomVictims(UUID accountUuid, long size, LimitsConfiguration limits)
    {
        String owner = accountUuid.toString();
        Long stored = DeviceAcks.stored(owner, DeviceAcks.INBOX);
        if(stored == null || stored <= 0)
        {
            return List.of();
        }

        long bytesNeeded = ITEMS.bytes(owner) + size - limits.get(ServerLimit.INBOX_MAX_BYTES) * 9 / 10;
        long itemsNeeded = ITEMS.count(owner) + 1 - limits.get(ServerLimit.INBOX_MAX_ITEMS) * 9 / 10;
        long freedBytes = 0;
        long freedItems = 0;
        List<StoreStream.Entry<StoredItem>> victims = new ArrayList<>();
        for(StoreStream.Entry<StoredItem> entry : (Iterable<StoreStream.Entry<StoredItem>>) ITEMS.scan(owner, 0, 5000, item -> !item.deleted())::iterator)
        {
            if(entry.seq() > stored || (freedBytes >= bytesNeeded && freedItems >= itemsNeeded))
            {
                break;
            }

            freedBytes += entry.value().size();
            freedItems++;
            victims.add(entry);
        }

        return victims;
    }

    /**
     * Drops the whole mailbox of an account being erased: its items, bodies, delivery index, purge queue and origin
     * shares. Delivery results of mail it sent expire on their own.
     *
     * @param accountUuid The account.
     */
    public static void erase(UUID accountUuid)
    {
        String owner = accountUuid.toString();
        ITEMS.trim(owner, ITEMS.last(owner));
        PURGES.trim(owner, PURGES.last(owner));
        for(StoreMap<?> map : List.of(BODIES, DELIVERIES, BLOCKED, PURGED, ORIGINS, RESULTS))
        {
            map.drop(owner);
        }

        OUTBOUND.removeKeys(key -> key.startsWith(owner + "/"));
    }

    /**
     * Forgets, when the account asks, all mail every active device of the account stored, whatever its retention. The
     * devices keep their copies, and a device that never stored an item finds its marker and asks the others. Mail a
     * device has not acknowledged stays.
     *
     * @param accountUuid The account.
     * @return The bytes and items freed.
     */
    public static long[] release(UUID accountUuid)
    {
        String owner = accountUuid.toString();
        Long stored = DeviceAcks.stored(owner, DeviceAcks.INBOX);
        if(stored == null || stored <= 0)
        {
            return new long[]{0, 0};
        }

        long bytes = ITEMS.bytes(owner);
        long items = 0;
        long after = 0;
        for(int round = 0; round < 40; round++)
        {
            List<StoreStream.Entry<StoredItem>> page = new ArrayList<>();
            for(StoreStream.Entry<StoredItem> entry : ITEMS.after(owner, after, 5000, item -> !item.deleted()))
            {
                if(entry.seq() > stored)
                {
                    break;
                }

                page.add(entry);
            }

            if(page.isEmpty())
            {
                break;
            }

            after = page.getLast().seq();
            items += forget(accountUuid, page);
        }

        return new long[]{Math.max(0, bytes - ITEMS.bytes(owner)), items};
    }

    /**
     * Returns the account's oldest notification from one domain, which a new one from that domain replaces in a mailbox
     * full of unarchived mail. It is forgotten, not deleted, so devices that stored it keep it.
     *
     * @param accountUuid The account.
     * @param origin The domain the new notification comes from.
     * @return The oldest notification, or an empty list.
     */
    private static List<StoreStream.Entry<StoredItem>> oldestNotification(UUID accountUuid, String origin)
    {
        return ITEMS.after(accountUuid.toString(), 0, 1, item -> !item.deleted() && item.category() == InboxCategory.NOTIFICATION &&
                origin.equals(item.origin()));
    }

    /**
     * Purges mailbox tombstones past their retention; finished outbound deliveries expire by themselves.
     *
     * @return The number of purged tombstones.
     */
    public static int purgeTombstones()
    {
        long now = System.currentTimeMillis();
        int purged = 0;
        for(String owner : PURGES.owners())
        {
            long floor = PURGES.floor(owner);
            if(floor >= PURGES.last(owner))
            {
                continue;
            }

            Long highest = PURGED.get(owner, "");
            long newest = highest == null ? 0 : highest;
            boolean due = true;
            while(due)
            {
                List<StoreStream.Entry<PendingPurge>> page = PURGES.after(owner, floor, PURGE_PAGE);
                due = page.size() == PURGE_PAGE;
                for(StoreStream.Entry<PendingPurge> pending : page)
                {
                    if(pending.value().due() > now)
                    {
                        due = false;
                        break;
                    }

                    StoreStream.Entry<StoredItem> entry = ITEMS.get(owner, pending.value().itemUuid().toString());
                    if(entry != null && entry.value().deleted())
                    {
                        TransientStore.atomically(() ->
                        {
                            ITEMS.remove(owner, entry.seq());
                            DELIVERIES.remove(owner, entry.value().origin() + "/" + entry.value().deliveryUuid());
                        });
                        newest = Math.max(newest, entry.seq());
                        purged++;
                    }

                    floor = pending.seq();
                }
            }

            PURGES.trim(owner, floor);
            if(highest == null ? newest > 0 : newest > highest)
            {
                PURGED.put(owner, "", newest, 0);
            }
        }

        return purged;
    }

    /**
     * Returns how long tombstones are kept.
     *
     * @return The time (ms).
     */
    private static long tombstoneRetention()
    {
        return Math.max(Configuration.getInboxConfiguration().tombstoneRetention(), Configuration.getLimitsConfiguration().get(ServerProperty.SESSION_LIFETIME));
    }

    /**
     * Queues a delivery to another domain.
     *
     * @param sender The sending account.
     * @param delivery The delivery, already checked by {@link #requireWellFormed(Delivery)}.
     * @return The queued delivery's result.
     */
    public static DeliveryResult enqueue(AccountRow sender, Delivery delivery)
    {
        DeliveryResult existing = getDelivery(sender.uuid(), delivery.deliveryUuid());
        if(existing != null)
        {
            return existing;
        }

        long now = System.currentTimeMillis();
        long expires = now + (delivery.category() == InboxCategory.ALERT ? ProtocolConstant.ALERTS_LIFETIME : ProtocolConstant.INBOX_DELIVERY_LIFETIME).getValue();
        DeliveryResult queued = new DeliveryResult(delivery.deliveryUuid(), delivery.recipient(), DeliveryStatus.QUEUED, 0, null, null, now);
        TransientStore.atomically(() ->
        {
            RESULTS.put(sender.uuid().toString(), delivery.deliveryUuid().toString(), queued, expires + resultRetention());
            OUTBOUND.put(delivery.recipient().domain(), sender.uuid() + "/" + delivery.deliveryUuid(), new QueuedDelivery(sender.uuid(), delivery, 0, expires),
                    now);
        });
        return queued;
    }

    /**
     * Claims due deliveries for an attempt. They are leased (moved forward in time) so a crashed attempt is retried
     * after the lease.
     *
     * @param limit The most deliveries.
     * @param lease How long the claim lasts (ms).
     * @param free Which deliveries may be claimed, by key (none with an attempt running).
     * @return The claimed deliveries.
     */
    public static List<Outbound> claimDue(int limit, long lease, Predicate<String> free)
    {
        List<Outbound> claimed = new ArrayList<>();
        for(StoreQueue.Item<QueuedDelivery> item : OUTBOUND.claim(System.currentTimeMillis(), lease, limit, (owner, key) -> free.test(key)))
        {
            QueuedDelivery queued = item.value();
            claimed.add(new Outbound(queued.sender(), queued.delivery().deliveryUuid(), item.owner(), queued.delivery().recipient(), queued.delivery(),
                    queued.attempts(), queued.expires()));
        }

        return claimed;
    }

    /**
     * Records a successful delivery and drops its payload.
     *
     * @param outbound The delivery.
     * @param receipt The recipient server's receipt.
     * @return The result.
     */
    public static DeliveryResult markDelivered(Outbound outbound, InboxReceipt receipt)
    {
        long now = System.currentTimeMillis();
        DeliveryResult result = new DeliveryResult(outbound.deliveryUuid(), outbound.recipient(), DeliveryStatus.DELIVERED, 0, null, receipt, now);
        TransientStore.atomically(() ->
        {
            RESULTS.put(outbound.sender().toString(), outbound.deliveryUuid().toString(), result, now + resultRetention());
            OUTBOUND.remove(outbound.domain(), outbound.sender() + "/" + outbound.deliveryUuid());
        });
        return result;
    }

    /**
     * Records a failed attempt. The delivery is retried later with backoff, or failed for good if the error is
     * permanent or the delivery lifetime is over.
     *
     * @param outbound The delivery.
     * @param error The error.
     * @param message Its description.
     * @param permanent Whether retrying cannot help.
     * @param retryAfter The peer's {@code retry_after} in seconds, may be null.
     * @return The result if the delivery failed for good, null if it will be retried.
     */
    public static DeliveryResult markFailed(Outbound outbound, StandardError error, String message, boolean permanent, Long retryAfter)
    {
        long now = System.currentTimeMillis();
        int attempts = outbound.attempts() + 1;
        long next = now + Outbox.backoff(attempts, retryAfter);
        String trimmed = message == null ? null : message.substring(0, Math.min(message.length(), 500));
        String key = outbound.sender() + "/" + outbound.deliveryUuid();
        if(permanent || next >= outbound.expires())
        {
            StandardError finalError = permanent ? error : StandardError.DELIVERY_EXPIRED;
            DeliveryResult result = new DeliveryResult(outbound.deliveryUuid(), outbound.recipient(), DeliveryStatus.FAILED, finalError.getCode(), trimmed,
                    null, now);
            TransientStore.atomically(() ->
            {
                RESULTS.put(outbound.sender().toString(), outbound.deliveryUuid().toString(), result, now + resultRetention());
                OUTBOUND.remove(outbound.domain(), key);
            });
            return result;
        }

        TransientStore.atomically(() ->
        {
            RESULTS.put(outbound.sender().toString(), outbound.deliveryUuid().toString(), new DeliveryResult(outbound.deliveryUuid(), outbound.recipient(),
                    DeliveryStatus.QUEUED, error.getCode(), trimmed, null, now), outbound.expires() + resultRetention());
            OUTBOUND.put(outbound.domain(), key, new QueuedDelivery(outbound.sender(), outbound.delivery(), attempts, outbound.expires()), next);
        });
        return null;
    }

    /**
     * Returns the outcome of one of an account's outgoing deliveries.
     *
     * @param senderUuid The account.
     * @param deliveryUuid The delivery.
     * @return The result, or null if unknown.
     */
    public static DeliveryResult getDelivery(UUID senderUuid, UUID deliveryUuid)
    {
        return RESULTS.get(senderUuid.toString(), deliveryUuid.toString());
    }

    /**
     * Returns the outcomes of an account's outgoing deliveries. Unknown ones are left out.
     *
     * @param senderUuid The account.
     * @param deliveryUuids The deliveries.
     * @return The results.
     */
    public static List<DeliveryResult> getDeliveries(UUID senderUuid, List<UUID> deliveryUuids)
    {
        List<DeliveryResult> results = new ArrayList<>(deliveryUuids.size());
        for(UUID deliveryUuid : deliveryUuids)
        {
            DeliveryResult result = getDelivery(senderUuid, deliveryUuid);
            if(result != null)
            {
                results.add(result);
            }
        }

        return results;
    }

    /**
     * Returns how long the outcome of a finished delivery is kept for its sender's sessions to read.
     *
     * @return The time (ms).
     */
    private static long resultRetention()
    {
        return ProtocolConstant.INBOX_DELIVERY_LIFETIME.getValue();
    }

    /**
     * Returns the lock of an account's mailbox.
     *
     * @param accountUuid The account.
     * @return The lock.
     */
    private static Object lock(UUID accountUuid)
    {
        return LOCKS[Math.floorMod(accountUuid.hashCode(), LOCKS.length)];
    }

    /**
     * Returns a stored item as clients see it.
     *
     * @param entry The stored item.
     * @param peer The mailbox's account.
     * @return The item.
     */
    private static InboxItem toItem(StoreStream.Entry<StoredItem> entry, AccountRow peer)
    {
        StoredItem item = entry.value();
        SealedKey key = item.deleted() || item.keyEncapsulation() == null || peer == null ? null :
                new SealedKey(peer.getAddress(), item.keyEncapsulation(), item.keyWrapped());
        return new InboxItem(item.itemUuid(), item.deliveryUuid(), item.generation(), key, item.deleted() ? null : item.summary(), item.bodySize(),
                item.origin(), item.received(), entry.seq(), item.deleted(), item.category(), item.bot(), item.forgotten(), item.deleted() ? null : item.passUuid(), null,
                item.deleted() ? null : item.passScope());
    }

    /**
     * A delivery that was accepted into a mailbox.
     *
     * @param itemUuid The item it became.
     * @param modseq Its position.
     * @param received When it arrived (ms).
     * @param isNew Whether it was stored now (false for a repeated delivery).
     */
    public record Accepted(UUID itemUuid, long modseq, long received, boolean isNew)
    {
    }

    /**
     * A claimed outbound delivery.
     *
     * @param sender The sending account.
     * @param deliveryUuid The delivery.
     * @param domain The recipient's domain.
     * @param recipient The recipient.
     * @param delivery The sealed delivery.
     * @param attempts The attempts made before.
     * @param expires When it is given up (ms).
     */
    public record Outbound(UUID sender, UUID deliveryUuid, String domain, PeerAddress recipient, Delivery delivery, int attempts, long expires)
    {
        /**
         * Returns the delivery's key in the outbound queue.
         *
         * @return The key.
         */
        public String key()
        {
            return this.sender + "/" + this.deliveryUuid;
        }
    }

    /**
     * A mailbox item as stored; its modseq is its position in the mailbox's stream, and its body is kept apart.
     *
     * @param itemUuid The item.
     * @param deliveryUuid The delivery it came from.
     * @param generation The generation of the key it is sealed to.
     * @param keyEncapsulation The key encapsulation of the sealed message key, null for a tombstone.
     * @param keyWrapped The wrapped message key, null for a tombstone.
     * @param summary The sealed summary, null for a tombstone.
     * @param bodySize The sealed body's size.
     * @param size The bytes it counts against the quota.
     * @param origin The domain that delivered it.
     * @param category The category it was delivered as.
     * @param bot Whether the delivery says it is from a bot.
     * @param received When it arrived.
     * @param deleted Whether it is a tombstone.
     * @param forgotten Whether the server let it go after the account's devices stored it.
     * @param passUuid The reach pass it came with, null for none.
     * @param passScope The pass's scope, null for a whole pass.
     */
    public record StoredItem(UUID itemUuid, UUID deliveryUuid, long generation, byte[] keyEncapsulation, byte[] keyWrapped, byte[] summary, long bodySize,
                             long size, String origin, InboxCategory category, boolean bot, long received, boolean deleted, boolean forgotten,
                             UUID passUuid, UUID passScope)
    {
    }

    /**
     * A tombstone waiting for its retention to end.
     *
     * @param itemUuid The deleted or forgotten item.
     * @param due When it may be purged.
     */
    public record PendingPurge(UUID itemUuid, long due)
    {
    }

    /**
     * What one other domain holds in a mailbox.
     *
     * @param items Its live items.
     * @param bytes Their sizes.
     */
    public record OriginUsage(long items, long bytes)
    {
    }

    /**
     * A delivery waiting for another server.
     *
     * @param sender The sending account.
     * @param delivery The sealed delivery.
     * @param attempts The attempts made.
     * @param expires When it is given up.
     */
    public record QueuedDelivery(UUID sender, Delivery delivery, int attempts, long expires)
    {
    }
}
