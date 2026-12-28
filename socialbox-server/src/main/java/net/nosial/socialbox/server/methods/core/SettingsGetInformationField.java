package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SETTINGS_GET_INFORMATION_FIELD, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsGetInformationField implements MethodInterface<CoreMethods.SettingsGetInformationField, InformationField>
{
    private static final String ERROR_NOT_SET = "The field is not set";

    @Override
    public InformationField execute(RequestContext context, CoreMethods.SettingsGetInformationField parameters)
    {
        InformationField field = InformationFieldManager.getField(context.requireAccount().uuid(), parameters.field());
        if(field == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_SET);
        }

        return field;
    }
}
