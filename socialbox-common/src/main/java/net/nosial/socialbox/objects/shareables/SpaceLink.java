package net.nosial.socialbox.objects.shareables;

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;

/**
 * A board or group chat offered to the recipient (section 2.6). It carries no keys: a public space is joined at its
 * origin with the recipient's own session, and a private one is asked for (its members invite). What clients show of
 * it comes from its origin; {@code title} is only a placeholder until then.
 *
 * @param address The space ({@code !name@domain} or {@code #name@domain}).
 * @param title The sharer's name for it, null if none.
 */
public record SpaceLink(String address, String title)
{
    public static final int MAX_TITLE = 500;

    /**
     * Returns the space.
     *
     * @return The address, null if it is no space.
     */
    public SpaceAddressInterface space()
    {
        try
        {
            return AddressInterface.parse(this.address) instanceof SpaceAddressInterface space ? space : null;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Returns whether the space is private (end-to-end encrypted, joined only by invitation).
     *
     * @return True if private.
     */
    public boolean isPrivate()
    {
        return switch(this.space())
        {
            case BoardAddress board -> board.isPrivate();
            case ChatAddress chat -> chat.isPrivate();
            case null, default -> false;
        };
    }

    /**
     * Returns whether the link has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.space() != null && (this.title == null || this.title.length() <= MAX_TITLE);
    }
}
