package net.nosial.socialbox.server.annotations;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface RpcMethod
{
    /**
     * The standard method implemented.
     *
     * @return The method.
     */
    StandardMethod value();

    /**
     * Whether sessions of other domains (remote peers and hosts) may call the method. Only applies to methods that
     * require authentication; the others are open to every session.
     *
     * @return True if sessions of other domains may call it.
     */
    boolean external() default false;

    /**
     * Whether only host sessions of other servers ({@code host@domain}) may call the method, such as a delivery
     * between servers. Implies {@link #external()}; local accounts and remote peers are refused.
     *
     * @return True if only host sessions may call it.
     */
    boolean hostOnly() default false;

    /**
     * Whether the server's operator ({@code host@domain} of this server's own domain) may call the method. The operator
     * has no account, so it otherwise calls only the methods open to every session and management.
     *
     * @return True if the operator may call it.
     */
    boolean operator() default false;

    /**
     * The transports the method is available on. Methods that push data or stream are limited to TCP and WebSocket.
     *
     * @return The transports.
     */
    TransportType[] transports() default {TransportType.TCP, TransportType.WEBSOCKET, TransportType.HTTP, TransportType.HTTP3};

    /**
     * Whether the session must have completed its challenges.
     *
     * @return True if authentication is required.
     */
    boolean requireAuthentication() default true;

    /**
     * Flags that allow calling the method before the session is authenticated.
     *
     * @return The flags.
     */
    SessionFlag[] allowedFlags() default {};

    /**
     * The function sets the method acts on besides its own. It is available only when at least one of them is
     * enabled, so a management method for boards is unknown on a server that runs no boards.
     *
     * @return The function sets, empty when the method needs only its own.
     */
    FunctionSet[] requires() default {};

    /**
     * The permission a management method needs. Without one every administrator may call it.
     *
     * @return The permission, {@link ManagementPermission#UNKNOWN} for none.
     */
    ManagementPermission permission() default ManagementPermission.UNKNOWN;
}
