package net.nosial.socialbox.server.integration.support;

import net.nosial.socialbox.enums.FunctionSet;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface Servers
{
    /**
     * Returns the function sets every server the test uses runs. {@code servers}, {@code home} and {@code remote}
     * always do, {@code third} and {@code fourth} where enough servers do.
     */
    FunctionSet[] value() default {};

    /**
     * Returns the function sets {@code home} runs besides, where the test keeps its boards, chats or bots.
     */
    FunctionSet[] home() default {};

    /**
     * Returns whether {@code home} takes new private boards and group chats.
     */
    boolean privateSpaces() default false;

    /**
     * Returns whether anyone may register at {@code home}, for tests that go through the steps themselves.
     */
    boolean openRegistration() default false;
}
