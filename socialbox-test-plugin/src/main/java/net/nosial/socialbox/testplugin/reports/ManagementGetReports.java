package net.nosial.socialbox.testplugin.reports;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.management.ManagementReportEntry;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_GET_REPORTS, permission = ManagementPermission.REPORTS, requires = FunctionSet.REPORTS)
public final class ManagementGetReports implements MethodInterface<ManagementMethods.ManagementGetReports, List<ManagementReportEntry>>
{
    /**
     * {@inheritDoc}
     */
    @Override
    public List<ManagementReportEntry> execute(RequestContext context, ManagementMethods.ManagementGetReports parameters)
    {
        return Reports.entries(parameters.subject());
    }
}
