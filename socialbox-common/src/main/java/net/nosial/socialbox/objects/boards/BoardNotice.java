package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * The data of {@code boards.reply} and {@code boards.changed} events, which a server sends its own accounts about its
 * own boards only; nothing crosses to other servers.
 *
 * @param board The board.
 * @param actor Who replied or acted.
 * @param itemUuid The reply (or the item acted on), null for log changes.
 * @param parentUuid The item that was answered, null if none.
 */
public record BoardNotice(BoardAddress board, PeerAddress actor, UUID itemUuid, UUID parentUuid)
{
}
