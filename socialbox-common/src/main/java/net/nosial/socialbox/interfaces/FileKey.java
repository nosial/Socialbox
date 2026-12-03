package net.nosial.socialbox.interfaces;

public sealed interface FileKey
{
    /**
     * A password: the file key is wrapped under PBKDF2-SHA256 of it.
     *
     * @param password The password.
     */
    record Password(String password) implements FileKey
    {
    }

    /**
     * A secret key: the file key is wrapped under it directly.
     *
     * @param id What the key is, stored in the clear so a reader knows which key to use (for example
     *           {@code archive:3} for an account's archive key of generation 3).
     * @param key The 32-byte key.
     */
    record Secret(String id, byte[] key) implements FileKey
    {
    }

    /**
     * A password.
     *
     * @param password The password.
     * @return The key.
     */
    static FileKey password(String password)
    {
        return new Password(password);
    }

    /**
     * A secret key.
     *
     * @param id What the key is.
     * @param key The 32-byte key.
     * @return The key.
     */
    static FileKey secret(String id, byte[] key)
    {
        return new Secret(id, key);
    }
}
