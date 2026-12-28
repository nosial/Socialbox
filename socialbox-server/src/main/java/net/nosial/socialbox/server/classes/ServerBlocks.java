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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementBlockEntry;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

public final class ServerBlocks
{
    private static final Logger log = LoggerFactory.getLogger(ServerBlocks.class);
    private static volatile Set<String> blocked;

    /**
     * Returns whether an account of another domain, or its whole domain, is blocked.
     *
     * @param address The account, or {@code host@domain}.
     * @return True if refused.
     */
    public static boolean isBlocked(PeerAddress address)
    {
        Set<String> entries = blocked;
        if(entries == null)
        {
            entries = load();
        }

        if(entries.isEmpty())
        {
            return false;
        }

        AccountState known = address.isHost() ? null : Federation.getKnownState(address);
        return matches(entries, address, known == null ? null : known.getAccountId());
    }

    /**
     * Decides whether an account is among the blocked ones.
     *
     * @param entries The blocked addresses and account ids.
     * @param address The account, or {@code host@domain}.
     * @param accountId Its account id, null if unknown.
     * @return True if it is.
     */
    static boolean matches(Set<String> entries, PeerAddress address, byte[] accountId)
    {
        return entries.contains(PeerAddress.host(address.domain()).toString()) || entries.contains(address.toString()) ||
                (accountId != null && entries.contains(HexFormat.of().formatHex(accountId)));
    }

    /**
     * Blocks an account or a domain and closes its open sessions.
     *
     * @param subject The account of another domain, or {@code host@domain}.
     * @param note The note, null for none.
     * @param actor The administrator.
     * @return False if it was blocked already.
     */
    public static boolean block(PeerAddress subject, String note, PeerAddress actor)
    {
        boolean added = DatabaseConnection.update("INSERT IGNORE INTO server_blocks (subject, account_id, note, actor, created) VALUES (?, ?, ?, ?, ?)",
                subject.toString(), accountId(subject), note, actor.toString(), System.currentTimeMillis()) > 0;
        DatabaseConnection.afterCommit(() ->
        {
            load();
            SessionManager.closeRemoteSessions(ServerBlocks::isBlocked);
        });
        return added;
    }

    /**
     * Lifts a block.
     *
     * @param subject The account or {@code host@domain}.
     * @return True if it was blocked.
     */
    public static boolean unblock(PeerAddress subject)
    {
        boolean removed = DatabaseConnection.update("DELETE FROM server_blocks WHERE subject=?", subject.toString()) > 0;
        DatabaseConnection.afterCommit(ServerBlocks::load);
        return removed;
    }

    /**
     * Lists the blocks, newest first.
     *
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<ManagementBlockEntry> list(int page, int size)
    {
        return Page.of(DatabaseConnection.query("SELECT * FROM server_blocks ORDER BY created DESC, subject LIMIT ? OFFSET ?", resultSet ->
                new ManagementBlockEntry(PeerAddress.parse(resultSet.getString("subject")), resultSet.getString("note"),
                        PeerAddress.parse(resultSet.getString("actor")), resultSet.getLong("created")), size + 1, (long) (page - 1) * size), page, size);
    }

    /**
     * Returns the account id of an account about to be blocked, so its move to another domain does not lift the block.
     *
     * @param subject The subject.
     * @return The account id, null for a domain or an account whose server does not answer for it.
     */
    private static byte[] accountId(PeerAddress subject)
    {
        if(subject.isHost())
        {
            return null;
        }

        try
        {
            return Federation.resolveRemoteAccount(subject).state().getAccountId();
        }
        catch(SocialboxException | VerificationException e)
        {
            log.info("Blocking {} by address only, its account log is not available: {}", subject, e.getMessage());
            AccountState known = Federation.getKnownState(subject);
            return known == null ? null : known.getAccountId();
        }
    }

    private static synchronized Set<String> load()
    {
        Set<String> entries = new HashSet<>();
        DatabaseConnection.query("SELECT subject, account_id FROM server_blocks", resultSet ->
        {
            entries.add(resultSet.getString("subject"));
            byte[] accountId = resultSet.getBytes("account_id");
            if(accountId != null)
            {
                entries.add(HexFormat.of().formatHex(accountId));
            }

            return null;
        });
        blocked = Set.copyOf(entries);
        return blocked;
    }
}
