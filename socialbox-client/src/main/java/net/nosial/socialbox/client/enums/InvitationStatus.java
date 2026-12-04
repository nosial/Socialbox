package net.nosial.socialbox.client.enums;

public enum InvitationStatus
{
    /**
     * Not answered yet, so it can be accepted or declined.
     */
    PENDING,

    /**
     * Accepted. The account joined.
     */
    ACCEPTED,

    /**
     * Declined.
     */
    DECLINED,

    /**
     * No longer open, because the space withdrew it or the account was removed or banned since.
     */
    WITHDRAWN;

    /**
     * Returns whether the invitation can still be answered.
     *
     * @return True while pending.
     */
    public boolean isOpen()
    {
        return this == PENDING;
    }
}
