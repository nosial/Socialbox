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

import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Picture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class PicturesMethods extends AbstractMethods
{
    private static final long CACHE_BYTES = 32L * 1024 * 1024;

    private final Map<String, byte[]> cache = new LinkedHashMap<>(64, 0.75f, true);
    private long cached;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public PicturesMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Sets this account's display picture.
     *
     * @param image A prepared picture, which is a bare JPEG XL codestream within the protocol's limits.
     * @return The picture.
     * @throws SocialboxException With PICTURE_INVALID if the image breaks a rule (checked before it is sent).
     */
    public Picture set(Path image)
    {
        return this.client.settings().setPicture(requireValid(image));
    }

    /**
     * Removes this account's display picture.
     *
     * @return True if there was one.
     */
    public boolean delete()
    {
        return this.client.settings().deletePicture();
    }

    /**
     * Returns a peer's display picture.
     *
     * @param peer The peer, as resolved.
     * @return The image, null if the peer shows none.
     * @throws SocialboxException If the picture cannot be fetched or breaks a rule.
     */
    public byte[] of(Peer peer)
    {
        return peer.picture() == null ? null : this.download(peer.picture(), peer.address().domain());
    }

    /**
     * Returns a server's display picture.
     *
     * @param server The server's verified information.
     * @return The image, null if it shows none.
     */
    public byte[] of(ServerInfo server)
    {
        return server.picture() == null ? null : this.download(server.picture(), server.domain());
    }

    /**
     * Returns the picture of an alias. It comes from the server of the bot that wrote the content and from nowhere else,
     * over an anonymous session, because a picture made for one reader would tell who read what and when. For the same
     * reason a client shows those of mail only when the bot is a contact or the user asks.
     *
     * @param alias The alias.
     * @param author The verified author of the content, never an address the alias names.
     * @return The image, null if the alias shows none or the server no longer has it.
     * @throws SocialboxException If the picture cannot be fetched or breaks a rule.
     */
    public byte[] of(Alias alias, PeerAddress author)
    {
        if(alias.picture() == null || !Alias.mayUse(author))
        {
            return null;
        }

        if(!Pictures.isAliasPicture(alias.picture()))
        {
            throw refusal(PictureProblem.SIZE);
        }

        byte[] image;
        try
        {
            image = this.download(alias.picture(), () -> this.client.anonymousOf(author.domain()));
        }
        catch(SocialboxException e)
        {
            if(e.is(StandardError.NOT_FOUND))
            {
                return null;
            }

            throw e;
        }

        PictureProblem problem = Pictures.checkAliasImage(image);
        if(problem != null)
        {
            throw refusal(problem);
        }

        return image;
    }

    /**
     * Fetches a picture from its subject's domain, checks it and caches it.
     *
     * @param picture The picture.
     * @param domain The subject's domain, which is the account's, the space's or the server's.
     * @return The image.
     * @throws SocialboxException With PICTURE_INVALID if the picture breaks a rule.
     */
    public byte[] download(Picture picture, String domain)
    {
        return this.download(picture, () -> this.client.forDomain(domain));
    }

    /**
     * Fetches a picture through a given client, such as a private space's anonymous one, checks it and caches it.
     *
     * @param picture The picture.
     * @param through Returns the client of the server that holds it.
     * @return The image.
     * @throws SocialboxException With PICTURE_INVALID if the picture breaks a rule.
     */
    public byte[] download(Picture picture, Supplier<SocialboxClient> through)
    {
        if(!picture.isWellFormed())
        {
            throw refusal(PictureProblem.HASH);
        }

        // The hash names the image, whoever serves it
        String key = HexFormat.of().formatHex(picture.hash());
        synchronized(this.cache)
        {
            byte[] hit = this.cache.get(key);
            if(hit != null)
            {
                return hit;
            }
        }

        SocialboxClient host = through.get();
        byte[] image = host.call(StandardMethod.PICTURES_GET, parameters("picture_uuid", picture.pictureUuid()), byte[].class);
        try
        {
            image = picture.key() == null || image == null ? image : Pictures.open(picture, image);
        }
        catch(CryptographyException e)
        {
            throw refusal(PictureProblem.HASH);
        }

        if(image == null || !picture.matches(image))
        {
            throw refusal(PictureProblem.HASH);
        }

        PictureProblem problem = Pictures.checkImage(image);
        if(problem != null)
        {
            throw refusal(problem);
        }

        synchronized(this.cache)
        {
            if(this.cache.put(key, image) == null)
            {
                this.cached += image.length;
            }

            var iterator = this.cache.entrySet().iterator();
            while(this.cached > CACHE_BYTES && iterator.hasNext())
            {
                this.cached -= iterator.next().getValue().length;
                iterator.remove();
            }
        }

        return image;
    }

    /**
     * Checks a prepared image against the rules for display pictures, before it is sent.
     *
     * @param image The image.
     * @return The image's bytes.
     * @throws SocialboxException With PICTURE_INVALID if it breaks a rule.
     */
    public static byte[] requireValid(Path image)
    {
        byte[] bytes;
        try
        {
            if(Files.size(image) > ProtocolConstant.MAX_PICTURE_SIZE.getValue())
            {
                throw refusal(PictureProblem.SIZE);
            }

            bytes = Files.readAllBytes(image);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        PictureProblem problem = Pictures.checkImage(bytes);
        if(problem != null)
        {
            throw refusal(problem);
        }

        return bytes;
    }

    /**
     * Constructs a specific {@link SocialboxException} indicating that a display picture is invalid.
     *
     * @param problem The problem associated with the invalid picture, used to generate the error reason.
     * @return A {@link SocialboxException} instance with the error code {@code PICTURE_INVALID}, a
     *         descriptive error message, and additional error details in a structured format.
     */
    static SocialboxException refusal(PictureProblem problem)
    {
        return new SocialboxException(StandardError.PICTURE_INVALID, "Not a valid display picture (" + problem.getName() + ")",
                Map.of("reason", problem.getName()));
    }
}
