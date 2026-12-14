package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.server.objects.SessionRow;
import net.nosial.socialbox.server.objects.TransferTicket;

import java.nio.file.Path;

public interface TransferTargetInterface
{
    /**
     * Returns the target's name, stored with its tickets.
     *
     * @return The name, e.g. {@code files}.
     */
    String getName();

    /**
     * Checks that the session may still use the ticket's resource. Called for every chunk; implementations cache
     * decisions briefly and drop them when access changes.
     *
     * @param ticket The ticket.
     * @param session The session the ticket belongs to.
     * @return True if access still holds.
     */
    boolean hasAccess(TransferTicket ticket, SessionRow session);

    /**
     * Returns the stored chunk a download reads.
     *
     * @param ticket The download ticket.
     * @param index The chunk index.
     * @return The chunk's file, or null if the chunk does not exist (yet or anymore).
     */
    Path resolveRead(TransferTicket ticket, int index);

    /**
     * Returns the exact size an uploaded chunk must have, checked against {@code Content-Length} before any byte is
     * read.
     *
     * @param ticket The upload ticket.
     * @param index The chunk index.
     * @return The expected size in bytes.
     * @throws net.nosial.socialbox.exceptions.SocialboxException If the chunk cannot be written (CHUNK_INVALID,
     *                                                           FILE_IMMUTABLE, NOT_FOUND).
     */
    long expectedSize(TransferTicket ticket, int index);

    /**
     * Returns where an upload of a chunk is staged before it is committed.
     *
     * @param ticket The upload ticket.
     * @param index The chunk index.
     * @return A temporary path next to the chunk's final location, so committing is an atomic rename.
     */
    Path stagingPath(TransferTicket ticket, int index);

    /**
     * Commits a fully received, synced chunk.
     *
     * @param ticket The upload ticket.
     * @param index The chunk index.
     * @param staged The staged file, of exactly the expected size.
     * @return True if the chunk was stored, false if an identical chunk already was (the staged file is removed).
     */
    boolean commitWrite(TransferTicket ticket, int index, Path staged);
}
