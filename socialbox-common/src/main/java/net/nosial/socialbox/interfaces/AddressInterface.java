package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;

public interface AddressInterface
{
    /**
     * Returns the domain the address lives in.
     *
     * @return The domain.
     */
    String domain();

    /**
     * Parses an address.
     *
     * @param value The address.
     * @return The address.
     * @throws SocialboxException With INVALID_ADDRESS if the value is no valid address.
     */
    static AddressInterface parse(String value)
    {
        if(value == null || value.isEmpty())
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "The address is empty");
        }

        return switch(value.charAt(0))
        {
            case BoardAddress.PREFIX -> BoardAddress.parse(value);
            case ChatAddress.PREFIX -> ChatAddress.parse(value);
            default -> PeerAddress.parse(value);
        };
    }

    /**
     * Parses an address of any kind, or returns null if it is none.
     *
     * @param value The address.
     * @return The address, or null if malformed.
     */
    static AddressInterface tryParse(String value)
    {
        try
        {
            return parse(value);
        }
        catch(SocialboxException e)
        {
            return null;
        }
    }
}
