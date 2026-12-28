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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ChatMentions
{
    /**
     * Returns the accounts a chat message's markup mentions, in order and each once.
     *
     * @param text The markup, may be null.
     * @return The accounts.
     */
    public static List<PeerAddress> find(String text)
    {
        return Markup.mentions(text, TextFormat.RICH);
    }

    /**
     * Returns content with the accounts its text mentions added to its {@code mentions}, within the protocol's limit.
     * Content without text is returned unchanged.
     *
     * @param content The content, may be null.
     * @return The content with its mentions.
     */
    public static ChatContent withMentions(ChatContent content)
    {
        if(content == null || content.text() == null || content.text().isEmpty())
        {
            return content;
        }

        Set<PeerAddress> mentions = new LinkedHashSet<>(content.mentions());
        for(PeerAddress address : find(content.text()))
        {
            if(mentions.size() >= ProtocolConstant.CHATS_MAX_MENTIONS.getValue())
            {
                break;
            }

            mentions.add(address);
        }

        if(mentions.size() == content.mentions().size())
        {
            return content;
        }

        return new ChatContent(content.text(), List.copyOf(mentions), content.items(), content.forward(), content.reaction(), content.seals(),
                content.epoch(), content.alias(), content.call());
    }
}
