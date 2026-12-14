package net.nosial.socialbox.server.annotations;

import net.nosial.socialbox.server.enums.RateLimitScope;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(RateLimits.class)
public @interface RateLimit
{
    /**
     * What the limit counts by.
     *
     * @return The scope.
     */
    RateLimitScope scope() default RateLimitScope.ACCOUNT;

    /**
     * How many calls the budget holds.
     *
     * @return The number of calls.
     */
    int permits();

    /**
     * How long it takes to refill the whole budget, in seconds.
     *
     * @return The refill period.
     */
    int seconds();
}
