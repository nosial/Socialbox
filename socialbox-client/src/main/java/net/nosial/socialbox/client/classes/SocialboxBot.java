package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.enums.FunctionSet;
import java.nio.charset.StandardCharsets;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.EventListenerInterface;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatLive;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationResponse;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class SocialboxBot implements AutoCloseable
{
    private static final int MAX_MAIL_ATTEMPTS = 3;
    private final Map<String, Integer> mailFailures = new ConcurrentHashMap<>();
    private static final Logger log = Logger.getLogger(SocialboxBot.class.getName());
    private final BotKey key;
    private final ServerResolver resolver;
    private final Path historyDirectory;
    private final Consumer<Mail> onMail;
    private final Consumer<Message> onDirectMessage;
    private final Consumer<Message> onChatMessage;
    private final Map<String, Consumer<Command>> commands;
    private final Consumer<Command> onUnknownCommand;
    public static final String SENT = FunctionSet.BOTS.collection("sent");

    private final Consumer<Response> onResponse;
    private final Predicate<OpenedMessage> acceptInvitation;
    private final Set<String> seenMessages;
    private final ScheduledExecutorService scheduler;
    private volatile SocialboxClient client;
    private volatile LocalHistory history;
    private volatile UpdateStream stream;
    private volatile boolean running;

    private SocialboxBot(Builder builder)
    {
        this.key = builder.key;
        this.resolver = builder.resolver;
        this.historyDirectory = builder.historyDirectory;
        this.onMail = builder.onMail;
        this.onDirectMessage = builder.onDirectMessage;
        this.onChatMessage = builder.onChatMessage;
        this.commands = Map.copyOf(builder.commands);
        this.onUnknownCommand = builder.onUnknownCommand;
        this.onResponse = builder.onResponse;
        this.acceptInvitation = builder.acceptInvitation;
        this.seenMessages = Collections.newSetFromMap(new LinkedHashMap<>(256, 0.75f, true)
        {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest)
            {
                return this.size() > 10_000;
            }
        });
        this.scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("socialbox-bot").factory());
    }

    /**
     * Starts building a bot.
     *
     * @param key The bot's key file.
     * @return The builder.
     */
    public static Builder builder(BotKey key)
    {
        return new Builder(key);
    }

    // Running

    /**
     * Signs in and starts following the bot's updates. Returns once connected; the bot runs in the background until
     * {@link #close()}.
     */
    public synchronized void start()
    {
        if(this.running)
        {
            return;
        }

        this.running = true;
        this.connect();
        // Group chats the bot joined since, and connections that dropped, are picked up from time to time
        this.scheduler.scheduleWithFixedDelay(this::maintain, 15, 15, TimeUnit.SECONDS);
    }

    /**
     * Returns the bot's client, for anything the handlers do not cover (it is the same client the bot runs on).
     *
     * @return The client.
     */
    public SocialboxClient getClient()
    {
        return this.client;
    }

    /**
     * Returns the bot's address.
     *
     * @return The address.
     */
    public PeerAddress getAddress()
    {
        return this.key.address();
    }

    /**
     * Sends a notification. Recipients see it stacked with the others of its thread, and their answers to its actions
     * reach {@link Builder#onNotificationResponse}.
     *
     * @param to The recipient.
     * @param content What it says and the actions it offers.
     * @param threadUuid The thread it stacks in, may be null.
     */
    public void notify(PeerAddress to, NotificationContent content, UUID threadUuid)
    {
        SendResult sent = this.client.inbox().send(MailDraft.notification(List.of(to), content, threadUuid));
        this.client.sync().put(SENT, sent.messageUuid().toString(), to.toString().getBytes(StandardCharsets.UTF_8));
    }

    // Trust and aliases

    /**
     * Returns whether a user trusts the bot now, which means the user handed it a trust grant that still holds, checked
     * against the user's account log here and with the user's server only for a revocation. With no grant the bot is
     * untrusted, and that is all it learns; it may say so in an existing chat with the user.
     *
     * @param peer The user.
     * @return True if trusted.
     */
    public boolean isTrustedBy(PeerAddress peer)
    {
        return this.client.contacts().isTrustedBy(peer);
    }

    /**
     * Returns whether a user lets the bot open chats with it without asking, which is when the grant the user handed it
     * holds and has the {@code chats} scope.
     *
     * @param peer The user.
     * @return True if the bot may open alias chats with the user.
     */
    public boolean mayOpenChats(PeerAddress peer)
    {
        TrustGrant grant = this.client.contacts().held(peer);
        return grant != null && grant.has(TrustScope.CHATS) && this.isTrustedBy(peer);
    }

    /**
     * Opens a direct chat with a user in which the bot speaks for an alias (a bridged conversation), one per alias.
     * It needs the bot's {@code aliases} feature and the user's trust grant with the {@code chats} scope. The user's
     * server registers the chat at once and the user's devices take it without asking. A chat for the alias that is
     * open already is returned as it is.
     *
     * @param peer The user.
     * @param alias The identity the bot speaks for.
     * @return The chat.
     * @throws SocialboxException FORBIDDEN if the user does not trust the bot (or revoked its grant), or the bot lacks the
     *                            feature.
     */
    public DirectChat openAliasChat(PeerAddress peer, Alias alias)
    {
        if(alias == null)
        {
            throw new IllegalArgumentException("An alias chat names its alias");
        }

        return this.client.chats().startDirect(peer, alias);
    }

    /**
     * Writes in a direct chat speaking for an alias.
     *
     * @param chatUuid The chat.
     * @param alias The alias, null for the bot itself.
     * @param text The text.
     * @return The signed message.
     */
    public ChatMessage sendDirectAs(UUID chatUuid, Alias alias, String text)
    {
        return this.client.chats().sendDirect(chatUuid, ChatContent.text(text).withAlias(alias), null);
    }

    /**
     * Writes in a public group chat speaking for an alias; the chat's server refuses it unless the bot has its
     * {@code aliases} feature.
     *
     * @param chat The chat.
     * @param alias The alias, null for the bot itself.
     * @param text The text.
     * @return The signed message.
     */
    public ChatMessage sendAs(ChatAddress chat, Alias alias, String text)
    {
        return this.client.chats().send(chat, ChatContent.text(text).withAlias(alias), null);
    }

    /**
     * Posts on a public or personal board speaking for an alias; the board's server refuses it unless the bot may post
     * there (as an administrator it was invited as) and has its {@code aliases} feature.
     *
     * @param board The board.
     * @param alias The alias, null for the bot itself.
     * @param title The title.
     * @param text The text, may be null.
     * @return The post as served.
     */
    public BoardItemView postAs(BoardAddress board, Alias alias, String title, String text)
    {
        return this.client.boards().post(board, BoardContent.of(title, text, null).withAlias(alias));
    }

    /**
     * Signs in the bot, creates the client connection, and starts following update streams.
     *
     * If a history directory is configured, opens persistent history and resumes following updates
     * from the stored cursors so missed updates can be processed after a restart. Otherwise, follows
     * the bot's current streams directly. After the stream is started, follows group chats and handles
     * any mail or direct messages that may have arrived before live updates began.
     *
     * @throws UncheckedIOException if persistent history cannot be opened or followed
     */
    private void connect()
    {
        SocialboxClient.Builder builder = SocialboxClient.builder().bot(this.key);
        if(this.resolver != null)
        {
            builder.resolver(this.resolver);
        }

        this.client = builder.connect();
        EventListenerInterface listener = new EventListenerInterface()
        {
            @Override
            public void onEvent(Event event)
            {
                // Account events need no handling
            }

            @Override
            public void onUpdate(UpdatePage page)
            {
                SocialboxBot.this.onPage(page);
            }
        };

        try
        {
            if(this.historyDirectory != null)
            {
                // Cursors survive restarts, so a bot that was offline catches up on what it missed
                this.history = this.client.openHistory(this.historyDirectory);
                this.stream = this.history.follow(listener);
            }
            else
            {
                Map<String, Long> streams = new LinkedHashMap<>();
                UpdateStream.ownStreams(this.client).forEach(stream -> streams.put(stream, null));
                this.stream = new UpdateStream(this.client, streams);
                this.stream.addListener(listener);
                this.stream.start();
            }
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        this.followGroups();
        // Anything that arrived before the stream started
        this.handleMail();
        this.handleDirect();
    }

    /**
     * Keeps the bot's background connection healthy while it is running.
     *
     * If the bot is not running, this method returns without doing anything. When the
     * client transport is no longer connected, the current connection resources are
     * closed and a new connection is established. If the client is still connected,
     * the bot refreshes its followed group streams.
     *
     * Connection maintenance failures reported by Socialbox are logged as warnings
     * and are not propagated.
     */
    private void maintain()
    {
        if(!this.running)
        {
            return;
        }

        try
        {
            if(!this.client.isConnected())
            {
                this.closeConnection();
                this.connect();
                return;
            }

            this.followGroups();
        }
        catch(SocialboxException e)
        {
            log.log(Level.WARNING, "The bot could not keep its connection: " + e.getMessage());
        }
    }

    /**
     *
     */
    private void followGroups()
    {
        List<ChatAddress> groups = this.client.chats().listSubscriptions().stream().map(subscription -> subscription.chat()).filter(chat -> !chat.isPrivate())
                .toList();
        if(groups.isEmpty())
        {
            return;
        }

        if(this.client.getTransportType().isStreaming())
        {
            try
            {
                // Subscribes what is not subscribed on the current connections; what fails is tried again by itself
                this.client.chats().subscribeLive(groups, false, this::onLive);
            }
            catch(RuntimeException e)
            {
                log.log(Level.WARNING, "The bot could not follow every group live: " + e.getMessage());
            }
        }
        else
        {
            groups.forEach(chat -> this.stream.follow(chat.toString(), null));
        }
    }

    /**
     * Handles an update page from a followed stream.
     *
     * Processes inbox updates as mail, direct updates as direct messages, and chat stream updates as live chat
     * changes. Runtime failures while handling the page are logged and not propagated.
     *
     * @param page The update page to handle.
     */
    private void onPage(UpdatePage page)
    {
        try
        {
            if(UpdateStreams.INBOX.equals(page.stream()))
            {
                this.handleMail();
            }
            else if(UpdateStreams.DIRECT.equals(page.stream()))
            {
                this.handleDirect();
            }
            else if(page.stream().startsWith("#"))
            {
                for(Object item : page.items())
                {
                    var changes = Codec.convert(item, ChatChanges.class);
                    if(changes != null)
                    {
                        this.onLive(new ChatLive(page.stream(), page.cursor(), changes.messages(), List.of(), List.of(), List.of()));
                    }
                }
            }
        }
        catch(RuntimeException e)
        {
            log.log(Level.WARNING, "The bot could not handle an update of " + page.stream(), e);
        }
    }

    /**
     * Synchronizes the inbox and handles newly arrived, verified mail messages.
     *
     * Messages from the bot itself, messages without summaries, unverified messages, and messages already seen by this
     * bot instance are ignored. Each accepted message is opened and dispatched to the configured mail handling logic.
     * Runtime failures during message handling are logged and cause the message to be retried on later passes up to the
     * configured maximum attempt count.
     *
     * Acknowledges inbox progress only through messages that were handled or skipped successfully, preserving failed
     * messages on the server while they remain eligible for retry.
     */
    private synchronized void handleMail()
    {
        List<MailboxEntry> arrived = this.client.inbox().sync();
        long hold = Long.MAX_VALUE;
        for(MailboxEntry entry : arrived)
        {
            String key = "mail:" + entry.item().deliveryUuid();
            if(entry.summary() == null || !entry.verification().isVerified() || this.client.getAddress().equals(entry.summary().from()) ||
                    !this.seenMessages.add(key))
            {
                continue;
            }

            try
            {
                OpenedMessage message = this.client.inbox().open(entry);
                this.dispatchMail(message);
                this.mailFailures.remove(key);
            }
            catch(RuntimeException e)
            {
                log.log(Level.WARNING, "The bot could not handle a message", e);
                // Tried again on the next round, a few times, and until then the server keeps it
                if(this.mailFailures.merge(key, 1, Integer::sum) < MAX_MAIL_ATTEMPTS)
                {
                    this.seenMessages.remove(key);
                    hold = Math.min(hold, entry.item().modseq() - 1);
                }
                else
                {
                    this.mailFailures.remove(key);
                }
            }
        }

        // What was handled may go from the server once the bot's other sessions have it too; never what failed
        this.client.inbox().ack(Math.min(this.client.inbox().getCursor(), hold));
    }

    /**
     * Dispatches an opened inbox message to the appropriate handling path based on its message type.
     *
     * Processes chat invitations by accepting open invitations that satisfy the configured acceptance
     * predicate, processes notification responses only when they match a previously sent message
     * recipient, and processes mail messages by dispatching recognized commands or forwarding
     * non-command mail to the configured mail handler.
     *
     * @param message the opened message to inspect and dispatch
     */
    private void dispatchMail(OpenedMessage message)
    {
        InboxMessageType type = message.message().type();
        if(type == InboxMessageType.CHAT_INVITE)
        {
            if(this.client.chats().invitationStatus(message).isOpen() && this.acceptInvitation.test(message))
            {
                this.client.chats().answer(message, true);
            }

            return;
        }

        if(type == InboxMessageType.RESPONSE)
        {
            NotificationResponse response = Codec.convert(message.message().content(), NotificationResponse.class);
            String name = response == null || response.messageUuid() == null ? null : response.messageUuid().toString();
            byte[] recipient = name == null ? null : this.client.sync().get(SENT, name);
            if(recipient == null || !message.message().from().toString().equals(new String(recipient, StandardCharsets.UTF_8)) ||
                    !this.client.sync().delete(SENT, name))
            {
                return;
            }

            if(this.onResponse != null)
            {
                this.onResponse.accept(new Response(this, message, response));
            }

            return;
        }

        if(type != InboxMessageType.MAIL || message.mail() == null)
        {
            return;
        }

        Mail mail = new Mail(this, message);
        Command command = Command.parse(this, mail.text(), mail.sender(), reply -> mail.reply(reply));
        if(command != null)
        {
            this.dispatchCommand(command);
            return;
        }

        if(Command.isForAnotherBot(this, mail.text()))
        {
            return;
        }

        if(this.onMail != null)
        {
            this.onMail.accept(mail);
        }
    }

    /**
     * Synchronizes direct chat messages and dispatches newly received, visible messages.
     *
     * Retrieves pending direct chat updates from the client, groups messages by direct chat UUID,
     * ignores messages authored by the local client, and refreshes each affected direct chat view.
     * Only messages that are present in the refreshed view, not marked as deleted, have non-null
     * content, and have not already been processed are dispatched.
     *
     * This method is synchronized to prevent concurrent direct-message synchronization and duplicate
     * dispatch processing.
     */
    private synchronized void handleDirect()
    {
        List<ChatMessage> applied = this.client.chats().syncDirect();
        Map<UUID, List<ChatMessage>> byChat = new LinkedHashMap<>();
        for(ChatMessage message : applied)
        {
            UUID chatUuid = ChatMessage.parseDirect(message.chat());
            if(chatUuid != null && !this.client.getAddress().equals(message.author()))
            {
                byChat.computeIfAbsent(chatUuid, ignored -> new ArrayList<>()).add(message);
            }
        }

        for(Map.Entry<UUID, List<ChatMessage>> chat : byChat.entrySet())
        {
            var view = this.client.chats().direct(chat.getKey());
            Set<UUID> fresh = new HashSet<>();
            chat.getValue().forEach(message -> fresh.add(message.messageUuid()));
            for(ChatMessageView message : view.messages())
            {
                if(fresh.contains(message.message().messageUuid()) && !message.deleted() && message.content() != null &&
                        this.seenMessages.add("direct:" + message.message().messageUuid()))
                {
                    this.dispatchMessage(new Message(this, view.chat(), null, message));
                }
            }
        }
    }

    /**
     * Handles a live chat update by routing direct chat updates to the direct handler and dispatching new channel messages.
     *
     * Filters out messages with no content, deleted messages, messages authored by the current client, and messages that have
     * already been processed.
     *
     * @param live the live chat update containing the chat identifier and message views to process
     */
    private void onLive(ChatLive live)
    {
        if(live.chat() == null || !live.chat().startsWith("#"))
        {
            this.handleDirect();
            return;
        }

        ChatAddress chat = ChatAddress.parse(live.chat());
        for(ChatMessageView message : live.messages())
        {
            if(message.content() == null || message.deleted() || this.client.getAddress().equals(message.message().author()) ||
                    !this.seenMessages.add("chat:" + message.message().messageUuid()))
            {
                continue;
            }

            this.dispatchMessage(new Message(this, null, chat, message));
        }
    }

    /**
     * Dispatches an incoming message by first attempting to parse and execute it as a command.
     * If the message is addressed to another bot, it is ignored. Otherwise, the message is
     * forwarded to the appropriate direct or chat message handler when one is configured.
     *
     * @param message the incoming message to process
     */
    private void dispatchMessage(Message message)
    {
        Command command = Command.parse(this, message.text(), message.sender(), message::reply);
        if(command != null)
        {
            this.dispatchCommand(command);
            return;
        }

        if(Command.isForAnotherBot(this, message.text()))
        {
            return;
        }

        Consumer<Message> handler = message.direct() != null ? this.onDirectMessage : this.onChatMessage;
        if(handler != null)
        {
            handler.accept(message);
        }
    }

    /**
     * Dispatches the specified command to the handler registered for its name.
     * If no matching handler is found, the unknown-command handler is used.
     * If the resolved handler is null, no action is performed.
     *
     * @param command the command to dispatch
     */
    private void dispatchCommand(Command command)
    {
        Consumer<Command> handler = this.commands.getOrDefault(command.name(), this.onUnknownCommand);
        if(handler != null)
        {
            handler.accept(command);
        }
    }

    /**
     * Closes the active connection resources associated with this instance.
     *
     * Attempts to close the stream, history, and client when they are available.
     * Any {@link IOException} thrown*/
    private void closeConnection()
    {
        if(this.stream != null)
        {
            this.stream.close();
        }

        if(this.history != null)
        {
            try
            {
                this.history.close();
            }
            catch(IOException e)
            {
                log.log(Level.WARNING, "The bot's history could not be closed", e);
            }
        }

        if(this.client != null)
        {
            this.client.close();
        }
    }

    @Override
    public synchronized void close()
    {
        this.running = false;
        this.scheduler.shutdownNow();
        this.closeConnection();
    }

    /**
     * Mail someone sent the bot.
     *
     * @param bot The bot.
     * @param message The opened message.
     */
    public record Mail(SocialboxBot bot, OpenedMessage message)
    {
        /**
         * Returns who sent it.
         *
         * @return The sender.
         */
        public PeerAddress sender()
        {
            return this.message.message().from();
        }

        /**
         * Returns its subject.
         *
         * @return The subject, may be empty.
         */
        public String subject()
        {
            return this.message.message().subject() == null ? "" : this.message.message().subject();
        }

        /**
         * Returns its text.
         *
         * @return The text, may be empty.
         */
        public String text()
        {
            return this.message.mail() == null || this.message.mail().text() == null ? "" : this.message.mail().text();
        }

        /**
         * Replies to the sender in the same thread.
         *
         * @param text The reply.
         */
        public void reply(String text)
        {
            this.bot.client.inbox().send(MailDraft.replyTo(this.message.message(), this.bot.getAddress(), false, "RE: ", text));
        }
    }

    /**
     * A message in a chat the bot is in, either a direct chat or a group chat.
     *
     * @param bot The bot.
     * @param direct The direct chat, null for a group chat.
     * @param group The group chat, null for a direct chat.
     * @param message The message.
     */
    public record Message(SocialboxBot bot, DirectChat direct, ChatAddress group, ChatMessageView message)
    {
        /**
         * Returns who wrote it.
         *
         * @return The author.
         */
        public PeerAddress sender()
        {
            return this.message.message().author();
        }

        /**
         * Returns its text.
         *
         * @return The text, may be empty.
         */
        public String text()
        {
            return this.message.content() == null || this.message.content().text() == null ? "" : this.message.content().text();
        }

        /**
         * Replies in the same chat, as a reply to this message.
         *
         * @param text The reply.
         */
        public void reply(String text)
        {
            if(this.direct != null)
            {
                this.bot.client.chats().sendDirect(this.direct.chatUuid(), ChatContent.text(text), this.message.message().messageUuid());
            }
            else
            {
                this.bot.client.chats().send(this.group, ChatContent.text(text), this.message.message().messageUuid());
            }
        }
    }

    /**
     * A command someone gave the bot, written {@code /name arguments}, or {@code /name:bot@domain arguments} to name
     * this bot among several in a chat.
     *
     * @param bot The bot.
     * @param name The command, in lower case, without the slash.
     * @param arguments What follows it, may be empty.
     * @param sender Who gave it.
     * @param replier Replies where the command came from.
     */
    public record Command(SocialboxBot bot, String name, String arguments, PeerAddress sender, Consumer<String> replier)
    {
        /**
         * Replies where the command came from (the mail thread or the chat).
         *
         * @param text The reply.
         */
        public void reply(String text)
        {
            this.replier.accept(text);
        }

        /**
         * Tells whether a text is a command addressed to another bot.
         *
         * @param bot The bot.
         * @param text The text.
         * @return True if the text is a command for another bot.
         */
        static boolean isForAnotherBot(SocialboxBot bot, String text)
        {
            String trimmed = text == null ? "" : text.strip();
            if(trimmed.length() < 2 || trimmed.charAt(0) != '/')
            {
                return false;
            }

            int space = trimmed.indexOf(' ');
            String head = space < 0 ? trimmed.substring(1) : trimmed.substring(1, space);
            return head.indexOf(':') > 0 && parse(bot, text, null, null) == null;
        }

        /**
         * Parses a command out of a text; a command addressed to another bot is not this bot's.
         */
        static Command parse(SocialboxBot bot, String text, PeerAddress sender, Consumer<String> replier)
        {
            String trimmed = text == null ? "" : text.strip();
            if(trimmed.length() < 2 || trimmed.charAt(0) != '/')
            {
                return null;
            }

            int space = trimmed.indexOf(' ');
            String head = space < 0 ? trimmed.substring(1) : trimmed.substring(1, space);
            String arguments = space < 0 ? "" : trimmed.substring(space + 1).strip();
            int colon = head.indexOf(':');
            if(colon >= 0)
            {
                try
                {
                    if(!PeerAddress.parse(head.substring(colon + 1)).equals(bot.getAddress()))
                    {
                        return null;
                    }
                }
                catch(RuntimeException e)
                {
                    return null;
                }

                head = head.substring(0, colon);
            }

            if(head.isEmpty())
            {
                return null;
            }

            return new Command(bot, head.toLowerCase(Locale.ROOT), arguments, sender, replier);
        }
    }

    /**
     * Someone's answer to one of the bot's notifications.
     *
     * @param bot The bot.
     * @param message The {@code inbox.response} message.
     * @param response The answer, naming which notification and which action.
     */
    public record Response(SocialboxBot bot, OpenedMessage message, NotificationResponse response)
    {
        /**
         * Returns who answered.
         *
         * @return The account.
         */
        public PeerAddress sender()
        {
            return this.message.message().from();
        }

        /**
         * Returns the action that was chosen.
         *
         * @return The action, may be null.
         */
        public String action()
        {
            return this.response == null ? null : this.response.action();
        }

        /**
         * Replies by mail in the notification's thread.
         *
         * @param text The reply.
         */
        public void reply(String text)
        {
            this.bot.client.inbox().send(MailDraft.replyTo(this.message.message(), this.bot.getAddress(), false, "RE: ", text));
        }
    }

    /**
     * Builds a bot.
     */
    public static final class Builder
    {
        private final BotKey key;
        private ServerResolver resolver;
        private Path historyDirectory;
        private Consumer<Mail> onMail;
        private Consumer<Message> onDirectMessage;
        private Consumer<Message> onChatMessage;
        private final Map<String, Consumer<Command>> commands = new LinkedHashMap<>();
        private Consumer<Command> onUnknownCommand;
        private Consumer<Response> onResponse;
        private Predicate<OpenedMessage> acceptInvitation = message -> true;

        private Builder(BotKey key)
        {
            this.key = key;
        }

        /**
         * Sets how the bot's server is found (DNS, pinned host keys).
         *
         * @param resolver The resolver.
         * @return This builder.
         */
        public Builder resolver(ServerResolver resolver)
        {
            this.resolver = resolver;
            return this;
        }

        /**
         * Keeps the bot's history and update cursors in a directory, so it catches up after a restart; without one
         * the bot starts with what is new each time.
         *
         * @param directory The directory.
         * @return This builder.
         */
        public Builder history(Path directory)
        {
            this.historyDirectory = directory;
            return this;
        }

        /**
         * Handles mail that is not a command.
         *
         * @param handler The handler.
         * @return This builder.
         */
        public Builder onMail(Consumer<Mail> handler)
        {
            this.onMail = handler;
            return this;
        }

        /**
         * Handles direct messages that are not commands.
         *
         * @param handler The handler.
         * @return This builder.
         */
        public Builder onDirectMessage(Consumer<Message> handler)
        {
            this.onDirectMessage = handler;
            return this;
        }

        /**
         * Handles messages of group chats the bot is in that are not commands.
         *
         * @param handler The handler.
         * @return This builder.
         */
        public Builder onChatMessage(Consumer<Message> handler)
        {
            this.onChatMessage = handler;
            return this;
        }

        /**
         * Handles a command, from mail or any chat.
         *
         * @param name The command, without the slash (case does not matter).
         * @param handler The handler.
         * @return This builder.
         */
        public Builder onCommand(String name, Consumer<Command> handler)
        {
            this.commands.put(name.toLowerCase(Locale.ROOT), handler);
            return this;
        }

        /**
         * Handles commands no other handler takes.
         *
         * @param handler The handler.
         * @return This builder.
         */
        public Builder onUnknownCommand(Consumer<Command> handler)
        {
            this.onUnknownCommand = handler;
            return this;
        }

        /**
         * Handles answers to the bot's notifications.
         *
         * @param handler The handler.
         * @return This builder.
         */
        public Builder onNotificationResponse(Consumer<Response> handler)
        {
            this.onResponse = handler;
            return this;
        }

        /**
         * Decides which invitations to direct chats the bot accepts (all by default).
         *
         * @param policy Returns true to accept.
         * @return This builder.
         */
        public Builder acceptInvitations(Predicate<OpenedMessage> policy)
        {
            this.acceptInvitation = policy;
            return this;
        }

        /**
         * Builds the bot; call {@link SocialboxBot#start()} to run it.
         *
         * @return The bot.
         */
        public SocialboxBot build()
        {
            return new SocialboxBot(this);
        }
    }
}
