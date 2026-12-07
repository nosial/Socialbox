package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * What the origin says about a public group chat. The settings, owner and administrators also follow from the chat's
 * signed log; clients that care replay it ({@code chatsGetLog}) and compare.
 *
 * @param chat The chat.
 * @param settings The settings.
 * @param owner The owner.
 * @param admins The number of administrators.
 * @param members The number of members on the roster.
 * @param seq The newest message's position.
 * @param logHead The head of the chat's log.
 * @param created When the chat was created (ms).
 * @param deleted Whether its owner deleted it (its log says so).
 */
public record ChatInfo(ChatAddress chat, ChatSettings settings, PeerAddress owner, int admins, long members, long seq, AccountLogHead logHead, long created, boolean deleted)
{
}
