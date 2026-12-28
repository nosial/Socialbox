package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import java.util.List;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SETTINGS_LIST_INFORMATION_FIELDS, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsListInformationFields implements MethodInterface<CoreMethods.SettingsListInformationFields, List<InformationField>>
{
    @Override
    public List<InformationField> execute(RequestContext context, CoreMethods.SettingsListInformationFields parameters)
    {
        return InformationFieldManager.getFields(context.requireAccount().uuid());
    }
}
