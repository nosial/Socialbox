package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.enums.p2p.P2pSignalType;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;
import java.util.UUID;

/**
 * What a signal carries. Each signal type uses its own members and leaves the others empty.
 *
 * @param media The media a device offers or sends ({@code ring}, {@code accept}, {@code join}).
 * @param callKey The device's key encapsulation key for this call, which directed signals are sealed to.
 * @param sessionUuid The device's session at a group call's origin, which routes its directed signals ({@code join}).
 * @param sdp A WebRTC session description ({@code offer}, {@code answer}, {@code renegotiate}).
 * @param candidates ICE candidates ({@code candidate}), none to end them.
 * @param settings A group call's settings ({@code join} that starts a call, {@code settings}).
 * @param control A moderator's action ({@code control}).
 * @param capacity What the device sends and forwards ({@code join}).
 * @param state The device's own media ({@code media}).
 * @param sframeKey The sender's SFrame key ({@code key}).
 * @param forward A forwarding step ({@code forward}).
 * @param reason Why a call or ring ended, as the user wrote or the client chose.
 */
public record P2pPayload(List<P2pMediaType> media, TypedKey callKey, UUID sessionUuid, String sdp, List<String> candidates,
                         P2pCallSettings settings, P2pControl control, P2pCapacity capacity, P2pMediaState state,
                         P2pSframeKey sframeKey, P2pForward forward, String reason)
{
    public static final int MAX_MEDIA = 8;
    public static final int MAX_SDP = 32_768;
    public static final int MAX_CANDIDATES = 64;
    public static final int MAX_CANDIDATE = 1_024;
    public static final int MAX_REASON = 256;

    /**
     * Normalizes the lists.
     */
    public P2pPayload
    {
        media = media == null ? List.of() : List.copyOf(media);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }

    /**
     * Returns an empty payload, for the signal types that carry nothing.
     *
     * @return The payload.
     */
    public static P2pPayload empty()
    {
        return new P2pPayload(null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * Returns whether the payload holds what a signal of a type needs, within bounds.
     *
     * @param type The signal's type.
     * @return True if well formed for the type.
     */
    public boolean isWellFormedFor(P2pSignalType type)
    {
        if(type == null || this.media.size() > MAX_MEDIA || this.media.contains(P2pMediaType.UNKNOWN) ||
                this.candidates.size() > MAX_CANDIDATES || (this.sdp != null && this.sdp.length() > MAX_SDP) || (this.reason != null && this.reason.length() > MAX_REASON) ||
                (this.sessionUuid != null && !Uuids.isValid(this.sessionUuid)) || (this.settings != null && !this.settings.isWellFormed()) ||
                (this.control != null && !this.control.isWellFormed()) || (this.capacity != null && !this.capacity.isWellFormed()) ||
                (this.sframeKey != null && !this.sframeKey.isWellFormed()) || (this.forward != null && !this.forward.isWellFormed()))
        {
            return false;
        }

        for(String candidate : this.candidates)
        {
            if(candidate == null || candidate.length() > MAX_CANDIDATE)
            {
                return false;
            }
        }

        return switch(type)
        {
            case RING, ACCEPT -> !this.media.isEmpty() && isCallKey(this.callKey);
            case JOIN -> isCallKey(this.callKey) && this.sessionUuid != null && this.capacity != null;
            case SETTINGS -> this.settings != null;
            case CONTROL -> this.control != null;
            case MEDIA -> this.state != null;
            case OFFER, ANSWER, RENEGOTIATE -> this.sdp != null && !this.sdp.isEmpty();
            case KEY -> this.sframeKey != null;
            case FORWARD -> this.forward != null;
            case UNKNOWN -> false;
            default -> true;
        };
    }

    /**
     * Returns whether a key is a key encapsulation key, which a call key must be.
     *
     * @param key The key.
     * @return True for a key encapsulation key.
     */
    public static boolean isCallKey(TypedKey key)
    {
        return key != null && key.isAlgorithm(Algorithm.X25519_MLKEM768);
    }
}
