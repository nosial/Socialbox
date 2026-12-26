package net.nosial.socialbox.server.enums;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import java.util.Locale;

public enum InvitationPolicy
{
    /**
     * Nobody but the operator.
     */
    OPERATOR,

    /**
     * The server's administrators.
     */
    ADMINISTRATORS,

    /**
     * Every account but bots.
     */
    EVERYONE;

    /**
     * Reads a policy.
     *
     * @param value The configured value. {@code off}, which YAML reads bare as false, still means the operator alone.
     * @return The policy.
     * @throws IllegalArgumentException If it names no policy.
     */
    public static InvitationPolicy parse(String value)
    {
        return value.equalsIgnoreCase("false") || value.equalsIgnoreCase("off") ? OPERATOR : valueOf(value.toUpperCase(Locale.ROOT));
    }

    /**
     * Returns the policy's name in the configuration and on the wire.
     *
     * @return The name.
     */
    public String getName()
    {
        return this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the policy of a name an administrator sent.
     *
     * @param name The name, null for none.
     * @return The policy, null for no name.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it names no policy.
     */
    public static InvitationPolicy of(String name)
    {
        for(InvitationPolicy policy : values())
        {
            if(policy.getName().equals(name))
            {
                return policy;
            }
        }

        if(name != null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Invitations are created by the operator, administrators or everyone");
        }

        return null;
    }
}
