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

package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.objects.addresses.Hotlink;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Everything needed to fetch and open one file: where it is, its identifier, its key and how it is chunked, with its
 * name and type. References travel only inside sealed, signed content (an inbox attachment, a file share, a chat
 * message, a board post), so only those it is shared with learn the key. Each function set that embeds references
 * states which locations it allows; the inbox allows only the sender's own files.
 *
 * <p>The location is the account that owns the file, or the space whose container holds it ({@code !name@domain},
 * {@code #name@domain}). It is hosted on the location's domain, and the location with the file's UUID is the file's
 * hotlink.
 *
 * @param location The owning account or the holding space, in lower case.
 * @param fileUuid The file.
 * @param key The file key.
 * @param name The file name.
 * @param contentType The media type.
 * @param size The plaintext size.
 * @param chunkSize The plaintext size of every chunk but the last.
 * @param hash The hash of the last chunk's plaintext, which holds the tail and the hash of every other chunk. Whoever holds
 *             the key could seal other chunks, so a reader checks the last chunk against this hash and every other
 *             chunk against the index.
 */
public record FileReference(String location, UUID fileUuid, byte[] key, String name, String contentType, long size, int chunkSize, byte[] hash)
{
    /**
     * The longest name and content type a reference carries.
     */
    public static final int MAX_NAME_LENGTH = 255;

    /**
     * Folds the location to lower case, as addresses are compared.
     */
    public FileReference
    {
        location = location == null ? null : location.toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the domain of the server hosting the file, the location's domain.
     *
     * @return The domain, null if the location is no address.
     */
    public String host()
    {
        int at = this.location == null ? -1 : this.location.lastIndexOf('@');
        return at < 0 ? null : this.location.substring(at + 1);
    }

    /**
     * Returns the location as an address.
     *
     * @return The owning account or the holding space, null if the location is no address.
     */
    public AddressInterface address()
    {
        return AddressInterface.tryParse(this.location);
    }

    /**
     * Returns the file's hotlink, {@code <location>/<file uuid>}, which names the file without its key.
     *
     * @return The hotlink.
     * @throws SocialboxException With INVALID_ADDRESS if the location is no address.
     */
    public Hotlink hotlink()
    {
        return Hotlink.file(AddressInterface.parse(this.location), this.fileUuid);
    }

    /**
     * Returns whether the file is located at an address (an account, or a space's container).
     *
     * @param address The address.
     * @return True if the file's location is that address.
     */
    public boolean isAt(AddressInterface address)
    {
        return address != null && address.toString().equals(this.location);
    }

    /**
     * Returns whether the reference is well formed: every field present, a location that is an address, a key of the
     * right length, a chunk size the format allows whose index fits the size, and a hash.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.location != null && this.location.length() <= Validate.MAX_ADDRESS_LENGTH && this.address() != null && this.fileUuid != null && this.key != null &&
                this.key.length == FileCryptography.KEY_LENGTH && Validate.text(this.name, MAX_NAME_LENGTH) && this.contentType != null &&
                this.contentType.length() <= MAX_NAME_LENGTH && FileCryptography.isAllowedChunkSize(this.chunkSize) && FileCryptography.indexFits(this.size, this.chunkSize) &&
                this.hash != null && this.hash.length == Cryptography.HASH_LENGTH;
    }

    /**
     * Writes the reference's canonical bytes, for signed objects that carry it:
     * {@code str(location) || uuid(file_uuid) || lp(key) || str(name) || str(content_type) || int(size) || int(chunk_size) || lp(hash)}.
     *
     * @param writer The writer.
     * @return The writer.
     */
    public LpWriter writeTo(LpWriter writer)
    {
        return writer.str(this.location).uuid(this.fileUuid).lp(this.key).str(this.name).str(this.contentType).integer(this.size).integer(this.chunkSize).lp(this.hash);
    }

    /**
     * Compares two references by value (records compare arrays by identity).
     *
     * @param a The first, may be null.
     * @param b The second, may be null.
     * @return True if both are null or carry the same values.
     */
    public static boolean same(FileReference a, FileReference b)
    {
        if(a == null || b == null)
        {
            return a == b;
        }

        return Objects.equals(a.location, b.location) && Objects.equals(a.fileUuid, b.fileUuid) && Arrays.equals(a.key, b.key) &&
                Objects.equals(a.name, b.name) && Objects.equals(a.contentType, b.contentType) && a.size == b.size &&
                a.chunkSize == b.chunkSize && Arrays.equals(a.hash, b.hash);
    }
}
