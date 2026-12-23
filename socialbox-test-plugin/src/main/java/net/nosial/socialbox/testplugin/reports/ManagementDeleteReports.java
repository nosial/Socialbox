package net.nosial.socialbox.testplugin.reports;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_DELETE_REPORTS, permission = ManagementPermission.REPORTS, requires = FunctionSet.REPORTS)
public final class ManagementDeleteReports implements MethodInterface<ManagementMethods.ManagementDeleteReports, Boolean>
{
    /**
     * {@inheritDoc}
     */
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementDeleteReports parameters)
    {
        boolean deleted = Reports.delete(parameters.subject());
        if(deleted)
        {
            Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_DELETE_REPORTS.getName(), parameters.subject(), null);
        }

        return deleted;
    }
}
