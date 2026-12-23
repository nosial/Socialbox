package net.nosial.socialbox.testplugin.reports;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.management.ManagementReportInfo;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_LIST_REPORTS, permission = ManagementPermission.REPORTS, requires = FunctionSet.REPORTS)
public final class ManagementListReports implements MethodInterface<ManagementMethods.ManagementListReports, Page<ManagementReportInfo>>
{
    /**
     * {@inheritDoc}
     */
    @Override
    public Page<ManagementReportInfo> execute(RequestContext context, ManagementMethods.ManagementListReports parameters)
    {
        return Reports.list(parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
