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

package net.nosial.socialbox.server.classes.protocol;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.classes.Uuids;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.protocol.Transcript;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.SessionKeys;
import net.nosial.socialbox.objects.server.ServerHello;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.objects.PendingHandshake;

import java.net.InetAddress;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class HandshakeManager
{
    private static final Cache<UUID, PendingHandshake> PENDING = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMillis(Configuration.getLimitsConfiguration().get(ProtocolConstant.HANDSHAKE_TIMEOUT)))
            .maximumSize(100_000)
            .build();

    /**
     * Answers a client hello. Every hello costs the server a key agreement and a signature, so each network address
     * may only start a limited number of handshakes per minute.
     *
     * @param hello The client hello.
     * @param remote The client's network address, null if unknown.
     * @return The server hello.
     * @throws SocialboxException If the hello is unacceptable.
     */
    public static ServerHello hello(ClientHello hello, InetAddress remote)
    {
        RateLimiter.acquireNetwork("handshake", remote, Configuration.getRateLimitsConfiguration().handshakesPerMinute(), 60);
        if(hello == null || !Protocol.isCompatible(hello.version()))
        {
            throw new SocialboxException(StandardError.UNSUPPORTED_VERSION, "Unsupported protocol version", Map.of("versions", List.of(Protocol.VERSION)));
        }

        if(hello.crypto() == null || !ServerIdentity.getCrypto().equals(hello.crypto()))
        {
            throw new SocialboxException(StandardError.UNSUPPORTED_ALGORITHM, "The algorithms differ from what this server requires",
                    Map.of("required", ServerIdentity.getCrypto()));
        }

        if(!ServerIdentity.getDomain().equals(hello.serverDomain()))
        {
            throw new SocialboxException(StandardError.WRONG_DOMAIN, String.format("This server serves %s", ServerIdentity.getDomain()));
        }

        if(hello.ephemeralKey() == null || !hello.ephemeralKey().isAlgorithm(Algorithm.X25519_MLKEM768))
        {
            throw new SocialboxException(StandardError.HANDSHAKE_FAILED, "The ephemeral key has the wrong type");
        }

        UUID sessionUuid = Uuids.generate();
        Cryptography.Encapsulation encapsulation = Cryptography.encapsulate(hello.ephemeralKey());
        ServerHello unsigned = new ServerHello(Protocol.VERSION, sessionUuid, encapsulation.ciphertext(), ServerIdentity.getHostKeyPair().publicKey(), new byte[0]);
        byte[] transcript = Transcript.compute(hello, unsigned);
        SessionKeys keys = SessionKeys.derive(transcript, encapsulation.secret());
        PENDING.put(sessionUuid, new PendingHandshake(sessionUuid, transcript, keys, remote, null));

        return new ServerHello(Protocol.VERSION, sessionUuid, encapsulation.ciphertext(), ServerIdentity.getHostKeyPair().publicKey(),
                ServerIdentity.getHostKeyPair().sign(Transcript.serverSignatureInput(transcript)));
    }

    /**
     * Checks what a finish claims and the signature that proves it. Everything it says about the account is checked when
     * the session is established.
     *
     * @param handshake The handshake with its finish.
     * @throws SocialboxException If the finish is malformed or not signed by the identity key.
     */
    public static void verify(PendingHandshake handshake)
    {
        ClientFinish finish = handshake.finish();
        if(finish.clientName() == null || finish.clientName().length() > 64 || finish.clientVersion() == null || finish.clientVersion().length() > 32)
        {
            throw new SocialboxException(StandardError.HANDSHAKE_FAILED, "Invalid client name or version");
        }

        if(finish.identityKey() == null && finish.identifyAs() == null)
        {
            if(finish.renews() != null)
            {
                throw new SocialboxException(StandardError.HANDSHAKE_FAILED, "An anonymous session is opened anew, never renewed");
            }

            return;
        }

        if(finish.identityKey() == null || finish.identifyAs() == null || !finish.identityKey().isAlgorithm(Algorithm.ML_DSA_65))
        {
            throw new SocialboxException(StandardError.HANDSHAKE_FAILED, "Identified sessions require an ml-dsa-65 identity key");
        }

        if(finish.signature() == null || !Cryptography.verify(finish.identityKey(), Transcript.finishSignatureInput(handshake.transcript(), finish), finish.signature()))
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The finish is not signed by the identity key");
        }
    }

    /**
     * Returns a pending handshake without consuming it. A finish only consumes it with {@link #complete} once it has
     * been opened, so a forged finish (the session identifier travels in the clear) cannot discard
     * someone else's handshake.
     *
     * @param sessionUuid The session identifier.
     * @return The pending handshake, or null if unknown or expired.
     */
    public static PendingHandshake get(UUID sessionUuid)
    {
        return PENDING.getIfPresent(sessionUuid);
    }

    /**
     * Consumes a pending handshake whose finish was opened; a handshake can only be finished once.
     *
     * @param handshake The handshake.
     * @return True if this call consumed it, false if another finish did first.
     */
    public static boolean complete(PendingHandshake handshake)
    {
        return PENDING.asMap().remove(handshake.sessionUuid(), handshake);
    }
}
