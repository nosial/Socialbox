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

package net.nosial.socialbox.server.classes.transport;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Errors
{
    private static final Logger log = LoggerFactory.getLogger(Errors.class);

    /**
     * Returns the transport error for a failure of the request as a whole.
     *
     * @param error The failure.
     * @return The transport error.
     */
    public static TransportException transport(Throwable error)
    {
        return switch(error)
        {
            case TransportException transport -> transport;
            case SocialboxException e when e.getError().isTransport() -> new TransportException(e.getError(), e.getMessage(), e.getData(), e, 0, null, null);
            case SocialboxException e -> switch(e.getError())
            {
                case LIMIT_EXCEEDED, QUOTA_EXCEEDED -> new TransportException(StandardError.REQUEST_TOO_LARGE, e.getMessage(), e.getData(), e, 0, null, null);
                case RATE_LIMITED -> new TransportException(StandardError.TOO_MANY_REQUESTS, e.getMessage(), e.getData(), e, 0, e.getRetryAfter(), null);
                case NOT_FOUND, RPC_METHOD_NOT_FOUND, METHOD_NOT_SUPPORTED_ON_TRANSPORT ->
                        new TransportException(StandardError.TRANSPORT_DISABLED, e.getMessage(), e.getData(), e, 0, null, null);
                case EXPIRED -> new TransportException(StandardError.CLOCK_SKEW, e.getMessage(), e.getData(), e, 0, null, null);
                case BAD_REQUEST, RPC_INVALID_ARGUMENTS, CRYPTOGRAPHIC_ERROR, INVALID_SIGNATURE ->
                        new TransportException(StandardError.RPC_BAD_REQUEST, e.getMessage(), e.getData(), e, 0, null, null);
                case INTERNAL_SERVER_ERROR, UNKNOWN ->
                {
                    log.error("A request failed inside the server", e);
                    yield new TransportException(StandardError.SERVER_ERROR, "Internal server error", null, e, 0, null, null);
                }
                default -> new TransportException(StandardError.HANDSHAKE_REFUSED, e.getMessage(), reason(e), e, 0, null, null);
            };
            case CryptographyException e -> new TransportException(StandardError.RPC_BAD_REQUEST, e.getMessage(), null, e, 0, null, null);
            case VerificationException e -> new TransportException(StandardError.RPC_BAD_REQUEST, e.getMessage(), null, e, 0, null, null);
            case IllegalArgumentException e -> new TransportException(StandardError.RPC_BAD_REQUEST, e.getMessage(), null, e, 0, null, null);
            default -> new TransportException(StandardError.SERVER_ERROR, "Internal server error", null, error, 0, null, null);
        };
    }

    /**
     * Returns the standard error that answers one call.
     *
     * @param error The failure.
     * @return The error; never a transport error.
     */
    public static SocialboxException rpc(Throwable error)
    {
        return switch(error)
        {
            case SocialboxException e when !e.getError().isTransport() -> e;
            case SocialboxException e -> new SocialboxException(switch(e.getError())
            {
                case SERVER_UNAVAILABLE -> StandardError.RESOLUTION_FAILED;
                case REQUEST_TOO_LARGE -> StandardError.LIMIT_EXCEEDED;
                case TOO_MANY_REQUESTS -> StandardError.RATE_LIMITED;
                case SERVER_ERROR -> StandardError.INTERNAL_SERVER_ERROR;
                default -> StandardError.BAD_REQUEST;
            }, e.getMessage(), e.getData(), e);
            case CryptographyException e -> new SocialboxException(StandardError.CRYPTOGRAPHIC_ERROR, e.getMessage(), null, e);
            case VerificationException e -> new SocialboxException(switch(e.getReason())
            {
                case LOG_INVALID, LOG_FORKED -> StandardError.ACCOUNT_LOG_INVALID;
                case SPACE_LOG_INVALID -> StandardError.SPACE_LOG_INVALID;
                case BAD_SIGNATURE, NOT_GENUINE -> StandardError.INVALID_SIGNATURE;
                case STANDING_INVALID -> StandardError.STANDING_INVALID;
                default -> StandardError.BAD_REQUEST;
            }, e.getMessage(), null, e);
            case IllegalArgumentException e -> new SocialboxException(StandardError.BAD_REQUEST, e.getMessage(), null, e);
            default -> new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Internal server error", null, error);
        };
    }

    /**
     * Returns the data of a refused handshake, with the error's own code as its {@code reason}.
     *
     * @param e The error.
     * @return The data.
     */
    private static Object reason(SocialboxException e)
    {
        Map<String, Object> data = new LinkedHashMap<>();
        if(e.getData() instanceof Map<?, ?> map)
        {
            map.forEach((key, value) -> data.put(String.valueOf(key), value));
        }

        data.put("reason", e.getError().getCode());
        return data;
    }
}
