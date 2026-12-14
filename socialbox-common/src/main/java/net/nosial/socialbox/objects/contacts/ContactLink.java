package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Arrays;
import java.util.Locale;

/**
 * A contact link, an account's address with a link reach pass, which lets whoever holds it find and write to the
 * account while it is not discoverable. Written {@code alice@coffee.com?pass=<base64url(uuid ||
 * token)>}. Unlike a hotlink it carries a capability, so it is shared on purpose and never found in text.
 *
 * @param address The account.
 * @param pass The link pass.
 */
public record ContactLink(PeerAddress address, ReachPass pass)
{
    private static final String SEPARATOR = "?pass=";
    private static final int UUID_LENGTH = 16;

    /**
     * Parses a contact link.
     *
     * @param text The link.
     * @return The link.
     * @throws IllegalArgumentException If it is not a contact link.
     */
    public static ContactLink parse(String text)
    {
        int at = text == null ? -1 : text.indexOf(SEPARATOR);
        if(at <= 0)
        {
            throw new IllegalArgumentException("Not a contact link");
        }

        PeerAddress address;
        try
        {
            address = PeerAddress.parse(text.substring(0, at).toLowerCase(Locale.ROOT));
        }
        catch(SocialboxException e)
        {
            throw new IllegalArgumentException("Not a contact link", e);
        }

        byte[] value = Base64Url.decode(text.substring(at + SEPARATOR.length()));
        if(value == null || value.length != UUID_LENGTH + ReachPass.LENGTH || address.isHost())
        {
            throw new IllegalArgumentException("Not a contact link");
        }

        return new ContactLink(address, new ReachPass(Uuids.of(Arrays.copyOf(value, UUID_LENGTH)), ReachPassType.LINK,
                Arrays.copyOfRange(value, UUID_LENGTH, value.length), null));
    }

    /**
     * Returns whether a text is shaped like a contact link.
     *
     * @param text The text.
     * @return True if it parses.
     */
    public static boolean isContactLink(String text)
    {
        try
        {
            parse(text);
            return true;
        }
        catch(IllegalArgumentException e)
        {
            return false;
        }
    }

    @Override
    public String toString()
    {
        byte[] value = new byte[UUID_LENGTH + ReachPass.LENGTH];
        System.arraycopy(Uuids.bytes(this.pass.passUuid()), 0, value, 0, UUID_LENGTH);
        System.arraycopy(this.pass.token(), 0, value, UUID_LENGTH, ReachPass.LENGTH);
        return this.address + SEPARATOR + Base64Url.encode(value);
    }
}
