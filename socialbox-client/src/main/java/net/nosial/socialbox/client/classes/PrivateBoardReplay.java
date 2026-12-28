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

import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.client.abstracts.AbstractSpaceReplay;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardRecord;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.boards.BoardVote;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

public final class PrivateBoardReplay extends AbstractSpaceReplay<BoardRecord, BoardEntry, BoardState>
{
    private final BoardAddress board;
    private final Signers signers;
    private final Map<String, BoardItemView> items = new LinkedHashMap<>();
    private final Map<String, Map<PeerAddress, BoardVote>> votes = new HashMap<>();

    /**
     * Creates the replay of a private board that checks every entry's signer.
     *
     * @param board The board.
     * @param signers Tells genuine signers.
     */
    public PrivateBoardReplay(BoardAddress board, Signers signers)
    {
        this(board, signers, () -> -1);
    }

    /**
     * Creates the replay of a private board.
     *
     * @param board The board.
     * @param signers Tells genuine signers.
     * @param pinned The seq of the head this account pinned, -1 for none.
     */
    public PrivateBoardReplay(BoardAddress board, Signers signers, LongSupplier pinned)
    {
        super(pinned);
        this.board = board;
        this.signers = signers;
    }

    /**
     * Returns the items the rules allow, with their votes counted, as of the replayed state.
     *
     * @return The items, in stream order.
     */
    public List<BoardItemView> views()
    {
        BoardState state = this.getState();
        Map<String, Long> comments = new HashMap<>();
        for(BoardItemView other : this.items.values())
        {
            if(other.item().rootUuid() != null)
            {
                comments.merge(String.valueOf(other.item().rootUuid()), 1L, Long::sum);
            }
        }

        List<BoardItemView> views = new ArrayList<>(this.items.size());
        for(Map.Entry<String, BoardItemView> entry : this.items.entrySet())
        {
            BoardItemView view = entry.getValue();
            Map<PeerAddress, BoardVote> itemVotes = this.votes.getOrDefault(entry.getKey(), Map.of());
            long up = itemVotes.values().stream().filter(vote -> vote.value() == 1).count();
            long down = itemVotes.values().stream().filter(vote -> vote.value() == -1).count();
            boolean removed = state.isRemoved(view.item().itemUuid());
            views.add(new BoardItemView(view.item(), removed ? null : view.content(), view.edit(), up - down, up, down,
                    view.item().itemUuid() == null ? 0 : comments.getOrDefault(String.valueOf(view.item().itemUuid()), 0L), view.depth(),
                    state.isPinned(view.item().itemUuid()), state.isLocked(view.item().itemUuid()), removed, view.deleted(), view.modseq(), view.withheld()).withAuthor(view.author()));
        }

        return views;
    }

    @Override
    protected BoardState empty()
    {
        return BoardState.empty(this.board, BoardType.PRIVATE);
    }

    @Override
    protected void resetLog()
    {
    }

    @Override
    protected void resetFold()
    {
        this.items.clear();
        this.votes.clear();
    }

    @Override
    protected BoardEntry entry(BoardRecord record)
    {
        return record.entry();
    }

    @Override
    protected long seq(BoardEntry entry)
    {
        return entry.seq();
    }

    @Override
    protected UUID actedOn(BoardEntry entry)
    {
        return entry.itemUuid();
    }

    @Override
    protected PeerAddress target(BoardEntry entry)
    {
        return entry.target();
    }

    @Override
    protected long time(BoardEntry entry)
    {
        return entry.time();
    }

    @Override
    protected UUID writtenUuid(BoardRecord record)
    {
        BoardItem item = record.item();
        return item != null && (item.type() == BoardItemType.POST || item.type() == BoardItemType.COMMENT) &&
                item.verifySignature() ? item.itemUuid() : null;
    }

    @Override
    protected BoardState take(BoardState state, BoardEntry entry, BoardRecord target, boolean checkSigner)
    {
        try
        {
            // Entries acting on an item must name the item's real author, so moderation respects ranks
            BoardItem item = target == null ? null : target.item();
            String refusal = BoardRules.checkItemEntry(entry, item == null ? null : new BoardRules.Target(item.author(), item.type(), false));
            if(refusal == null && (!checkSigner || this.isSigned(this.signers, entry)))
            {
                return state.apply(entry);
            }
        }
        catch(TransportException e)
        {
            // This is not a verdict on the entry, so the replay stops here instead of letting a racing entry take its seq
            throw e;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
        {
            // Ignored by every member, because the rules do not allow it
        }

        return null;
    }

    @Override
    protected void applied(BoardEntry entry, long modseq, BoardState before)
    {
    }

    @Override
    protected SignedInterface signed(BoardRecord record)
    {
        return record.entry() != null ? record.entry() : record.item() != null ? record.item() : record.vote();
    }

    @Override
    protected Mark<BoardRecord> mark(PrivateSpaceSession.Opened<BoardRecord> opened)
    {
        BoardRecord record = opened.record();
        long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();
        // Nothing is signed later than the origin stored it, so nobody dates an item or vote past a mute's end
        if((record.item() != null && !opened.isStoredAfter(record.item().time(), skew)) ||
                (record.vote() != null && !opened.isStoredAfter(record.vote().time(), skew)))
        {
            return null;
        }

        // A record is an item or a vote, and one carrying both is judged as the item alone
        if(record.item() != null)
        {
            BoardItem item = record.item();
            return item.board().equals(this.board) && item.verifySignature() ? this.mark(opened, item.author(), item.signer(), item.time()) : null;
        }

        BoardVote vote = record.vote();
        return vote != null && vote.board().equals(this.board) && vote.verifySignature() ? this.mark(opened, vote.voter(), vote.signer(), vote.time()) : null;
    }

    private Mark<BoardRecord> mark(PrivateSpaceSession.Opened<BoardRecord> opened, PeerAddress author, TypedKey signer, long time)
    {
        AuthorStatus status = this.signers.statusOf(author, signer, time, this.standingsOf(signer));
        BoardRecord record = opened.record();
        if(record.item() != null && record.content() != null)
        {
            status = this.witnessed(author, status, record.content().logHead());
        }

        return status == null ? null : new Mark<>(opened, author, time, status);
    }

    @Override
    protected void fold(BoardState state, Mark<BoardRecord> mark, boolean timely)
    {
        BoardRecord record = mark.opened().record();
        boolean added = record.item() != null && (record.item().type() == BoardItemType.POST || record.item().type() == BoardItemType.COMMENT);
        if(!timely || (!mark.status().isProven() && !added))
        {
            return;
        }

        if(record.item() != null)
        {
            this.applyItem(state, record, mark.opened().modseq(), mark.status());
        }
        else if(BoardRules.canVote(state.at(record.vote().time()), record.vote().voter()))
        {
            Map<PeerAddress, BoardVote> itemVotes = this.votes.computeIfAbsent(String.valueOf(record.vote().itemUuid()), key -> new HashMap<>());
            BoardVote previous = itemVotes.get(record.vote().voter());
            if(previous == null || previous.time() < record.vote().time())
            {
                itemVotes.put(record.vote().voter(), record.vote());
            }
        }
    }

    /**
     * Applies a board item record to the replayed board state when the item is valid for the
     * supplied state and content. The item is ignored if its content does not match the item
     * digest, alias use is not permitted, content does not fit the required shape, or board
     * rules reject it at the item's timestamp.
     *
     * @param state The board state used to evaluate rules for the item.
     * @param record The board record containing the item and its optional content.
     * @param modseq The modification sequence assigned to the resulting item view.
     * @param status What is known of the item's author.
     */
    private void applyItem(BoardState state, BoardRecord record, long modseq, AuthorStatus status)
    {
        BoardItem item = record.item();
        BoardContent content = record.content();
        if(item.type() != BoardItemType.DELETE && (content == null || !item.matches(BoardItem.encode(content))))
        {
            return;
        }

        // Only bots and hosts speak for aliases, and neither is ever in a private board
        if(content != null && content.alias() != null && !Alias.mayUse(item.author()))
        {
            return;
        }

        BoardItemView target = item.parentUuid() == null ? null : this.items.get(String.valueOf(item.parentUuid()));
        BoardItemType shape = item.type() == BoardItemType.EDIT && target != null ? target.item().type() : item.type();
        if(content != null && !content.fits(shape, ProtocolConstant.BOARDS_MAX_TITLE.getDefault(), ProtocolConstant.BOARDS_MAX_TEXT.getDefault(),
                ProtocolConstant.BOARDS_MAX_MEDIA.getDefault()))
        {
            return;
        }

        BoardRules.Target ruleTarget = target == null ? null : new BoardRules.Target(target.item().author(), target.item().type(), target.deleted());
        if(BoardRules.checkItem(state.at(item.time()), item, ruleTarget, content == null ? 0 : content.media().size()) != null)
        {
            return;
        }

        switch(item.type())
        {
            case POST -> this.items.putIfAbsent(String.valueOf(item.itemUuid()), new BoardItemView(item, content, null, 0, 0, 0, 0, 0, false, false, false, false, modseq, false, status));
            case COMMENT -> this.items.putIfAbsent(String.valueOf(item.itemUuid()), new BoardItemView(item, content, null, 0, 0, 0, 0, target.depth() + 1, false, false, false, false, modseq, false, status));
            case EDIT -> this.items.put(String.valueOf(item.parentUuid()), new BoardItemView(target.item(), content, item, 0, 0, 0, 0, target.depth(), false, false, false, false, modseq, false, AuthorStatus.weaker(target.author(), status)));
            case DELETE -> this.items.put(String.valueOf(item.parentUuid()), new BoardItemView(target.item(), null, item, 0, 0, 0, 0, target.depth(), false, false, false, true, modseq, false, target.author()));
            default ->
            {
            }
        }
    }
}
