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

package net.nosial.socialbox.client.objects.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.client.methods.InboxMethods;
import net.nosial.socialbox.enums.inbox.Importance;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * A filter rule, a record of the sealed {@code inbox.rules} collection named by its id. Rules read only a message's
 * summary and item, never its body, and are applied when a mailbox is shown, so arriving mail costs no write and every
 * session files alike. They apply only to verified messages, set only {@link #FLAGS}, and never delete a message.
 *
 * @param ruleUuid The rule.
 * @param name Its name.
 * @param position Where it applies among the rules, lowest first.
 * @param enabled Whether it applies.
 * @param match Whether all or any of the conditions must hold.
 * @param conditions What it looks for.
 * @param folderUuid The folder it files matching messages in, null to leave filing to later rules.
 * @param labels The label ids it adds.
 * @param flags The flags it sets.
 * @param stop Whether later rules are skipped when it matches.
 */
public record MailRule(UUID ruleUuid, String name, int position, boolean enabled, Match match, List<Condition> conditions, UUID folderUuid,
                       List<String> labels, List<String> flags, boolean stop)
{
    public static final int MAX_NAME = 64;
    public static final int MAX_CONDITIONS = 32;
    public static final int MAX_VALUE = 320;
    public static final int MAX_RULES = 256;
    public static final int MAX_LABELS = 256;
    /**
     * The only flags a rule sets, so no rule can answer an invitation or mark a receipt sent.
     */
    public static final Set<String> FLAGS = Set.of(MailFolder.FLAG_SEEN, MailFolder.FLAG_FLAGGED);

    /**
     * Normalizes the lists.
     */
    public MailRule
    {
        conditions = conditions == null ? List.of() : List.copyOf(conditions);
        labels = labels == null ? List.of() : List.copyOf(labels);
        flags = flags == null ? List.of() : List.copyOf(flags);
    }

    /**
     * Returns whether the rule has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.ruleUuid != null && Validate.text(this.name, MAX_NAME) && this.match != null && this.match != Match.UNKNOWN &&
                !this.conditions.isEmpty() && this.conditions.size() <= MAX_CONDITIONS && this.conditions.stream().allMatch(condition -> condition != null &&
                condition.field() != null && condition.value() != null && condition.value().length() <= MAX_VALUE) && this.labels.size() <= MAX_LABELS &&
                this.labels.stream().allMatch(label -> label != null && label.length() <= MAX_VALUE) && FLAGS.containsAll(this.flags);
    }

    /**
     * Returns whether a message meets the rule.
     *
     * @param entry The message.
     * @return True if the rule is enabled and well formed, the message verified, and its conditions hold.
     */
    public boolean matches(MailboxEntry entry)
    {
        // A forged or broken message is never filed by rules, so it stays where it shows as invalid
        boolean verified = entry.stamp() != null && entry.verification() != null && entry.verification().isVerified();
        if(!verified || !this.enabled || !this.isWellFormed())
        {
            return false;
        }

        return this.match == Match.ALL ? this.conditions.stream().allMatch(condition -> condition.holds(entry)) :
                this.conditions.stream().anyMatch(condition -> condition.holds(entry));
    }

    /**
     * Returns rules in the order they apply, by position and then id, without the ones past {@link #MAX_RULES}.
     *
     * @param rules The rules, in any order.
     * @return The rules that apply, in order.
     */
    public static List<MailRule> order(List<MailRule> rules)
    {
        return rules.stream().filter(rule -> rule != null && rule.ruleUuid() != null).sorted(Comparator.comparingInt(MailRule::position)
                .thenComparing(MailRule::ruleUuid)).limit(MAX_RULES).toList();
    }

    /**
     * Applies rules to a message. Each matching rule adds its labels and flags, the first that names an existing folder
     * files the message, and one with {@code stop} ends the walk.
     *
     * @param ordered The rules, as {@link #order} returns them.
     * @param entry The message.
     * @param folders The folders that exist, null to take every folder as existing.
     * @return What the rules give it.
     */
    public static Outcome apply(List<MailRule> ordered, MailboxEntry entry, Set<UUID> folders)
    {
        UUID folder = null;
        List<String> labels = new ArrayList<>();
        List<String> flags = new ArrayList<>();
        for(MailRule rule : ordered)
        {
            if(!rule.matches(entry))
            {
                continue;
            }

            boolean exists = rule.folderUuid() != null && (folders == null || folders.contains(rule.folderUuid()));
            folder = folder == null && exists ? rule.folderUuid() : folder;
            rule.labels().stream().filter(label -> !labels.contains(label)).forEach(labels::add);
            rule.flags().stream().filter(flag -> !flags.contains(flag)).forEach(flags::add);
            if(rule.stop())
            {
                break;
            }
        }

        return new Outcome(folder, labels, flags);
    }

    /**
     * What rules give a message.
     *
     * @param folderUuid The folder, null if no rule files it.
     * @param labels The labels.
     * @param flags The flags.
     */
    public record Outcome(UUID folderUuid, List<String> labels, List<String> flags)
    {
    }

    /**
     * One thing a rule looks for.
     *
     * @param field What it reads.
     * @param value What it compares with: an address, a domain, part of a subject, a name, {@code true} or
     *              {@code false}, or a pass id.
     */
    public record Condition(Field field, String value)
    {
        /**
         * Returns whether the condition holds for a message. A sender condition holds only for a verified sender, so a
         * forged stamp never gets mail filed as someone's.
         *
         * @param entry The message.
         * @return True if it holds.
         */
        public boolean holds(MailboxEntry entry)
        {
            if(this.value == null || entry.summary() == null)
            {
                return false;
            }

            boolean verified = entry.stamp() != null && entry.verification() != null && entry.verification().isVerified();
            return switch(this.field)
            {
                case SENDER -> verified && entry.stamp().sender().toString().equalsIgnoreCase(this.value);
                case DOMAIN -> verified && entry.stamp().sender().domain().equalsIgnoreCase(this.value);
                case SUBJECT -> entry.summary().subject() != null &&
                        entry.summary().subject().toLowerCase(Locale.ROOT).contains(this.value.toLowerCase(Locale.ROOT));
                case CATEGORY -> InboxMethods.categoryOf(entry).getName().equals(this.value);
                case ATTACHMENTS -> (entry.summary().attachments() > 0) == Boolean.parseBoolean(this.value);
                case SHARED -> entry.summary().shared() != null && entry.summary().shared().getName().equals(this.value);
                case IMPORTANCE -> (entry.summary().importance() == null || entry.summary().importance() == Importance.UNKNOWN ? Importance.NORMAL :
                        entry.summary().importance()).getName().equals(this.value);
                case PASS -> entry.item().passUuid() != null && entry.item().passUuid().toString().equalsIgnoreCase(this.value);
                case UNKNOWN -> false;
            };
        }
    }

    /**
     * Whether all or any of a rule's conditions must hold.
     */
    public enum Match implements NamedEnumInterface
    {
        /**
         * A value of a newer client; the rule never matches.
         */
        @JsonEnumDefaultValue
        UNKNOWN,

        ALL,

        ANY
    }

    /**
     * What a condition reads.
     */
    public enum Field implements NamedEnumInterface
    {
        /**
         * A field of a newer client; never holds.
         */
        @JsonEnumDefaultValue
        UNKNOWN,

        SENDER,

        DOMAIN,

        SUBJECT,

        CATEGORY,

        ATTACHMENTS,

        SHARED,

        IMPORTANCE,

        PASS
    }
}
