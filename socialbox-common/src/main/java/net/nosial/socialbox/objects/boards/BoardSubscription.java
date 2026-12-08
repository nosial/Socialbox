package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceSubscriptionInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;

/**
 * A board the user follows, one record of the sealed {@code boards.subscriptions} collection, so the user's server
 * never learns which boards the user follows and every device follows the same ones.
 *
 * @param board The board.
 * @param type The type.
 * @param added When it was followed (ms).
 * @param logHead The pinned head of the board's log, null if not seen yet.
 * @param nonce A private board's creation nonce, null otherwise.
 * @param secrets A private board's secrets, empty otherwise.
 * @param ownerSecret A private board's owner secret, held only while this account owns the board; null otherwise.
 */
public record BoardSubscription(BoardAddress board, BoardType type, long added, AccountLogHead logHead, byte[] nonce, List<SpaceSecrets> secrets, byte[] ownerSecret) implements SpaceSubscriptionInterface
{
    /**
     * Normalizes the secrets.
     */
    public BoardSubscription
    {
        secrets = secrets == null ? List.of() : List.copyOf(secrets);
    }

    @Override
    public SpaceAddressInterface space()
    {
        return this.board;
    }

    @Override
    public BoardSubscription withKeys(AccountLogHead head, List<SpaceSecrets> secrets, byte[] ownerSecret)
    {
        return new BoardSubscription(this.board, this.type, this.added, head, this.nonce, secrets, ownerSecret);
    }
}
