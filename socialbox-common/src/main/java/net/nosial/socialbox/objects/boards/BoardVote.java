package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * A vote on a post or comment, signed by a session of the voter as shown below. A newer vote of the same account
 * replaces the older one, and 0 withdraws it.
 * <pre>
 *     board-vote(a session key of voter) = {board: str, item_uuid: bytes, voter: str, value: int, time: int}
 * </pre>
 *
 * @param board The board.
 * @param itemUuid The item voted on.
 * @param voter The voter.
 * @param value 1, -1 or 0.
 * @param time When it was signed (ms).
 * @param signer The voter's session key.
 * @param signature The signature.
 */
public record BoardVote(BoardAddress board, UUID itemUuid, PeerAddress voter, int value, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Creates a signed vote.
     *
     * @param board The board.
     * @param itemUuid The item.
     * @param voter The voter.
     * @param value 1, -1 or 0.
     * @param session The voter's session key pair.
     * @return The vote.
     */
    public static BoardVote create(BoardAddress board, UUID itemUuid, PeerAddress voter, int value, SigningKeyPair session)
    {
        long time = System.currentTimeMillis();
        BoardVote unsigned = new BoardVote(board, itemUuid, voter, value, time, session.publicKey(), new byte[0]);
        return new BoardVote(board, itemUuid, voter, value, time, session.publicKey(), session.sign(unsigned.tbs()));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.BOARD_VOTE)
                .str(this.board == null ? null : this.board.toString())
                .uuid(this.itemUuid)
                .str(this.voter == null ? null : this.voter.toString())
                .integer(this.value)
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWellFormed()
    {
        return this.board != null && Uuids.isValid(this.itemUuid) && this.voter != null && !this.voter.isHost() && this.value >= -1 && this.value <= 1;
    }
}
