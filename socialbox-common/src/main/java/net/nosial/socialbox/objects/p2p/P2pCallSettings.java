package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.p2p.P2pPolicy;

/**
 * A group call's settings, signed by whoever started the call or changed them.
 *
 * @param title The call's title, empty for none.
 * @param video Who may send video.
 * @param screen Who may share a screen.
 * @param speak Who may send audio.
 */
public record P2pCallSettings(String title, P2pPolicy video, P2pPolicy screen, P2pPolicy speak)
{
    public static final int MAX_TITLE = 300;

    /**
     * Returns whether the settings name a policy for every kind of media and a title within bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return (this.title == null || this.title.isEmpty() || Validate.text(this.title, MAX_TITLE)) && known(this.video) && known(this.screen) && known(this.speak);
    }

    /**
     * Returns whether a policy is present and known to this implementation.
     *
     * @param policy The policy to check.
     * @return True if the policy is not null and is not {@link P2pPolicy#UNKNOWN}.
     */
    private static boolean known(P2pPolicy policy)
    {
        return policy != null && policy != P2pPolicy.UNKNOWN;
    }
}
