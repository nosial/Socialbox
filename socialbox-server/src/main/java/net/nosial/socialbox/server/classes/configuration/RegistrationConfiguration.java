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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.classes.cryptography.ProofOfWork;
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
 * @param powBits How much proof of work a new account solves, in bits, 0 for none.
 * @param pendingTimeout Milliseconds after which an unfinished registration can be taken over by another key.
 */
public record RegistrationConfiguration(boolean enabled, InvitationPolicy invitations, boolean acceptTermsOfService, boolean acceptPrivacyPolicy,
                                        boolean acceptCommunityGuidelines, Set<InformationFieldName> requiredFields,
                                        boolean passwordRequired, boolean otpRequired, int powBits, long pendingTimeout)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static RegistrationConfiguration load()
    {
        Set<InformationFieldName> fields = EnumSet.noneOf(InformationFieldName.class);
        for(String field : Configuration.getList("registration.required_fields"))
        {
            try
            {
                fields.add(InformationFieldName.valueOf(field.toUpperCase(Locale.ROOT)));
            }
            catch(IllegalArgumentException e)
            {
                throw new IllegalStateException("registration.required_fields names '" + field + "', which is not a profile field", e);
            }
        }

        InvitationPolicy invitations;
        try
        {
            invitations = InvitationPolicy.parse(Configuration.getString("registration.invitations"));
        }
        catch(IllegalArgumentException e)
        {
            throw new IllegalStateException("registration.invitations must be operator, administrators or everyone", e);
        }

        return new RegistrationConfiguration(Configuration.getBoolean("registration.enabled"),
                invitations, Configuration.getBoolean("registration.accept_terms_of_service"),
                Configuration.getBoolean("registration.accept_privacy_policy"),
                Configuration.getBoolean("registration.accept_community_guidelines"), Set.copyOf(fields),
                Configuration.getBoolean("registration.password_required"), Configuration.getBoolean("registration.otp_required"),
                Configuration.getInt("registration.pow_bits", 0, ProofOfWork.MAX_BITS),
                Configuration.getLong("registration.pending_timeout", 10_000, 86_400_000));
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
