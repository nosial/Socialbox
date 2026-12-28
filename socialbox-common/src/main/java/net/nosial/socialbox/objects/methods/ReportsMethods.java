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

package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.chats.ChatMessage;

import java.util.UUID;

public final class ReportsMethods
{
    /**
     * The parameters of {@code reportsCreate} A report names exactly one subject.
     *
     * @param reason Spam, harassment, illegal, impersonation or other.
     * @param note What the reporter adds, at most 1,024 characters, may be null.
     * @param space The public chat or board, may be null.
     * @param itemUuid The message or item in it, may be null.
     * @param mail An unsealed {@code socialbox/mail} file the reporter received, may be null.
     * @param message A signed chat message, may be null.
     * @param content The message's encoded content, as signed, may be null.
     * @param host The domain reported, at most 249 characters so its topic fits, may be null.
     * @param link The http or https URL reported, may be null.
     */
    public record ReportsCreate(@Param(value = "reason", maxLength = 32) String reason,
                                @Param(value = "note", required = false, maxLength = 1024) String note,
                                @Param(value = "space", required = false) String space,
                                @Param(value = "item_uuid", required = false) UUID itemUuid,
                                @Param(value = "mail", required = false) byte[] mail,
                                @Param(value = "message", required = false) ChatMessage message,
                                @Param(value = "content", required = false) byte[] content,
                                @Param(value = "host", required = false, maxLength = 249) String host,
                                @Param(value = "link", required = false, maxLength = 2048) String link)
            implements MethodParametersInterface<Boolean>
    {
    }
}
