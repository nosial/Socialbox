package net.nosial.socialbox.testplugin.reports;

import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.objects.management.ManagementReportEntry;
import net.nosial.socialbox.objects.management.ManagementReportInfo;
import net.nosial.socialbox.server.classes.Notifications;
import net.nosial.socialbox.server.classes.PluginRegistry;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class Reports
{
    private static final int PER_DOMAIN = 3;
    private static final int MAX_ENTRIES = 500;

    private static final Map<String, Map<PeerAddress, ManagementReportEntry>> REPORTS = new HashMap<>();

    /**
     * What a report is about, which is an account, a host or a link.
     *
     * @param author The account reported, null for a host or a link.
     * @param host The domain the subject belongs to.
     * @param url The link reported, null otherwise.
     * @param topic The notification topic of the subject, which stacks its reports.
     * @param link Where reviewers open it, may be null.
     * @param text The reported content, may be null.
     * @param reviewers Who is told.
     */
    record Subject(PeerAddress author, String host, String url, String topic, Hotlink link, String text, List<PeerAddress> reviewers)
    {
        private String name()
        {
            return this.author != null ? this.author.toString() : this.url != null ? this.url : this.host;
        }
    }

    /**
     * Provides the methods of the function set, and those with which administrators handle reports.
     *
     * @param registry The registry.
     */
    public static void register(PluginRegistry registry)
    {
        registry.provideMethod(new ReportsCreate());
        registry.provideMethod(new ManagementListReports());
        registry.provideMethod(new ManagementGetReports());
        registry.provideMethod(new ManagementDeleteReports());
    }

    /**
     * Records a report about a subject, associating the reporter, reason, and optional note with the subject.
     * This method updates the internal data structure for managing reports and notifies the subject's reviewers,
     * if any, about the report.
     *
     * @param subject The subject being reported. This includes information such as the topic, text, author, and reviewers.
     * @param reporter The address of the peer reporting the subject.
     * @param reason A brief description of why the report is being made.
     * @param note An optional detailed note provided by the reporter. Can be null or empty.
     */
    static void record(Subject subject, PeerAddress reporter, String reason, String note)
    {
        String written = note == null || note.isBlank() ? null : note;
        long counted;
        synchronized(REPORTS)
        {
            Map<PeerAddress, ManagementReportEntry> entries = REPORTS.computeIfAbsent(subject.topic(), topic -> new HashMap<>());
            entries.put(reporter, new ManagementReportEntry(reporter, reason, written, System.currentTimeMillis()));
            counted = counted(entries.keySet());
        }

        List<PeerAddress> participants = subject.author() == null ? List.of(reporter) : List.of(reporter, subject.author());
        String text = subject.text() == null || subject.text().isBlank() ? null : NotificationContent.excerpt(subject.text());
        NotificationDetails details = new NotificationDetails(null, 0, null, new NotificationDetails.ReportDetails(reason, counted,
                written == null ? null : NotificationContent.shorten(written, NotificationContent.MAX_TEXT), List.of()));
        for(PeerAddress reviewer : subject.reviewers())
        {
            Notifications.notify(reviewer, participants, subject.topic(), NotificationCategory.REPORTS_RECEIVED, subject.name(), text, subject.link(),
                    subject.link() == null ? List.of() : List.of(NotificationAction.open()), details);
        }
    }

    /**
     * Retrieves a paginated list of management reports.
     * The reports are sorted by their last updated time in descending order,
     * and then alphabetically by their subject if the times are identical.
     *
     * @param page The page number to retrieve. Must be greater than or equal to 1.
     * @param size The number of items per page. Must be greater than or equal to 1.
     * @return A {@code Page<ManagementReportInfo>} containing the requested items,
     *         the page number, and whether more items are available.
     */
    static Page<ManagementReportInfo> list(int page, int size)
    {
        synchronized(REPORTS)
        {
            return Page.of(REPORTS.entrySet().stream().map(subject -> info(subject.getKey(), subject.getValue()))
                    .sorted(Comparator.comparingLong(ManagementReportInfo::updated).reversed().thenComparing(ManagementReportInfo::subject))
                    .skip((long) (page - 1) * size).limit(size + 1L).toList(), page, size);
        }
    }

    /**
     * Retrieves a list of management report entries for a given subject. The entries are sorted
     * in descending order by the time they were created and limited to the maximum number of entries
     * allowed. If no reports are found for the subject, an empty list is returned.
     *
     * @param subject The subject for which to retrieve management report entries.
     *                This includes information such as the topic, text, author, and reviewers.
     * @return A list of {@code ManagementReportEntry} objects representing the reports for the specified subject.
     */
    static List<ManagementReportEntry> entries(String subject)
    {
        synchronized(REPORTS)
        {
            return REPORTS.getOrDefault(subject, Map.of()).values().stream().sorted(Comparator.comparingLong(ManagementReportEntry::created).reversed())
                    .limit(MAX_ENTRIES).toList();
        }
    }

    /**
     * Deletes the reports of one subject.
     *
     * @return True if it had reports.
     */
    static boolean delete(String subject)
    {
        synchronized(REPORTS)
        {
            return REPORTS.remove(subject) != null;
        }
    }

    /**
     * Creates an instance of {@code ManagementReportInfo} for a specified subject and its associated report entries.
     *
     * @param subject The subject being reported. This includes information such as the topic, text, author, and reviewers.
     * @param entries A map of {@code PeerAddress} to {@code ManagementReportEntry}, representing the reports associated
     *                with the subject. The keys are the addresses of the reporters, and the values contain details
     *                about the reports.
     * @return A {@code ManagementReportInfo} object containing information about the subject, the count of unique
     *         reporters, the distinct and sorted reasons for the reports, and the creation and update timestamps of the reports.
     */
    private static ManagementReportInfo info(String subject, Map<PeerAddress, ManagementReportEntry> entries)
    {
        Collection<ManagementReportEntry> reports = entries.values();
        return new ManagementReportInfo(subject, counted(entries.keySet()), reports.stream().map(ManagementReportEntry::reason).distinct().sorted().toList(),
                reports.stream().mapToLong(ManagementReportEntry::created).min().orElse(0),
                reports.stream().mapToLong(ManagementReportEntry::created).max().orElse(0));
    }

    /**
     * Counts the number of reports per domain from the given collection of reporters and computes the sum of the minimum
     * count for each domain bounded by the maximum allowed per domain.
     *
     * @param reporters A collection of {@code PeerAddress} objects representing the reporters whose domains will be analyzed.
     * @return The total count of reports, considering a cap on the maximum number of reports allowed per domain.
     */
    private static long counted(Collection<PeerAddress> reporters)
    {
        return reporters.stream().collect(Collectors.groupingBy(PeerAddress::domain, Collectors.counting())).values().stream()
                .mapToLong(count -> Math.min(count, PER_DOMAIN)).sum();
    }
}
