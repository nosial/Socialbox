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

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceEntryInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.objects.spaces.SpaceState;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import java.util.concurrent.locks.ReentrantLock;
import java.util.List;
import java.util.Locale;

public final class Spaces
{
    public static final String ERROR_NAME_TAKEN = "The name is taken";
    public static final int MAX_APPEND = 64;
    private static final String ERROR_AUTHOR = "Signed objects are submitted by their author's own session";
    private static final ReentrantLock OWNERSHIP = new ReentrantLock();

    /**
     * Parses the address of a private space of this server whose function set this server runs.
     *
     * @param value The address ({@code !<sha256>@domain} or {@code #<sha256>@domain}).
     * @return The address.
     * @throws SocialboxException With INVALID_ADDRESS, or NOT_FOUND for spaces this server does not host.
     */
    public static SpaceAddressInterface requirePrivate(String value)
    {
        if(!(AddressInterface.parse(value) instanceof SpaceAddressInterface space) || !space.isPrivate())
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Not the address of a private space");
        }

        if(!space.domain().equals(ServerIdentity.getDomain()) || !Configuration.getCapabilitiesConfiguration().isEnabled(space.spaceType().getFunctionSet()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This server hosts no such space");
        }

        return space;
    }

    /**
     * Parses the address of a board or group chat of this server, public or private, whose function set this server runs.
     *
     * @param value The address.
     * @return The address.
     * @throws SocialboxException With INVALID_ADDRESS, or NOT_FOUND for spaces this server does not host.
     */
    public static SpaceAddressInterface requireHosted(String value)
    {
        if(!(AddressInterface.parse(value) instanceof SpaceAddressInterface space))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Not the address of a board or chat");
        }

        if(!space.domain().equals(ServerIdentity.getDomain()) || !Configuration.getCapabilitiesConfiguration().isEnabled(space.spaceType().getFunctionSet()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This server hosts no such space");
        }

        return space;
    }

    /**
     * Refuses an Auto Cleanup shorter than this server accepts ({@code cleanup_min}); 0 turns it off and is always accepted.
     *
     * @param cleanup The cleanup (ms).
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is too short or negative.
     */
    public static void requireCleanup(long cleanup)
    {
        long minimum = Configuration.getLimitsConfiguration().get(ServerLimit.CLEANUP_MIN);
        if(cleanup < 0 || (cleanup > 0 && cleanup < minimum))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Auto Cleanup is 0 (off) or at least " + minimum + " ms on this server");
        }
    }

    /**
     * Refuses a signed object that its author's own session did not submit, or that is not signed by that session.
     *
     * @param session The submitting session.
     * @param author The object's author.
     * @param object The object.
     * @throws SocialboxException With INVALID_SIGNATURE.
     */
    public static void requireAuthor(SessionRow session, PeerAddress author, SignedInterface object)
    {
        if(session.getAddress() == null || session.isHost() || !session.getAddress().equals(author) || session.getIdentityKey() == null ||
                !session.getIdentityKey().equals(object.signer()) || !object.verifySignature())
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, ERROR_AUTHOR);
        }
    }

    /**
     * Refuses a writer whose role or invitation in the space was given to an earlier account at its address.
     * The log names addresses, so a freed and reused address would otherwise inherit the earlier
     * account's powers. Its writes are refused until the owner or an administrator removes the stale role.
     *
     * @param state The space's state.
     * @param session The writer's session.
     * @throws SocialboxException With FORBIDDEN.
     */
    public static void requireCurrentHolder(SpaceState<?, ?, ?> state, SessionRow session)
    {
        PeerAddress actor = session.getAddress();
        Long since = state.getSince(actor);
        if(since != null && !PeerResolver.givenToCurrent(actor, since))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The space's role for this address was given to an earlier account");
        }
    }

    /**
     * Runs work that may give an account one more space to own, one at a time, so two at once cannot pass the limit
     * together. Taken before any other lock.
     *
     * @param work The work, its transaction included.
     * @param <T> The result type.
     * @return The work's result.
     */
    public static <T> T claimOwnership(Supplier<T> work)
    {
        OWNERSHIP.lock();
        try
        {
            return work.get();
        }
        finally
        {
            OWNERSHIP.unlock();
        }
    }
    /**
     * Checks what every append to a public space's log needs before the space's own rules. It must hold between 1 and
     * {@value #MAX_APPEND} entries, each submitted by its author's own session, current, with a cleanup this server
     * allows, and never making a bot an administrator without its {@code admin} feature.
     *
     * @param session The submitting session.
     * @param entries The entries.
     * @throws SocialboxException With LIMIT_EXCEEDED, INVALID_SIGNATURE, EXPIRED, RPC_INVALID_ARGUMENTS or FORBIDDEN.
     */
    public static void requireAppendable(SessionRow session, List<? extends SpaceEntryInterface> entries)
    {
        if(entries.isEmpty() || entries.size() > MAX_APPEND)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Append between 1 and " + MAX_APPEND + " entries at once");
        }

        entries.stream().filter(entry -> entry != null && entry.settings() != null).forEach(entry -> requireCleanup(entry.settings().cleanup()));
        for(SpaceEntryInterface entry : entries)
        {
            requireAuthor(session, entry.actor(), entry);
            ServerIdentity.requireCurrent(entry.time());
            String type = entry.type().getName();
            if((type.equals("role") || type.equals("invite")) && entry.role() == SpaceRole.ADMIN && entry.target() != null &&
                    entry.target().isBot() && !BotPolicy.has(entry.target(), BotFeature.ADMIN))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "This bot may not be made an administrator");
            }
        }
    }

    /**
     * Returns the SQL LIKE pattern of a directory search, which matches the query in lower case, without wildcards of
     * its own, anywhere in the value; everything for an empty query.
     *
     * @param query The query, may be null.
     * @return The pattern.
     */
    public static String likePattern(String query)
    {
        return query == null || query.isBlank() ? "%" : "%" + escapeLike(query.trim().toLowerCase(Locale.ROOT)) + "%";
    }

    /**
     * Escapes a text for a LIKE pattern, so its wildcards match only themselves.
     *
     * @param text The text.
     * @return The escaped text.
     */
    public static String escapeLike(String text)
    {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /**
     * Runs a claim of a name of this server's shared namespace (an account, a board, a group chat) so that no other claim
     * of the same name runs meanwhile. The claim checks the name is free and stores it, committed before this returns,
     * so two claims of one name in different tables never both pass the check.
     *
     * @param name The name.
     * @param claim The claim.
     * @param <T> The claim's result.
     * @return The claim's result.
     */
    public static <T> T claimName(String name, Supplier<T> claim)
    {
        return Locks.withLock("name:" + name.toLowerCase(Locale.ROOT), claim);
    }

    /**
     * Refuses a space name that an account, a board or a group chat of this server already has, or that is reserved.
     * Accounts, boards and chats share one namespace per domain, so a hotlink's name is never ambiguous.
     *
     * @param name The name.
     * @param domain The domain.
     * @throws SocialboxException With NAME_TAKEN.
     */
    public static void requireNameFree(String name, String domain)
    {
        AccountRow account = AccountManager.getAccountByUsername(name);
        if((account != null && InvitationManager.holdsName(account)) || new PeerAddress(name, domain).isReserved() || BoardManager.exists(name) ||
                ChatManager.exists(name))
        {
            throw new SocialboxException(StandardError.NAME_TAKEN, ERROR_NAME_TAKEN);
        }
    }

    /**
     * Checks a space's CREATE entry before the space's rules, its creator's own session signed it, now, and the
     * creator is no bot (bots never own spaces).
     *
     * @param session The submitting session.
     * @param entry The entry.
     * @throws SocialboxException With INVALID_SIGNATURE, EXPIRED or FORBIDDEN.
     */
    public static void requireCreator(SessionRow session, SpaceEntryInterface entry)
    {
        requireAuthor(session, entry.actor(), entry);
        ServerIdentity.requireCurrent(entry.time());
        if(entry.actor().isBot())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Bots never create spaces");
        }
    }

    /**
     * Decodes an item's content.
     *
     * @param encoded The packed Cap'n Proto bytes.
     * @param type The content's class.
     * @return The content.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it does not decode.
     */
    public static <T> T decode(byte[] encoded, Class<T> type)
    {
        try
        {
            return Capnp.decode(encoded, type, ProtocolConstant.MAX_FRAME_SIZE.getInt());
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Malformed content");
        }
    }

    /**
     * Requires the log head an item's author names to be one of the space's log, so an item never stands beside a log its
     * author did not see.
     *
     * @param head The head.
     * @param state The space's state.
     * @param entries Returns the log's entry after a seq.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS without a head, CONFLICT if the log does not hold it.
     */
    public static void requireLogHead(SpaceLogHead head, SpaceState<?, ?, ?> state, LongFunction<? extends List<? extends SpaceEntryInterface>> entries)
    {
        if(head == null || !head.isWellFormed())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The content names how far its author read the log");
        }

        if(head.is(state.getSeq(), state.getHash()))
        {
            return;
        }

        List<? extends SpaceEntryInterface> held = head.position() < 0 || head.position() > state.getSeq() ? List.of() : entries.apply(head.position() - 1);
        if(held.isEmpty() || !head.is(held.getFirst().seq(), held.getFirst().hash()))
        {
            throw new SocialboxException(StandardError.CONFLICT, "The space's log does not hold the head the content names");
        }
    }

    /**
     * Decodes stored content, or returns null if there is none or it does not decode.
     *
     * @param encoded The packed Cap'n Proto bytes, may be null.
     * @param type The content's class.
     * @return The content, or null.
     */
    public static <T> T decodeQuietly(byte[] encoded, Class<T> type)
    {
        try
        {
            return encoded == null ? null : decode(encoded, type);
        }
        catch(SocialboxException e)
        {
            return null;
        }
    }

    /**
     * Refuses an item with files located anywhere but in the space's container. Whether they are there is checked as the
     * item takes them up ({@link ContainerRefs#attach}).
     *
     * @param space The space.
     * @param files The files the item carries.
     * @param refusal The refusal to give.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS.
     */
    public static void requireFiles(SpaceAddressInterface space, List<FileReference> files, String refusal)
    {
        if(!files.stream().allMatch(reference -> reference.isAt(space)))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, refusal);
        }
    }

    /**
     * Returns the files of the space's container an item carries.
     *
     * @param space The space.
     * @param files The files the item carries, may be null.
     * @return The file identifiers.
     */
    public static List<UUID> fileUuids(SpaceAddressInterface space, List<FileReference> files)
    {
        return files == null ? List.of() : files.stream().filter(file -> file.isAt(space)).map(FileReference::fileUuid).toList();
    }

    /**
     * Returns the next batch of a cleanup that visits every space in address order, continuing where the last run
     * stopped (kept in the database, so a restart continues there) and starting over after the last.
     *
     * @param cursor The metadata key of the cleanup's position.
     * @param batch The batch size the query uses.
     * @param after Queries the batch after an address.
     * @param address A row's address.
     * @return The rows.
     */
    public static <T> List<T> nextCleanupBatch(String cursor, int batch, Function<String, List<T>> after, Function<T, String> address)
    {
        String from = DatabaseConnection.getMetadata(cursor);
        List<T> rows = after.apply(from == null ? "" : from);
        String last = rows.size() < batch ? "" : address.apply(rows.getLast());
        DatabaseConnection.setMetadata(cursor, last.substring(0, Math.min(last.length(), 250)));
        return rows;
    }
}
