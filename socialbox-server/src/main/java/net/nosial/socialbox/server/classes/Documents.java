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

import net.nosial.socialbox.enums.DocumentType;
import net.nosial.socialbox.objects.server.ServerDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

public final class Documents
{
    private static final Logger log = LoggerFactory.getLogger(Documents.class);

    private static final Map<DocumentType, ServerDocument> DOCUMENTS = new EnumMap<>(DocumentType.class);

    /**
     * Returns a document.
     *
     * @param type The document type.
     * @return The document.
     */
    public static synchronized ServerDocument getDocument(DocumentType type)
    {
        return DOCUMENTS.computeIfAbsent(type, Documents::load);
    }

    /**
     * Loads a document.
     *
     * @param type The document type.
     * @return The document.
     */
    private static ServerDocument load(DocumentType type)
    {
        Path directory = Configuration.getDocumentsConfiguration().path();
        if(directory != null)
        {
            Path path = directory.resolve(type.getResource());
            if(Files.isRegularFile(path))
            {
                try
                {
                    return new ServerDocument(type, type.getTitle(), "text/html", Files.readString(path),
                            Files.getLastModifiedTime(path).toMillis());
                }
                catch(IOException e)
                {
                    log.warn("Failed to read the document {}, using the bundled one", path, e);
                }
            }
        }

        try(InputStream stream = Documents.class.getResourceAsStream("/documents/" + type.getResource()))
        {
            String content = stream == null ? "" : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return new ServerDocument(type, type.getTitle(), "text/html", content, 0);
        }
        catch(IOException e)
        {
            throw new IllegalStateException("Failed to read the bundled document " + type.getResource(), e);
        }
    }
}
