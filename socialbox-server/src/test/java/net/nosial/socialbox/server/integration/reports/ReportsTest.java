package net.nosial.socialbox.server.integration.reports;

import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.objects.management.ManagementReportInfo;
import net.nosial.socialbox.objects.management.ManagementReportEntry;
import net.nosial.socialbox.client.methods.ManagementMethods;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.SocialboxClient;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = {FunctionSet.INBOX, FunctionSet.REPORTS}, home = FunctionSet.BOARDS)
public class ReportsTest extends SocialboxTestCase
{
    private static final int REPORTS_PER_DAY = 20;
    private static final int REPORTERS_PER_DOMAIN = 3;

    @Test
    public void testPublicItemReachesTheSpaceReviewers()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser author = this.register("author", this.home);
        TestUser carol = this.register("carol", this.remote);
        BoardAddress board = owner.client().boards().create(uniqueName("reported"), BoardSettings.community("Reported", null)).board();
        BoardItemView post = author.client().boards().post(board, "Buy now", "Cheap pills", List.of());

        carol.client().reports().reportItem(board, post.item().itemUuid(), "spam", "Advertising");
        NotificationEntry entry = this.awaitReport(owner, 1);
        assertTrue(entry.isVerified(), String.valueOf(entry.entry().verification().reason()));
        assertEquals("spam", entry.content().details().report().reason());
        assertEquals("Advertising", entry.content().details().report().note());
        assertFalse(entry.content().text() != null && entry.content().text().contains("Advertising"));
    }

    @Test
    @Servers(value = FunctionSet.INBOX, home = {FunctionSet.BOARDS, FunctionSet.REPORTS})
    public void testReportersAreCountedOncePerSubjectAndCappedPerDomain()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser author = this.register("author", this.home);
        BoardAddress board = owner.client().boards().create(uniqueName("counted"), BoardSettings.community("Counted", null)).board();
        BoardItemView post = author.client().boards().post(board, "Flame", "Bait", List.of());
        UUID item = post.item().itemUuid();

        TestUser first = this.register("reporter", this.remote);
        first.client().reports().reportItem(board, item, "harassment", null);
        first.client().reports().reportItem(board, item, "harassment", "Again");
        this.awaitReport(owner, 1);

        for(int i = 1; i <= REPORTERS_PER_DOMAIN; i++)
        {
            this.register("reporter", this.remote).client().reports().reportItem(board, item, "harassment", null);
        }
        this.awaitReport(owner, REPORTERS_PER_DOMAIN);

        this.register("reporter", this.third).client().reports().reportItem(board, item, "harassment", null);
        this.awaitReport(owner, REPORTERS_PER_DOMAIN + 1);
    }

    @Test
    public void testOnlyReadersReportASpacesItems()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser carol = this.register("carol", this.home);
        BoardAddress board = owner.client().boards().create(uniqueName("closed"), BoardSettings.community("Closed", null)).board();
        BoardItemView post = owner.client().boards().post(board, "Post", null, List.of());
        owner.client().boards().ban(board, carol.address(), 0);

        assertError(StandardError.FORBIDDEN, () -> carol.client().reports().reportItem(board, post.item().itemUuid(), "spam", null));
        assertError(StandardError.FORBIDDEN, () -> carol.client().reports().reportItem(board, UUID.randomUUID(), "spam", null));
    }

    @Test
    public void testMailGoesToTheSendersServerWithProof()
    {
        TestUser sender = this.register("sender", this.home);
        TestUser carol = this.register("carol", this.remote);
        TestUser dave = this.register("dave", this.remote);
        sender.client().inbox().send(MailDraft.mail(List.of(carol.address()), "Spam", "Buy now"));
        MailboxEntry mail = eventually(() ->
        {
            carol.client().inbox().sync();
            return carol.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null &&
                    "Spam".equals(entry.summary().subject())).findFirst().orElse(null);
        }, entry -> entry != null);

        carol.client().reports().reportMail(mail, "spam", null);

        // The stamp names carol as recipient, so nobody else reports it
        byte[] file = carol.client().inbox().exportMessage(mail, false, null);
        assertError(StandardError.INVALID_SIGNATURE, () -> report(dave.client(), this.home, Map.of("reason", "spam", "mail", file)));

        // A changed byte breaks the file's checks
        byte[] tampered = file.clone();
        tampered[tampered.length / 2] ^= 1;
        SocialboxException e = assertThrows(SocialboxException.class, () -> report(carol.client(), this.home, Map.of("reason", "spam", "mail", tampered)));
        assertTrue(e.getError() == StandardError.INVALID_SIGNATURE || e.getError() == StandardError.RPC_INVALID_ARGUMENTS, e.getMessage());
    }

    @Test
    public void testChatMessageNeedsTheAuthorsSignature()
    {
        TestUser author = this.register("author", this.home);
        TestUser carol = this.register("carol", this.remote);
        ChatContent content = ChatContent.text("You will regret this");
        byte[] encoded = ChatMessage.encode(content);
        String chat = ChatMessage.direct(UUID.randomUUID());
        ChatMessage signed = ChatMessage.create(chat, author.address(), ChatMessageType.MESSAGE, null, null, content, author.client().getIdentityKeyPair());

        carol.client().reports().reportMessage(signed, encoded, "harassment", null);

        assertError(StandardError.INVALID_SIGNATURE, () -> carol.client().reports().reportMessage(signed, ChatMessage.encode(ChatContent.text("Other")), "harassment", null));

        ChatMessage framed = ChatMessage.create(chat, author.address(), ChatMessageType.MESSAGE, null, null, content,
                SessionIdentity.generate(author.address()).signingKeyPair());
        assertError(StandardError.INVALID_SIGNATURE, () -> carol.client().reports().reportMessage(framed, encoded, "harassment", null));
    }

    @Test
    public void testHostsAndLinksGoToTheReportersOwnServer()
    {
        TestUser carol = this.register("carol", this.remote);
        carol.client().reports().reportHost(this.home, null, "spam", null);
        carol.client().reports().reportLink("https://example.com/scam#fragment", "illegal", null);

        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportHost(this.remote, null, "spam", null));
        assertError(StandardError.FORBIDDEN, () -> report(carol.client(), this.home, Map.of("reason", "spam", "host", this.third)));
        assertError(StandardError.FORBIDDEN, () -> report(carol.client(), this.home, Map.of("reason", "spam", "link", "https://example.com")));
    }

    /**
     * Administrators see each report with its note, a link in one form however it was written, and deleting ends it.
     */
    @Test
    @Servers(value = FunctionSet.INBOX, home = {FunctionSet.REPORTS, FunctionSet.MANAGEMENT})
    public void testAdministratorsHandleReports()
    {
        // The one server with both reports and an account that administers it
        TestUser carol = this.register("carol", TestServers.MILK);
        String path = uniqueName("scam");
        carol.client().reports().reportLink("HTTPS://Example.com/" + path + "#one", "illegal", "Look");
        carol.client().reports().reportLink("https://example.com/" + path, "spam", "Again");

        SocialboxClient administrator = this.track(TestServers.administrator(TestServers.MILK));
        ManagementMethods management = administrator.management();
        // Other tests report to this server too, so the subject is found by its reporter
        ManagementReportInfo subject = management.listReports(1).items().stream().filter(report -> management.getReports(report.subject()).stream()
                .anyMatch(entry -> entry.reporter().equals(carol.address()))).findFirst().orElseThrow();
        assertEquals(1, subject.reporters());
        assertEquals(List.of("spam"), subject.reasons());
        List<ManagementReportEntry> entries = management.getReports(subject.subject());
        assertEquals(1, entries.size());
        assertEquals("Again", entries.getFirst().note());
        // Nobody else answers for a link, so its reports reach the administrators
        assertTrue(eventually(() ->
        {
            administrator.notifications().sync();
            return administrator.notifications().listEntries().stream().anyMatch(entry -> entry.content() != null &&
                    NotificationCategory.REPORTS_RECEIVED.getName().equals(entry.content().category()) &&
                    entry.content().title() != null && entry.content().title().contains(path));
        }, found -> found, 20_000));

        assertTrue(management.deleteReports(subject.subject()));
        assertFalse(management.deleteReports(subject.subject()));
        assertTrue(management.getReports(subject.subject()).isEmpty());
    }

    @Test
    public void testMalformedReportsAreRefused()
    {
        TestUser carol = this.register("carol", this.remote);
        String own = this.remote;
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportLink("ftp://example.com/file", "spam", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportLink("javascript:alert(1)", "spam", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportLink("https:///nohost", "spam", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportLink("https://user:secret@example.com/", "spam", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportLink("https://example.com/" + "a".repeat(2_048), "spam", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportLink("https://example.com/", "annoying", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().reports().reportLink("https://example.com/", "spam", "n".repeat(1_025)));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> report(carol.client(), own, Map.of("reason", "spam")));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> report(carol.client(), own, Map.of("reason", "spam", "host", this.home,
                "link", "https://example.com/")));
    }

    @Test
    public void testDailyBudget()
    {
        TestUser carol = this.register("carol", this.remote);
        for(int i = 0; i < REPORTS_PER_DAY; i++)
        {
            carol.client().reports().reportLink("https://example.com/" + i, "spam", null);
        }

        assertLimited(StandardError.RATE_LIMITED, () -> carol.client().reports().reportLink("https://example.com/over", "spam", null));
    }

    private static void report(SocialboxClient client, String domain, Map<String, Object> parameters)
    {
        client.originOf(domain).call(StandardMethod.REPORTS_CREATE, new HashMap<>(parameters), Boolean.class);
    }

    private NotificationEntry awaitReport(TestUser reviewer, long reporters)
    {
        String category = NotificationCategory.REPORTS_RECEIVED.getName();
        return eventually(() ->
        {
            reviewer.client().notifications().sync();
            return reviewer.client().notifications().listEntries().stream().filter(entry -> entry.content() != null &&
                    category.equals(entry.content().category()) && entry.content().details().report().reporters() == reporters)
                    .findFirst().orElse(null);
        }, entry -> entry != null, 20_000);
    }
}
