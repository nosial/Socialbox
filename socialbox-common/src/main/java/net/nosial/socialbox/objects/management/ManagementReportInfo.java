/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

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
