package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.SecondFactors;
import net.nosial.socialbox.server.classes.managers.OtpManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.SETTINGS_DELETE_OTP)
public final class SettingsDeleteOtp implements MethodInterface<CoreMethods.SettingsDeleteOtp, Boolean>
{
    private static final String ERROR_REQUIRED = "The server requires a one-time password";
    private static final String ERROR_NOT_SET = "No one-time password is set";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsDeleteOtp parameters)
    {
        if(Configuration.getRegistrationConfiguration().otpRequired())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_REQUIRED);
        }

        AccountRow peer = context.requireAccount();
        SecondFactors.requireAccountKey(context, StandardMethod.SETTINGS_DELETE_OTP, null, parameters.authorization());
        if(!OtpManager.hasOtp(peer.uuid()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_SET);
        }

        SecondFactors.requirePasswordIfSet(context, peer.uuid(), StandardMethod.SETTINGS_DELETE_OTP, parameters.password());
        SecondFactors.requireOtp(context, peer.uuid(), parameters.code());

        OtpManager.deleteSecret(peer.uuid());
        SecondFactors.changed(peer, "removed one-time passwords");
        return true;
    }
}
