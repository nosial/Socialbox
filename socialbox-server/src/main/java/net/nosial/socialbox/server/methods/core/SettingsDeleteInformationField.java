package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SETTINGS_DELETE_INFORMATION_FIELD, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsDeleteInformationField implements MethodInterface<CoreMethods.SettingsDeleteInformationField, Boolean>
{
    private static final String ERROR_REQUIRED = "The server requires this field";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsDeleteInformationField parameters)
    {
        if(Configuration.getRegistrationConfiguration().requiredFields().contains(parameters.field()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_REQUIRED);
        }

        return InformationFieldManager.deleteField(context.requireAccount().uuid(), parameters.field());
    }
}
