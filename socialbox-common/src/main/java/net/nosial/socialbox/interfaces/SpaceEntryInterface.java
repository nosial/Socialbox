package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;

public interface SpaceEntryInterface extends SignedInterface
{
    /**
     * Returns the entry's type, an enum constant whose name is shared by every type of space for membership entries
     * ({@code CREATE}, {@code ROLE}, {@code INVITE}, ...).
     *
     * @return The type.
     */
    Enum<?> type();

    /**
     * Returns the account that wrote the entry.
     *
     * @return The actor.
     */
    PeerAddress actor();

    /**
     * Returns the account the entry acts on.
     *
     * @return The target, may be null.
     */
    PeerAddress target();

    /**
     * Returns the role the entry names.
     *
     * @return The role, may be null.
     */
    SpaceRole role();

    /**
     * Returns the settings the entry sets.
     *
     * @return The settings, may be null.
     */
    SpaceSettingsInterface settings();

    /**
     * Returns when the entry was written (ms).
     *
     * @return The time.
     */
    long time();
}
