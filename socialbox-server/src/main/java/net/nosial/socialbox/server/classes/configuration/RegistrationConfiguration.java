package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.enums.InvitationPolicy;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * The {@code registration} section, which sets whether new accounts can register and which steps they must complete.
 *
 * @param enabled Whether registration is open.
 * @param invitations Who may create invitations while registration is off.
 * @param acceptTermsOfService Whether the terms of service must be accepted.
 * @param acceptPrivacyPolicy Whether the privacy policy must be accepted.
 * @param acceptCommunityGuidelines Whether the community guidelines must be accepted.
 * @param requiredFields The information fields that must be set.
 * @param passwordRequired Whether a password second factor is mandatory.
 * @param otpRequired Whether a one-time password second factor is mandatory.
 * @param pendingTimeout Seconds after which an unfinished registration can be taken over by another key.
 */
public record RegistrationConfiguration(boolean enabled, InvitationPolicy invitations, boolean acceptTermsOfService, boolean acceptPrivacyPolicy,
                                        boolean acceptCommunityGuidelines, Set<InformationFieldName> requiredFields,
                                        boolean passwordRequired, boolean otpRequired, long pendingTimeout)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static RegistrationConfiguration load()
    {
        Set<InformationFieldName> fields = EnumSet.noneOf(InformationFieldName.class);
        for(String field : Configuration.getString("registration.required_fields").split(","))
        {
            if(!field.isBlank())
            {
                fields.add(InformationFieldName.valueOf(field.trim().toUpperCase(Locale.ROOT)));
            }
        }

        return new RegistrationConfiguration(Configuration.getBoolean("registration.enabled"),
                InvitationPolicy.parse(Configuration.getString("registration.invitations")),
                Configuration.getBoolean("registration.accept_terms_of_service"),
                Configuration.getBoolean("registration.accept_privacy_policy"),
                Configuration.getBoolean("registration.accept_community_guidelines"), Set.copyOf(fields),
                Configuration.getBoolean("registration.password_required"), Configuration.getBoolean("registration.otp_required"),
                Configuration.getLong("registration.pending_timeout"));
    }

    /**
     * Returns whether accounts register with an invitation code: always while registration is off, since the operator
     * may always create one. Open registration asks for none.
     *
     * @return True if invitations admit accounts.
     */
    public boolean invited()
    {
        return !this.enabled;
    }
}
