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

import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.enums.files.TransferMode;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.interfaces.TransferTargetInterface;
import net.nosial.socialbox.server.objects.SessionRow;
import net.nosial.socialbox.server.objects.TransferTicket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

public final class FileStorage implements TransferTargetInterface
{
    private static final Logger log = LoggerFactory.getLogger(FileStorage.class);

    public static final String TARGET = "files";
    private static final FileStorage INSTANCE = new FileStorage();

    /**
     * Returns the files target.
     *
     * @return The target.
     */
    public static FileStorage getInstance()
    {
        return INSTANCE;
    }

    @Override
    public String getName()
    {
        return TARGET;
    }

    @Override
    public boolean hasAccess(TransferTicket ticket, SessionRow session)
    {
        FileInfo file = FileManager.get(UUID.fromString(ticket.resource()));
        if(file == null)
        {
            return false;
        }

        if(ticket.mode() == TransferMode.UPLOAD)
        {
            return file.status() == FileStatus.UPLOADING && FileManager.isOwner(session, file);
        }

        return file.status() == FileStatus.COMPLETE && FileManager.canRead(session, file);
    }

    @Override
    public Path resolveRead(TransferTicket ticket, int index)
    {
        FileInfo file = FileManager.get(UUID.fromString(ticket.resource()));
        if(file == null || index >= file.chunkCount())
        {
            return null;
        }

        return chunkPath(file.fileUuid(), index);
    }

    @Override
    public long expectedSize(TransferTicket ticket, int index)
    {
        FileInfo file = FileManager.get(UUID.fromString(ticket.resource()));
        if(file == null)
        {
            throw new SocialboxException(StandardError.TRANSFER_INVALID, "No such file");
        }

        if(file.status() != FileStatus.UPLOADING)
        {
            throw new SocialboxException(StandardError.FILE_IMMUTABLE, "The file is complete");
        }

        if(index >= file.chunkCount())
        {
            throw new SocialboxException(StandardError.CHUNK_INVALID, "The file has fewer chunks");
        }

        return FileCryptography.sealedChunkSize(index, file.chunkCount(), file.chunkSize(), file.finalSize());
    }

    @Override
    public Path stagingPath(TransferTicket ticket, int index)
    {
        Path chunk = chunkPath(UUID.fromString(ticket.resource()), index);
        return chunk.resolveSibling(index + ".part-" + UUID.randomUUID());
    }

    @Override
    public boolean commitWrite(TransferTicket ticket, int index, Path staged)
    {
        UUID fileUuid = UUID.fromString(ticket.resource());
        Path chunk = chunkPath(fileUuid, index);
        try
        {
            if(Files.exists(chunk))
            {
                // Chunks are immutable once stored; a retried upload of a stored chunk changes nothing
                Files.deleteIfExists(staged);
                FileManager.addChunk(fileUuid, index);
                return false;
            }

            try
            {
                Files.move(staged, chunk, StandardCopyOption.ATOMIC_MOVE);
            }
            catch(AtomicMoveNotSupportedException e)
            {
                Files.move(staged, chunk);
            }
        }
        catch(FileAlreadyExistsException e)
        {
            deleteQuietly(staged);
            FileManager.addChunk(fileUuid, index);
            return false;
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        if(FileManager.get(fileUuid) == null)
        {
            deleteQuietly(chunk);
            throw new SocialboxException(StandardError.TRANSFER_INVALID, "No such file");
        }

        FileManager.addChunk(fileUuid, index);
        return true;
    }

    /**
     * Stores a chunk the server writes itself (a file of the host, such as its picture), atomically.
     *
     * @param fileUuid The file.
     * @param index The chunk index.
     * @param sealed The sealed chunk.
     */
    public static void store(UUID fileUuid, long index, byte[] sealed)
    {
        Path chunk = chunkPath(fileUuid, index);
        try
        {
            Files.createDirectories(chunk.getParent());
            Path staged = chunk.resolveSibling(index + ".part-" + UUID.randomUUID());
            Files.write(staged, sealed);
            try
            {
                Files.move(staged, chunk, StandardCopyOption.ATOMIC_MOVE);
            }
            catch(AtomicMoveNotSupportedException e)
            {
                Files.move(staged, chunk, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        FileManager.addChunk(fileUuid, index);
    }

    /**
     * Returns the path of a chunk.
     *
     * @param fileUuid The file.
     * @param index The chunk index.
     * @return The path.
     */
    public static Path chunkPath(UUID fileUuid, long index)
    {
        return fileDirectory(fileUuid).resolve(Long.toString(index));
    }

    /**
     * Returns the directory of a file's chunks.
     *
     * @param fileUuid The file.
     * @return The directory.
     */
    public static Path fileDirectory(UUID fileUuid)
    {
        String id = fileUuid.toString();
        return Configuration.getFilesConfiguration().storagePath().resolve(id.substring(0, 2)).resolve(id.substring(2, 4)).resolve(id);
    }

    /**
     * Removes the chunks of deleted files and of uploads that expired. Runs from maintenance.
     *
     * @return The number of files removed.
     */
    public static int collectGarbage()
    {
        for(FileInfo expired : FileManager.getExpiredUploads())
        {
            FileManager.delete(expired);
            DataTransfers.revoke(TARGET, expired.fileUuid().toString());
        }

        int removed = 0;
        for(UUID fileUuid : FileManager.getDeleted(1000))
        {
            if(removeDirectory(fileDirectory(fileUuid)))
            {
                FileManager.purge(fileUuid);
                removed++;
            }
        }

        return removed;
    }

    /**
     * Removes a file's directory.
     *
     * @param directory The directory.
     * @return True if it no longer exists.
     */
    private static boolean removeDirectory(Path directory)
    {
        if(!Files.exists(directory))
        {
            return true;
        }

        try(Stream<Path> paths = Files.walk(directory))
        {
            paths.sorted(Comparator.reverseOrder()).forEach(FileStorage::deleteQuietly);
        }
        catch(IOException e)
        {
            log.warn("Failed to remove {}", directory, e);
        }

        return !Files.exists(directory);
    }

    /**
     * Deletes a path, ignoring errors.
     *
     * @param path The path.
     */
    private static void deleteQuietly(Path path)
    {
        try
        {
            Files.deleteIfExists(path);
        }
        catch(IOException e)
        {
            log.warn("Failed to delete {}", path, e);
        }
    }
}
