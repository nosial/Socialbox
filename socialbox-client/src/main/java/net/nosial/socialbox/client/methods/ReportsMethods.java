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
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.chats.ChatMessage;

import java.util.Map;
import java.util.UUID;

public final class ReportsMethods extends AbstractMethods
{
    /**
     * Creates the report methods.
     *
     * @param client The client.
     */
    public ReportsMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Reports a public chat's message or a public board's item to its origin, whose owner and administrators review it.
     *
     * @param space The public chat or board.
     * @param itemUuid The message or item.
     * @param reason spam, harassment, illegal, impersonation or other.
     * @param note What to add, may be null.
     */
    public void reportItem(SpaceAddressInterface space, UUID itemUuid, String reason, String note)
    {
        this.send(space.domain(), parameters("reason", reason, "note", note, "space", space.toString(), "item_uuid", itemUuid));
    }

    /**
     * Reports mail to its sender's home server, as an unsealed mail file without attachments. Mail a host sent is
     * reported with {@link #reportHost}.
     *
     * @param entry The mail, which must have opened and verified.
     * @param reason spam, harassment, illegal, impersonation or other.
     * @param note What to add, may be null.
     */
    public void reportMail(MailboxEntry entry, String reason, String note)
    {
        if(entry.stamp() == null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Only mail that opened can be reported");
        }

        byte[] file = this.client.inbox().exportMessage(entry, false, null);
        this.send(entry.stamp().sender().domain(), parameters("reason", reason, "note", note, "mail", file));
    }

    /**
     * Reports a chat message (of any chat, direct and private ones included) to its author's home server, with the
     * signed message and the content it signed.
     *
     * @param message The signed message.
     * @param content Its encoded content, as signed.
     * @param reason spam, harassment, illegal, impersonation or other.
     * @param note What to add, may be null.
     */
    public void reportMessage(ChatMessage message, byte[] content, String reason, String note)
    {
        this.send(message.author().domain(), parameters("reason", reason, "note", note, "message", message, "content", content));
    }

    /**
     * Reports a whole domain to this account's own server, optionally with mail it or one of its accounts sent.
     *
     * @param domain The domain reported.
     * @param entry Mail from that domain as proof, which must have opened and verified, may be null.
     * @param reason spam, harassment, illegal, impersonation or other.
     * @param note What to add, may be null.
     */
    public void reportHost(String domain, MailboxEntry entry, String reason, String note)
    {
        if(entry != null && entry.stamp() == null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Only mail that opened can be reported");
        }

        byte[] file = entry == null ? null : this.client.inbox().exportMessage(entry, false, null);
        this.send(this.client.getDomain(), parameters("reason", reason, "note", note, "host", domain, "mail", file));
    }

    /**
     * Reports a link (an http or https URL) to this account's own server. The server never opens it.
     *
     * @param link The URL.
     * @param reason spam, harassment, illegal, impersonation or other.
     * @param note What to add, may be null.
     */
    public void reportLink(String link, String reason, String note)
    {
        this.send(this.client.getDomain(), parameters("reason", reason, "note", note, "link", link));
    }

    /**
     * Sends a report to a domain that runs the reports function set.
     */
    private void send(String domain, Map<String, Object> parameters)
    {
        SocialboxClient target = this.client.forDomain(domain);
        if(target.getServer() == null || !target.getServer().information().supports(FunctionSet.REPORTS))
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, domain + " does not take reports");
        }

        target.call(StandardMethod.REPORTS_CREATE, parameters, Boolean.class);
    }
}
