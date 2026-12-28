package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.classes.cryptography.PasswordAuthenticator;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.SecondFactors;
import net.nosial.socialbox.server.classes.managers.PasswordManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.SETTINGS_SET_PASSWORD, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsSetPassword implements MethodInterface<CoreMethods.SettingsSetPassword, Boolean>
{
    private static final String ERROR_ALREADY_SET = "A password is already set; use settingsUpdatePassword";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsSetPassword parameters)
    {
        TypedKey key = PasswordManager.requireKey(parameters.password());
        AccountRow peer = context.requireAccount();
        SecondFactors.requireAccountKey(context, StandardMethod.SETTINGS_SET_PASSWORD, PasswordAuthenticator.value(key), parameters.authorization());
        if(PasswordManager.hasPassword(peer.uuid()) || !PasswordManager.addPassword(peer.uuid(), key))
        {
            throw new SocialboxException(StandardError.CONFLICT, ERROR_ALREADY_SET);
        }

        SecondFactors.changed(peer, "set a password");
        if(context.getSession().hasFlag(SessionFlag.SET_PASSWORD))
        {
            SessionManager.updateFlow(context.getSession(), SessionFlag.SET_PASSWORD);
        }

        return true;
    }
}
