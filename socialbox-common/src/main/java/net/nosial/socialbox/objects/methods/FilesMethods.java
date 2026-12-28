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
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileDownload;
import net.nosial.socialbox.objects.files.FileGrant;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.files.FileUpload;

import java.util.List;
import java.util.UUID;

public final class FilesMethods
{
    /**
     * The parameters of {@code filesComplete}.
     *
     * @param fileUuid The file.
     */
    public record FilesComplete(@Param("file_uuid") UUID fileUuid) implements MethodParametersInterface<FileInfo>
    {
    }

    /**
     * The parameters of {@code filesRehost}: a file a moved account owned, hosted here again under its uuid so its
     * sealed chunks upload unchanged
     *
     * @param fileUuid The file's existing uuid.
     * @param chunkSize The plaintext size of every chunk but the last, one of {@code files_chunk_sizes}.
     * @param chunkCount The number of chunks.
     * @param finalSize The sealed size of the last chunk.
     */
    public record FilesRehost(
            @Param(value = "file_uuid") UUID fileUuid,
            @Param(value = "chunk_size", min = 1, max = Integer.MAX_VALUE) int chunkSize,
            @Param(value = "chunk_count", min = 1) long chunkCount,
            @Param(value = "final_size", min = 1, max = Integer.MAX_VALUE) int finalSize)
            implements MethodParametersInterface<FileUpload>
    {
    }

    /**
     * The parameters of {@code filesCreate}.
     *
     * @param chunkSize The plaintext size of every chunk but the last, one of {@code files_chunk_sizes}.
     * @param chunkCount The number of chunks.
     * @param finalSize The sealed size of the last chunk.
     * @param container The function set container to upload into, omitted for the account's own files.
     * @param containerProof The container's proof (a private board's access proof, MessagePack), omitted if none.
     */
    public record FilesCreate(
            @Param(value = "chunk_size", min = 1, max = Integer.MAX_VALUE) int chunkSize,
            @Param(value = "chunk_count", min = 1) long chunkCount,
            @Param(value = "final_size", min = 1, max = Integer.MAX_VALUE) int finalSize,
            @Param(value = "container", required = false, maxLength = 400) String container,
            @Param(value = "container_proof", required = false, maxLength = 4096) byte[] containerProof)
            implements MethodParametersInterface<FileUpload>
    {
    }

    /**
     * The parameters of {@code filesDelete}.
     *
     * @param fileUuids The files.
     */
    public record FilesDelete(@Param(value = "file_uuids", maxItems = 100) List<UUID> fileUuids)
            implements MethodParametersInterface<List<UUID>>
    {
    }

    /**
     * The parameters of {@code filesGetInfo}.
     *
     * @param fileUuid The file.
     */
    public record FilesGetInfo(@Param("file_uuid") UUID fileUuid) implements MethodParametersInterface<FileInfo>
    {
    }

    /**
     * The parameters of {@code filesGetUpload}.
     *
     * @param fileUuid The file.
     */
    public record FilesGetUpload(@Param("file_uuid") UUID fileUuid)
            implements MethodParametersInterface<FileUpload>
    {
    }

    /**
     * The parameters of {@code filesGrant}.
     *
     * @param fileUuid The file.
     * @param grantees The peers.
     * @param expires When the grants end (ms), omitted for never.
     */
    public record FilesGrant(@Param("file_uuid") UUID fileUuid,
                             @Param(value = "grantees", maxItems = 1000) List<PeerAddress> grantees,
                             @Param(value = "expires", required = false, min = 0) Long expires)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code filesListGrants}.
     *
     * @param fileUuid The file.
     */
    public record FilesListGrants(@Param("file_uuid") UUID fileUuid) implements MethodParametersInterface<List<FileGrant>>
    {
    }

    /**
     * The parameters of {@code filesList}.
     *
     * @param page The page.
     * @param container The container whose files of the account to list, null for the account's own files.
     */
    public record FilesList(PageQuery page,
                            @Param(value = "container", required = false, maxLength = 400) String container)
            implements MethodParametersInterface<Page<FileInfo>>
    {
    }

    /**
     * The parameters of {@code filesOpen}.
     *
     * @param fileUuid The file.
     * @param containerProof The container's proof (a private board's access proof, MessagePack), omitted if none.
     */
    public record FilesOpen(
            @Param("file_uuid") UUID fileUuid,
            @Param(value = "container_proof", required = false, maxLength = 4096) byte[] containerProof)
            implements MethodParametersInterface<FileDownload>
    {
    }

    /**
     * The parameters of {@code filesRevoke}.
     *
     * @param fileUuid The file.
     * @param grantees The peers.
     */
    public record FilesRevoke(@Param("file_uuid") UUID fileUuid,
                              @Param(value = "grantees", maxItems = 1000) List<PeerAddress> grantees)
            implements MethodParametersInterface<Boolean>
    {
    }
}
