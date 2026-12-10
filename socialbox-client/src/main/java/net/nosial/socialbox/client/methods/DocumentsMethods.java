package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.server.ServerDocument;

/**
 * Reads the server documents and records their acceptance during registration. The documents are the terms of service,
 * privacy policy and community guidelines.
 */
public final class DocumentsMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public DocumentsMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Returns the terms of service.
     *
     * @return The document.
     */
    public ServerDocument getTermsOfService()
    {
        return this.call(StandardMethod.DOCUMENTS_GET_TERMS_OF_SERVICE, null, ServerDocument.class);
    }

    /**
     * Returns the privacy policy.
     *
     * @return The document.
     */
    public ServerDocument getPrivacyPolicy()
    {
        return this.call(StandardMethod.DOCUMENTS_GET_PRIVACY_POLICY, null, ServerDocument.class);
    }

    /**
     * Returns the community guidelines.
     *
     * @return The document.
     */
    public ServerDocument getCommunityGuidelines()
    {
        return this.call(StandardMethod.DOCUMENTS_GET_COMMUNITY_GUIDELINES, null, ServerDocument.class);
    }

    /**
     * Accepts the terms of service.
     *
     * @return True on success.
     */
    public boolean acceptTermsOfService()
    {
        return this.callBoolean(StandardMethod.DOCUMENTS_ACCEPT_TERMS_OF_SERVICE, null);
    }

    /**
     * Accepts the privacy policy.
     *
     * @return True on success.
     */
    public boolean acceptPrivacyPolicy()
    {
        return this.callBoolean(StandardMethod.DOCUMENTS_ACCEPT_PRIVACY_POLICY, null);
    }

    /**
     * Accepts the community guidelines.
     *
     * @return True on success.
     */
    public boolean acceptCommunityGuidelines()
    {
        return this.callBoolean(StandardMethod.DOCUMENTS_ACCEPT_COMMUNITY_GUIDELINES, null);
    }
}
