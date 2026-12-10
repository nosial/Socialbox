package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.server.ServerInfo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
     * Uploads an image to this account's files and publishes it as the account's display picture. The previous
     * picture's file, if it was one of this account's, is deleted.
     *
     * @param image A prepared picture, which is a bare JPEG XL codestream within this server's limits.
     * @return The published reference.
     * @throws SocialboxException With PICTURE_INVALID if the image breaks a rule (checked before anything is uploaded).
     */
    public FileReference set(Path image)
    {
        requireValid(image, this.client.getServer().information());
        FileReference previous = this.client.getSelf().picture();
        FileEntry entry = this.client.files().upload(image, "Display picture.jxl", Protocol.PICTURE_CONTENT_TYPE, null);
        this.client.settings().setPicture(entry.reference());
        if(previous != null && previous.host().equals(this.client.getDomain()) && !previous.fileUuid().equals(entry.reference().fileUuid()))
        {
            this.deleteOwnFile(previous);
        }

        return entry.reference();
    }

    /**
     * Removes this account's display picture and deletes its file.
     *
     * @return True if there was one.
     */
    public boolean delete()
    {
        FileReference previous = this.client.getSelf().picture();
        boolean removed = this.client.settings().deletePicture();
        if(previous != null && previous.host().equals(this.client.getDomain()))
        {
            this.deleteOwnFile(previous);
        }

        return removed;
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
     * Downloads a picture from its host, checks it and caches it.
     *
     * @param reference The picture.
     * @param expectedHost The subject's domain, which is the account's, the space's or the server's. A picture hosted
     *                     anywhere else is refused before anything is fetched.
     * @return The image.
     * @throws SocialboxException With PICTURE_INVALID if the picture breaks a rule.
     */
    public byte[] download(FileReference reference, String expectedHost)
    {
        PictureProblem problem = Pictures.checkReference(reference, expectedHost, ServerProperty.MAX_PICTURE_SIZE.getMaximum());
        if(problem != null)
        {
            throw refusal(problem);
        }

        String key = reference.host() + "/" + reference.fileUuid();
        synchronized(this.cache)
        {
            byte[] hit = this.cache.get(key);
            if(hit != null)
            {
                return hit;
            }
        }

        SocialboxClient host = this.client.forDomain(reference.host());
        byte[] image = this.client.files().downloadBytes(reference);
        problem = Pictures.checkImage(image, host.getServer().information());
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
     * Checks a prepared image against the rules of the server that will host it, before it is uploaded.
     *
     * @param image The image.
     * @param host The hosting server's information.
     * @throws SocialboxException With PICTURE_INVALID if it breaks a rule.
     */
    public static void requireValid(Path image, ServerInfo host)
    {
        byte[] bytes;
        try
        {
            if(Files.size(image) > host.getProperty(ServerProperty.MAX_PICTURE_SIZE))
            {
                throw refusal(PictureProblem.SIZE);
            }

            bytes = Files.readAllBytes(image);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        PictureProblem problem = Pictures.checkImage(bytes, host);
        if(problem != null)
        {
            throw refusal(problem);
        }
    }

    /**
     * Deletes a file associated with this account, identified by its reference, and removes its entry if it exists.
     *
     * @param reference The reference to the file, containing details such as its UUID and host, which will be used to locate and delete the file.
     */
    private void deleteOwnFile(FileReference reference)
    {
        try
        {
            this.client.files().delete(List.of(reference.fileUuid()));
            FileEntry entry = this.client.files().getEntry(reference.host(), reference.fileUuid());
            if(entry != null)
            {
                this.client.files().deleteEntry(entry);
            }
        }
        catch(SocialboxException e)
        {
            // The old picture stays among the account's files; it is no longer shown
        }
    }

    /**
     * Constructs a specific {@link SocialboxException} indicating that a display picture is invalid.
     *
     * @param problem The problem associated with the invalid picture, used to generate the error reason.
     * @return A {@link SocialboxException} instance with the error code {@code PICTURE_INVALID}, a
     *         descriptive error message, and additional error details in a structured format.
     */
    private static SocialboxException refusal(PictureProblem problem)
    {
        return new SocialboxException(StandardError.PICTURE_INVALID, "Not a valid display picture (" + problem.getName() + ")",
                Map.of("reason", problem.getName()));
    }
}
