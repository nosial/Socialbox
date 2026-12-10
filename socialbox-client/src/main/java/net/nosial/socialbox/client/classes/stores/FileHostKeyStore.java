package net.nosial.socialbox.client.classes.stores;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.interfaces.HostKeyStoreInterface;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.files.FileFormat;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class FileHostKeyStore implements HostKeyStoreInterface
{
    private final Path path;
    private final Map<String, List<HostKeyFingerprint>> pins;

    /**
     * Opens a store, reading the file if it exists.
     *
     * @param path The file.
     * @throws SocialboxException If the file exists but cannot be read.
     */
    public FileHostKeyStore(Path path)
    {
        this.path = path;
        this.pins = new TreeMap<>();
        if(Files.isRegularFile(path))
        {
            try
            {
                this.pins.putAll(Codec.decode(Encoding.JSON, Files.readAllBytes(path), new TypeReference<Map<String, List<HostKeyFingerprint>>>() {}));
            }
            catch(IOException e)
            {
                throw new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Failed to read " + path, e);
            }
        }
    }

    @Override
    public synchronized List<HostKeyFingerprint> getPinnedKeys(String domain)
    {
        return this.pins.getOrDefault(domain, List.of());
    }

    @Override
    public synchronized void setPinnedKeys(String domain, List<HostKeyFingerprint> keys)
    {
        this.pins.put(domain, List.copyOf(keys));
        try
        {
            Path parent = this.path.toAbsolutePath().getParent();
            if(parent != null)
            {
                Files.createDirectories(parent);
            }

            FileFormat.writeAtomically(this.path, Codec.encode(Encoding.JSON, this.pins));
        }
        catch(IOException e)
        {
            throw new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Failed to write " + this.path, e);
        }
    }
}
