package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.enums.inbox.Importance;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import java.util.ArrayList;
import java.util.Set;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MailRuleTest
{
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final UUID WORK = UUID.randomUUID();
    private static final UUID LATER = UUID.randomUUID();

    private static MailboxEntry entry(String subject, Importance importance, boolean verified)
    {
        UUID id = UUID.randomUUID();
        InboxItem item = new InboxItem(UUID.randomUUID(), id, 0, null, null, 0, "coffee.com", 1, 1, false, InboxCategory.MESSAGE, false);
        MessageSummary summary = new MessageSummary(InboxMessageType.MAIL, ALICE, subject, 1, null, 0, id, id, null, null, importance);
        InboxStamp stamp = new InboxStamp(ALICE, PeerAddress.parse("bob@teapot.com"), id, id, InboxCategory.MESSAGE, null, null, 1, null, null, null);
        MessageVerification verification = new MessageVerification(verified ? MessageVerification.Status.VERIFIED : MessageVerification.Status.INVALID, null, null, 0);
        return new MailboxEntry(item, summary, stamp, null, verification);
    }

    private static MailRule rule(int position, MailRule.Field field, String value, UUID folder, String label, boolean stop)
    {
        return new MailRule(UUID.randomUUID(), "Rule " + position, position, true, MailRule.Match.ALL, List.of(new MailRule.Condition(field, value)), folder,
                label == null ? List.of() : List.of(label), List.of(), stop);
    }

    @Test
    public void testSenderConditionsNeedAVerifiedSender()
    {
        MailRule work = rule(0, MailRule.Field.DOMAIN, "COFFEE.com", WORK, null, false);
        assertTrue(work.matches(entry("Hi", null, true)));
        assertFalse(work.matches(entry("Hi", null, false)));
    }

    @Test
    public void testRulesApplyInOrderUntilOneStops()
    {
        List<MailRule> rules = List.of(rule(2, MailRule.Field.SUBJECT, "report", LATER, "late", false), rule(1, MailRule.Field.SUBJECT, "REPORT", WORK, "work", true),
                rule(0, MailRule.Field.SUBJECT, "report", null, "first", false));
        MailRule.Outcome outcome = MailRule.apply(MailRule.order(rules), entry("Weekly Report", null, true), null);
        assertEquals(WORK, outcome.folderUuid());
        assertEquals(List.of("first", "work"), outcome.labels());
        assertNull(MailRule.apply(MailRule.order(rules), entry("Lunch", null, true), null).folderUuid());
    }

    @Test
    public void testImportanceDefaultsToNormal()
    {
        assertTrue(rule(0, MailRule.Field.IMPORTANCE, "normal", WORK, null, false).matches(entry("Hi", null, true)));
        assertTrue(rule(0, MailRule.Field.IMPORTANCE, "high", WORK, null, false).matches(entry("Hi", Importance.HIGH, true)));
    }

    @Test
    public void testRulesIgnoreMailThatDidNotVerify()
    {
        // A forged message about an invoice is never filed where real invoices go
        MailRule bills = rule(0, MailRule.Field.SUBJECT, "invoice", WORK, "money", false);
        assertTrue(bills.matches(entry("Invoice 7", null, true)));
        assertFalse(bills.matches(entry("Invoice 7", null, false)));
        assertNull(MailRule.apply(List.of(bills), entry("Invoice 7", null, false), null).folderUuid());
    }

    @Test
    public void testRulesSetNoFlagThatMeansSomethingWasDone()
    {
        for(String flag : List.of(MailFolder.ANSWER_PREFIX + "accept", MailFolder.FLAG_ANSWERED, MailFolder.FLAG_RECEIPT, MailFolder.FLAG_FORWARDED, "sent"))
        {
            MailRule rule = new MailRule(UUID.randomUUID(), "Bad", 0, true, MailRule.Match.ALL, List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "")),
                    null, null, List.of(flag), false);
            assertFalse(rule.isWellFormed(), flag);
            assertTrue(MailRule.apply(List.of(rule), entry("Hi", null, true), null).flags().isEmpty(), flag);
        }

        MailRule seen = new MailRule(UUID.randomUUID(), "Read", 0, true, MailRule.Match.ALL, List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "")),
                null, null, List.of(MailFolder.FLAG_SEEN), false);
        assertEquals(List.of(MailFolder.FLAG_SEEN), MailRule.apply(List.of(seen), entry("Hi", null, true), null).flags());
    }

    @Test
    public void testNamesFollowTheLabelRules()
    {
        for(String name : List.of("", "   ", "Bad\u202Ename", "Tab\tname", "x".repeat(MailRule.MAX_NAME + 1)))
        {
            MailRule rule = new MailRule(UUID.randomUUID(), name, 0, true, MailRule.Match.ALL, List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "")),
                    null, null, null, false);
            assertFalse(rule.isWellFormed(), name);
            assertFalse(new MailLabel(UUID.randomUUID(), name, null).isWellFormed(), name);
        }
    }

    @Test
    public void testRulesPastTheLimitAreIgnored()
    {
        List<MailRule> rules = new ArrayList<>();
        for(int i = 0; i < MailRule.MAX_RULES; i++)
        {
            rules.add(rule(i, MailRule.Field.SUBJECT, "never " + i, null, null, false));
        }

        rules.add(rule(MailRule.MAX_RULES, MailRule.Field.SUBJECT, "report", LATER, null, false));
        List<MailRule> ordered = MailRule.order(rules);
        assertEquals(MailRule.MAX_RULES, ordered.size());
        assertNull(MailRule.apply(ordered, entry("Report", null, true), null).folderUuid());
    }

    @Test
    public void testAMissingFolderIsSkipped()
    {
        List<MailRule> rules = MailRule.order(List.of(rule(0, MailRule.Field.SUBJECT, "report", LATER, null, false), rule(1, MailRule.Field.SUBJECT, "report", WORK,
                null, false)));
        assertEquals(WORK, MailRule.apply(rules, entry("Report", null, true), Set.of(WORK)).folderUuid());
        assertEquals(LATER, MailRule.apply(rules, entry("Report", null, true), null).folderUuid());
    }

    @Test
    public void testUnknownRulesNeverMatch()
    {
        MailRule unknown = new MailRule(UUID.randomUUID(), "New", 0, true, MailRule.Match.UNKNOWN, List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "")),
                WORK, null, null, false);
        assertFalse(unknown.matches(entry("Hi", null, true)));
        MailRule off = new MailRule(UUID.randomUUID(), "Off", 0, false, MailRule.Match.ANY, List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "")),
                WORK, null, null, false);
        assertFalse(off.matches(entry("Hi", null, true)));
    }
}
