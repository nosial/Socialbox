package net.nosial.socialbox.files;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.FileKey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class AuthKeyFile
{
    public static final String ACCOUNT = "account";
    public static final String SESSION = "session";
    public static final String BOT = "bot";
    public static final String HOST = "host";

    /**
     * Encodes an authentication key.
     *
     * @param keyType The key type.
     * @param data The key's object.
     * @param password The password, null to keep it in the clear.
     * @return The file's bytes.
     */
    public static byte[] encode(String keyType, Object data, String password)
    {
        return SocialboxFileFormat.of(SocialboxFileFormat.AUTHKEY, Map.of("type", keyType), data, null).toBytes(password == null ? List.of() : List.of(FileKey.password(password)));
    }

    /**
     * Decodes an authentication key.
     *
     * @param bytes The file's bytes.
     * @param keyType The expected key type.
     * @param type The key's class.
     * @param password The password, null for a file in the clear.
     * @param <T> The key's type.
     * @return The key.
     * @throws SocialboxException With BAD_REQUEST if it is not such a file, CRYPTOGRAPHIC_ERROR if the password is wrong.
     */
    public static <T> T decode(byte[] bytes, String keyType, Class<T> type, String password)
    {
        SocialboxFileFormat file = SocialboxFileFormat.fromBytes(bytes, password).require(SocialboxFileFormat.AUTHKEY);
        if(!keyType.equals(file.properties().get("type")))
        {
            throw new IllegalArgumentException(String.format("Expected a %s key, got %s", keyType, file.properties().get("type")));
        }

        return file.object(type);
    }

    /**
     * Saves an authentication key, readable only by its owner where the file system allows.
     *
     * @param path The path.
     * @param keyType The key type.
     * @param data The key's object.
     * @param password The password, may be null.
     * @throws IOException If writing fails.
     */
    public static void save(Path path, String keyType, Object data, String password) throws IOException
    {
        SocialboxFileFormat.of(SocialboxFileFormat.AUTHKEY, Map.of("type", keyType), data, null).save(path, password == null ? List.of() : List.of(FileKey.password(password)));
    }

    /**
     * Loads an authentication key.
     *
     * @param path The path.
     * @param keyType The expected key type.
     * @param type The key's class.
     * @param password The password, may be null.
     * @param <T> The key's type.
     * @return The key.
     * @throws IOException If reading fails.
     */
    public static <T> T load(Path path, String keyType, Class<T> type, String password) throws IOException
    {
        return decode(Files.readAllBytes(path), keyType, type, password);
    }
}
