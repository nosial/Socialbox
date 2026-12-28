/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.CodedEnumInterface;

public enum StandardError implements CodedEnumInterface
{
    /**
     * Fallback for codes this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN(-1),

    /**
     * An unexpected error occurred on the server.
     */
    INTERNAL_SERVER_ERROR(-100),

    /**
     * The request was malformed.
     */
    BAD_REQUEST(-102),

    /**
     * The caller is not allowed to perform the operation.
     */
    FORBIDDEN(-103),

    /**
     * The caller is not authorized to perform the operation.
     */
    UNAUTHORIZED(-104),

    /**
     * The requested resource was not found.
     */
    NOT_FOUND(-105),

    /**
     * A remote domain or peer could not be resolved.
     */
    RESOLUTION_FAILED(-106),

    /**
     * The operation conflicts with existing state.
     */
    CONFLICT(-107),

    /**
     * The resource or token has expired.
     */
    EXPIRED(-108),

    /**
     * A cryptographic operation failed.
     */
    CRYPTOGRAPHIC_ERROR(-109),

    /**
     * The caller is sending too many requests.
     */
    RATE_LIMITED(-110),

    /**
     * A configured limit was exceeded.
     */
    LIMIT_EXCEEDED(-111),

    /**
     * A quota of the account or space is used up (storage, items, owned spaces); {@code data} may carry
     * {@code limit} and {@code value}.
     */
    QUOTA_EXCEEDED(-112),

    /**
     * The name (username, board or chat name) is already taken.
     */
    NAME_TAKEN(-113),

    /**
     * The function set or the space does not have this feature enabled.
     */
    FEATURE_DISABLED(-114),

    /**
     * An access proof (space capability, membership proof) is missing, stale or does not verify.
     */
    ACCESS_INVALID(-115),

    /**
     * A board's or chat's governance log entry is invalid or does not replay.
     */
    SPACE_LOG_INVALID(-116),

    /**
     * The server withheld the board or chat (management function set). Its log stays, its content is gone.
     */
    SPACE_WITHHELD(-118),

    /**
     * An image cannot be a display picture; {@code data.reason} names the rule it breaks.
     */
    PICTURE_INVALID(-119),

    /**
     * The requested method does not exist.
     */
    RPC_METHOD_NOT_FOUND(-120),

    /**
     * The parameters of the request are missing or invalid.
     */
    RPC_INVALID_ARGUMENTS(-121),

    /**
     * The method exists but is not available on the transport the request arrived on.
     */
    METHOD_NOT_SUPPORTED_ON_TRANSPORT(-122),

    /**
     * A signature did not verify.
     */
    INVALID_SIGNATURE(-117),

    /**
     * The method is not allowed for this session.
     */
    METHOD_NOT_ALLOWED(-3001),

    /**
     * The session is already authenticated.
     */
    ALREADY_AUTHENTICATED(-3002),

    /**
     * The session must complete its pending challenges first.
     */
    AUTHENTICATION_REQUIRED(-3003),

    /**
     * Registration is disabled on this server.
     */
    REGISTRATION_DISABLED(-3004),

    /**
     * The answer to a challenge was incorrect.
     */
    INCORRECT_ANSWER(-3005),

    /**
     * The challenge type is not supported by this server.
     */
    UNSUPPORTED_CHALLENGE(-3006),

    /**
     * An account log entry is malformed, not signed by the account key or does not follow the log.
     */
    ACCOUNT_LOG_INVALID(-4000),

    /**
     * The session's signing key is revoked, expired or not in the account log.
     */
    SESSION_NOT_ACTIVE(-4001),

    /**
     * A standing statement is invalid, expired or not ACTIVE.
     */
    STANDING_INVALID(-4002),

    /**
     * The account reached its maximum number of sessions.
     */
    SESSION_LIMIT_REACHED(-4003),

    /**
     * The peer does not exist.
     */
    PEER_NOT_FOUND(-5000),

    /**
     * The address is malformed.
     */
    INVALID_ADDRESS(-5001),

    /**
     * The username is reserved.
     */
    USERNAME_RESERVED(-5003),

    /**
     * The peer has not completed its registration.
     */
    NOT_REGISTERED(-5004),

    /**
     * A sync write expected a revision that is not the stored one; {@code data.current} lists the current revisions.
     */
    SYNC_CONFLICT(-6000),

    /**
     * The file's upload is not complete.
     */
    FILE_NOT_COMPLETE(-10001),

    /**
     * The file is complete and can no longer change.
     */
    FILE_IMMUTABLE(-10002),

    /**
     * The transfer ticket is unknown, expired or no longer allowed.
     */
    TRANSFER_INVALID(-10003),

    /**
     * A chunk does not have the size its position in the file requires.
     */
    CHUNK_INVALID(-10004),

    /**
     * The recipient does not exist or cannot receive mail.
     */
    RECIPIENT_NOT_FOUND(-20001),

    /**
     * The recipient's server refused the delivery for good.
     */
    RECIPIENT_REJECTED(-20002),

    /**
     * The delivery could not be completed within the delivery lifetime.
     */
    DELIVERY_EXPIRED(-20003),

    /**
     * The chat's slow mode allows no message from this account yet.
     */
    CHAT_SLOW_MODE(-40007),

    /**
     * The recipient's server holds no direct chat between these accounts yet (the recipient has not registered it).
     */
    CHAT_NOT_READY(-40009),

    /**
     * The proxy refuses the target, not a Socialbox server it may reach (its own domain, a private address, or one
     * it cannot resolve).
     */
    PROXY_REFUSED(-50000),

    /**
     * The proxy ticket is unknown, expired or no longer the session's.
     */
    PROXY_TICKET_INVALID(-50001),

    /**
     * The account owns as many bots as the server allows.
     */
    BOT_LIMIT_REACHED(-60001),

    // -60002 stays unassigned: it was BOTS_DISABLED, now the bots function set being off (RPC_METHOD_NOT_FOUND)

    /**
     * The bot lacks the feature the call needs, or this server does not serve other servers' bots.
     */
    BOT_REFUSED(-60003),

    /**
     * The scope already has a group call. {@code data.call_uuid} names it, and the device joins it instead.
     */
    P2P_CALL_ACTIVE(-90000),

    /**
     * The group call holds as many devices as {@code p2p_max_participants} allows.
     */
    P2P_CALL_FULL(-90001),

    /**
     * The scope has no group call, or the call named is not its current one.
     */
    P2P_CALL_NOT_FOUND(-90002),

    /**
     * The server is temporarily unavailable.
     */
    SERVER_UNAVAILABLE(-1000),

    /**
     * The RPC request could not be parsed.
     */
    RPC_BAD_REQUEST(-1001),

    /**
     * The server does not offer the transport the client connected with; the client should use another one. Servers
     * answer in the protocol of the disabled transport, so every client recognizes this error.
     */
    TRANSPORT_DISABLED(-1002),

    /**
     * The protocol version is not supported.
     */
    UNSUPPORTED_VERSION(-1003),

    /**
     * An algorithm is not supported or does not match what the server requires.
     */
    UNSUPPORTED_ALGORITHM(-1004),

    /**
     * The handshake failed.
     */
    HANDSHAKE_FAILED(-1005),

    /**
     * The envelope was already received or is outside the replay window.
     */
    REPLAY_DETECTED(-1006),

    /**
     * The session does not exist.
     */
    SESSION_NOT_FOUND(-1007),

    /**
     * The session has expired or was closed.
     */
    SESSION_EXPIRED(-1008),

    /**
     * The hello was addressed to a different domain.
     */
    WRONG_DOMAIN(-1009),

    /**
     * The request (or one frame) is larger than the server takes.
     */
    REQUEST_TOO_LARGE(-1010),

    /**
     * The connection or network sends more than the server takes (handshakes, connections, requests in flight);
     * {@code Retry-After} / {@code data.retry_after} says when to try again.
     */
    TOO_MANY_REQUESTS(-1011),

    /**
     * The request's time is too far from the server's clock.
     */
    CLOCK_SKEW(-1012),

    /**
     * The server refused to establish the session; {@code data.reason} names the standard error that explains why
     * (for example {@code NAME_TAKEN} or {@code REGISTRATION_DISABLED}).
     */
    HANDSHAKE_REFUSED(-1013),

    /**
     * The server failed unexpectedly before it could answer any call.
     */
    SERVER_ERROR(-1014);

    private final int code;
    StandardError(int code)
    {
        this.code = code;
    }

    /**
     * Returns the numeric error code.
     *
     * @return The error code.
     */
    @Override
    public int getCode()
    {
        return this.code;
    }

    /**
     * Returns whether this is a transport error (-1000 to -1999): the request as a whole failed, before or outside the
     * sealed response. Transport errors arrive as {@code TransportException} and are the only codes with an HTTP
     * status; every other code answers one call and arrives as {@code RpcException}, while the other calls of the batch
     * still succeed.
     *
     * @return True for transport errors.
     */
    public boolean isTransport()
    {
        return this.code <= -1000 && this.code >= -1999;
    }

    /**
     * Whether and how a failed request may be sent again. Every client, bot and server worker decides retries from
     * this one table, so a transient failure is never treated as final and a final one is never
     * retried forever.
     */
    public enum Retry
    {
        /**
         * Final: sending the same request again fails the same way.
         */
        NEVER,

        /**
         * Retry the same request after {@code retry_after} seconds (the server is busy or the caller is over a
         * budget).
         */
        AFTER,

        /**
         * Transient: retry the same request with backoff; when the session is gone, establish a new one first.
         */
        SAFE
    }

    /**
     * Returns whether and how a request that failed with this error may be sent again. Retries must send the same
     * request (the same identifiers), so a request that did run is recognized and not applied twice.
     *
     * @return The retry class.
     */
    public Retry retry()
    {
        return switch(this)
        {
            case RATE_LIMITED,
                 TOO_MANY_REQUESTS,
                 SERVER_UNAVAILABLE,
                 CHAT_SLOW_MODE -> Retry.AFTER;
            case INTERNAL_SERVER_ERROR,
                 SERVER_ERROR,
                 RESOLUTION_FAILED,
                 SESSION_NOT_FOUND,
                 SESSION_EXPIRED,
                 REPLAY_DETECTED,
                 CHAT_NOT_READY -> Retry.SAFE;
            default -> Retry.NEVER;
        };
    }

    /**
     * Returns the HTTP status of a transport error, sent with the {@code Socialbox-Error} header carrying the code. RPC
     * errors have none: they always travel inside a {@code 200} answer.
     *
     * @return The HTTP status.
     * @throws IllegalStateException For an RPC error.
     */
    public int getHttpStatus()
    {
        return switch(this)
        {
            case RPC_BAD_REQUEST,
                 UNSUPPORTED_VERSION,
                 UNSUPPORTED_ALGORITHM,
                 HANDSHAKE_FAILED,
                 REPLAY_DETECTED,
                 WRONG_DOMAIN,
                 CLOCK_SKEW -> 400;
            case SESSION_NOT_FOUND,
                 SESSION_EXPIRED -> 401;
            case HANDSHAKE_REFUSED -> 403;
            case TRANSPORT_DISABLED -> 404;
            case REQUEST_TOO_LARGE -> 413;
            case TOO_MANY_REQUESTS -> 429;
            case SERVER_ERROR -> 500;
            case SERVER_UNAVAILABLE -> 503;
            default -> throw new IllegalStateException(this + " is an RPC error and has no HTTP status");
        };
    }

    /**
     * Returns the transport error an HTTP status stands for when an answer carries no transport code (an intermediary,
     * or a server's front end, answered): the reverse of {@link #getHttpStatus()}, with anything unknown meaning the
     * server is unavailable.
     *
     * @param status The HTTP status.
     * @return The transport error.
     */
    public static StandardError fromHttpStatus(int status)
    {
        return switch(status)
        {
            case 400 -> RPC_BAD_REQUEST;
            case 401 -> SESSION_NOT_FOUND;
            case 403 -> HANDSHAKE_REFUSED;
            case 404 -> TRANSPORT_DISABLED;
            case 413 -> REQUEST_TOO_LARGE;
            case 429 -> TOO_MANY_REQUESTS;
            case 500 -> SERVER_ERROR;
            default -> SERVER_UNAVAILABLE;
        };
    }

    /**
     * Returns the HTTP status the data plane answers an RPC error with; its answers
     * carry the error's own code in the {@code Socialbox-Error} header, so the status only helps intermediaries.
     *
     * @return The HTTP status.
     */
    public int getDataPlaneStatus()
    {
        return switch(this)
        {
            case TRANSFER_INVALID,
                 NOT_FOUND,
                 ACCESS_INVALID,
                 PROXY_TICKET_INVALID -> 404;
            case FORBIDDEN,
                 UNAUTHORIZED,
                 SPACE_WITHHELD,
                 PROXY_REFUSED -> 403;
            case FILE_NOT_COMPLETE,
                 FILE_IMMUTABLE,
                 CONFLICT -> 409;
            case LIMIT_EXCEEDED,
                 QUOTA_EXCEEDED -> 413;
            case RATE_LIMITED -> 429;
            case INTERNAL_SERVER_ERROR,
                 UNKNOWN -> 500;
            default -> this.isTransport() ? this.getHttpStatus() : 400;
        };
    }
}
