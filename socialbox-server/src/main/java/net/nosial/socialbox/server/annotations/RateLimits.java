package net.nosial.socialbox.server.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface RateLimits
{
    /**
     * The limits.
     *
     * @return The limits.
     */
    RateLimit[] value();
}
