package net.nosial.socialbox.objects.management;

import java.util.List;

/**
 * A subject reported to the server (reports function set), with its reporters counted as that function set counts
 * them.
 *
 * @param subject The subject, as its notification topic, such as {@code report:alice@example.com}.
 * @param reporters The reporters counted, at most {@code reports.per_domain} of each domain.
 * @param reasons The reasons given.
 * @param created When it was first reported in the window, in milliseconds.
 * @param updated When it was last reported, in milliseconds.
 */
public record ManagementReportInfo(String subject, long reporters, List<String> reasons, long created, long updated)
{
}
