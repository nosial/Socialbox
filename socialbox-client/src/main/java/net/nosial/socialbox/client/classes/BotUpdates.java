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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.EventListenerInterface;
import net.nosial.socialbox.client.objects.BotUpdate;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

final class BotUpdates
{
    private static final Logger log = Logger.getLogger(BotUpdates.class.getName());
    private static final String STATE = "bot-updates";
    private static final long OVERLAP = 5 * 60_000L;
    private static final long MAX_HOLD = 10 * 60_000L;
    private static final int MAX_KNOWN = 10_000;
    private static final long MAX_RETRY_DELAY = 30_000L;

    /**
     * What is saved.
     *
     * @param handled When everything that had arrived was last handed over.
     * @param mail The mailbox position handed over.
     * @param spaces The position of every group chat and board.
     */
    record State(long handled, long mail, Map<String, Position> spaces)
    {
    }

    /**
     * How far a space was handed over.
     *
     * @param cursor Its change position.
     * @param newest The newest message's seq (chats) or the newest item's time (boards), which tells new from changed.
     * @param time When it was last read.
     */
    record Position(long cursor, long newest, long time)
    {
    }

    private record Known(UUID edit, boolean deleted, Map<String, Long> reactions)
    {
    }

    private record Follower(SocialboxClient client, UpdateStream stream)
    {
    }

    private final SocialboxBot bot;
    private final Consumer<BotUpdate> handler;
    private final Set<String> seen = Collections.newSetFromMap(Collections.synchronizedMap(lru()));
    private final Map<String, Known> known = Collections.synchronizedMap(lru());
    private final Map<String, Position> spaces = new ConcurrentHashMap<>();
    private final Map<String, Long> held = new ConcurrentHashMap<>();
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final Map<String, Follower> followers = new HashMap<>();
    private final AtomicInteger delivering = new AtomicInteger();
    private volatile long handled = System.currentTimeMillis();
    private volatile long mail;
    private volatile boolean abandoned;
    private boolean loaded;

    /**
     * Constructs a new instance of BotUpdates.
     *
     * @param bot the SocialboxBot instance used to manage bot operations.
     * @param handler a Consumer that processes BotUpdate instances.
     */
    BotUpdates(SocialboxBot bot, Consumer<BotUpdate> handler)
    {
        this.bot = bot;
        this.handler = handler;
    }

    private static <V> Map<String, V> lru()
    {
        return new LinkedHashMap<>(256, 0.75f, true)
        {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest)
            {
                return this.size() > MAX_KNOWN;
            }
        };
    }

    /**
     * Hands an update over, waiting and trying again while the handler fails.
     *
     * @param update The update.
     * @throws IllegalStateException If the bot closed before the handler took it, so its position must not move.
     */
    void deliver(BotUpdate update)
    {
        if(this.seen.contains(update.key()))
        {
            return;
        }

        this.delivering.incrementAndGet();
        try
        {
            for(long delay = 500; ; delay = Math.min(MAX_RETRY_DELAY, delay * 2))
            {
                if(!this.bot.isRunning())
                {
                    this.abandoned = true;
                    throw new IllegalStateException("The bot closed");
                }

                try
                {
                    this.handler.accept(update);
                    this.seen.add(update.key());
                    return;
                }
                catch(RuntimeException e)
                {
                    log.log(Level.WARNING, "The bot could not hand over an update, which is tried again", e);
                }

                for(long waited = 0; waited < delay && this.bot.isRunning(); waited += 100)
                {
                    Thread.sleep(100);
                }
            }
        }
        catch(InterruptedException e)
        {
            this.abandoned = true;
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The bot closed", e);
        }
        finally
        {
            this.delivering.decrementAndGet();
        }
    }

    /**
     * Restores the bot's state from the provided local history.
     * If the bot's state has not been loaded yet, it initializes the state from the given history.
     * Restores the handled updates and mail states, as well as spaces, and directs the bot
     * to recover chats from where they were last kept.
     *
     * @param history The LocalHistory instance containing the bot's previously saved state.
     * @throws IOException If an I/O error occurs while restoring the state from local history.
     */
    void restore(LocalHistory history) throws IOException
    {
        // A connection that was opened again goes on from what this run knows
        State state = this.loaded ? null : history.loadState(STATE, State.class);
        this.loaded = true;
        if(state != null)
        {
            this.handled = state.handled();
            this.mail = state.mail();
            if(state.spaces() != null)
            {
                this.spaces.putAll(state.spaces());
            }
        }

        this.direct(this.bot.getClient().chats().restoreKept(MAX_KNOWN, this.handled - OVERLAP));
    }

    /**
     * Saves the current state of bot updates to the provided local history.
     * Updates the `handled` timestamp if the bot is not currently delivering and has not been abandoned.
     *
     * @param history The LocalHistory instance where the bot's current state will be saved.
     */
    void save(LocalHistory history)
    {
        if(this.delivering.get() == 0 && !this.abandoned)
        {
            this.handled = System.currentTimeMillis();
        }

        try
        {
            history.saveState(STATE, new State(this.handled, this.mail, Map.copyOf(this.spaces)));
        }
        catch(IOException | RuntimeException e)
        {
            // What was handed over since the last save comes again after a restart, under the same keys
            log.log(Level.WARNING, "The bot's positions could not be saved", e);
        }
    }

    /**
     * Retrieves the current mail position associated with the bot updates.
     *
     * @return the mail position as a long value.
     */
    long getMail()
    {
        return this.mail;
    }

    /**
     * Updates the mail position associated with the bot updates. The new position is set
     * only if it is greater than the current mail position.
     *
     * @param position the new mail position as a long value.
     */
    void setMail(long position)
    {
        this.mail = Math.max(this.mail, position);
    }

    /**
     * Processes a list of chat messages received as direct events.
     * For each message, it identifies the type of update (e.g., message, edit, delete, reaction, or read)
     * and processes only relevant events based on the bot's state and the message's properties.
     * If a valid update is identified, it is handed over for further processing.
     *
     * @param applied the list of chat messages to process, where each message represents a direct event.
     */
    void direct(List<ChatMessage> applied)
    {
        PeerAddress self = this.bot.getAddress();
        for(ChatMessage event : applied)
        {
            UUID chatUuid = ChatMessage.parseDirect(event.chat());
            String type = switch(event.type())
            {
                case MESSAGE -> BotUpdate.DIRECT_MESSAGE;
                case EDIT -> BotUpdate.DIRECT_EDITED;
                case DELETE -> BotUpdate.DIRECT_DELETED;
                case REACTION -> BotUpdate.DIRECT_REACTION;
                case READ -> BotUpdate.DIRECT_READ;
                default -> null;
            };

            if(chatUuid == null || type == null || self.equals(event.author()))
            {
                continue;
            }

            UUID subject = event.targetUuid() == null ? event.messageUuid() : event.targetUuid();
            ChatMessageView view = this.bot.getClient().chats().direct(chatUuid).messages().stream().filter(message -> message.message() != null &&
                    subject.equals(message.message().messageUuid())).findFirst().orElse(null);
            if(view == null || (type.equals(BotUpdate.DIRECT_MESSAGE) && view.deleted()))
            {
                // Deleted again before it was read here, or a change of a message this session never had
                continue;
            }

            this.deliver(BotUpdate.ofChat(type, "direct:" + chatUuid + ":" + event.messageUuid(), event.time(), event.author(), null, chatUuid, view,
                    type.equals(BotUpdate.DIRECT_MESSAGE) ? this.bot.commandOf(textOf(view)) : null));
        }
    }

    /**
     * Extracts and returns the textual content of a chat message from the given view.
     * If the content of the given view is null, this method will return null.
     *
     * @param view the ChatMessageView instance representing the message whose text is to be retrieved
     * @return the text of the chat message if available, or null if the content is null
     */
    private static String textOf(ChatMessageView view)
    {
        return view.content() == null ? null : view.content().text();
    }

    /**
     * Synchronizes the bot's subscriptions to chats and boards by interacting with the SocialboxClient
     * to ensure the bot is consistently following its assigned spaces across various domains.
     *
     * This method:
     * - Retrieves the current subscriptions to chats and boards for the bot.
     * - Filters out private chats and boards as they are not applicable for public following.
     * - Maps the remaining chats and boards to their respective domains for organization.
     * - Ensures only the necessary spaces are retained in the bot's state based on the subscriptions.
     * - Removes any followers from the bot's current state if their associated domain is no longer relevant.
     * - Calls the `follow` method to re-establish following for each domain with the corresponding spaces.
     *
     * Any exceptions that occur during the process of re-establishing following are logged as warnings.
     * This ensures the bot attempts to recover from transient errors while maintaining full visibility into issues.
     *
     * This method is thread-safe due to its synchronized nature, ensuring mutual exclusion when
     * modifications are made to shared data structures such as subscriptions, spaces, and followers.
     */
    synchronized void follow()
    {
        SocialboxClient client = this.bot.getClient();
        Map<String, Set<String>> byDomain = new HashMap<>();
        client.chats().listSubscriptions().stream().map(subscription -> subscription.chat()).filter(chat -> !chat.isPrivate())
                .forEach(chat -> byDomain.computeIfAbsent(chat.domain(), domain -> new HashSet<>()).add(chat.toString()));
        client.boards().listSubscriptions().stream().map(subscription -> subscription.board()).filter(board -> !board.isPrivate())
                .forEach(board -> byDomain.computeIfAbsent(board.domain(), domain -> new HashSet<>()).add(board.toString()));
        Set<String> all = new HashSet<>();
        byDomain.values().forEach(all::addAll);
        this.spaces.keySet().retainAll(all);
        this.followers.entrySet().removeIf(entry ->
        {
            if(byDomain.containsKey(entry.getKey()))
            {
                return false;
            }

            entry.getValue().stream().close();
            return true;
        });

        byDomain.forEach((domain, names) ->
        {
            try
            {
                this.follow(client.forDomain(domain), domain, names);
            }
            catch(RuntimeException e)
            {
                log.log(Level.WARNING, "The bot could not follow its chats and boards on " + domain + ", which is tried again: " + e.getMessage());
            }
        });
    }

    /**
     * Manages the bot's following behavior for a specific domain by establishing or updating
     * subscriptions to specified names (e.g., spaces or accounts). If a follower for the domain
     * exists but originates from a different client instance, it resets the follower and starts
     * a new subscription stream with the provided client. Otherwise, it updates the existing
     * follower to include the new names.
     *
     * The method ensures that any missed updates during a reset or absence of the stream are
     * accounted for by reading them directly.
     *
     * @param origin The originating SocialboxClient instance responsible for managing the
     *               subscriptions.
     * @param domain The domain to which the subscriptions belong.
     * @param names  The set of names within the domain to follow.
     */
    private void follow(SocialboxClient origin, String domain, Set<String> names)
    {
        Follower follower = this.followers.get(domain);
        if(follower != null && follower.client() != origin)
        {
            follower.stream().close();
            follower = null;
        }

        if(follower == null)
        {
            Map<String, Long> streams = new LinkedHashMap<>();
            names.forEach(name -> streams.put(name, null));
            UpdateStream stream = new UpdateStream(origin, streams);
            stream.addListener(new EventListenerInterface()
            {
                @Override
                public void onEvent(Event event)
                {
                    // The bot's own stream follows the account
                }

                @Override
                public void onUpdate(UpdatePage page)
                {
                    BotUpdates.this.read(page.stream());
                }

                @Override
                public void onReset(String name)
                {
                    BotUpdates.this.read(name);
                }
            });
            this.followers.put(domain, new Follower(origin, stream));
            stream.start();
        }
        else
        {
            for(String name : names)
            {
                follower.stream().follow(name, null);
            }
        }

        // What came before the stream stood, or while it was gone
        names.forEach(this::read);
    }

    /**
     * Reads and processes the specified name to determine the appropriate action related to chats or boards. The method
     * uses synchronization to ensure thread safety and handles both chat and board reading based on the prefix of the name.
     * Any runtime exceptions encountered during processing are logged and retried if the bot is still running.
     *
     * @param name the identifier representing either a chat or board to be read. If the name starts with "#", it is
     *             treated as a chat; if it starts with "!", it is treated as a board.
     */
    private void read(String name)
    {
        try
        {
            synchronized(this.locks.computeIfAbsent(name, key -> new Object()))
            {
                if(name.startsWith("#"))
                {
                    this.readChat(ChatAddress.parse(name));
                }
                else if(name.startsWith("!"))
                {
                    this.readBoard(BoardAddress.parse(name));
                }
            }
        }
        catch(RuntimeException e)
        {
            if(this.bot.isRunning())
            {
                log.log(Level.WARNING, "The bot could not read " + name + ", which is tried again: " + e.getMessage());
            }
        }
    }

    /**
     * Retrieves the current cursor position for updates in the specified domain and name. This method interacts with
     * the bot's client to poll for updates in the given context and fetches the first cursor position from the resulting
     * stream of updates.
     *
     * @param domain the domain to query for updates.
     * @param name the specific identifier within the domain to fetch the current cursor for.
     * @return the current cursor position as a long value.
     */
    private long current(String domain, String name)
    {
        return this.bot.getClient().forDomain(domain).updates().poll(List.of(UpdateCursor.of(name, null)), null, null).streams().getFirst().cursor();
    }

    /**
     * Reads chat messages and processes chat changes for a given chat address. Updates the position and handles
     * unavailable authors if necessary.
     *
     * @param chat The chat address to read messages from. Represents a unique identifier for a chat.
     */
    private void readChat(ChatAddress chat)
    {
        String name = chat.toString();
        Position position = this.spaces.get(name);
        if(position == null)
        {
            long cursor = this.current(chat.domain(), name);
            long newest = this.bot.getClient().chats().listHistory(chat, null, 1).stream().mapToLong(ChatMessageView::seq).max().orElse(0);
            this.spaces.put(name, new Position(cursor, newest, System.currentTimeMillis()));
            return;
        }

        boolean more = true;
        while(more)
        {
            long now = System.currentTimeMillis();
            ChatChanges changes = this.bot.getClient().chats().listChanges(chat, position.cursor(), ProtocolConstant.MAX_PAGE.getInt());
            boolean unavailable = false;
            long newest = position.newest();
            for(ChatMessageView view : changes.messages())
            {
                unavailable |= view.author() == AuthorStatus.UNAVAILABLE;
                newest = Math.max(newest, view.seq());
                this.chatChange(chat, view, position);
            }

            if(this.isHeld(name, unavailable, now))
            {
                // Read again from here until the authors can be checked; what was handed over is not repeated
                return;
            }

            more = changes.more() && changes.cursor() > position.cursor();
            position = new Position(Math.max(position.cursor(), changes.cursor()), newest, now);
            this.spaces.put(name, position);
        }
    }

    /**
     * Determines whether the specified resource identified by the given name is currently held
     * based on its availability and the time elapsed since it was recorded.
     *
     * @param name the unique identifier of the resource to check.
     * @param unavailable a boolean indicating whether the resource is currently unavailable.
     * @param now the current timestamp in milliseconds.
     * @return true if the resource is held within the maximum allowable hold duration; false otherwise.
     */
    private boolean isHeld(String name, boolean unavailable, long now)
    {
        if(unavailable && now - this.held.computeIfAbsent(name, key -> now) < MAX_HOLD)
        {
            return true;
        }

        this.held.remove(name);
        return false;
    }

    /**
     * Handles changes or updates to messages in a chat. This method processes messages such as new
     * messages, edits, deletions, and reactions, and updates the bot's state accordingly. It also
     * determines whether updates should be delivered to the bot based on message conditions and the
     * bot's position in the chat.
     *
     * @param chat The address of the chat where the message change occurred.
     * @param view The view of the message containing information such as author, sequence number,
     *             content, and reactions.
     * @param position The last known position of the bot in the chat, used to determine if the
     *                 message is fresh or has been modified since the bot last checked.
     */
    private void chatChange(ChatAddress chat, ChatMessageView view, Position position)
    {
        if(view.author() == null || !view.author().isProven())
        {
            return;
        }

        boolean fresh = view.seq() > position.newest();
        if(view.isService())
        {
            List<ChatServiceMessage> says = fresh ? this.bot.getClient().chats().readServiceMessages(chat, List.of(view)).getOrDefault(view.seq(), List.of()) : List.of();
            for(int i = 0; i < says.size(); i++)
            {
                this.deliver(BotUpdate.ofService("service:" + chat + ":" + view.seq() + ":" + i, chat, says.get(i)));
            }

            return;
        }

        UUID uuid = view.message().messageUuid();
        String key = "chat:" + uuid;
        boolean own = this.bot.getAddress().equals(view.message().author());
        boolean gone = view.deleted() || view.removed();
        UUID edit = view.edit() == null ? null : view.edit().messageUuid();
        Known before = this.known.get(key);
        if(fresh && before == null)
        {
            if(!own && !gone && view.content() != null)
            {
                this.deliver(BotUpdate.ofChat(BotUpdate.CHAT_MESSAGE, key, view.message().time(), view.message().author(), chat, null, view, this.bot.commandOf(textOf(view))));
            }
        }
        else if(gone)
        {
            if(!own && (before == null || !before.deleted()))
            {
                this.deliver(BotUpdate.ofChat(BotUpdate.CHAT_DELETED, key + ":deleted", System.currentTimeMillis(), null, chat, null, view, null));
            }
        }
        else
        {
            if(!own && edit != null && (before == null ? view.edit().time() > position.time() - OVERLAP : !edit.equals(before.edit())))
            {
                this.deliver(BotUpdate.ofChat(BotUpdate.CHAT_EDITED, key + ":" + edit, view.edit().time(), view.message().author(), chat, null, view, null));
            }

            // shortcut: a reaction withdrawn from a message this run has not seen goes unnoticed, keeping reactions in the state lifts that
            if(before == null ? !view.reactions().isEmpty() : !view.reactions().equals(before.reactions()))
            {
                this.deliver(BotUpdate.ofChat(BotUpdate.CHAT_REACTION, key + ":reactions:" + view.modseq(), System.currentTimeMillis(), null, chat, null, view, null));
            }
        }

        this.known.put(key, new Known(edit, gone, view.reactions()));
    }

    /**
     * Reads the current state of a board and updates the internal data structure with its changes.
     * Processes board changes, updating board positions, and handles statuses such as unavailable authors.
     *
     * @param board the board address providing details about the board to be read and processed
     */
    private void readBoard(BoardAddress board)
    {
        String name = board.toString();
        Position position = this.spaces.get(name);
        if(position == null)
        {
            long now = System.currentTimeMillis();
            this.spaces.put(name, new Position(this.current(board.domain(), name), now, now));
            return;
        }

        boolean more = true;
        while(more)
        {
            long now = System.currentTimeMillis();
            BoardChanges changes = this.bot.getClient().boards().listChanges(board, position.cursor());
            boolean unavailable = false;
            long newest = position.newest();
            for(BoardItemView view : changes.items())
            {
                unavailable |= view.author() == AuthorStatus.UNAVAILABLE;
                newest = Math.max(newest, Math.min(now, view.item().time()));
                this.boardChange(board, view, position);
            }

            if(this.isHeld(name, unavailable, now))
            {
                return;
            }

            more = changes.more() && changes.cursor() > position.cursor();
            position = new Position(Math.max(position.cursor(), changes.cursor()), newest, now);
            this.spaces.put(name, position);
        }
    }

    /**
     * Handles the changes to the board based on the provided board item view and position.
     * This method determines whether a board item was added, deleted, or edited,
     * and dispatches the appropriate update accordingly.
     *
     * @param board The address of the board where the item is located.
     * @param view The view representation of the board item, containing its state and metadata.
     * @param position The position object that holds time information for determining recent changes.
     */
    private void boardChange(BoardAddress board, BoardItemView view, Position position)
    {
        if(view.author() == null || !view.author().isProven())
        {
            return;
        }

        String key = "board:" + view.item().itemUuid();
        boolean gone = view.deleted() || view.removed();
        UUID edit = view.edit() == null ? null : view.edit().itemUuid();
        Known before = this.known.get(key);
        this.known.put(key, new Known(edit, gone, null));
        if(this.bot.getAddress().equals(view.item().author()))
        {
            return;
        }

        PeerAddress author = view.item().author();
        if(before == null && view.item().time() > position.newest() - OVERLAP && !gone && view.content() != null)
        {
            this.deliver(BotUpdate.ofBoard(BotUpdate.BOARD_ITEM, key, view.item().time(), author, board, view));
        }
        else if(gone && (before == null || !before.deleted()))
        {
            this.deliver(BotUpdate.ofBoard(BotUpdate.BOARD_DELETED, key + ":deleted", System.currentTimeMillis(), null, board, view));
        }
        else if(!gone && edit != null && (before == null ? view.edit().time() > position.time() - OVERLAP : !Objects.equals(edit, before.edit())))
        {
            this.deliver(BotUpdate.ofBoard(BotUpdate.BOARD_EDITED, key + ":" + edit, view.edit().time(), author, board, view));
        }
    }

    /**
     * Closes all active follower streams and clears the followers map.
     * This method ensures thread-safety by synchronizing access.
     */
    synchronized void close()
    {
        this.followers.values().forEach(follower -> follower.stream().close());
        this.followers.clear();
    }
}
