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

import net.nosial.socialbox.objects.CursorPage;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.classes.SpaceRoles;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.chats.ChatRosterEventType;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.notifications.NotificationCommand;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementSpaceInfo;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatCursor;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatRosterBatch;
import net.nosial.socialbox.objects.chats.ChatRosterChange;
import net.nosial.socialbox.objects.chats.ChatService;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.ChatRosters;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ContainerRefs;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.JoinRequests;
import net.nosial.socialbox.server.classes.Notifications;
import net.nosial.socialbox.server.classes.SpaceSigners;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.SpacePictures;
import net.nosial.socialbox.server.classes.SpaceIds;
import net.nosial.socialbox.server.classes.SpaceReads;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

public final class ChatManager
{
    private static final Logger log = LoggerFactory.getLogger(ChatManager.class);
    private static final String ERROR_NOT_FOUND = "No such chat";
    private static final int TAIL = 128;
    private static final String TAIL_READ = "tail";
    private static final String CLEANUP_CURSOR = "chat_cleanup_cursor";
    private static final int CLEANUP_BATCH = 500;

    private static final ToLongFunction<Row> ROW_BYTES = row -> 256L + (row.content() == null ? 0 : row.content().length) + row.serviceBytes();
    private static final Cache<String, ChatState> STATES = Caffeine.newBuilder().maximumSize(10_000).expireAfterAccess(Duration.ofMinutes(30)).build();
    private static final Cache<String, Boolean> ROSTER = Caffeine.newBuilder().maximumSize(500_000).expireAfterWrite(Duration.ofMinutes(10)).build();
    private static final Cache<String, Long> LAST_POST = Caffeine.newBuilder().maximumSize(500_000).expireAfterWrite(Duration.ofDays(1)).build();

    /**
     * Returns whether a public chat uses a name on this server.
     *
     * @param name The name.
     * @return True if taken.
     */
    public static boolean exists(String name)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM chats WHERE name=?", name.toLowerCase(Locale.ROOT)) > 0;
    }

    /**
     * Returns the state of a public chat of this server, replayed from its log.
     *
     * @param chat The chat.
     * @return The state, null if there is no such chat.
     */
    public static ChatState state(ChatAddress chat)
    {
        if(chat.isPrivate() || !chat.domain().equals(ServerIdentity.getDomain()))
        {
            return null;
        }

        return STATES.get(chat.toString(), key -> DatabaseConnection.count("SELECT COUNT(*) FROM chats WHERE address=? AND withheld=0", key) == 0 ? null :
                ChatState.empty(chat).apply(getLog(chat, -1, Integer.MAX_VALUE)));
    }

    /**
     * Returns the state of a chat that must exist, for a writer holding its row lock. It catches the cached state up
     * with the log entries committed after it (one indexed query) instead of replaying the whole log.
     *
     * @param chat The chat.
     * @return The state.
     */
    private static ChatState current(ChatAddress chat)
    {
        ChatState cached = STATES.getIfPresent(chat.toString());
        if(cached == null)
        {
            return require(chat);
        }

        ChatState state = cached.apply(getLog(chat, cached.getSeq(), Integer.MAX_VALUE));
        if(!state.exists())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        return state;
    }

    /**
     * Caches a state unless a newer one is cached already, so a reader that replayed an older log never overwrites a
     * writer's newer state.
     *
     * @param chat The chat.
     * @param state The state.
     * @return The cached state.
     */
    private static ChatState cache(ChatAddress chat, ChatState state)
    {
        return STATES.asMap().merge(chat.toString(), state, (cached, fresh) -> fresh.getSeq() >= cached.getSeq() ? fresh : cached);
    }

    /**
     * Returns the state of a chat that must exist.
     *
     * @param chat The chat.
     * @return The state.
     * @throws SocialboxException With NOT_FOUND if there is no such chat, SPACE_WITHHELD if the server withheld it.
     */
    public static ChatState require(ChatAddress chat)
    {
        ChatState state = state(chat);
        if(state == null && isWithheld(chat))
        {
            throw new SocialboxException(StandardError.SPACE_WITHHELD, "This server withheld the chat");
        }

        if(state == null || !state.exists())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        return state;
    }

    /**
     * Returns the public chats of this server an account is on the roster of, most recently joined first.
     *
     * @param account The account.
     * @param limit The most chats.
     * @return The chat addresses.
     */
    public static List<String> joinedChats(PeerAddress account, int limit)
    {
        return DatabaseConnection.query("""
                SELECT c.address
                FROM chat_members m
                JOIN chats c ON c.id=m.chat_id
                WHERE m.address=?
                ORDER BY m.joined DESC LIMIT ?
                """, resultSet -> resultSet.getString("address"), account, limit);
    }

    /**
     * Returns whether an account is on a chat's roster.
     *
     * @param chat The chat.
     * @param account The account.
     * @return True if it joined.
     */
    public static boolean isJoined(ChatAddress chat, PeerAddress account)
    {
        if(account == null)
        {
            return false;
        }

        return ROSTER.get(chat + "|" + account, key -> DatabaseConnection.count("SELECT COUNT(*) FROM chat_members WHERE chat_id=? AND address=?", id(chat),
                account) > 0);
    }

    /**
     * Forgets the cached roster places of an address whose account is gone ({@code Federation}).
     *
     * @param address The address.
     */
    public static void forget(PeerAddress address)
    {
        String suffix = "|" + address;
        ROSTER.asMap().keySet().removeIf(key -> key.endsWith(suffix));
    }

    /**
     * Returns when an account joined a public chat's roster.
     *
     * @param chat The chat.
     * @param account The account.
     * @return The time (ms), null if it is not on the roster.
     */
    private static Long joinedAt(ChatAddress chat, PeerAddress account)
    {
        return DatabaseConnection.queryOne("SELECT joined FROM chat_members WHERE chat_id=? AND address=?", resultSet -> resultSet.getLong("joined"), id(chat),
                account);
    }

    /**
     * Requires an account to take part in a chat before it reads the chat's messages. A public group is public to
     * find and to join, but only its participants read and follow it.
     *
     * @param chat The chat.
     * @param viewer The reading account, null if anonymous.
     * @return The chat's state.
     * @throws SocialboxException With NOT_FOUND if there is no such chat, FORBIDDEN if the viewer is not a participant.
     */
    public static ChatState requireReader(ChatAddress chat, PeerAddress viewer)
    {
        ChatState state = require(chat);
        if(!isJoined(chat, viewer) || (viewer != null && state.roleOf(viewer) == SpaceRole.BANNED))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Join the chat to read it");
        }

        return state;
    }

    /**
     * Requires that an account may look at a chat, meaning its information, log and roster. Those are public, except
     * that a bot sees only the chats it administers or is invited to administer.
     *
     * @param chat The chat.
     * @param viewer The account, null if anonymous.
     * @throws SocialboxException With NOT_FOUND if there is no such chat, FORBIDDEN if the viewer is a bot of no part in it.
     */
    public static void requireVisible(ChatAddress chat, PeerAddress viewer)
    {
        ChatState state = require(chat);
        if(viewer != null && viewer.isBot() && !SpaceRoles.mayBotRead(state, viewer))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "A bot sees only the chats it administers");
        }
    }

    /**
     * Creates a public chat from its signed CREATE entry; its actor becomes the owner and its first member.
     *
     * @param session The creating session.
     * @param entry The entry.
     * @return The chat's information.
     */
    public static ChatInfo create(SessionRow session, ChatEntry entry)
    {
        ChatAddress chat = entry.chat();
        if(entry.settings() != null)
        {
            Spaces.requireCleanup(entry.settings().cleanup());
            SpacePictures.requireNone(entry.settings());
        }

        if(entry.type() != ChatEntryType.CREATE || chat.isPrivate() || !chat.domain().equals(ServerIdentity.getDomain()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A public chat of this server is created by a CREATE entry");
        }

        Spaces.requireCreator(session, entry);
        if(!ServerIdentity.isLocal(entry.actor()) && !Configuration.getLimitsConfiguration().getFlag(ServerProperty.CHATS_REMOTE_CREATE))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "This server creates chats for its own accounts only");
        }

        Spaces.claimOwnership(() -> Spaces.claimName(chat.name(), () ->
        {
            Spaces.requireNameFree(chat.name(), chat.domain());
            requireOwnedBelowLimit(entry.actor());
            ChatState created = ChatState.empty(chat).apply(entry);
            long now = System.currentTimeMillis();
            DatabaseConnection.transaction(() ->
            {
                int inserted = DatabaseConnection.update("INSERT IGNORE INTO chats (id, address, name, created) VALUES (NEXT VALUE FOR space_ids, ?, ?, ?)",
                        chat, chat.name(), now);
                if(inserted == 0)
                {
                    throw new SocialboxException(StandardError.NAME_TAKEN, Spaces.ERROR_NAME_TAKEN);
                }

                store(chat, created, List.of(entry));
                DatabaseConnection.update("INSERT INTO chat_members (chat_id, address, joined) VALUES (?, ?, ?)", id(chat), entry.actor(), now);
                DatabaseConnection.update("UPDATE chats SET members=1 WHERE address=?", chat);
            });
            return null;
        }));

        ROSTER.put(chat + "|" + entry.actor(), true);
        SpaceSigners.record(id(chat), session);
        return info(chat);
    }

    /**
     * Appends signed governance entries, each by the session's own account.
     *
     * @param session The session.
     * @param chat The chat.
     * @param entries The entries.
     * @param picture The image of the new picture an entry names, null if none.
     * @return The chat's information afterwards.
     */
    public static ChatInfo append(SessionRow session, ChatAddress chat, List<ChatEntry> entries, byte[] picture)
    {
        Spaces.requireAppendable(session, entries);
        ChatState before = require(chat);
        Spaces.requireCurrentHolder(before, session);
        SpacePictures.verifyNew(chat.toString(), before, session.getAddress(), entries.stream().filter(entry -> entry.type() == ChatEntryType.SETTINGS)
                .map(ChatEntry::settings).filter(Objects::nonNull).toList(), picture);

        Supplier<ChatState> change = () -> DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
        {
            ChatState state = current(chat);
            for(ChatEntry entry : entries)
            {
                switch(entry.type())
                {
                    case CREATE, REKEY, PURGE, LEAVE -> throw new SocialboxException(StandardError.SPACE_LOG_INVALID,
                            "Not an entry of an existing public chat");
                    case ROLE, TRANSFER ->
                    {
                        // Roles go to roster members (or administrators being changed); a kick names a roster member
                        if(state.roleOf(entry.target()) == SpaceRole.VISITOR && !isJoined(chat, entry.target()))
                        {
                            throw new SocialboxException(StandardError.SPACE_LOG_INVALID, entry.role() == SpaceRole.VISITOR ?
                                    "The account is not on the roster" : "Only members get a role");
                        }

                        if(entry.type() == ChatEntryType.TRANSFER)
                        {
                            requireOwnedBelowLimit(entry.target());
                        }
                    }
                    default ->
                    {
                    }
                }

                if(ChatRules.actsOnMessage(entry.type()))
                {
                    Row row = getRow(chat, entry.messageUuid());
                    String refusal = ChatRules.checkMessageEntry(entry, row == null ? null : new ChatRules.Target(row.message().author(),
                            row.message().type(), row.deleted()));
                    if(refusal != null)
                    {
                        throw new SocialboxException(StandardError.SPACE_LOG_INVALID, refusal);
                    }
                }

                state = state.apply(entry);
            }

            store(chat, state, entries);
            if(entries.stream().anyMatch(entry -> entry.type() == ChatEntryType.SETTINGS || entry.type() == ChatEntryType.DELETE))
            {
                SpacePictures.apply(chat.toString(), state.isDeleted() ? null : state.getSettings().picture(), picture);
            }

            for(ChatEntry entry : entries)
            {
                switch(entry.type())
                {
                    // A ban, and a kick (the visitor role), take the account off the roster; a kicked account may come back
                    case BAN -> leaveRoster(chat, entry.target());
                    case ROLE ->
                    {
                        if(entry.role() == SpaceRole.VISITOR)
                        {
                            leaveRoster(chat, entry.target());
                        }
                    }
                    // Accepting an invitation as administrator puts the account on the roster with its role, at once
                    case JOIN -> joinRoster(chat, entry.actor());
                    default ->
                    {
                    }
                }
            }

            return state;
        });
        ChatState result = entries.stream().anyMatch(entry -> entry.type() == ChatEntryType.TRANSFER) ? Spaces.claimOwnership(change) : change.get();
        SpaceSigners.record(id(chat), session);

        SocialboxServer.EXECUTOR.execute(() -> entries.forEach(entry -> notifyEntry(chat, entry, result)));
        entries.forEach(entry -> JoinRequests.resolved(chat, switch(entry.type())
        {
            case INVITE, BAN -> entry.target();
            case JOIN -> entry.actor();
            default -> null;
        }));
        if(result.isDeleted())
        {
            SocialboxServer.EXECUTOR.execute(() -> removeContent(chat));
        }

        return info(chat);
    }

    /**
     * Returns a chat's log entries after a seq.
     *
     * @param chat The chat.
     * @param after The seq after which to start, -1 for the whole log.
     * @param limit The most entries.
     * @return The entries, oldest first.
     */
    public static List<ChatEntry> getLog(ChatAddress chat, long after, int limit)
    {
        return DatabaseConnection.query("SELECT entry FROM space_log WHERE space_id=? AND seq>? ORDER BY seq LIMIT ?",
                resultSet -> Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), ChatEntry.class), id(chat), after, limit);
    }

    /**
     * Persists the supplied chat state and log entries, updates message modification sequences for entries that affect
     * existing messages, and schedules the updated state to be cached after the current database transaction commits.
     *
     * @param chat The address of the chat whose state and log entries are being stored.
     * @param state The current chat state to persist.
     * @param entries The log entries to append for the chat.
     */
    private static void store(ChatAddress chat, ChatState state, List<ChatEntry> entries)
    {
        DatabaseConnection.afterCommit(() -> cache(chat, state));
        long modseq = nextModseq(chat, entries.size());
        for(ChatEntry entry : entries)
        {
            DatabaseConnection.update("INSERT INTO space_log (space_id, seq, entry, modseq) VALUES (?, ?, ?, ?)", id(chat), entry.seq(),
                    Codec.encode(Encoding.MSGPACK, entry), ++modseq);
            if(ChatServiceMessage.isMadeBy(entry.type()))
            {
                storeService(chat, new ChatService(entry, null), entry.actor(), false, modseq, entry.time());
            }

            if(entry.messageUuid() != null)
            {
                // Pins and removals change how the message is served
                setMessageModseq(chat, entry.messageUuid(), modseq);
            }
        }

        ChatSettings settings = state.getSettings();
        DatabaseConnection.update("UPDATE chats SET settings=?, owner=?, log_seq=?, log_hash=?, admins=?, listed=? WHERE address=?",
                // A deleted chat has no owner here, so it no longer counts toward chats_max_owned
                Codec.encode(Encoding.MSGPACK, settings), state.isDeleted() ? null : state.getOwner(), state.getSeq(), state.getHash(),
                state.getAdmins().size(), settings.listed() && !state.isDeleted(), chat);
    }

    /**
     * Gives a log entry or a roster batch its place among the messages. Runs inside the chat's lock.
     *
     * @param chat The chat.
     * @param service What the service message comes from.
     * @param actor Who acted, the host for a roster batch.
     * @param roster Whether it is a roster batch. Those count no bytes, so joining and leaving over and over pushes no
     *               message out of the history.
     * @param modseq Its change position.
     * @param time When it happened (ms).
     */
    private static void storeService(ChatAddress chat, ChatService service, PeerAddress actor, boolean roster, long modseq, long time)
    {
        byte[] encoded = Codec.encode(Encoding.MSGPACK, service);
        long size = roster ? 0 : encoded.length + 256L;
        long seq = counters(chat)[0] + 1;
        DatabaseConnection.update("""
                INSERT INTO chat_messages (chat_id, seq, author, service, roster, size, modseq, created)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id(chat), seq, actor, encoded, roster, size, modseq, time);
        DatabaseConnection.update("UPDATE chats SET seq=?, bytes=bytes+? WHERE address=?", seq, size, chat);
    }

    /**
     * Signs joins and leaves as one batch and stores it as a service message. The oldest batches past
     * {@code chats_roster_max_batches} go.
     *
     * @param chat The chat.
     * @param changes The changes, signed by their members, oldest first.
     */
    public static void storeRoster(ChatAddress chat, List<ChatRosterChange> changes)
    {
        DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
        {
            ChatState state = current(chat);
            if(state == null || state.isDeleted())
            {
                return null;
            }

            long modseq = nextModseq(chat, 1) + 1;
            ChatRosterBatch batch = ChatRosterBatch.create(chat, modseq, changes, ServerIdentity.getHostKeyPair());
            storeService(chat, new ChatService(null, batch), PeerAddress.host(ServerIdentity.getDomain()), true, modseq, batch.time());
            Long last = DatabaseConnection.queryOne("""
                    SELECT seq
                    FROM chat_messages
                    WHERE chat_id=? AND roster=1
                    ORDER BY seq DESC LIMIT 1 OFFSET ?
                    """, resultSet -> resultSet.getLong("seq"), id(chat), Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_ROSTER_MAX_BATCHES));
            if(last != null)
            {
                DatabaseConnection.update("DELETE FROM chat_messages WHERE chat_id=? AND roster=1 AND seq<=?", id(chat), last);
                DatabaseConnection.afterCommit(() -> SpaceReads.forget(chat.toString(), TAIL_READ));
            }

            return null;
        });
    }

    /**
     * Joins a chat's roster. Anyone not banned may join an open chat, and only those invited an invite-only one.
     *
     * @param session The joining session.
     * @param change The join, signed by the member.
     * @return The chat's information.
     */
    public static ChatInfo join(SessionRow session, ChatRosterChange change)
    {
        PeerAddress account = requireRosterChange(session, change, ChatRosterEventType.JOIN);
        ChatAddress chat = change.chat();
        Spaces.requireCurrentHolder(require(chat), session);
        DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
        {
            // Checked under the lock, so a ban committed meanwhile cannot leave the account on the roster
            String refusal = ChatRules.checkJoinRoster(require(chat), account);
            if(refusal != null)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, refusal);
            }

            if(joinRoster(chat, account))
            {
                DatabaseConnection.afterCommit(() -> ChatRosters.record(chat, change));
            }

            return null;
        });
        SpaceSigners.record(id(chat), session);
        JoinRequests.resolved(chat, account);
        return info(chat);
    }

    /**
     * Validates that the supplied roster change is well formed, matches the expected event type,
     * targets a public chat, is signed by the session account, and has a current server identity
     * timestamp.
     *
     * @param session The session row used to resolve and validate the requesting account.
     * @param change The roster change to validate.
     * @param type The expected roster event type.
     * @return The peer address of the account associated with the session.
     * @throws SocialboxException If the account is invalid, the change is null or malformed,
     *         the event type does not match, the chat is private, the signature author is invalid,
     *         or the timestamp is not current.
     */
    private static PeerAddress requireRosterChange(SessionRow session, ChatRosterChange change, ChatRosterEventType type)
    {
        PeerAddress account = requireAccount(session);
        if(change == null || !change.isWellFormed() || change.type() != type || change.chat().isPrivate())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A " + type.getName() + " of a public chat, signed by the member");
        }

        Spaces.requireAuthor(session, change.account(), change);
        ServerIdentity.requireCurrent(change.time());
        return account;
    }

    /**
     * Adds the specified account to the roster for the specified chat if it is not already present.
     * Updates the chat member count when a new roster entry is created and schedules the roster cache
     * to be updated after the current database transaction commits.
     *
     * @param chat The chat whose roster should include the account.
     * @param account The peer address to add to the chat roster.
     * @return True if the account was newly added to the roster; false if it was already present.
     */
    private static boolean joinRoster(ChatAddress chat, PeerAddress account)
    {
        boolean added = DatabaseConnection.update("INSERT IGNORE INTO chat_members (chat_id, address, joined) VALUES (?, ?, ?)", id(chat), account,
                System.currentTimeMillis()) > 0;
        if(added)
        {
            DatabaseConnection.update("UPDATE chats SET members=members+1 WHERE address=?", chat);
        }

        DatabaseConnection.afterCommit(() -> ROSTER.put(chat + "|" + account, true));
        return added;
    }

    /**
     * Leaves a chat's roster. The owner hands the chat on first; an administrator stays one until demoted.
     *
     * @param session The session.
     * @param change The leave, signed by the member.
     * @return The chat's information.
     */
    public static ChatInfo leave(SessionRow session, ChatRosterChange change)
    {
        PeerAddress account = requireRosterChange(session, change, ChatRosterEventType.LEAVE);
        ChatAddress chat = change.chat();
        if(require(chat).roleOf(account) == SpaceRole.OWNER)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The owner hands the chat on before leaving");
        }

        DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
        {
            if(leaveRoster(chat, account))
            {
                DatabaseConnection.afterCommit(() -> ChatRosters.record(chat, change));
            }

            return null;
        });
        SpaceSigners.record(id(chat), session);
        return info(chat);
    }

    /**
     * Removes the specified account from the roster of the specified chat.
     * Updates the stored member count when a membership entry is removed and records
     * the account as no longer present in the in-memory roster state.
     *
     * @param chat The chat address identifying the roster to leave.
     * @param account The peer address of the account to remove from the roster.
     * @return True if the account was removed from the chat roster; false if no matching membership existed.
     */
    private static boolean leaveRoster(ChatAddress chat, PeerAddress account)
    {
        boolean removed = DatabaseConnection.update("DELETE FROM chat_members WHERE chat_id=? AND address=?", id(chat), account) > 0;
        if(removed)
        {
            DatabaseConnection.update("UPDATE chats SET members=GREATEST(0, members-1) WHERE address=?", chat);
        }

        DatabaseConnection.afterCommit(() -> ROSTER.put(chat + "|" + account, false));
        return removed;
    }

    /**
     * Sends a message, an edit, a deletion or a reaction.
     *
     * @param session The author's session.
     * @param chat The chat.
     * @param message The signed message.
     * @param content The encoded content, null for deletions.
     * @return The message acted on as served.
     */
    public static ChatMessageView send(SessionRow session, ChatAddress chat, ChatMessage message, byte[] content)
    {
        if(!chat.toString().equals(message.chat()) || !message.verifySignature())
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The message is malformed or not signed");
        }

        Spaces.requireAuthor(session, message.author(), message);
        ServerIdentity.requireCurrent(message.time());
        byte[] encoded = message.type() == ChatMessageType.DELETE ? new byte[0] : content;
        if(encoded == null || !message.matches(encoded))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The content does not match the signed hash");
        }

        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        if(encoded.length > ProtocolConstant.MAX_CONTENT_SIZE.getValue())
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The message is larger than max_content_size");
        }

        ChatContent decoded = encoded.length == 0 ? null : decodeContent(chat, encoded);
        // Public content speaks for an alias only when its author is a host or a bot with the aliases feature
        BotPolicy.requireAliasAllowed(message.author(), decoded == null ? null : decoded.alias());
        ChatState state = require(chat);
        if(decoded != null)
        {
            Spaces.requireLogHead(decoded.logHead(), state, after -> getLog(chat, after, 1));
        }

        Spaces.requireCurrentHolder(state, session);
        boolean joined = isJoined(chat, message.author());
        requireAllowed(state, message, decoded, joined);

        if(message.type() == ChatMessageType.MESSAGE || message.type() == ChatMessageType.EDIT)
        {
            long now = System.currentTimeMillis();
            long left = ChatRules.newcomerWait(state, message.author(), decoded, joined ? joinedAt(chat, message.author()) : null, now);
            if(left > 0)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "Newcomers wait before their messages carry files, links or forwards",
                        Map.of(SocialboxException.RETRY_AFTER, (left + 999) / 1000));
            }
        }

        String poster = chat + "|" + message.author();
        long now = System.currentTimeMillis();
        Long[] previous = {null};
        if(message.type() == ChatMessageType.MESSAGE)
        {
            long window = ChatRules.isSlowed(state, message.author()) ? state.getSettings().slowMode() * 1000L : 0;
            boolean[] slowed = {false};
            LAST_POST.asMap().compute(poster, (key, last) ->
            {
                previous[0] = last;
                slowed[0] = last != null && now - last < window;
                return slowed[0] ? last : now;
            });

            if(slowed[0])
            {
                Row sent = getRow(chat, message.messageUuid());
                if(sent != null && Arrays.equals(sent.message().signature(), message.signature()))
                {
                    return view(sent, state, session.getAddress());
                }

                throw new SocialboxException(StandardError.CHAT_SLOW_MODE, "Slow mode: wait before writing again");
            }
        }

        UUID shown = message.type() == ChatMessageType.MESSAGE ? message.messageUuid() : message.targetUuid();
        boolean stored = false;
        try
        {
            if(message.replyToUuid() != null && getRow(chat, message.replyToUuid()) == null)
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The answered message does not exist");
            }

            stored = DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
            {
                requireAllowed(current(chat), message, decoded, isJoined(chat, message.author()));
                return store(chat, message, encoded, decoded);
            });
        }
        finally
        {
            if(!stored && message.type() == ChatMessageType.MESSAGE)
            {
                LAST_POST.asMap().computeIfPresent(poster, (key, last) -> last == now ? previous[0] : last);
            }
        }

        if(!stored)
        {
            return view(getRow(chat, shown), state, session.getAddress());
        }

        SpaceSigners.record(id(chat), session);
        Row row = getRow(chat, shown);
        if(message.type() == ChatMessageType.MESSAGE)
        {
            SocialboxServer.EXECUTOR.execute(() -> notifyMessage(chat, state, message, decoded));
        }

        return view(row, state, session.getAddress());
    }

    /**
     * Stores the supplied chat message operation in persistent storage and updates related chat metadata.
     * Handles new messages, edits, deletions, and reactions, including sequence counters, modification
     * sequence counters, stored byte accounting, container file references, reaction rows, and update
     * notifications.
     *
     * @param chat The address of the chat in which the operation is stored.
     * @param message The chat message operation to store.
     * @param encoded The encoded content payload associated with the operation.
     * @param content The decoded content used to update file references or reaction data, or null when no decoded content is available.
     * @return True if the operation was stored or applied, or false if a new message with the same identifier and signature already exists.
     */
    private static boolean store(ChatAddress chat, ChatMessage message, byte[] encoded, ChatContent content)
    {
        switch(message.type())
        {
            case MESSAGE ->
            {
                Row existing = getRow(chat, message.messageUuid());
                if(existing != null)
                {
                    if(!Arrays.equals(existing.message().signature(), message.signature()))
                    {
                        throw new SocialboxException(StandardError.CONFLICT, "Another message has this identifier");
                    }

                    return false;
                }

                long[] counters = counters(chat);
                long seq = counters[0] + 1;
                long modseq = counters[1] + 1;
                int size = encoded.length + 256;
                DatabaseConnection.update("""
                        INSERT INTO chat_messages (chat_id, seq, message_uuid, author, message, content, size, modseq, created)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, id(chat), seq, message.messageUuid(), message.author(), Codec.encode(Encoding.MSGPACK, message), encoded, size, modseq,
                        message.time());
                DatabaseConnection.update("UPDATE chats SET seq=?, modseq=?, bytes=bytes+? WHERE address=?", seq, modseq, size, chat);
                UpdateHub.changedAfterCommit(chat.toString());
                ContainerRefs.attach(chat.container(), message.messageUuid(), Spaces.fileUuids(chat, content == null ? null : content.files()), message.author());
            }
            case EDIT ->
            {
                Row edited = getRow(chat, message.targetUuid());
                if(edited != null && edited.edit() != null && edited.edit().time() >= message.time())
                {
                    return false;
                }

                long modseq = counters(chat)[1] + 1;
                long before = getMessageSize(chat, message.targetUuid());
                long size = encoded.length + 256;
                DatabaseConnection.update("UPDATE chat_messages SET content=?, edit=?, size=?, modseq=? WHERE chat_id=? AND message_uuid=?", encoded,
                        Codec.encode(Encoding.MSGPACK, message), size, modseq, id(chat), message.targetUuid());
                releaseBytes(chat.toString(), before - size);
                setModseq(chat, modseq);
                ContainerRefs.attach(chat.container(), message.targetUuid(), Spaces.fileUuids(chat, content == null ? null : content.files()), message.author());
            }
            case DELETE ->
            {
                long modseq = counters(chat)[1] + 1;
                long size = getMessageSize(chat, message.targetUuid());
                DatabaseConnection.update("""
                        UPDATE chat_messages
                        SET content=NULL, edit=?, deleted=1, size=?, modseq=?
                        WHERE chat_id=? AND message_uuid=?
                        """, Codec.encode(Encoding.MSGPACK, message), Math.min(size, 256), modseq, id(chat), message.targetUuid());
                releaseBytes(chat.toString(), Math.max(0, size - 256));
                ContainerRefs.release(chat.container(), List.of(message.targetUuid()));
                deleteReactions(chat, List.of(message.targetUuid()));
                setModseq(chat, modseq);
            }
            case REACTION ->
            {
                String reaction = content == null ? null : content.reaction();
                if(reaction == null || reaction.isEmpty())
                {
                    DatabaseConnection.update("DELETE FROM chat_reactions WHERE chat_id=? AND message_uuid=? AND reactor=?", id(chat), message.targetUuid(),
                            message.author());
                }
                else
                {
                    DatabaseConnection.update("""
                            INSERT INTO chat_reactions (chat_id, message_uuid, reactor, reaction, item)
                            VALUES (?, ?, ?, ?, ?)
                            ON DUPLICATE KEY UPDATE reaction=VALUES(reaction), item=VALUES(item)
                            """, id(chat), message.targetUuid(), message.author(), reaction, Codec.encode(Encoding.MSGPACK, message));
                }

                long modseq = counters(chat)[1] + 1;
                setMessageModseq(chat, message.targetUuid(), modseq);
                setModseq(chat, modseq);
            }
            default -> throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Not a message of a group chat");
        }

        return true;
    }

    /**
     * Returns what the server holds of a chat.
     *
     * @param chat The chat.
     * @return The information.
     */
    public static ChatInfo info(ChatAddress chat)
    {
        ChatState state = require(chat);
        long[] row = DatabaseConnection.queryOne("SELECT members, seq, created FROM chats WHERE address=?",
                resultSet -> new long[]{resultSet.getLong("members"), resultSet.getLong("seq"), resultSet.getLong("created")}, chat);
        return new ChatInfo(chat, state.getSettings(), state.getOwner(), state.getAdmins().size(), row == null ? 0 : row[0], row == null ? 0 : row[1],
                state.getHead(), row == null ? 0 : row[2], state.isDeleted());
    }

    /**
     * Returns messages by position, service messages among them, either the newest before a position or the oldest after
     * one. A page holds fewer than the limit when its messages are large, and at least one while there are more.
     *
     * @param chat The chat.
     * @param viewer The reading account, null if anonymous.
     * @param before The position before which to read (newest first), null to read after.
     * @param after The position after which to read (oldest first), used when before is null.
     * @param limit The most messages.
     * @return The messages, in the order read.
     */
    public static List<ChatMessageView> history(ChatAddress chat, PeerAddress viewer, Long before, long after, int limit)
    {
        ChatState state = requireReader(chat, viewer);
        List<Row> rows = before != null ?
                DatabaseConnection.query("SELECT * FROM chat_messages WHERE chat_id=? AND seq<? ORDER BY seq DESC LIMIT ?", ChatManager::mapRow, id(chat),
                        before, limit) :
                DatabaseConnection.query("SELECT * FROM chat_messages WHERE chat_id=? AND seq>? ORDER BY seq LIMIT ?", ChatManager::mapRow, id(chat), after,
                        limit);
        int fits = CursorPage.fitting(rows, rows.size(), ROW_BYTES, Configuration.getLimitsConfiguration().getPageBytes(), true);
        return views(chat, rows.subList(0, fits), state, viewer);
    }

    /**
     * Returns messages by id.
     *
     * @param chat The chat.
     * @param messageUuids The messages.
     * @param viewer The reading account, null if anonymous.
     * @return The messages found.
     */
    public static List<ChatMessageView> messages(ChatAddress chat, List<UUID> messageUuids, PeerAddress viewer)
    {
        ChatState state = requireReader(chat, viewer);
        if(messageUuids.isEmpty())
        {
            return List.of();
        }

        List<Row> rows = DatabaseConnection.query("SELECT * FROM chat_messages WHERE chat_id=? AND message_uuid IN (?)", ChatManager::mapRow, id(chat),
                messageUuids);
        return views(chat, rows, state, viewer);
    }

    /**
     * Returns the log entries and messages (new or changed) in chats after cursors, oldest change first.
     *
     * @param cursors The chats and their cursors.
     * @param viewer The reading account, null if anonymous.
     * @param limit The most changes per chat.
     * @return The changes, one per chat that exists.
     */
    public static List<ChatChanges> changes(List<ChatCursor> cursors, PeerAddress viewer, int limit)
    {
        Map<ChatCursor, ChatState> states = new LinkedHashMap<>();
        Map<ChatCursor, ChangeRows> tails = new HashMap<>();
        Map<String, Long> behind = new LinkedHashMap<>();
        for(ChatCursor cursor : cursors)
        {
            ChatState state = state(cursor.chat());
            if(state == null || !state.exists() || !isJoined(cursor.chat(), viewer))
            {
                continue;
            }

            String chat = cursor.chat().toString();
            ChangeRows tail = SpaceReads.update(chat, TAIL_READ, () -> tailRows(chat), older -> refreshTail(chat, older));
            states.put(cursor, state);
            tails.put(cursor, tail);
            if(cursor.after() < tail.base())
            {
                behind.put(chat, cursor.after());
            }
        }

        Map<String, ChangeRows> together = behind.size() > 1 ? changeRows(behind, limit) : Map.of();
        List<ChatChanges> changes = new ArrayList<>();
        long budget = Configuration.getLimitsConfiguration().getPageBytes();
        boolean first = true;
        for(Map.Entry<ChatCursor, ChatState> followed : states.entrySet())
        {
            ChatCursor cursor = followed.getKey();
            ChatState state = followed.getValue();
            String chat = cursor.chat().toString();
            long after = cursor.after();
            ChangeRows tail = tails.get(cursor);
            ChangeRows read = after >= tail.base() ? tail : together.containsKey(chat) ? together.get(chat) :
                    SpaceReads.read(chat, after + "/" + limit, () -> changeRows(chat, after, limit));
            int entryFrom = firstAfter(read.entries(), entry -> (long) entry[1], after);
            int rowFrom = firstAfter(read.rows(), Row::modseq, after);
            List<Object[]> entries = read.entries().subList(entryFrom, Math.min(read.entries().size(), entryFrom + limit + 1));
            List<Row> rows = read.rows().subList(rowFrom, Math.min(read.rows().size(), rowFrom + limit + 1));
            boolean more = entries.size() > limit || rows.size() > limit;
            long through = Long.MAX_VALUE;
            if(entries.size() > limit)
            {
                through = Math.min(through, (long) entries.get(limit - 1)[1]);
            }

            if(rows.size() > limit)
            {
                through = Math.min(through, rows.get(limit - 1).modseq());
            }

            int candidates = 0;
            while(candidates < rows.size() && rows.get(candidates).modseq() <= through)
            {
                candidates++;
            }

            int fits = CursorPage.fitting(rows, candidates, ROW_BYTES, budget, first);
            if(fits < candidates)
            {
                more = true;
                through = fits == 0 ? cursor.after() : rows.get(fits - 1).modseq();
            }

            for(int i = 0; i < fits; i++)
            {
                budget -= ROW_BYTES.applyAsLong(rows.get(i));
            }

            first = false;

            long last = through;
            List<ChatEntry> keptEntries = entries.stream().filter(entry -> (long) entry[1] <= last).map(entry -> (ChatEntry) entry[0]).toList();
            List<Row> keptRows = rows.stream().filter(row -> row.modseq() <= last).toList();
            long cursorValue = more ? through : Math.max(cursor.after(), Math.max(entries.isEmpty() ? 0 : (long) entries.getLast()[1],
                    rows.isEmpty() ? 0 : rows.getLast().modseq()));
            boolean moderator = SpaceRoles.has(state, viewer, SpacePermission.MODERATE);
            List<ChatMessageView> all = read.views(moderator, () -> views(read.rows(), state, moderator, read.reactions()));
            List<ChatMessageView> views = all.subList(rowFrom, rowFrom + keptRows.size());
            changes.add(new ChatChanges(cursor.chat(), keptEntries, views, cursorValue, more));
        }

        return changes;
    }

    /**
     * Aggregates the data required to construct chat message views for a bounded
     * range of changes.
     *
     * @param entries The log entries.
     * @param rows The messages.
     * @param reactions The reaction counts by message.
     * @param base The position after which the rows are complete.
     * @param through The position they reach.
     * @param built The views built from them, one list for moderators and one for everyone else.
     */
    private record ChangeRows(List<Object[]> entries, List<Row> rows, Map<String, Map<String, Long>> reactions,
                              long base, long through, AtomicReferenceArray<List<ChatMessageView>> built)
    {
        /**
         * Creates the rows with no views built yet.
         *
         * @param entries The log entries.
         * @param rows The messages.
         * @param reactions The reaction counts by message.
         * @param base The position after which the rows are complete.
         * @param through The position they reach.
         */
        private ChangeRows(List<Object[]> entries, List<Row> rows, Map<String, Map<String, Long>> reactions, long base, long through)
        {
            this(entries, rows, reactions, base, through, new AtomicReferenceArray<>(2));
        }

        /**
         * Returns the views of the messages, built once for moderators and once for everyone else.
         *
         * @param moderator Whether the viewer moderates.
         * @param build Builds the views.
         * @return The views.
         */
        private List<ChatMessageView> views(boolean moderator, Supplier<List<ChatMessageView>> build)
        {
            int index = moderator ? 1 : 0;
            List<ChatMessageView> views = this.built.get(index);
            if(views == null)
            {
                views = build.get();
                this.built.compareAndSet(index, null, views);
            }

            return views;
        }
    }

    /**
     * Reads the changed chat log entries, message rows, and related reactions for a chat after the
     * specified modification sequence. Nothing past the position the chat had when the read
     * began is included.
     *
     * @param chat The chat address whose changes are to be read.
     * @param after The exclusive modification sequence after which changes are returned.
     * @param limit The requested page size for each change stream; one additional row may be read to detect continuation.
     * @return The collected change rows for the chat, including the position they reach.
     */
    private static ChangeRows changeRows(String chat, long after, int limit)
    {
        List<ChangeRows> read = new ArrayList<>(1);
        DatabaseConnection.transaction(() ->
        {
            long through = DatabaseConnection.count("SELECT modseq FROM chats WHERE address=?", chat);
            List<Object[]> entries = DatabaseConnection.query("""
                    SELECT entry, modseq
                    FROM space_log
                    WHERE space_id=? AND modseq>?
                    ORDER BY modseq LIMIT ?
                    """,
                    resultSet -> new Object[]{Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), ChatEntry.class), resultSet.getLong("modseq")},
                    id(chat), after, limit + 1);
            List<Row> rows = DatabaseConnection.query("SELECT * FROM chat_messages WHERE chat_id=? AND modseq>? ORDER BY modseq LIMIT ?", ChatManager::mapRow,
                    id(chat), after, limit + 1);
            read.add(new ChangeRows(SpaceReads.upTo(entries, entry -> (long) entry[1], through), SpaceReads.upTo(rows, Row::modseq, through),
                    reactions(chat, rows), after, through));
        });
        return read.getFirst();
    }

    /**
     * Reads many chats' changes after their positions, as {@link #changeRows(String, long, int)}
     * does for one, in a few statements for all of them.
     *
     * @param afters Each chat's position.
     * @param limit The most changes of each type per chat.
     * @return Each chat's changes.
     */
    private static Map<String, ChangeRows> changeRows(Map<String, Long> afters, int limit)
    {
        Map<String, ChangeRows> read = new HashMap<>();
        DatabaseConnection.transaction(() ->
        {
            Map<String, Long> throughs = new HashMap<>();
            Map<Long, String> addresses = new HashMap<>();
            Map<Long, Long> idAfters = new HashMap<>();
            DatabaseConnection.query("SELECT id, address, modseq FROM chats WHERE address IN (?)", resultSet ->
            {
                String address = resultSet.getString("address");
                long id = resultSet.getLong("id");
                throughs.put(address, resultSet.getLong("modseq"));
                addresses.put(id, address);
                idAfters.put(id, afters.get(address));
                return null;
            }, afters.keySet());
            Map<String, List<Object[]>> entries = new HashMap<>();
            for(Object[] entry : DatabaseConnection.queryPages("SELECT space_id, entry, modseq FROM space_log", "space_id", idAfters, limit + 1,
                    resultSet -> new Object[]{addresses.get(resultSet.getLong("space_id")), Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"),
                            ChatEntry.class), resultSet.getLong("modseq")}))
            {
                entries.computeIfAbsent((String) entry[0], ignored -> new ArrayList<>()).add(new Object[]{entry[1], entry[2]});
            }

            Map<String, List<Row>> rows = new HashMap<>();
            for(Map.Entry<String, Row> row : DatabaseConnection.queryPages("SELECT * FROM chat_messages", "chat_id", idAfters, limit + 1,
                    resultSet -> Map.entry(addresses.get(resultSet.getLong("chat_id")), mapRow(resultSet))))
            {
                rows.computeIfAbsent(row.getKey(), ignored -> new ArrayList<>()).add(row.getValue());
            }

            Map<String, Map<String, Map<String, Long>>> reactions = reactions(rows, addresses);
            afters.forEach((chat, after) ->
            {
                long through = throughs.getOrDefault(chat, 0L);
                List<Object[]> chatEntries = new ArrayList<>(entries.getOrDefault(chat, List.of()));
                chatEntries.sort(Comparator.comparingLong(entry -> (long) entry[1]));
                List<Row> chatRows = new ArrayList<>(rows.getOrDefault(chat, List.of()));
                chatRows.sort(Comparator.comparingLong(Row::modseq));
                read.put(chat, new ChangeRows(SpaceReads.upTo(chatEntries, entry -> (long) entry[1], through), SpaceReads.upTo(chatRows, Row::modseq, through),
                        reactions.getOrDefault(chat, new HashMap<>()), after, through));
            });
        });
        return read;
    }

    /**
     * Reads the reaction counts of many chats' messages in one statement per few hundred messages.
     *
     * @param rows Each chat's messages.
     * @param addresses The chats' addresses by their ids.
     * @return Each chat's counts, by message and reaction.
     */
    private static Map<String, Map<String, Map<String, Long>>> reactions(Map<String, List<Row>> rows, Map<Long, String> addresses)
    {
        Map<String, Long> ids = new HashMap<>();
        addresses.forEach((id, address) -> ids.put(address, id));
        List<Object> pairs = new ArrayList<>();
        rows.forEach((chat, chatRows) -> chatRows.stream().filter(row -> row.message() != null).forEach(row -> Collections.addAll(pairs, ids.get(chat), row.message().messageUuid().toString())));
        Map<String, Map<String, Map<String, Long>>> reactions = new HashMap<>();
        for(int from = 0; from < pairs.size(); from += 1000)
        {
            List<Object> chunk = pairs.subList(from, Math.min(pairs.size(), from + 1000));
            // A collection expands to single values only, so the pairs are written out here
            String placeholders = String.join(", ", Collections.nCopies(chunk.size() / 2, "(?, ?)"));
            DatabaseConnection.query("SELECT chat_id, message_uuid, reaction, COUNT(*) AS count FROM chat_reactions " +
                    "WHERE (chat_id, message_uuid) IN (" + placeholders + ") GROUP BY chat_id, message_uuid, reaction", resultSet ->
            {
                reactions.computeIfAbsent(addresses.get(resultSet.getLong("chat_id")), key -> new HashMap<>())
                        .computeIfAbsent(String.valueOf(DatabaseConnection.uuid(resultSet, "message_uuid")), key -> new LinkedHashMap<>())
                        .put(resultSet.getString("reaction"), resultSet.getLong("count"));
                return null;
            }, chunk.toArray());
        }

        return reactions;
    }

    /**
     * Retrieves the most recent change rows for the specified chat, including log entries,
     * message rows, reactions, the computed base modseq, and the current
     * chat modseq.
     *
     * @param chat The chat address to read tail rows for.
     * @return The collected tail change rows for the chat.
     */
    private static ChangeRows tailRows(String chat)
    {
        List<ChangeRows> read = new ArrayList<>(1);
        DatabaseConnection.transaction(() ->
        {
            long through = DatabaseConnection.count("SELECT modseq FROM chats WHERE address=?", chat);
            List<Object[]> entries = new ArrayList<>(DatabaseConnection.query("SELECT entry, modseq FROM space_log WHERE space_id=? ORDER BY modseq DESC LIMIT ?",
                    resultSet -> new Object[]{Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), ChatEntry.class),
                    resultSet.getLong("modseq")}, id(chat), TAIL));
            List<Row> rows = new ArrayList<>(DatabaseConnection.query("SELECT * FROM chat_messages WHERE chat_id=? ORDER BY modseq DESC LIMIT ?",
                    ChatManager::mapRow, id(chat), TAIL));
            long base = 0;
            base = Math.max(base, entries.size() < TAIL ? 0 : (long) entries.getLast()[1]);
            base = Math.max(base, rows.size() < TAIL ? 0 : rows.getLast().modseq());
            Collections.reverse(entries);
            Collections.reverse(rows);
            read.add(new ChangeRows(SpaceReads.upTo(entries, entry -> (long) entry[1], through), SpaceReads.upTo(rows, Row::modseq, through),
                    reactions(chat, rows), base, through));
        });
        return read.getFirst();
    }

    /**
     * Refreshes the cached tail of change rows for the specified chat by reading changes
     * newer than the tail's current through value. If the incremental delta exceeds the
     * tail size limit for entries or rows, the tail is reloaded from
     * storage. Otherwise, the delta is merged into the existing tail, superseded rows are
     * removed, the newest items are retained, reactions are refreshed for the retained
     * rows, and the base and through modseq values are updated.
     *
     * @param chat The chat identifier whose tail changes should be refreshed.
     * @param tail The current tail snapshot to update.
     * @return The refreshed tail snapshot.
     */
    private static ChangeRows refreshTail(String chat, ChangeRows tail)
    {
        List<ChangeRows> read = new ArrayList<>(1);
        DatabaseConnection.transaction(() ->
        {
            ChangeRows delta = changeRows(chat, tail.through(), TAIL);
            if(delta.entries().size() > TAIL || delta.rows().size() > TAIL)
            {
                read.add(tailRows(chat));
                return;
            }

            List<Object[]> entries = newest(concat(tail.entries(), delta.entries()));
            Set<Long> changed = new HashSet<>();
            delta.rows().forEach(row -> changed.add(row.seq()));
            List<Row> kept = new ArrayList<>(tail.rows().size() + delta.rows().size());
            tail.rows().stream().filter(row -> !changed.contains(row.seq())).forEach(kept::add);
            kept.addAll(delta.rows());
            List<Row> rows = newest(kept);
            long base = tail.base();
            base = Math.max(base, entries.size() < TAIL ? 0 : (long) entries.getFirst()[1]);
            base = Math.max(base, rows.size() < TAIL ? 0 : rows.getFirst().modseq());
            read.add(new ChangeRows(entries, rows, reactions(chat, rows), base, Math.max(tail.through(), delta.through())));
        });
        return read.getFirst();
    }

    /**
     * Concatenates two lists into a new list, preserving the order of elements from the first list followed by the elements from the second list.
     *
     * @param <T> The type of elements in the lists.
     * @param first The list whose elements are added first.
     * @param second The list whose elements are added after the elements of the first list.
     * @return A new list containing all elements from the first and second lists in order.
     */
    private static <T> List<T> concat(List<T> first, List<T> second)
    {
        List<T> all = new ArrayList<>(first.size() + second.size());
        all.addAll(first);
        all.addAll(second);
        return all;
    }

    /**
     * Returns an unmodifiable list containing the newest items from the given list.
     * If the list contains more than the configured tail size, only the last tail
     * elements are returned; otherwise, all elements are returned.
     *
     * @param <T> The item type.
     * @param items The source list of items.
     * @return An unmodifiable list containing the newest items.
     */
    private static <T> List<T> newest(List<T> items)
    {
        return List.copyOf(items.subList(Math.max(0, items.size() - TAIL), items.size()));
    }

    /**
     * Finds the index of the first item whose position is greater than the specified value.
     *
     * @param <T> The type of items in the list.
     * @param items The list of items to search, ordered by the value returned from {@code position}.
     * @param position The function used to obtain the position value for each item.
     * @param after The position value that returned items must be greater than.
     * @return The index of the first item with a position greater than {@code after}, or {@code items.size()} if no such item exists.
     */
    private static <T> int firstAfter(List<T> items, ToLongFunction<T> position, long after)
    {
        int low = 0;
        int high = items.size();
        while(low < high)
        {
            int middle = (low + high) >>> 1;
            if(position.applyAsLong(items.get(middle)) <= after)
            {
                low = middle + 1;
            }
            else
            {
                high = middle;
            }
        }

        return low;
    }

    /**
     * Returns the newest change position of a chat, for long-polls.
     *
     * @param chat The chat.
     * @return The position, -1 if there is no such chat.
     */
    public static long modseq(ChatAddress chat)
    {
        Long modseq = DatabaseConnection.queryOne("SELECT modseq FROM chats WHERE address=?", resultSet -> resultSet.getLong("modseq"), chat);
        return modseq == null ? -1 : modseq;
    }

    /**
     * Returns the newest change positions of many chats in few queries (at most 500 chats per query).
     *
     * @param chats The chats.
     * @return The positions by chat address; chats that do not exist are left out.
     */
    public static Map<String, Long> modseqs(List<ChatAddress> chats)
    {
        Map<String, Long> modseqs = new HashMap<>();
        for(int from = 0; from < chats.size(); from += 500)
        {
            List<String> addresses = chats.subList(from, Math.min(chats.size(), from + 500)).stream().map(ChatAddress::toString).toList();
            DatabaseConnection.query("SELECT address, modseq FROM chats WHERE address IN (?)",
                    resultSet -> modseqs.put(resultSet.getString("address"), resultSet.getLong("modseq")), addresses);
        }

        return modseqs;
    }

    /**
     * Lists the listed public chats, optionally matching a query.
     *
     * @param query Text the name or title contains, may be null.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<ChatInfo> directory(String query, int page, int size)
    {
        String like = Spaces.likePattern(query);
        Page<String> addresses = DatabaseConnection.queryPage("""
                SELECT address
                FROM chats
                WHERE listed=1 AND (name LIKE ? OR LOWER(CAST(settings AS CHAR)) LIKE ?)
                ORDER BY members DESC, address
                """, resultSet -> resultSet.getString("address"), page, size, like, like);
        return new Page<>(addresses.items().stream().map(address -> info(ChatAddress.parse(address))).toList(), page, addresses.more());
    }

    /**
     * Lists a chat's roster, oldest member first.
     *
     * @param chat The chat.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<PeerAddress> members(ChatAddress chat, int page, int size)
    {
        require(chat);
        return DatabaseConnection.queryPage("SELECT address FROM chat_members WHERE chat_id=? ORDER BY joined, address",
                resultSet -> PeerAddress.parse(resultSet.getString("address")), page, size, id(chat));
    }

    /**
     * Lists a chat's file and media messages, newest first.
     *
     * @param chat The chat.
     * @param viewer The reading account, null if anonymous.
     * @param before The position before which to read, null for the newest.
     * @param limit The most messages.
     * @return The messages.
     */
    public static List<ChatMessageView> files(ChatAddress chat, PeerAddress viewer, Long before, int limit)
    {
        ChatState state = requireReader(chat, viewer);
        List<ChatMessageView> found = new ArrayList<>();
        long cursor = before == null ? Long.MAX_VALUE : before;
        for(int scanned = 0; found.size() < limit && scanned < 20; scanned++)
        {
            List<Row> rows = DatabaseConnection.query("""
                    SELECT *
                    FROM chat_messages
                    WHERE chat_id=? AND seq<? AND deleted=0 AND message_uuid IN (SELECT item_uuid FROM container_refs WHERE container=?)
                    ORDER BY seq DESC LIMIT 200
                    """, ChatManager::mapRow, id(chat), cursor, chat.container());
            if(rows.isEmpty())
            {
                break;
            }

            for(ChatMessageView view : views(chat, rows, state, viewer))
            {
                if(view.content() != null && !view.content().files().isEmpty() && found.size() < limit)
                {
                    found.add(view);
                }
            }

            cursor = rows.getLast().seq();
        }

        return found;
    }

    /**
     * Prunes the oldest messages of chats past {@code chats_max_history_bytes}, in batches.
     *
     * @return The messages pruned.
     */
    public static int prune()
    {
        long limit = Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_MAX_HISTORY_BYTES);
        List<String> full = DatabaseConnection.query("SELECT address FROM chats WHERE bytes>? AND withheld=0 LIMIT 100",
                resultSet -> resultSet.getString("address"), limit);
        int pruned = 0;
        for(String address : full)
        {
            ChatAddress chat = ChatAddress.parse(address);
            ChatState state = state(chat);
            long bytes = DatabaseConnection.queryOne("SELECT bytes FROM chats WHERE address=?", resultSet -> resultSet.getLong("bytes"), address);
            long[] freed = {0};
            List<Stored> victims = new ArrayList<>();
            DatabaseConnection.query("""
                    SELECT seq, message_uuid, size
                    FROM chat_messages
                    WHERE chat_id=?
                    ORDER BY seq LIMIT 1000
                    """, resultSet ->
            {
                Stored stored = Stored.of(resultSet);
                if(bytes - freed[0] > limit * 9 / 10 && !stored.isPinned(state))
                {
                    freed[0] += resultSet.getLong("size");
                    victims.add(stored);
                }

                return null;
            }, id(address));
            pruned += removeMessages(chat, victims);
        }

        return pruned;
    }

    /**
     * Applies the public groups' Auto Cleanup. Messages older than a group's {@code cleanup} setting are removed with
     * their reactions and files; pinned messages stay. Members keep the copies they archived.
     *
     * @return The messages removed.
     */
    public static int cleanup()
    {
        long now = System.currentTimeMillis();
        int removed = 0;
        List<String> addresses = Spaces.nextCleanupBatch(CLEANUP_CURSOR, CLEANUP_BATCH, after -> DatabaseConnection.query("""
                SELECT address
                FROM chats
                WHERE seq>0 AND address>?
                ORDER BY address LIMIT ?
                """, resultSet -> resultSet.getString("address"), after, CLEANUP_BATCH), address -> address);
        for(String address : addresses)
        {
            ChatAddress chat;
            ChatState state;
            try
            {
                chat = ChatAddress.parse(address);
                if(chat.isPrivate())
                {
                    continue;
                }

                state = state(chat);
            }
            catch(RuntimeException e)
            {
                continue;
            }

            if(state == null)
            {
                if(isWithheld(chat))
                {
                    removed += removeContent(chat);
                }

                continue;
            }

            if(state.isDeleted())
            {
                removed += removeContent(chat);
                continue;
            }

            long cleanup = state.getSettings() == null ? 0 : state.getSettings().cleanup();
            if(cleanup <= 0)
            {
                continue;
            }

            List<Stored> old = DatabaseConnection.query("""
                    SELECT seq, message_uuid
                    FROM chat_messages
                    WHERE chat_id=? AND created<?
                    ORDER BY seq LIMIT 1000
                    """, Stored::of, id(address), now - cleanup);
            removed += removeMessages(chat, old.stream().filter(stored -> !stored.isPinned(state)).toList());
        }

        return removed;
    }

    /**
     * Removes every message of a chat its owner deleted, pinned ones too, with their reactions and files, in batches.
     * The log stays, so members and readers can still verify the deletion, and the name stays taken. The service message
     * of the newest log entry stays too, which tells members that the owner deleted the chat.
     *
     * @param chat The deleted chat.
     * @return The messages removed.
     */
    private static int removeContent(ChatAddress chat)
    {
        int removed = 0;
        try
        {
            while(true)
            {
                List<Stored> batch = DatabaseConnection.query("""
                        SELECT seq, message_uuid
                        FROM chat_messages
                        WHERE chat_id=? AND (service IS NULL OR roster=1 OR modseq<(SELECT MAX(modseq) FROM space_log WHERE space_id=?))
                        LIMIT 1000
                        """, Stored::of, id(chat), id(chat));
                if(batch.isEmpty())
                {
                    return removed;
                }

                int count = removeMessages(chat, batch);
                if(count == 0)
                {
                    return removed;
                }

                removed += count;
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to remove the content of deleted chat {}", chat, e);
            return removed;
        }
    }

    /**
     * Removes messages of a public group with what they hold, which is their reactions, their files (through the
     * container's references) and the bytes they counted. Service messages hold nothing else.
     *
     * @param chat The chat.
     * @param messages The messages.
     * @return The messages removed.
     */
    private static int removeMessages(ChatAddress chat, List<Stored> messages)
    {
        if(messages.isEmpty())
        {
            return 0;
        }

        List<UUID> uuids = messages.stream().map(Stored::messageUuid).filter(Objects::nonNull).toList();
        int deleted = DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
        {
            List<Long> positions = messages.stream().map(Stored::seq).toList();
            long size = DatabaseConnection.count("SELECT IFNULL(SUM(size), 0) FROM chat_messages WHERE chat_id=? AND seq IN (?)", id(chat), positions);
            deleteReactions(chat, uuids);
            int count = DatabaseConnection.update("DELETE FROM chat_messages WHERE chat_id=? AND seq IN (?)", id(chat), positions);
            releaseBytes(chat.toString(), size);
            ContainerRefs.release(chat.container(), uuids);
            return count;
        });

        if(deleted > 0)
        {
            DatabaseConnection.afterCommit(() -> SpaceReads.forget(chat.toString(), TAIL_READ));
        }

        return deleted;
    }


    /**
     * Returns whether this server withheld a public group chat (management function set).
     *
     * @param chat The chat.
     * @return True if withheld.
     */
    public static boolean isWithheld(ChatAddress chat)
    {
        return !chat.isPrivate() && DatabaseConnection.count("SELECT COUNT(*) FROM chats WHERE address=? AND withheld=1", chat) > 0;
    }

    /**
     * Withholds a public group chat of this server. It takes and serves nothing from then on, and its messages,
     * reactions and files are removed. Its log and name stay, so nobody takes the name over, and members learn why it
     * went quiet from SPACE_WITHHELD.
     *
     * @param chat The chat.
     * @throws SocialboxException With NOT_FOUND if there is no such chat, SPACE_WITHHELD if it was withheld before.
     */
    public static void withhold(ChatAddress chat)
    {
        require(chat);
        DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
        {
            DatabaseConnection.update("UPDATE chats SET withheld=1, listed=0 WHERE address=?", chat);
            PictureManager.clear(chat.toString());
            DatabaseConnection.afterCommit(() -> STATES.invalidate(chat.toString()));
            UpdateHub.changedAfterCommit(chat.toString());
            return null;
        });

        DatabaseConnection.afterCommit(() -> removeContent(chat));
    }

    /**
     * Withholds one message of a public group chat. Its content, reactions and files are removed and readers see it
     * as withheld, never as deleted by its author, because its author signed no deletion.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @throws SocialboxException With NOT_FOUND if there is no such message, or it was deleted or withheld before.
     */
    public static void withholdItem(ChatAddress chat, UUID messageUuid)
    {
        require(chat);
        DatabaseConnection.withRowLock(DatabaseTable.CHATS, "address", chat.toString(), () ->
        {
            Row row = getRow(chat, messageUuid);
            if(row == null || row.deleted())
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "No such message");
            }

            long modseq = counters(chat)[1] + 1;
            long size = getMessageSize(chat, messageUuid);
            DatabaseConnection.update("""
                    UPDATE chat_messages
                    SET content=NULL, edit=NULL, deleted=1, withheld=1, size=?, modseq=?
                    WHERE chat_id=? AND message_uuid=?
                    """, Math.min(size, 256), modseq, id(chat), messageUuid);
            releaseBytes(chat.toString(), Math.max(0, size - 256));
            deleteReactions(chat, List.of(messageUuid));
            setModseq(chat, modseq);
            ContainerRefs.release(chat.container(), List.of(messageUuid));
            return null;
        });

        DatabaseConnection.afterCommit(() -> SpaceReads.forget(chat.toString(), TAIL_READ));
    }

    /**
     * Lists the public group chats this server hosts, withheld ones included, newest first.
     *
     * @param query Text the name contains, may be null.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<ManagementSpaceInfo> hosted(String query, int page, int size)
    {
        return DatabaseConnection.queryPage("""
                SELECT address, owner, listed, members, bytes, withheld, created
                FROM chats
                WHERE name LIKE ?
                ORDER BY created DESC, address
                """, ChatManager::mapHosted, page, size, Spaces.likePattern(query));
    }

    /**
     * Reserves a public chat's quota for a file of another domain's uploader.
     *
     * @param chat The chat.
     * @param sealedSize The sealed size.
     * @return True if reserved.
     */
    public static boolean reserve(ChatAddress chat, long sealedSize)
    {
        // Files have their own room, so uploads never count toward the history that pruning trims. The tenth past the
        // limit is for uploads nothing carries yet
        long limit = Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_MAX_FILE_BYTES) / 10 * 11;
        return DatabaseConnection.update("UPDATE chats SET file_bytes=file_bytes+? WHERE address=? AND file_bytes+?<=?", sealedSize, chat, sealedSize,
                limit) > 0;
    }

    /**
     * Releases what {@link #reserve} reserved.
     *
     * @param chat The chat.
     * @param sealedSize The sealed size.
     */
    public static void release(ChatAddress chat, long sealedSize)
    {
        DatabaseConnection.update("UPDATE chats SET file_bytes=GREATEST(0, file_bytes-?) WHERE address=?", sealedSize, chat);
    }

    /**
     * Checks that an account may own one more public chat of this server.
     *
     * @param account The account.
     * @throws SocialboxException With LIMIT_EXCEEDED if it may not.
     */
    private static void requireOwnedBelowLimit(PeerAddress account)
    {
        if(DatabaseConnection.count("SELECT COUNT(*) FROM chats WHERE owner=?", account) >=
                Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_MAX_OWNED))
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The account owns as many chats as this server allows");
        }
    }

    /**
     * Returns the id that a chat's child rows key on.
     *
     * @param chat The chat or its address.
     * @return The id, {@link SpaceIds#NONE} if there is no such chat.
     */
    private static long id(Object chat)
    {
        return SpaceIds.of(DatabaseTable.CHATS, chat);
    }

    /**
     * Stores a chat's change position and tells its readers once the transaction commits. Runs inside the chat's lock.
     *
     * @param chat The chat.
     * @param modseq The position.
     */
    private static void setModseq(ChatAddress chat, long modseq)
    {
        DatabaseConnection.update("UPDATE chats SET modseq=? WHERE address=?", modseq, chat);
        UpdateHub.changedAfterCommit(chat.toString());
    }

    /**
     * Stores the position of a message's last change.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @param modseq The position.
     */
    private static void setMessageModseq(ChatAddress chat, UUID messageUuid, long modseq)
    {
        DatabaseConnection.update("UPDATE chat_messages SET modseq=? WHERE chat_id=? AND message_uuid=?", modseq, id(chat), messageUuid);
    }

    /**
     * Returns the bytes a message counts against its chat's history.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @return The bytes, 0 if there is no such message.
     */
    private static long getMessageSize(ChatAddress chat, UUID messageUuid)
    {
        return DatabaseConnection.count("SELECT size FROM chat_messages WHERE chat_id=? AND message_uuid=?", id(chat), messageUuid);
    }

    /**
     * Deletes the reactions to messages.
     *
     * @param chat The chat.
     * @param messageUuids The messages.
     */
    private static void deleteReactions(ChatAddress chat, List<UUID> messageUuids)
    {
        if(!messageUuids.isEmpty())
        {
            DatabaseConnection.update("DELETE FROM chat_reactions WHERE chat_id=? AND message_uuid IN (?)", id(chat), messageUuids);
        }
    }

    /**
     * Maps a row of {@code chats} to what administrators see of it.
     *
     * @param resultSet The row.
     * @return The chat.
     * @throws SQLException If reading fails.
     */
    private static ManagementSpaceInfo mapHosted(ResultSet resultSet) throws SQLException
    {
        String owner = resultSet.getString("owner");
        return new ManagementSpaceInfo(resultSet.getString("address"), false, owner == null ? null : PeerAddress.parse(owner), resultSet.getBoolean("listed"),
                resultSet.getLong("members"), resultSet.getLong("bytes"), resultSet.getBoolean("withheld"), resultSet.getLong("created"));
    }

    /**
     * Returns the account of a signed-in, non-host session.
     *
     * @param session The session.
     * @return The account.
     * @throws SocialboxException With METHOD_NOT_ALLOWED if it has none.
     */
    private static PeerAddress requireAccount(SessionRow session)
    {
        if(session.getAddress() == null || session.isHost())
        {
            throw new SocialboxException(StandardError.METHOD_NOT_ALLOWED, "Only accounts take part in chats");
        }

        return session.getAddress();
    }

    /**
     * Checks that a message is allowed in the chat as it stands, its target read afresh.
     *
     * @param state The chat's state.
     * @param message The message.
     * @param content Its content, null if it has none.
     * @param joined Whether the author has joined the chat.
     * @throws SocialboxException With FEATURE_DISABLED if the chat turned off what it uses, otherwise FORBIDDEN.
     */
    private static void requireAllowed(ChatState state, ChatMessage message, ChatContent content, boolean joined)
    {
        Row target = getRow(state.getChat(), message.targetUuid());
        String refusal = ChatRules.checkMessage(state, message, content, target == null ? null : new ChatRules.Target(target.message().author(),
                target.message().type(), target.deleted()), joined);
        if(refusal != null)
        {
            boolean disabled = content != null && ((!content.files().isEmpty() && !state.getSettings().files()) ||
                    (message.type() == ChatMessageType.REACTION && !state.getSettings().reactions()));
            throw new SocialboxException(disabled ? StandardError.FEATURE_DISABLED : StandardError.FORBIDDEN, refusal);
        }
    }

    /**
     * Decodes and checks content against the limits; files are located in the chat's container.
     *
     * @param chat The chat.
     * @param encoded The encoded content.
     * @return The content.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is malformed or past the limits.
     */
    private static ChatContent decodeContent(ChatAddress chat, byte[] encoded)
    {
        ChatContent content = Spaces.decode(encoded, ChatContent.class);

        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        if(content == null || !content.isWellFormed(limits.get(ProtocolConstant.CHATS_MAX_TEXT), limits.get(ProtocolConstant.CHATS_MAX_FILES),
                limits.get(ProtocolConstant.CHATS_MAX_MENTIONS)) || !content.seals().isEmpty())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The content is malformed or past the chat limits");
        }

        if(content.forward() != null && (content.forward().original() == null || !content.forward().original().verifySignature() ||
                !content.forward().original().matches(ChatMessage.encode(content.forward().content()))))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A forward carries its signed original");
        }

        Spaces.requireFiles(chat, content.files(), "Files of a message are uploaded to the chat first");

        return content;
    }

    /**
     * Builds how messages are served, with their reaction counts in one query. Removed content is hidden unless the
     * viewer moderates.
     *
     * @param chat The chat.
     * @param rows The messages.
     * @param state The chat's state.
     * @param viewer The account that reads them, null if there is none.
     * @return The views.
     */
    private static List<ChatMessageView> views(ChatAddress chat, List<Row> rows, ChatState state, PeerAddress viewer)
    {
        return rows.isEmpty() ? List.of() : views(rows, state, SpaceRoles.has(state, viewer, SpacePermission.MODERATE),
                reactions(chat.toString(), rows));
    }

    /**
     * Returns the reaction counts of messages, in one query.
     *
     * @param chat The chat's address.
     * @param rows The messages.
     * @return The counts by message and reaction.
     */
    private static Map<String, Map<String, Long>> reactions(String chat, List<Row> rows)
    {
        Map<String, Map<String, Long>> reactions = new HashMap<>();
        List<UUID> ids = rows.stream().filter(row -> row.message() != null).map(row -> row.message().messageUuid()).toList();
        if(ids.isEmpty())
        {
            return reactions;
        }

        DatabaseConnection.query("""
                SELECT message_uuid, reaction, COUNT(*) AS count
                FROM chat_reactions
                WHERE chat_id=? AND message_uuid IN (?)
                GROUP BY message_uuid, reaction
                """, resultSet ->
        {
            reactions.computeIfAbsent(String.valueOf(DatabaseConnection.uuid(resultSet, "message_uuid")), key -> new LinkedHashMap<>())
                    .put(resultSet.getString("reaction"), resultSet.getLong("count"));
            return null;
        }, id(chat), ids);
        return reactions;
    }

    /**
     * Builds the views of messages from their reaction counts.
     *
     * @param rows The messages.
     * @param state The chat's state.
     * @param moderator Whether the viewer moderates, who sees removed content.
     * @param reactions The reaction counts by message.
     * @return The views.
     */
    private static List<ChatMessageView> views(List<Row> rows, ChatState state, boolean moderator,
                                               Map<String, Map<String, Long>> reactions)
    {
        if(rows.isEmpty())
        {
            return List.of();
        }

        List<ChatMessageView> views = new ArrayList<>(rows.size());
        for(Row row : rows)
        {
            if(row.service() != null)
            {
                views.add(ChatMessageView.of(row.service(), row.seq(), row.modseq()));
                continue;
            }

            UUID id = row.message().messageUuid();
            boolean removed = state.isRemoved(id);
            boolean visible = !row.deleted() && (!removed || moderator);
            ChatContent content = !visible || row.content() == null ? null : Spaces.decode(row.content(), ChatContent.class);
            views.add(new ChatMessageView(row.message(), content, row.edit(), row.seq(), row.deleted() && !row.withheld(), removed, state.isPinned(id),
                    reactions.getOrDefault(String.valueOf(id), Map.of()), row.modseq(), row.withheld()));
        }

        return views;
    }

    /**
     * Builds how one message is served.
     *
     * @param row The message, may be null.
     * @param state The chat's state.
     * @param viewer The account that reads it, null if there is none.
     * @return The view, null without a message.
     */
    private static ChatMessageView view(Row row, ChatState state, PeerAddress viewer)
    {
        return row == null ? null : views(state.getChat(), List.of(row), state, viewer).getFirst();
    }

    /**
     * Returns a chat's message and change counters. Runs inside the chat's lock.
     *
     * @param chat The chat.
     * @return The message counter and the change counter.
     */
    private static long[] counters(ChatAddress chat)
    {
        long[] counters = DatabaseConnection.queryOne("SELECT seq, modseq FROM chats WHERE address=?",
                resultSet -> new long[]{resultSet.getLong("seq"), resultSet.getLong("modseq")}, chat);
        return counters == null ? new long[]{0, 0} : counters;
    }

    /**
     * Reserves positions in a chat's change sequence. Runs inside the chat's lock.
     *
     * @param chat The chat.
     * @param count How many to reserve.
     * @return The last position used before.
     */
    private static long nextModseq(ChatAddress chat, int count)
    {
        long base = counters(chat)[1];
        DatabaseConnection.update("UPDATE chats SET modseq=? WHERE address=?", base + count, chat);
        UpdateHub.changedAfterCommit(chat.toString());
        return base;
    }

    /**
     * Returns a stored message.
     *
     * @param chat The chat.
     * @param messageUuid The message, may be null.
     * @return The message, null if there is none.
     */
    private static Row getRow(ChatAddress chat, UUID messageUuid)
    {
        return messageUuid == null ? null : DatabaseConnection.queryOne("SELECT * FROM chat_messages WHERE chat_id=? AND message_uuid=?", ChatManager::mapRow,
                id(chat), messageUuid);
    }

    /**
     * Maps a row of {@code chat_messages}.
     *
     * @param resultSet The row.
     * @return The message.
     * @throws SQLException If reading fails.
     */
    private static Row mapRow(ResultSet resultSet) throws SQLException
    {
        byte[] message = resultSet.getBytes("message");
        byte[] edit = resultSet.getBytes("edit");
        byte[] service = resultSet.getBytes("service");
        return new Row(message == null ? null : Codec.decodeStored(Encoding.MSGPACK, message, ChatMessage.class), resultSet.getBytes("content"),
                edit == null ? null : Codec.decodeStored(Encoding.MSGPACK, edit, ChatMessage.class), resultSet.getLong("seq"), resultSet.getBoolean("deleted"),
                resultSet.getLong("modseq"), resultSet.getBoolean("withheld"),
                service == null ? null : Codec.decodeStored(Encoding.MSGPACK, service, ChatService.class), service == null ? 0 : service.length);
    }

    /**
     * Alerts the devices of the accounts a newly posted message is for. Bots read their chats themselves and get none.
     * Notifies the author of the replied-to message when applicable, and notifies
     * mentioned peers when they are allowed to hear the chat and are not blocked by
     * the message author. The message author is excluded from notification targets.
     * Notification failures are caught and logged.
     *
     * @param chat The chat address in which the message was posted.
     * @param state The current chat state used to resolve settings and visibility.
     * @param message The posted chat message used to determine the author, reply target, and message link.
     * @param content The message content used to build the notification excerpt and resolve mentions; may be null.
     */
    private static void notifyMessage(ChatAddress chat, ChatState state, ChatMessage message, ChatContent content)
    {
        try
        {
            String title = state.getSettings().title();
            String text = content == null || content.text() == null ? null : NotificationContent.excerpt(content.text());
            Hotlink link = Hotlink.item(chat, message.messageUuid());
            List<NotificationAction> open = List.of(NotificationAction.open());
            Set<PeerAddress> notified = new HashSet<>();
            notified.add(message.author());
            if(message.replyToUuid() != null)
            {
                Row answered = getRow(chat, message.replyToUuid());
                PeerAddress author = answered == null ? null : answered.message().author();
                if(author != null && !author.isBot() && notified.add(author) && mayHear(chat, state, author) && !RelationshipManager.isBlocked(author, message.author()))
                {
                    Notifications.notify(author, List.of(message.author()), chat.alertTopic(), NotificationCategory.CHAT_REPLY, title, text, link, open, null);
                }
            }

            for(PeerAddress mentioned : content == null ? List.<PeerAddress>of() : content.mentions())
            {
                if(!mentioned.isBot() && notified.add(mentioned) && mayHear(chat, state, mentioned) && !RelationshipManager.isBlocked(mentioned, message.author()))
                {
                    Notifications.notify(mentioned, List.of(message.author()), chat.alertTopic(), NotificationCategory.CHAT_MENTION, title, text, link, open, null);
                }
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to queue notifications for {}", chat, e);
        }
    }

    /**
     * Queues a notification for the target of the supplied chat entry when the entry represents
     * a supported chat membership or moderation event.
     *
     * @param chat The chat whose entry generated the notification.
     * @param entry The chat entry describing the event, actor, target, role, and optional duration.
     * @param state The current chat state used to resolve chat settings such as the display title.
     */
    private static void notifyEntry(ChatAddress chat, ChatEntry entry, ChatState state)
    {
        try
        {
            PeerAddress target = entry.target();
            if(target == null || target.equals(entry.actor()))
            {
                return;
            }

            String name = state.getSettings().title();
            Hotlink link = Hotlink.of(chat);
            List<NotificationAction> open = List.of(NotificationAction.open());
            List<PeerAddress> actor = List.of(entry.actor());
            switch(entry.type())
            {
                case INVITE -> Notifications.notify(target, actor, chat.topic(), NotificationCategory.CHAT_INVITED, name, null, link, List.of(
                        NotificationAction.accept(NotificationCommand.CHAT_JOIN), NotificationAction.decline(NotificationCommand.CHAT_DECLINE), NotificationAction.open()),
                        NotificationDetails.role(entry.role()));
                case ROLE -> Notifications.notify(target, actor, chat.topic(), NotificationCategory.CHAT_ROLE, name, null, link, open, NotificationDetails.role(entry.role()));
                case TRANSFER -> Notifications.notify(target, actor, chat.topic(), NotificationCategory.CHAT_TRANSFER, name, null, link, open, null);
                case BAN -> Notifications.notify(target, actor, chat.topic(), NotificationCategory.CHAT_BANNED, name, null, link, open, NotificationDetails.until(entry.until()));
                case UNBAN -> Notifications.notify(target, actor, chat.topic(), NotificationCategory.CHAT_UNBANNED, name, null, link, open, null);
                case MUTE -> Notifications.notify(target, actor, chat.topic(), NotificationCategory.CHAT_MUTED, name, null, link, open, NotificationDetails.until(entry.until()));
                case UNMUTE -> Notifications.notify(target, actor, chat.topic(), NotificationCategory.CHAT_UNMUTED, name, null, link, open, null);
                default ->
                {
                }
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to queue a notification for {}", chat, e);
        }
    }

    /**
     * Determines whether the specified account is allowed to hear messages in the given chat.
     *
     * @param chat The chat address used to check whether the account has joined.
     * @param state The chat state used to determine the account's role.
     * @param account The peer address of the account to check.
     * @return True if the account is an owner, an admin, or a non-banned joined participant; false otherwise.
     */
    private static boolean mayHear(ChatAddress chat, ChatState state, PeerAddress account)
    {
        SpaceRole role = state.roleOf(account);
        return role == SpaceRole.OWNER || role == SpaceRole.ADMIN || (role != SpaceRole.BANNED && isJoined(chat, account));
    }

    /**
     * A stored message, or a service message made from a log entry or a roster batch.
     *
     * @param message The signed message, null for a service message.
     * @param content Its encoded content, may be null.
     * @param edit Its newest edit, null if it was never edited.
     * @param seq Its position.
     * @param deleted Whether it was deleted.
     * @param modseq Its change position.
     * @param withheld Whether this server withholds it.
     * @param service What a service message comes from, null for any other.
     * @param serviceBytes The encoded size of that, 0 for any other.
     */
    private record Row(ChatMessage message, byte[] content, ChatMessage edit, long seq, boolean deleted, long modseq, boolean withheld,
                       ChatService service, int serviceBytes)
    {
    }

    /**
     * A stored message named for removal.
     *
     * @param seq Its position.
     * @param messageUuid Its identifier, null for a service message.
     */
    private record Stored(long seq, UUID messageUuid)
    {
        /**
         * Maps a row of {@code chat_messages}.
         *
         * @param resultSet The row.
         * @return The message.
         * @throws SQLException If reading fails.
         */
        private static Stored of(ResultSet resultSet) throws SQLException
        {
            return new Stored(resultSet.getLong("seq"), DatabaseConnection.uuid(resultSet, "message_uuid"));
        }

        /**
         * Returns whether the message is pinned.
         *
         * @param state The chat's state.
         * @return True if it is.
         */
        private boolean isPinned(ChatState state)
        {
            return this.messageUuid != null && state.isPinned(this.messageUuid);
        }
    }

    /**
     * Lowers a chat's stored bytes by what it no longer holds, never below zero.
     *
     * @param address The chat's address.
     * @param bytes The bytes freed.
     */
    private static void releaseBytes(String address, long bytes)
    {
        DatabaseConnection.update("UPDATE chats SET bytes=GREATEST(0, bytes-?) WHERE address=?", bytes, address);
    }
}
