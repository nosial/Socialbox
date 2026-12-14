package net.nosial.socialbox.objects.p2p;

/**
 * A device's own microphone, camera and screen in a call.
 *
 * @param audio Whether the microphone is on.
 * @param video Whether the camera is on.
 * @param screen Whether a screen is shared.
 */
public record P2pMediaState(boolean audio, boolean video, boolean screen)
{
}
