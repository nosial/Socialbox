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

@RpcMethod(value = StandardMethod.SETTINGS_UPDATE_INFORMATION_PRIVACY, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsUpdateInformationPrivacy implements MethodInterface<CoreMethods.SettingsUpdateInformationPrivacy, Boolean>
{
    private static final String ERROR_NOT_SET = "The field is not set";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsUpdateInformationPrivacy parameters)
    {
        AccountRow peer = context.requireAccount();
        if(!InformationFieldManager.fieldExists(peer.uuid(), parameters.field()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_SET);
        }

        InformationFieldManager.updatePrivacy(peer.uuid(), parameters.field(), parameters.privacy());
        return true;
    }
}
