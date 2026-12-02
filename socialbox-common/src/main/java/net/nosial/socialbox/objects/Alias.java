package net.nosial.socialbox.objects;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.nio.charset.StandardCharsets;

/**
 * An identity of another network or service that content speaks for (section 2.7), {@code alice@gmail.com} in mail
 * a bridge relays, {@code john@telegram.org} in a bridged chat. An alias is written as an address
 * ({@code name@domain}, {@code !board@domain} or {@code #chat@domain}) the author signs as part of its content. Only
 * bots and hosts speak for aliases ({@link #mayUse}), servers refuse aliases of anyone else on public content, and
 * clients ignore them on sealed content. Aliases never replace the author, clients always show the signed author
 * with them ("John via TelegramBot@coffee.com"), never resolve, fetch or link them on their own.
 *
 * @param address The identity on its network, e.g. {@code alice@gmail.com}, a well formed address.
 * @param name A display name, null if none.
 * @param network The network's name, e.g. {@code telegram}, null if none.
 */
public record Alias(String address, String name, String network)
{
    public static final int MAX_NAME = 256;
    public static final int MAX_NETWORK = 64;

    /**
     * Returns whether the alias has a sane shape, a well formed peer, board or chat address, and a bounded name and
     * network without control characters.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.address != null && !this.address.isBlank() && this.address.length() <= Validate.MAX_ADDRESS_LENGTH && printable(this.address) &&
                normalize(this.address) != null &&
                (this.name == null || (this.name.length() <= MAX_NAME && printable(this.name))) &&
                (this.network == null || (this.network.length() <= MAX_NETWORK && printable(this.network)));
    }

    /**
     * Returns the alias's address in its canonical form (folded to lower case), which identifies the alias, two
     * aliases with the same canonical address are the same identity.
     *
     * @return The canonical address, null if the address is not well formed.
     */
    public String canonical()
    {
        return normalize(this.address);
    }

    /**
     * Returns whether an author may speak for aliases at all, only bots and hosts do (section 2.7). Anyone can tell a
     * bot or a host from its address, so a receiving client decides this without asking a server.
     *
     * @param author The signed author.
     * @return True for bots and hosts.
     */
    public static boolean mayUse(PeerAddress author)
    {
        return author != null && (author.isBot() || author.isHost());
    }

    /**
     * Returns the key a direct chat is registered by for an alias, which servers exchange as {@code alias_key}, SHA-256
     * (hex) of the alias's canonical address.
     *
     * @param alias The alias's address, null for none.
     * @return The key, null for none.
     * @throws IllegalArgumentException If the alias is no peer, board or chat address.
     */
    public static String key(String alias)
    {
        if(alias == null)
        {
            return null;
        }

        String canonical = normalize(alias);
        if(canonical == null)
        {
            throw new IllegalArgumentException("An alias is a peer, board or chat address");
        }

        return Cryptography.hashHex(
                canonical.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Returns whether a value has the shape of an alias key ({@link #key}), 64 lowercase hex digits.
     *
     * @param key The value.
     * @return True if it does.
     */
    public static boolean isKey(String key)
    {
        return key != null && key.matches("[0-9a-f]{64}");
    }

    /**
     * Returns a value's canonical address, null if it is no peer, board or chat address.
     *
     * @param value The value.
     * @return The canonical address.
     */
    public static String normalize(String value)
    {
        if(value == null || value.isEmpty() || value.length() > Validate.MAX_ADDRESS_LENGTH)
        {
            return null;
        }

        try
        {
            return AddressInterface.parse(value).toString();
        }
        catch(SocialboxException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Returns whether the value contains only printable characters, excluding ISO control and Unicode format characters.
     *
     * @param value The value to check.
     * @return True if the value contains no ISO control or format characters.
     */
    private static boolean printable(String value)
    {
        return value.codePoints().noneMatch(point -> Character.isISOControl(point) || Character.getType(point) == Character.FORMAT);
    }
}
