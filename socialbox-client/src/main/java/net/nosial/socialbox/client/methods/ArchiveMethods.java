package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.objects.chats.DirectChatView;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.chats.ChatType;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.portable.AuthorProof;
import net.nosial.socialbox.objects.portable.ChatFileInterface;
import net.nosial.socialbox.objects.portable.EmbeddedFile;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import net.nosial.socialbox.objects.portable.PortableFileInterface;
import net.nosial.socialbox.objects.portable.PostFileInterface;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

public final class ArchiveMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public ArchiveMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Saves a received message as a {@code socialbox-mail} file.
     *
     * @param entry The message.
     * @param attachments Whether to embed the attachments.
     * @return The file.
     */
    public MailFileInterface mail(MailboxEntry entry, boolean attachments)
    {
        return this.client.inbox().toMailFile(entry, attachments);
    }

    /**
     * Saves a board post as a {@code socialbox-post} file, with its comments.
     *
     * @param board The board.
     * @param postUuid The post.
     * @param commentUuids The comments to include, null for all of them, empty for none.
     * @param attachments Whether to embed the files.
     * @return The file.
     */
    public PostFileInterface post(BoardAddress board, UUID postUuid, Collection<UUID> commentUuids, boolean attachments)
    {
        List<BoardItemView> thread;
        if(board.isPrivate())
        {
            thread = this.client.boards().readPrivate(board).items().stream().filter(view -> postUuid.equals(view.item().itemUuid()) ||
                    postUuid.equals(view.item().rootUuid())).toList();
        }
        else
        {
            thread = new ArrayList<>(this.client.boards().getItems(board, List.of(postUuid)));
            thread.addAll(this.client.boards().listComments(board, postUuid));
        }

        List<BoardItemView> chosen = thread.stream().filter(view -> !view.deleted() && !view.removed() && (postUuid.equals(view.item().itemUuid()) ||
                commentUuids == null || commentUuids.contains(view.item().itemUuid()))).toList();
        if(chosen.stream().noneMatch(view -> postUuid.equals(view.item().itemUuid())))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such post");
        }

        List<PostFileInterface.Signed> items = new ArrayList<>();
        Set<PeerAddress> authors = new LinkedHashSet<>();
        Map<UUID, FileReference> media = new LinkedHashMap<>();
        // The post first
        List<BoardItemView> ordered = new ArrayList<>(chosen.stream().filter(view -> postUuid.equals(view.item().itemUuid())).toList());
        ordered.addAll(chosen.stream().filter(view -> !postUuid.equals(view.item().itemUuid())).toList());
        for(BoardItemView view : ordered)
        {
            byte[] content = view.content() == null ? new byte[0] : Codec.encode(Encoding.MSGPACK, view.content());
            items.add(view.edit() == null ? new PostFileInterface.Signed(encode(view.item()), content, null, null) :
                    new PostFileInterface.Signed(encode(view.item()), null, encode(view.edit()), content));
            authors.add(view.item().author());
            if(view.content() != null)
            {
                view.content().media().forEach(file -> media.putIfAbsent(file.fileUuid(), file));
            }
        }

        List<EmbeddedFile> files = !attachments ? List.of() : this.embed(media.values(), reference -> board.isPrivate() ? this.privateBoardFile(board,
                reference) : this.client.files().downloadBytes(reference));
        return new PostFileInterface(board, board.isPrivate(), items, this.proofs(authors), files, System.currentTimeMillis());
    }

    /**
     * Saves messages of a group chat as a {@code socialbox-chat} file.
     *
     * @param chat The chat.
     * @param messageUuids The messages, null for every message this device holds.
     * @param attachments Whether to embed the files.
     * @return The file.
     */
    public ChatFileInterface chat(ChatAddress chat, Collection<UUID> messageUuids, boolean attachments)
    {
        List<ChatMessageView> views = chat.isPrivate() ? this.client.chats().readPrivate(chat).messages() : messageUuids == null ?
                this.client.chats().listHistory(chat, null, 500).reversed() : this.client.chats().getMessages(chat, List.copyOf(messageUuids));
        return this.chatFile(chat.toString(), chat.isPrivate() ? ChatType.PRIVATE : ChatType.PUBLIC, views, messageUuids, attachments,
                reference -> this.client.chats().downloadFile(chat, reference));
    }

    /**
     * Saves messages of a direct chat as a {@code socialbox-chat} file.
     *
     * @param chatUuid The direct chat.
     * @param messageUuids The messages, null for every message this device holds.
     * @param attachments Whether to embed the files.
     * @return The file.
     */
    public ChatFileInterface direct(UUID chatUuid, Collection<UUID> messageUuids, boolean attachments)
    {
        DirectChatView view = this.client.chats().direct(chatUuid);
        if(view == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such direct chat");
        }

        return this.chatFile(ChatMessage.direct(chatUuid), ChatType.DIRECT, view.messages(), messageUuids, attachments, this.client.files()::downloadBytes);
    }

    /**
     * Reads a portable file of any type and checks it offline.
     *
     * @param bytes The file's bytes.
     * @param passphrase The passphrase, needed if it is sealed.
     * @return The file.
     */
    public static PortableFileInterface read(byte[] bytes, String passphrase)
    {
        return PortableFileInterface.read(bytes, passphrase);
    }

    /**
     * Reads a portable file from disk.
     *
     * @param path The file.
     * @param passphrase The passphrase, needed if it is sealed.
     * @return The file.
     * @throws IOException If it cannot be read.
     */
    public static PortableFileInterface read(Path path, String passphrase) throws IOException
    {
        return PortableFileInterface.read(Files.readAllBytes(path), passphrase);
    }

    /**
     * Creates a {@code socialbox-chat} file from the selected chat message views.
     *
     * @param chat The chat identifier to store in the archive.
     * @param type The chat type.
     * @param views The available message views to consider for inclusion.
     * @param messageUuids The message UUIDs to include, or null to include every eligible message.
     * @param attachments Whether to embed referenced files in the archive.
     * @param download The function used to download attachment contents when embedding files.
     * @return The created chat file.
     * @throws SocialboxException If no eligible messages are available to save.
     */
    private ChatFileInterface chatFile(String chat, ChatType type, List<ChatMessageView> views, Collection<UUID> messageUuids, boolean attachments, Function<FileReference, byte[]> download)
    {
        List<ChatFileInterface.Signed> messages = new ArrayList<>();
        Set<PeerAddress> authors = new LinkedHashSet<>();
        Map<UUID, FileReference> media = new LinkedHashMap<>();
        for(ChatMessageView view : views)
        {
            if(view.deleted() || view.removed() || view.content() == null || (messageUuids != null && !messageUuids.contains(view.message().messageUuid())))
            {
                continue;
            }

            byte[] content = ChatMessage.encode(view.content());
            messages.add(view.edit() == null ? new ChatFileInterface.Signed(encode(view.message()), content, null, null) :
                    new ChatFileInterface.Signed(encode(view.message()), null, encode(view.edit()), content));
            authors.add(view.message().author());
            view.content().files().forEach(file -> media.putIfAbsent(file.fileUuid(), file));
        }

        if(messages.isEmpty())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No messages to save");
        }

        List<EmbeddedFile> files = attachments ? this.embed(media.values(), download) : List.of();
        return new ChatFileInterface(chat, type, messages, this.proofs(authors), files, System.currentTimeMillis());
    }

    /**
     * Downloads the referenced files and wraps successfully retrieved data as embedded files.
     * References that cannot be downloaded, decrypted, verified, or embedded are ignored.
     *
     * @param references The file references to embed.
     * @param download The function used to download each referenced file's plaintext bytes.
     * @return The embedded files that were successfully created.
     */
    private List<EmbeddedFile> embed(Collection<FileReference> references, Function<FileReference, byte[]> download)
    {
        List<EmbeddedFile> files = new ArrayList<>();
        for(FileReference reference : references)
        {
            try
            {
                files.add(new EmbeddedFile(reference, download.apply(reference)));
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                // Gone from its server: the content still names it
            }
        }

        return files;
    }

    /**
     * Downloads a private board media file and returns its contents.
     *
     * @param board The board containing the private media file.
     * @param reference The file reference to download.
     * @return The downloaded file bytes.
     */
    private byte[] privateBoardFile(BoardAddress board, FileReference reference)
    {
        try
        {
            Path temporary = Files.createTempFile("socialbox-", ".part");
            try
            {
                this.client.boards().downloadPrivateMedia(board, reference, temporary);
                return Files.readAllBytes(temporary);
            }
            finally
            {
                Files.deleteIfExists(temporary);
            }
        }
        catch(IOException e)
        {
            throw new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "The file could not be saved: " + e.getMessage());
        }
    }

    /**
     * Creates author proofs for the given authors.
     *
     * @param authors The authors to create proofs for.
     * @return The author proofs.
     */
    private List<AuthorProof> proofs(Set<PeerAddress> authors)
    {
        List<AuthorProof> proofs = new ArrayList<>();
        for(PeerAddress author : authors)
        {
            proofs.add(this.client.authorProof(author));
        }

        return proofs;
    }

    /**
     * Encodes a value using the MessagePack encoding.
     *
     * @param value The value to encode.
     * @return The encoded bytes.
     */
    private static byte[] encode(Object value)
    {
        return Codec.encode(Encoding.MSGPACK, value);
    }
}
