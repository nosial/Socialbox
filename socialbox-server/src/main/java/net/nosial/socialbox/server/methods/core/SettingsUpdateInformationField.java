package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RpcMethod(value = StandardMethod.SETTINGS_UPDATE_INFORMATION_FIELD, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsUpdateInformationField implements MethodInterface<CoreMethods.SettingsUpdateInformationField, Boolean>
{
    private static final String ERROR_INVALID_VALUE = "Invalid value for %s";
    private static final String ERROR_NOT_SET = "The field is not set";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsUpdateInformationField parameters)
    {
        if(!parameters.field().validate(parameters.value()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, String.format(ERROR_INVALID_VALUE, parameters.field()));
        }

        AccountRow peer = context.requireAccount();
        if(!InformationFieldManager.fieldExists(peer.uuid(), parameters.field()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_SET);
        }

        InformationFieldManager.updateValue(peer.uuid(), parameters.field(), parameters.value());
        return true;
    }
}
