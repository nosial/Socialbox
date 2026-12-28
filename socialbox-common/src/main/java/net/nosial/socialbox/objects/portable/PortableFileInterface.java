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

package net.nosial.socialbox.objects.portable;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.files.SocialboxFileFormat;
import net.nosial.socialbox.files.SocialboxFileFormat.Blob;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public sealed interface PortableFileInterface permits MailFileInterface, PostFileInterface, ChatFileInterface
{
    /**
     * Returns the file type in the container.
     *
     * @return The type.
     */
    String mime();

    /**
     * Checks the file offline: signatures, content hashes, and every signer against its author's account log.
     *
     * @return True if nothing was altered since the authors signed.
     */
    boolean check();

    /**
     * Returns the embedded files.
     *
     * @return The files.
     */
    List<EmbeddedFile> files();

    /**
     * Returns the same file with other embedded files.
     *
     * @param files The files.
     * @return The file.
     */
    PortableFileInterface withFiles(List<EmbeddedFile> files);

    /**
     * Returns the authors' account logs.
     *
     * @return The logs.
     */
    List<AuthorProof> authors();

    /**
     * Returns the same file with other account logs of its authors.
     *
     * @param authors The logs.
     * @return The file.
     */
    PortableFileInterface withAuthors(List<AuthorProof> authors);

    /**
     * Writes the file in the standard layout: the object, and each embedded file's bytes as
     * a blob section named by the file's UUID.
     *
     * @param passphrase A passphrase to encrypt it under, null to keep it in the clear.
     * @return The file's bytes.
     */
    default byte[] toBytes(String passphrase)
    {
        Map<String, Blob> blobs = new LinkedHashMap<>();
        List<EmbeddedFile> stripped = new ArrayList<>();
        for(EmbeddedFile file : this.files())
        {
            if(file.data() != null)
            {
                blobs.put(file.reference().fileUuid().toString(), new Blob(file.reference().contentType(), file.data()));
            }

            stripped.add(new EmbeddedFile(file.reference(), null));
        }

        return SocialboxFileFormat.of(this.mime(), Map.of("exported", System.currentTimeMillis()), this.withFiles(stripped), blobs).toBytes(passphrase);
    }

    /**
     * Reads a portable file of any type and checks it.
     *
     * @param bytes The file's bytes.
     * @param passphrase The passphrase, needed if it is encrypted.
     * @return The file.
     * @throws SocialboxException If it is not a portable file, the passphrase is wrong, it is malformed, or it does
     *                            not check out.
     */
    static PortableFileInterface read(byte[] bytes, String passphrase)
    {
        SocialboxFileFormat container = SocialboxFileFormat.fromBytes(bytes, passphrase);
        Class<? extends PortableFileInterface> type = switch(container.mime())
        {
            case SocialboxFileFormat.MAIL -> MailFileInterface.class;
            case PostFileInterface.MIME -> PostFileInterface.class;
            case ChatFileInterface.MIME -> ChatFileInterface.class;
            default -> throw new IllegalArgumentException("Not a portable file: " + container.mime());
        };

        PortableFileInterface file;
        try
        {
            file = container.object(type);
        }
        catch(IllegalArgumentException e)
        {
            throw new IllegalArgumentException("Malformed portable file", e);
        }

        List<EmbeddedFile> files = new ArrayList<>();
        for(EmbeddedFile embedded : file.files())
        {
            Blob blob = container.blobs().get(embedded.reference().fileUuid().toString());
            files.add(new EmbeddedFile(embedded.reference(), blob == null ? null : blob.data()));
        }

        file = file.withFiles(files);
        if(!file.check())
        {
            throw new CryptographyException("The file does not match what its authors signed");
        }

        return file;
    }
}
