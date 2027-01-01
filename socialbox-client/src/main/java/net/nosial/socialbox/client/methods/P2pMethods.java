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

package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.classes.P2pRules;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.P2pCryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.objects.p2p.P2pCallView;
import net.nosial.socialbox.client.objects.p2p.P2pParticipant;
import net.nosial.socialbox.client.objects.p2p.P2pReceived;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.enums.p2p.P2pSignalType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.p2p.IceServer;
import net.nosial.socialbox.objects.p2p.P2pCall;
import net.nosial.socialbox.objects.p2p.P2pCallSettings;
import net.nosial.socialbox.objects.p2p.P2pCapacity;
import net.nosial.socialbox.objects.p2p.P2pControl;
import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.objects.p2p.P2pPayload;
import net.nosial.socialbox.objects.p2p.P2pSignal;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class P2pMethods extends AbstractMethods
{
    private static final int MAX_SEEN = 16_384;

    private final Map<UUID, KeyExchangeKeyPair> callKeys = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicLong> seqs = new ConcurrentHashMap<>();
    private final Map<UUID, SocialboxClient> origins = new ConcurrentHashMap<>();
    private final Map<String, Boolean> seen = new LinkedHashMap<>(256, 0.75f, false)
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest)
        {
            return this.size() > MAX_SEEN;
        }
    };

    /**
     * Creates the p2p methods.
     *
     * @param client The client.
     */
    public P2pMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Returns the home server's STUN and TURN servers with fresh credentials, to hand to the WebRTC stack as its ICE
     * servers. A device uses only its own home server's.
     *
     * @return The servers.
     */
    public List<IceServer> iceServers()
    {
        // The home server's list is untrusted too
        return IceServer.usable(List.of(this.call(StandardMethod.P2P_GET_ICE_SERVERS, parameters(), IceServer[].class)), System.currentTimeMillis());
    }

    /**
     * Returns this device's call key of a call, made on first use. Directed signals to this device are sealed to it.
     *
     * @param callUuid The call.
     * @return The key pair.
     */
    public KeyExchangeKeyPair callKey(UUID callUuid)
    {
        return this.callKeys.computeIfAbsent(callUuid, ignored -> Cryptography.generateKeyExchangeKeyPair());
    }

    /**
     * Forgets a call that ended, its call key and its signal numbers, so nothing sealed to it opens again.
     *
     * @param callUuid The call.
     */
    public void endCall(UUID callUuid)
    {
        this.callKeys.remove(callUuid);
        this.seqs.remove(callUuid);
        SocialboxClient origin = this.origins.remove(callUuid);
        if(origin != null)
        {
            origin.release(callUuid);
        }
    }

    /**
     * Returns the update stream that carries a scope's signals for this device. A direct chat's are on the account's own
     * {@code p2p} stream, and a group call's on {@code p2p:<scope>} at the scope's origin.
     *
     * @param scope The scope.
     * @return The stream.
     */
    public static String stream(String scope)
    {
        return ChatMessage.isDirect(scope) ? UpdateStreams.P2P : UpdateStreams.P2P_CALL_PREFIX + scope;
    }

    /**
     * Rings the peer of a direct chat, and returns the new call. The peer's devices ring, and the first
     * one to accept answers with its call key, which this device then sends its offer to.
     *
     * @param chatUuid The chat.
     * @param media What the call offers, {@code data} alone for a data tunnel.
     * @return The call.
     */
    public UUID ring(UUID chatUuid, List<P2pMediaType> media)
    {
        UUID callUuid = UUID.randomUUID();
        this.signalDirect(chatUuid, callUuid, P2pSignalType.RING, new P2pPayload(media, this.callKey(callUuid).publicKey(), null, null, null, null,
                null, null, null, null, null, null));
        return callUuid;
    }

    /**
     * Answers a ring from this device.
     *
     * @param chatUuid The chat.
     * @param callUuid The call.
     * @param media What this device sends.
     */
    public void accept(UUID chatUuid, UUID callUuid, List<P2pMediaType> media)
    {
        this.signalDirect(chatUuid, callUuid, P2pSignalType.ACCEPT, new P2pPayload(media, this.callKey(callUuid).publicKey(), null, null, null, null,
                null, null, null, null, null, null));
    }

    /**
     * Sends a broadcast signal of a direct call to both accounts' devices, sealed under the chat's current key
     * ({@code decline}, {@code busy}, {@code cancel}, {@code hangup}, {@code media}).
     *
     * @param chatUuid The chat.
     * @param callUuid The call.
     * @param type The type.
     * @param payload What it carries.
     */
    public void signalDirect(UUID chatUuid, UUID callUuid, P2pSignalType type, P2pPayload payload)
    {
        DirectChat chat = this.client.chats().activeDirect(chatUuid);
        String scope = ChatMessage.direct(chatUuid);
        DirectChat.DirectKey key = chat.current();
        P2pSignal signal = this.sign(scope, callUuid, type, null, null, payload);
        this.send(this.client, scope, List.of(P2pCryptography.broadcast(key.key(), key.epoch(), signal)), null);
    }

    // Group calls

    /**
     * Joins a scope's group call, or starts one with settings when the scope has none. A scope that has
     * a call answers {@code P2P_CALL_ACTIVE} naming it, and this device joins that one instead.
     *
     * @param space The scope.
     * @param callUuid The call, a new one to start it.
     * @param media What this device sends.
     * @param capacity What this device sends and forwards.
     * @param settings The settings of a call this join starts, null to join one.
     */
    public void join(SpaceAddressInterface space, UUID callUuid, List<P2pMediaType> media, P2pCapacity capacity, P2pCallSettings settings)
    {
        SocialboxClient origin = this.originOf(space);
        UUID route = origin.getSessionUuid();
        if(route == null)
        {
            throw new SocialboxException(StandardError.SESSION_NOT_FOUND, "Not connected to the scope's origin");
        }

        origin.hold(callUuid);
        this.origins.put(callUuid, origin);
        this.signalGroup(space, callUuid, P2pSignalType.JOIN, new P2pPayload(media, this.callKey(callUuid).publicKey(), route, null, null, settings,
                null, capacity, null, null, null, null));
    }

    /**
     * Sends a broadcast signal of a group call ({@code heartbeat}, {@code leave}, {@code media}, {@code settings},
     * {@code control}).
     *
     * @param space The scope.
     * @param callUuid The call.
     * @param type The type.
     * @param payload What it carries.
     */
    public void signalGroup(SpaceAddressInterface space, UUID callUuid, P2pSignalType type, P2pPayload payload)
    {
        String scope = space.toString();
        P2pSignal signal = this.sign(scope, callUuid, type, null, null, payload);
        if(!space.isPrivate())
        {
            this.send(this.originOf(space), scope, List.of(P2pCryptography.clear(signal)), null);
            return;
        }

        PrivateSpaceSession<?> session = this.privateSession(space);
        SpaceSecrets current = session.current();
        byte[] key = SpaceCryptography.signalKey(space.spaceType(), session.getNonce(), current);
        this.send(session.getClient(), scope, List.of(P2pCryptography.broadcast(key, current.epoch(), signal)), this.proof(space, session));
    }

    /**
     * Sends a directed signal to one device of a call, sealed to its call key ({@code offer}, {@code answer},
     * {@code renegotiate}, {@code candidate}, {@code key}, {@code forward}).
     *
     * @param scope The call's scope.
     * @param callUuid The call.
     * @param type The type.
     * @param to The receiving account.
     * @param deviceKey The receiving device's session key.
     * @param callKey The receiving device's call key, from its checked ring, accept or join.
     * @param route The receiving session at a group call's origin, null in a direct chat.
     * @param payload What it carries.
     */
    public void sendDirected(String scope, UUID callUuid, P2pSignalType type, PeerAddress to, TypedKey deviceKey, TypedKey callKey, UUID route,
                             P2pPayload payload)
    {
        P2pSignal signal = this.sign(scope, callUuid, type, to, deviceKey, payload);
        P2pEnvelope envelope = P2pCryptography.directed(callKey, route, signal);
        if(ChatMessage.isDirect(scope))
        {
            this.client.chats().activeDirect(ChatMessage.parseDirect(scope));
            this.send(this.client, scope, List.of(envelope), null);
            return;
        }

        SpaceAddressInterface space = space(scope);
        if(space.isPrivate())
        {
            PrivateSpaceSession<?> session = this.privateSession(space);
            this.send(session.getClient(), scope, List.of(envelope), this.proof(space, session));
        }
        else
        {
            this.send(this.originOf(space), scope, List.of(envelope), null);
        }
    }

    /**
     * Returns a scope's current group call as this device checks it, or null when it has none. Joins, settings and
     * controls that are not signed by a session of their account, or that the scope's governance does not allow, are
     * left out, whatever the origin says.
     *
     * @param space The scope.
     * @return The call, null when there is none.
     */
    public P2pCallView getCall(SpaceAddressInterface space)
    {
        P2pCall call;
        if(space.isPrivate())
        {
            PrivateSpaceSession<?> session = this.privateSession(space);
            call = session.getClient().call(StandardMethod.P2P_GET_CALL, parameters("scope", space.toString(), "proof", session.proof(
                    StandardMethod.P2P_GET_CALL.getName(), SpaceCryptography.digestContainer(space.toString()), false)), P2pCall.class);
        }
        else
        {
            call = this.originOf(space).call(StandardMethod.P2P_GET_CALL, parameters("scope", space.toString()), P2pCall.class);
        }

        if(call == null || !space.toString().equals(call.scope()) || call.callUuid() == null)
        {
            return null;
        }

        SpaceStateInterface state = this.governance(space);
        // The newest settings the space's rules allow; only the oldest envelope, the join that started the call, may
        // carry settings without the settings permission
        P2pCallSettings settings = null;
        for(int i = 0; i < call.settings().size() && settings == null; i++)
        {
            P2pSignal settingsSignal = this.openGroupBroadcast(space, call.settings().get(i));
            boolean starting = i == call.settings().size() - 1 && settingsSignal != null && settingsSignal.type() == P2pSignalType.JOIN;
            if(settingsSignal != null && settingsSignal.callUuid().equals(call.callUuid()) && settingsSignal.payload().settings() != null &&
                    (starting || (settingsSignal.type() == P2pSignalType.SETTINGS && P2pRules.checkSettings(state, settingsSignal.from()) == null)))
            {
                settings = settingsSignal.payload().settings();
            }
        }

        Set<PeerAddress> muted = new HashSet<>();
        Map<PeerAddress, Integer> volumes = new HashMap<>();
        Map<PeerAddress, Long> removedAccounts = new HashMap<>();
        Map<TypedKey, Long> removedDevices = new HashMap<>();
        for(P2pEnvelope envelope : call.controls())
        {
            P2pSignal signal = this.openGroupBroadcast(space, envelope);
            if(signal == null || signal.type() != P2pSignalType.CONTROL || !signal.callUuid().equals(call.callUuid()) ||
                    P2pRules.checkControl(state, signal.from(), signal.payload().control()) != null)
            {
                continue;
            }

            P2pControl control = signal.payload().control();
            switch(control.type())
            {
                case MUTE -> muted.add(control.target());
                case UNMUTE -> muted.remove(control.target());
                case VOLUME -> volumes.put(control.target(), control.volume());
                case REMOVE ->
                {
                    if(control.targetKey() == null)
                    {
                        removedAccounts.merge(control.target(), signal.time(), Math::max);
                    }
                    else
                    {
                        removedDevices.merge(control.targetKey(), signal.time(), Math::max);
                    }
                }
                default ->
                {
                }
            }
        }

        List<P2pParticipant> participants = new ArrayList<>();
        Set<PeerAddress> removed = new HashSet<>();
        for(P2pEnvelope envelope : call.participants())
        {
            P2pSignal join = this.openGroupBroadcast(space, envelope);
            if(join == null || join.type() != P2pSignalType.JOIN || !join.callUuid().equals(call.callUuid()) || state.getBannedBy(join.from()) != null)
            {
                continue;
            }

            // A join from before its removal stays removed, and a later one is back in the call
            if(join.time() <= removedAccounts.getOrDefault(join.from(), Long.MIN_VALUE) || join.time() <= removedDevices.getOrDefault(join.signer(), Long.MIN_VALUE))
            {
                removed.add(join.from());
                continue;
            }

            participants.add(new P2pParticipant(join.from(), join.signer(), join.payload().callKey(), join.payload().sessionUuid(), join.payload().media(),
                    join.payload().capacity()));
        }

        return new P2pCallView(call.scope(), call.callUuid(), call.started(), settings, participants, muted, volumes, removed);
    }

    /**
     * Reads the signals waiting for this device in a scope's stream after a position. A group call's stream is followed
     * only while this device's session at the origin is in the call.
     *
     * @param scope The scope.
     * @param after The position.
     * @return The page.
     */
    public UpdatePage poll(String scope, long after)
    {
        if(ChatMessage.isDirect(scope))
        {
            return this.client.updates().poll(List.of(UpdateCursor.of(UpdateStreams.P2P, after)), null, null).streams().getFirst();
        }

        SpaceAddressInterface space = space(scope);
        if(!space.isPrivate())
        {
            return this.originOf(space).updates().poll(List.of(UpdateCursor.of(stream(scope), after)), null, null).streams().getFirst();
        }

        PrivateSpaceSession<?> session = this.privateSession(space);
        // The anonymous session joined the call with a proof, which is what lets it follow the call's stream
        return session.getClient().updates().poll(List.of(UpdateCursor.of(stream(scope), after)), null, null).streams().getFirst();
    }

    /**
     * Opens and checks the envelopes of a {@code p2p} or {@code p2p:<scope>} page, and returns the signals that hold.
     * An envelope is dropped when it does not open, when its signal names another scope, call, type or device, is not
     * signed by a session of its sender by the sender's account log, is not current, was seen before, or comes from
     * this very device. In a direct chat it is dropped too when its sender is neither account of the chat, or a peer
     * this account blocked.
     *
     * @param page The page.
     * @return The signals, in order.
     */
    public List<P2pReceived> open(UpdatePage page)
    {
        List<P2pReceived> received = new ArrayList<>();
        if(page == null || !(UpdateStreams.P2P.equals(page.stream()) || page.stream().startsWith(UpdateStreams.P2P_CALL_PREFIX)))
        {
            return received;
        }

        for(Object item : page.items())
        {
            P2pEnvelope envelope = item == null ? null : Codec.convert(item, P2pEnvelope.class);
            if(envelope == null)
            {
                continue;
            }

            P2pSignal signal = this.openEnvelope(page.stream(), envelope);
            if(signal != null)
            {
                received.add(new P2pReceived(envelope, signal));
            }
        }

        return received;
    }

    /**
     * Opens one envelope and checks its signal, null when it does not hold.
     */
    private P2pSignal openEnvelope(String stream, P2pEnvelope envelope)
    {
        try
        {
            P2pSignal signal;
            if(UpdateStreams.P2P.equals(stream))
            {
                UUID chatUuid = ChatMessage.parseDirect(envelope.scope());
                if(chatUuid == null)
                {
                    return null;
                }

                DirectChat chat = this.client.chats().activeDirect(chatUuid);
                signal = envelope.isDirected() ? this.openDirected(envelope) : this.openDirectBroadcast(chat, envelope);
                PeerAddress self = this.client.requireAddress();
                if(signal == null || !(signal.from().equals(self) || signal.from().equals(chat.peer())) ||
                        (envelope.sender() != null && !envelope.sender().equals(signal.from())) ||
                        (!signal.from().equals(self) && this.client.contacts().isBlocked(signal.from())))
                {
                    return null;
                }
            }
            else
            {
                SpaceAddressInterface space = space(stream.substring(UpdateStreams.P2P_CALL_PREFIX.length()));
                if(!space.toString().equals(envelope.scope()))
                {
                    return null;
                }

                signal = envelope.isDirected() ? this.openDirected(envelope) : this.openGroupBroadcast(space, envelope);
            }

            return signal != null && this.isFresh(signal) ? signal : null;
        }
        catch(CryptographyException | SocialboxException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Opens a directed envelope sealed to this device's call key and verifies that the contained signal is addressed to
     * this client and genuinely signed by its sender.
     *
     * @param envelope The directed envelope to open.
     * @return The opened signal, or null when the envelope is not for this device, the call key is unknown, the envelope
     *         cannot be opened, the signal is addressed to another account, or the signal is not genuine.
     */
    private P2pSignal openDirected(P2pEnvelope envelope)
    {
        SigningKeyPair session = this.client.getIdentityKeyPair();
        KeyExchangeKeyPair callKey = this.callKeys.get(envelope.callUuid());
        if(session == null || callKey == null || !session.publicKey().equals(envelope.toKey()))
        {
            return null;
        }

        P2pSignal signal = P2pCryptography.openDirected(callKey, envelope);
        return this.client.requireAddress().equals(signal.to()) && this.isGenuine(signal) ? signal : null;
    }

    /**
     * Attempts to open a direct broadcast envelope using the candidate keys associated
     * with the chat for the envelope epoch.
     *
     * @param chat the direct chat that provides candidate keys for the envelope epoch
     * @param envelope the encrypted P2P envelope to open
     * @return the decrypted signal if it can be opened and verified as genuine, or null otherwise
     */
    private P2pSignal openDirectBroadcast(DirectChat chat, P2pEnvelope envelope)
    {
        for(byte[] key : chat.candidates(envelope.epoch()))
        {
            P2pSignal signal;
            try
            {
                signal = P2pCryptography.openBroadcast(key, envelope);
            }
            catch(CryptographyException e)
            {
                continue;
            }

            return this.isGenuine(signal) ? signal : null;
        }

        return null;
    }

    /**
     * Opens a group broadcast envelope for the specified space and returns the contained signal if it can be validated.
     * The envelope is ignored when it is null, directed, scoped to a different space, encrypted for a private space without
     * matching secrets, cannot be decrypted, or does not contain a genuine signal.
     *
     * @param space the space whose broadcast scope and cryptographic context are used to open the envelope
     * @param envelope the broadcast envelope to open
     * @return the opened and genuine signal, or null if the envelope is not applicable, cannot be opened, or fails validation
     */
    private P2pSignal openGroupBroadcast(SpaceAddressInterface space, P2pEnvelope envelope)
    {
        if(envelope == null || envelope.isDirected() || !space.toString().equals(envelope.scope()))
        {
            return null;
        }

        try
        {
            P2pSignal signal;
            if(!space.isPrivate())
            {
                signal = P2pCryptography.openClear(envelope);
            }
            else
            {
                PrivateSpaceSession<?> session = this.privateSession(space);
                SpaceSecrets secrets = session.getSecrets().stream().filter(held -> held.epoch() == envelope.epoch()).findFirst().orElse(null);
                if(secrets == null)
                {
                    return null;
                }

                signal = P2pCryptography.openBroadcast(SpaceCryptography.signalKey(space.spaceType(), session.getNonce(), secrets), envelope);
            }

            return this.isGenuine(signal) ? signal : null;
        }
        catch(CryptographyException | TransportException e)
        {
            return null;
        }
    }

    /**
     * Determines whether the specified peer-to-peer signal is genuine by verifying its signature
     * and confirming that its signer is valid for the sender's session at the signal time.
     *
     * @param signal the peer-to-peer signal to validate
     * @return true if the signal has a valid signature and is signed by a valid session signer;
     *         false otherwise
     */
    private boolean isGenuine(P2pSignal signal)
    {
        return signal.verifySignature() && this.client.contacts().signedBySession(signal.from(), signal.signer(), signal.time(), true);
    }

    /**
     * Determines whether the specified peer-to-peer signal is fresh and has not
     * already been processed.
     *
     * @param signal the peer-to-peer signal to validate for freshness
     * @return true if the signal is fresh and newly recorded as seen; false if the
     *         signal is expired, from the future, self-signed, or already seen
     */
    private boolean isFresh(P2pSignal signal)
    {
        long now = System.currentTimeMillis();
        long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();
        SigningKeyPair session = this.client.getIdentityKeyPair();
        if(signal.time() > now + skew || signal.time() < now - ProtocolConstant.P2P_RING_TTL.getValue() - skew || (session != null && session.publicKey().equals(signal.signer())))
        {
            return false;
        }

        String key = Cryptography.hashHex(new LpWriter().key(signal.signer()).uuid(signal.callUuid())
                .integer(signal.seq()).toByteArray());
        synchronized(this.seen)
        {
            return this.seen.putIfAbsent(key, Boolean.TRUE) == null;
        }
    }

    /**
     * Creates and signs a peer-to-peer signal for the specified call using the current client's
     * identity key pair.
     *
     * @param scope the scope in which the signal is created
     * @param callUuid the unique identifier of the call associated with the signal
     * @param type the type of peer-to-peer signal to create
     * @param to the destination peer address
     * @param toKey the typed key of the destination peer
     * @param payload the payload to include in the signal
     * @return the signed peer-to-peer signal
     * @throws SocialboxException if the current client session does not have an identity key pair
     */
    private P2pSignal sign(String scope, UUID callUuid, P2pSignalType type, PeerAddress to, TypedKey toKey, P2pPayload payload)
    {
        SigningKeyPair session = this.client.getIdentityKeyPair();
        if(session == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "Only a session of the account signs call signals");
        }

        long seq = this.seqs.computeIfAbsent(callUuid, ignored -> new AtomicLong()).incrementAndGet();
        return P2pSignal.create(scope, callUuid, type, this.client.requireAddress(), to, toKey, seq, payload, session);
    }

    /**
     * Sends a P2P signal to the specified target client for the given scope, including the provided envelopes and space proof.
     *
     * @param target the client that will receive the P2P signal
     * @param scope the scope associated with the signal
     * @param envelopes the P2P envelopes to send
     * @param proof the space proof included with the signal
     */
    private void send(SocialboxClient target, String scope, List<P2pEnvelope> envelopes, SpaceProof proof)
    {
        target.call(StandardMethod.P2P_SIGNAL, parameters("scope", scope, "envelopes", envelopes, "proof", proof), Boolean.class);
    }

    /**
     * Creates a space proof for the specified space using the provided private space session.
     *
     * @param space the space address used to generate the proof digest
     * @param session the private space session used to request the proof
     * @return the generated space proof
     */
    private SpaceProof proof(SpaceAddressInterface space, PrivateSpaceSession<?> session)
    {
        return session.proof(StandardMethod.P2P_SIGNAL.getName(), SpaceCryptography.digestContainer(space.toString()), false);
    }

    /**
     * Resolves the Socialbox client associated with the origin of the specified space.
     *
     * @param space the space address used to determine whether to use a private session client or a domain client
     * @return the client for the private session when the space is private, or the client for the space domain otherwise
     */
    private SocialboxClient originOf(SpaceAddressInterface space)
    {
        if(space.isPrivate())
        {
            return this.privateSession(space).getClient();
        }

        return this.client.forDomain(space.domain());
    }

    /**
     * Creates a private space session for the specified space address.
     *
     * @param space the chat or board space address for which to create a private session
     * @return the private space session associated with the specified space address
     */
    private PrivateSpaceSession<?> privateSession(SpaceAddressInterface space)
    {
        return space instanceof ChatAddress chat ? this.client.chats().privateSessionOf(chat) : this.client.boards().privateSessionOf((BoardAddress) space);
    }

    /**
     * Resolves the governance state for the specified space.
     *
     * @param space the chat or board address whose governance state is to be resolved
     * @return the private governance state when the space is private, or the public state otherwise
     */
    private SpaceStateInterface governance(SpaceAddressInterface space)
    {
        if(space instanceof ChatAddress chat)
        {
            return chat.isPrivate() ? this.client.chats().privateGovernanceOf(chat) : this.client.chats().getState(chat);
        }

        BoardAddress board = (BoardAddress) space;
        return board.isPrivate() ? this.client.boards().privateGovernanceOf(board) : this.client.boards().getState(board);
    }

    /**
     * Parses the specified scope string as an address and returns it as a space address.
     *
     * @param scope the scope string to parse
     * @return the parsed space address
     * @throws IllegalArgumentException if the specified scope is not a space address
     */
    private static SpaceAddressInterface space(String scope)
    {
        if(!(AddressInterface.parse(scope) instanceof SpaceAddressInterface space))
        {
            throw new IllegalArgumentException("Not a group call's scope: " + scope);
        }

        return space;
    }
}
