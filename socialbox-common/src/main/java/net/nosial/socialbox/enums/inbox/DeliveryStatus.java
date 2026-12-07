package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The state of one delivery of a message to one recipient.
 */
public enum DeliveryStatus implements NamedEnumInterface
{
    /**
     * A state this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Waiting for (another attempt at) delivery to the recipient's server.
     */
    QUEUED,

    /**
     * Accepted by the recipient's server, which signed a receipt.
     */
    DELIVERED,

    /**
     * Refused for good, or not delivered within the delivery lifetime; the error says why.
     */
    FAILED
}
