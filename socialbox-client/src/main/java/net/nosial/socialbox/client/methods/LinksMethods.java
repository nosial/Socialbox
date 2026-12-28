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

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.objects.ResolvedLink;
import net.nosial.socialbox.client.objects.boards.PrivateBoardView;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.files.FileReference;

import java.util.List;
import java.util.UUID;

public final class LinksMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public LinksMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Finds the hotlinks of a text, in order and each once, without contacting anyone. Each is a candidate until it
     * resolves (a plain mail address has an account's shape).
     *
     * @param text The text, may be null.
     * @return The hotlinks.
     */
    public List<Hotlink> find(String text)
    {
        return Hotlink.find(text);
    }

    /**
     * Resolves a hotlink. Accounts that are not contacts, public boards and public chats are asked for anonymously,
     * through the proxy when the home server runs it. Clients resolve cards of the content's own
     * origin when they show it, and any other only when the user taps it, at most eight for one piece of content.
     *
     * @param link The hotlink.
     * @return What it names, or null if its origin no longer holds it or it does not verify.
     * @throws SocialboxException With FORBIDDEN if this account may not read the space (not a member of a private space
     *                            or of a group chat, banned), NOT_FOUND if the account or space does not exist.
     */
    public ResolvedLink resolve(Hotlink link)
    {
        return switch(link.type())
        {
            case ACCOUNT -> this.resolveAccount(link);
            case BOARD -> this.resolveBoard(link);
            case CHAT -> this.resolveChat(link);
            case ITEM -> link.target() instanceof BoardAddress board ? this.resolvePost(link, board) : this.resolveMessage(link, (ChatAddress) link.target());
            case FILE -> this.resolveFile(link);
            case UNKNOWN -> throw new SocialboxException(StandardError.INVALID_ADDRESS, "Unsupported hotlink");
        };
    }

    /**
     * Resolves a hotlink given as text.
     *
     * @param link The hotlink, such as {@code alice@coffee.com} or {@code !technology@coffee.com#<uuid>}.
     * @return What it names, or null if its origin no longer holds it or it does not verify.
     * @throws SocialboxException With INVALID_ADDRESS if it is no hotlink, or as {@link #resolve(Hotlink)}.
     */
    public ResolvedLink resolve(String link)
    {
        return this.resolve(Hotlink.parse(link));
    }

    /**
     * Resolves an account hotlink to the corresponding account information and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the account to be resolved.
     * @return A {@code ResolvedLink} containing the resolved account information, or {@code null} if the account
     *         could not be resolved or does not exist.
     */
    private ResolvedLink resolveAccount(Hotlink link)
    {
        // A known account that moved resolves where it lives now; an unknown one's old server answers moved_to
        PeerAddress target = this.client.contacts().currentAddress((PeerAddress) link.target());
        // Only contacts, whose passes the lookup needs, are asked for as this account, so a card tells nobody else who read it
        Peer peer = this.client.contacts().get(target) != null ? this.client.resolvePeer(target) : this.client.anonymousOf(target.domain()).resolvePeer(target);
        if(peer != null && peer.movedTo() != null)
        {
            // Followed only when the new address's log held the old one, so an old server cannot send readers elsewhere
            AccountState state = this.client.contacts().resolve(peer.movedTo());
            peer = state.isKnownAddress(peer.address()) ? this.client.resolvePeer(peer.movedTo()) : null;
        }

        return peer == null ? null : new ResolvedLink(link, peer, null, null, null, null, null);
    }

    /**
     * Resolves a board hotlink to the corresponding board information and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the board to be resolved.
     * @return A {@code ResolvedLink} containing the resolved board information, or {@code null} if the board no longer exists
     *         or has been deleted.
     */
    private ResolvedLink resolveBoard(Hotlink link)
    {
        BoardAddress board = (BoardAddress) link.target();
        BoardInfo info;
        if(board.isPrivate())
        {
            BoardState state = this.privateBoard(board, link).state();
            info = new BoardInfo(board, state.getType(), state.getSettings(), state.getOwner(), state.getAdmins().size(), 0, state.getHead(), 0,
                    state.isDeleted());
        }
        else
        {
            info = this.client.anonymousOf(board.domain()).boards().resolve(board);
        }

        return info == null || info.deleted() ? null : new ResolvedLink(link, null, info, null, null, null, null);
    }

    /**
     * Resolves a chat hotlink to the corresponding chat information and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the chat to be resolved.
     * @return A {@code ResolvedLink} containing the resolved chat information, or {@code null} if the chat is deleted
     *         or could not be resolved.
     */
    private ResolvedLink resolveChat(Hotlink link)
    {
        ChatAddress chat = (ChatAddress) link.target();
        ChatInfo info;
        if(chat.isPrivate())
        {
            ChatState state = this.privateChat(chat, link).state();
            info = new ChatInfo(chat, state.getSettings(), state.getOwner(), state.getAdmins().size(), state.getMembers().size(), state.getSeq(),
                    state.getHead(), 0, state.isDeleted());
        }
        else
        {
            info = this.client.anonymousOf(chat.domain()).chats().resolve(chat);
        }

        return info == null || info.deleted() ? null : new ResolvedLink(link, null, null, info, null, null, null);
    }

    /**
     * Resolves a post hotlink to the corresponding board item and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the post to be resolved.
     * @param board The address of the board where the post exists.
     * @return A {@code ResolvedLink} containing the resolved post information, or {@code null} if the post could not
     *         be resolved or no longer exists.
     */
    private ResolvedLink resolvePost(Hotlink link, BoardAddress board)
    {
        BoardItemView view = this.post(board, link.itemUuid(), link);
        return view == null ? null : new ResolvedLink(link, null, null, null, view, null, null);
    }

    /**
     * Resolves a message hotlink within a specific chat and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the message to be resolved.
     * @param chat The address of the chat where the message exists.
     * @return A {@code ResolvedLink} containing the resolved message information, or {@code null} if the message
     *         could not be resolved or no longer exists.
     */
    private ResolvedLink resolveMessage(Hotlink link, ChatAddress chat)
    {
        ChatMessageView view = this.message(chat, link.itemUuid(), link);
        return view == null ? null : new ResolvedLink(link, null, null, null, null, view, null);
    }

    /**
     * Resolves a file hotlink to the corresponding file reference and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the file to be resolved.
     * @return A {@code ResolvedLink} containing the resolved file reference and its associated metadata,
     *         or {@code null} if the file could not be resolved or is no longer available.
     */
    private ResolvedLink resolveFile(Hotlink link)
    {
        AddressInterface location = link.target();
        UUID fileUuid = link.fileUuid();
        FileEntry entry = this.client.files().getEntry(location.domain(), fileUuid);
        if(entry != null && entry.reference().isAt(location))
        {
            return new ResolvedLink(link, null, null, null, null, null, entry.reference());
        }

        return switch(location)
        {
            case SpaceAddressInterface space when space.isPrivate() -> this.privateFile(link, space);
            case SpaceAddressInterface space -> this.publicFile(link, space);
            default -> null;
        };
    }

    /**
     * Resolves a public file hotlink within a specific space, determining whether the file exists
     * and is accessible. The resolution is dependent on the context provided by the space
     * and validates whether the file is part of the specified container.
     *
     * @param link The hotlink representing the file to be resolved.
     * @param space The address of the space (e.g., board or chat) where the file is expected to exist.
     * @return A {@code ResolvedLink} containing the resolved file information, or {@code null} if the file
     *         cannot be resolved, is not part of the correct container, or is no longer available.
     */
    private ResolvedLink publicFile(Hotlink link, SpaceAddressInterface space)
    {
        FileInfo info = this.client.forDomain(space.domain()).files().getInfo(link.fileUuid());
        if(info == null || !space.container().equals(info.container()) || info.items() == null)
        {
            return null;
        }

        for(UUID itemUuid : info.items())
        {
            ResolvedLink found = switch(space)
            {
                case BoardAddress board -> this.inPost(link, this.post(board, itemUuid, link));
                case ChatAddress chat -> this.inMessage(link, this.message(chat, itemUuid, link));
                default -> null;
            };

            if(found != null)
            {
                return found;
            }
        }

        return null;
    }

    /**
     * Resolves a private file hotlink within a specific private space, such as a private board or chat.
     * The resolution is dependent on the context provided by the space and validates whether the file
     * is part of the specified container while ensuring it is not deleted or removed.
     *
     * @param link The hotlink representing the file to be resolved.
     * @param space The address of the private space (e.g., board or chat) where the file is expected to exist.
     * @return A {@code ResolvedLink} containing the resolved file's reference and metadata, or {@code null} if the file
     *         could not be resolved, is not part of the correct container, is no longer available, or is removed/deleted.
     */
    private ResolvedLink privateFile(Hotlink link, SpaceAddressInterface space)
    {
        return switch(space)
        {
            case BoardAddress board -> this.privateBoard(board, link).items().stream().filter(item -> !item.deleted() && !item.removed())
                    .map(item -> this.inPost(link, item)).filter(found -> found != null).findFirst().orElse(null);
            case ChatAddress chat -> this.privateChat(chat, link).messages().stream().filter(message -> !message.deleted() && !message.removed())
                    .map(message -> this.inMessage(link, message)).filter(found -> found != null).findFirst().orElse(null);
            default -> null;
        };
    }

    /**
     * Resolves a post-related hotlink by determining the associated file reference within the specified board item view
     * and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the post to be resolved.
     * @param view The board item view containing the content where the post exists, may be null.
     * @return A {@code ResolvedLink} containing the resolved file reference and its associated metadata, or {@code null}
     *         if the file reference could not be resolved or is no longer available.
     */
    private ResolvedLink inPost(Hotlink link, BoardItemView view)
    {
        FileReference file = view == null || view.content() == null ? null : find(view.content().media(), link);
        return file == null ? null : new ResolvedLink(link, null, null, null, view, null, file);
    }

    /**
     * Resolves a hotlink within a specific chat message and generates a {@code ResolvedLink}.
     *
     * @param link The hotlink representing the file to be resolved.
     * @param view The chat message view containing the content where the file exists, may be null.
     * @return A {@code ResolvedLink} containing the resolved file reference and its associated metadata, or {@code null}
     *         if the file reference could not be resolved or is no longer available.
     */
    private ResolvedLink inMessage(Hotlink link, ChatMessageView view)
    {
        FileReference file = view == null || view.content() == null ? null : find(view.content().files(), link);
        return file == null ? null : new ResolvedLink(link, null, null, null, null, view, file);
    }

    /**
     * Searches for a file reference in a list of file references that matches the given hotlink.
     *
     * @param references the list of file references to search through
     * @param link the hotlink containing the file UUID and target to match
     * @return the first file reference that matches the file UUID and target specified in the hotlink,
     *         or null if no match is found
     */
    private static FileReference find(List<FileReference> references, Hotlink link)
    {
        return references.stream().filter(reference -> link.fileUuid().equals(reference.fileUuid()) && reference.isAt(link.target())).findFirst()
                .orElse(null);
    }

    /**
     * Posts and retrieves a view of a board item based on the given board address, item UUID, and hotlink.
     * The method verifies and retrieves the board item, ensuring its validity based on the board's rules
     * and its status.
     *
     * @param board The address of the board from which the item is to be retrieved.
     * @param itemUuid The unique identifier of the item to be retrieved.
     * @param link The hotlink associated with the board item.
     * @return The view of the board item if found and valid; otherwise, returns null.
     */
    private BoardItemView post(BoardAddress board, UUID itemUuid, Hotlink link)
    {
        BoardsMethods boards = this.client.boards();
        BoardItemView view;
        if(board.isPrivate())
        {
            // Read with the member's keys and replayed with the board's rules, so what is there is verified already
            view = this.privateBoard(board, link).items().stream().filter(item -> itemUuid.equals(item.item().itemUuid())).findFirst().orElse(null);
        }
        else
        {
            view = boards.getItems(board, List.of(itemUuid)).stream().filter(item -> itemUuid.equals(item.item().itemUuid()) &&
                    board.equals(item.item().board())).findFirst().orElse(null);
        }

        return view == null || view.deleted() || view.removed() ? null : view;
    }

    /**
     * Retrieves a specific chat message based on the provided chat address, message UUID,
     * and optional hyperlink information. The method handles both private and non-private chats.
     * Validates and filters messages accordingly.
     *
     * @param chat the address of the chat from which the message is to be fetched
     * @param messageUuid the unique identifier of the message to retrieve
     * @param link optional hyperlink information to locate the message in private chats
     * @return the chat message view if found and valid, otherwise returns null
     */
    private ChatMessageView message(ChatAddress chat, UUID messageUuid, Hotlink link)
    {
        ChatsMethods chats = this.client.chats();
        ChatMessageView view;
        if(chat.isPrivate())
        {
            view = this.privateChat(chat, link).messages().stream().filter(message -> message.message() != null && messageUuid.equals(message.message().messageUuid())).findFirst()
                    .orElse(null);
        }
        else
        {
            view = chats.getMessages(chat, List.of(messageUuid)).stream().filter(message -> message.message() != null && messageUuid.equals(message.message().messageUuid()) &&
                    chat.toString().equals(message.message().chat())).findFirst().orElse(null);
        }

        return view == null || view.deleted() || view.removed() ? null : view;
    }

    /**
     * Retrieves a private board view for the specified board address after validating
     * the membership and the hotlink requirement.
     *
     * @param board the address of the board to retrieve
     * @param link  the hotlink reference used for validation
     * @return the private board view corresponding to the specified board address
     */
    private PrivateBoardView privateBoard(BoardAddress board, Hotlink link)
    {
        BoardsMethods boards = this.client.boards();
        requireMember(boards.listSubscriptions().stream().anyMatch(subscription -> subscription.board().equals(board) && subscription.nonce() != null),
                link);
        return boards.readPrivate(board);
    }

    /**
     * Initiates a private chat view for the specified chat address if the user
     * holds a valid subscription to the chat.
     *
     * @param chat the address of the chat for which a private view is requested
     * @param link a hotlink used for validating the chat subscription
     * @return the private chat view for the specified chat address
     */
    private PrivateChatView privateChat(ChatAddress chat, Hotlink link)
    {
        ChatsMethods chats = this.client.chats();
        requireMember(chats.listSubscriptions().stream().anyMatch(subscription -> subscription.chat().equals(chat) && subscription.nonce() != null),
                link);
        return chats.readPrivate(chat);
    }

    /**
     * Ensures that the given account is a member, throwing an exception if not.
     *
     * @param member A boolean indicating whether the account is a member.
     * @param link The Hotlink instance associated with the account.
     * @throws SocialboxException if the account is not a member.
     */
    private static void requireMember(boolean member, Hotlink link)
    {
        if(!member)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "This account is not a member of " + link.target());
        }
    }
}
