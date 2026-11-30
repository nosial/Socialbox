package net.nosial.socialbox.interfaces;

public interface LimitInterface extends NamedEnumInterface
{
    /**
     * Returns the smallest value allowed.
     *
     * @return The minimum.
     */
    long getMinimum();

    /**
     * Returns the largest value allowed.
     *
     * @return The maximum.
     */
    long getMaximum();

    /**
     * Returns the value used when none is configured or advertised.
     *
     * @return The default.
     */
    long getDefault();

    /**
     * Returns whether a value is within the bounds.
     *
     * @param value The value.
     * @return True if allowed.
     */
    default boolean isWithinBounds(long value)
    {
        return value >= this.getMinimum() && value <= this.getMaximum();
    }

    /**
     * Clamps a value into the bounds.
     *
     * @param value The value.
     * @return The clamped value.
     */
    default long clamp(long value)
    {
        return Math.clamp(value, this.getMinimum(), this.getMaximum());
    }
}
