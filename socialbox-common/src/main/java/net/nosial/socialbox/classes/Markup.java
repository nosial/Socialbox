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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.AccentColor;
import net.nosial.socialbox.enums.HotlinkType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.enums.shareables.ShareableType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.shareables.MediaInfo;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Markup
{
    public static final int MAX_DEPTH = 32;
    public static final int MAX_URL = 8_192;
    public static final int MAX_ALT = 500;
    public static final int MAX_LANG = 32;
    public static final int MAX_SPAN = 64;
    public static final int MAX_START = 1_000_000;
    public static final int MAX_DATA = 8;
    public static final int MAX_DATA_NAME = 32;
    public static final int MAX_DATA_VALUE = 256;
    public static final int MAX_ACTION = 64;
    public static final int MAX_PROGRESS = 1_000_000_000;
    public static final long MAX_TIME = 253_402_300_799_999L;
    public static final int MAX_ZOOM = 20;
    public static final int MAX_DECIMALS = 7;
    private static final String PROGRESS_MAX = "100";

    private static final String BOT_FORM = "[a-z0-9._-]+@[a-z0-9-]+(?:\\.[a-z0-9-]+)+";
    private static final Pattern COMMAND = Pattern.compile("^/(" + BotCommand.NAME_REGEX + ")(?::(" + BOT_FORM + "))?$");
    private static final Pattern COMMAND_IN_TEXT = Pattern.compile("(?<!\\S)/(" + BotCommand.NAME_REGEX + ")(?::(" + BOT_FORM + "))?(?![\\w@/:-]|\\.\\w)");
    private static final Pattern COORDINATE = Pattern.compile("^-?[0-9]{1,3}(?:\\.[0-9]{1," + MAX_DECIMALS + "})?$");
    private static final Pattern LANG = Pattern.compile("^[A-Za-z0-9+#._-]{1," + MAX_LANG + "}$");
    private static final Set<String> INLINE = Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command", "img", "button", "span", "time",
            "progress", "location");
    private static final Set<String> BLOCKS = Set.of("p", "h1", "h2", "h3", "blockquote", "pre", "ul", "ol", "hr", "table", "details");
    private static final Set<String> PHRASING = Set.of("p", "h1", "h2", "h3", "b", "i", "u", "s", "spoiler", "a", "button", "span", "summary");
    private static final Set<String> BUTTON_CHILDREN = Set.of("b", "i", "u", "s", "code", "spoiler", "br", "span", "time");
    private static final Set<String> LITERAL = Set.of("code", "pre", "command");
    private static final Set<String> VOID = Set.of("br", "hr", "img", "time", "progress", "location");
    private static final Set<String> COLORED = Set.of("span", "b", "i", "u", "s", "code", "h1", "h2", "h3", "blockquote", "hr", "table", "tr", "th",
            "td", "button", "progress", "location");
    private static final Map<String, Set<String>> STYLES = Map.of("table", Set.of("invisible", "bold", "simple"), "hr", Set.of("dashed", "dotted", "bold"),
            "button", Set.of("filled", "outline", "plain"), "progress", Set.of("bar", "ring"), "time", Set.of("relative", "date", "time", "datetime"));
    private static final Set<String> LINE_BREAKS = Set.of("p", "h1", "h2", "h3", "blockquote", "pre", "ul", "ol", "li", "table", "tr", "hr", "details",
            "summary");
    private static final Map<String, Set<String>> CHILDREN = Map.of("ul", Set.of("li"), "ol", Set.of("li"), "table",
            Set.of("thead", "tbody", "tr"), "thead", Set.of("tr"), "tbody", Set.of("tr"), "tr", Set.of("th", "td"));
    private static final Map<String, Set<String>> PARENTS = Map.of("li", Set.of("ul", "ol"), "thead", Set.of("table"), "tbody",
            Set.of("table"), "tr", Set.of("table", "thead", "tbody"), "th", Set.of("tr"), "td", Set.of("tr"), "summary", Set.of("details"));

    /**
     * A node of parsed markup.
     */
    public sealed interface Node permits Text, Element
    {
    }

    /**
     * Text, with its references decoded.
     *
     * @param value The text.
     */
    public record Text(String value) implements Node
    {
    }

    /**
     * An element, with its attributes decoded.
     *
     * @param name The element's name.
     * @param attributes Its attributes, in order.
     * @param children What it holds.
     */
    public record Element(String name, Map<String, String> attributes, List<Node> children) implements Node
    {
        /**
         * Returns an attribute.
         *
         * @param name The attribute's name.
         * @return Its value, or null.
         */
        public String attribute(String name)
        {
            return this.attributes.get(name);
        }
    }

    /**
     * A bot command of a text, {@code /name} or {@code /name:bot@domain}.
     *
     * @param name The command's name.
     * @param bot The bot it is addressed to, null for every bot of the chat.
     */
    public record Command(String name, PeerAddress bot)
    {
    }

    /**
     * Parses markup of a format, checking every image against the content's items. Markup never fails. Whatever the
     * text holds, it parses into the same tree for every reader (core section 2.9). The tree keeps {@code button}
     * elements whoever wrote them; {@link #render} decides whether they are shown as buttons.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @param items The content's items, may be null.
     * @return The nodes.
     */
    public static List<Node> parse(String text, TextFormat format, List<Shareable> items)
    {
        return parse(text, format, items == null ? List.of() : items, true);
    }

    /**
     * Returns the nodes a reader shows. Buttons and progress bars are live only in content a bot or a host wrote, so in
     * anyone else's content a button is replaced by its label and a progress bar by its {@code value/max}.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @param items The content's items, may be null.
     * @param author The content's verified author (its signer, never an alias), null if unknown.
     * @return The nodes.
     */
    public static List<Node> render(String text, TextFormat format, List<Shareable> items, PeerAddress author)
    {
        List<Node> nodes = parse(text, format, items);
        return author != null && (author.isBot() || author.isHost()) ? nodes : unwrapAutomated(nodes);
    }

    /**
     * Builds a button of a bot's text, which tapping answers to the bot with its action (core section 2.9, {@code bots}).
     *
     * @param action The action the bot receives, at most {@link #MAX_ACTION} characters.
     * @param color The button's accent color, null for the client's default.
     * @param label The button's label, markup with basic inline formatting (escape plain text with {@link #escape}).
     * @return The button's markup.
     */
    public static String button(String action, AccentColor color, String label)
    {
        if(!Validate.text(action, MAX_ACTION))
        {
            throw new IllegalArgumentException("A button's action is 1 to " + MAX_ACTION + " visible characters");
        }

        return "<button action=\"" + escape(action) + "\"" + (color == null ? "" : " color=\"" + color.getName() + "\"") + ">" +
                (label == null ? "" : label) + "</button>";
    }

    /**
     * Returns the plain text of markup, without its elements. Line breaks, blocks and list items end lines, table
     * cells end with a tab, images give their {@code alt} and buttons their label.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return The plain text, or null.
     */
    public static String plainText(String text, TextFormat format)
    {
        if(text == null || format == TextFormat.NONE)
        {
            return text;
        }

        StringBuilder out = new StringBuilder();
        plain(parse(text, format, null, false), out);
        return out.toString().strip();
    }

    /**
     * Returns the accounts markup mentions, in order and each once. They are the account hotlinks of its text outside
     * links, code, commands and buttons, and the links to accounts. Hosts are never mentioned.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return The accounts.
     */
    public static List<PeerAddress> mentions(String text, TextFormat format)
    {
        List<PeerAddress> found = new ArrayList<>();
        mentions(parse(text, format, null, false), found);
        return found;
    }

    /**
     * Returns the bot commands of markup, in order. They are the {@code command} elements and the words of its text,
     * outside links, code and buttons, that read {@code /name} or {@code /name:bot@domain}.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return The commands.
     */
    public static List<Command> commands(String text, TextFormat format)
    {
        List<Command> found = new ArrayList<>();
        commands(parse(text, format, null, false), found);
        return found;
    }

    /**
     * Returns whether markup holds a URL, a web link or {@code ://} in its plain text.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return True if it holds a URL.
     */
    public static boolean hasUrl(String text, TextFormat format)
    {
        if(text == null || format == TextFormat.NONE)
        {
            return text != null && text.contains("://");
        }

        List<Node> nodes = parse(text, format, null, false);
        StringBuilder out = new StringBuilder();
        plain(nodes, out);
        return out.indexOf("://") >= 0 || hasWebLink(nodes);
    }

    /**
     * Escapes plain text so that markup of any format shows it literally.
     *
     * @param text The text, may be null.
     * @return The markup, or null.
     */
    public static String escape(String text)
    {
        if(text == null)
        {
            return null;
        }

        StringBuilder out = new StringBuilder(text.length());
        for(int i = 0; i < text.length(); i++)
        {
            char c = text.charAt(i);
            switch(c)
            {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> out.append(c);
            }
        }

        return out.toString();
    }

    private static final class Open
    {
        private final String name;
        private final Map<String, String> attributes;
        private final List<Node> children = new ArrayList<>();
        private final StringBuilder text = new StringBuilder();

        private Open(String name, Map<String, String> attributes)
        {
            this.name = name;
            this.attributes = attributes;
        }

        private Element build()
        {
            return new Element(this.name, Collections.unmodifiableMap(this.attributes), List.copyOf(this.children));
        }
    }

    /**
     * Parses markup of a format, recovering from every error the way core section 2.9 says, so every reader builds the
     * same tree from the same text. Nothing fails. Stray text stays text, elements that are unknown, not allowed, out of
     * place, past the limits or missing a required attribute are dropped while their content stays, unknown or bad
     * attributes are dropped, unclosed elements close at the end, and a tag the text ends inside makes the rest literal.
     *
     * @param text The markup, null for none.
     * @param format The format, which decides which elements exist.
     * @param items The content's items, which images must be among when {@code checkItems} is set.
     * @param checkItems Whether images must be image files shared by the items.
     * @return The nodes, immutable.
     */
    private static List<Node> parse(String text, TextFormat format, List<Shareable> items, boolean checkItems)
    {
        if(text == null)
        {
            return List.of();
        }

        if(format == TextFormat.NONE)
        {
            return text.isEmpty() ? List.of() : List.of(new Text(text));
        }

        Deque<Open> stack = new ArrayDeque<>();
        Open root = new Open(null, Map.of());
        stack.push(root);
        int elements = 0;
        boolean literal = false;
        int i = 0;
        int n = text.length();
        while(i < n)
        {
            char c = text.charAt(i);
            Open top = stack.peek();
            if(c == '&')
            {
                i = reference(text, i, top.text);
                continue;
            }

            if(c != '<' || literal || i + 1 >= n)
            {
                if(isTextChar(c))
                {
                    top.text.append(c);
                }

                i++;
                continue;
            }

            char next = text.charAt(i + 1);
            if(next == '!' || next == '?')
            {
                // Comments, declarations and processing instructions are dropped whole
                int end = text.startsWith("<!--", i) ? text.indexOf("-->", i + 4) : text.indexOf('>', i + 2);
                if(end < 0)
                {
                    literal = true;
                    continue;
                }

                i = end + (text.startsWith("<!--", i) ? 3 : 1);
                continue;
            }

            boolean end = next == '/';
            int j = i + (end ? 2 : 1);
            if(j >= n || !isLetter(text.charAt(j)))
            {
                top.text.append(c);
                i++;
                continue;
            }

            int start = j;
            while(j < n && (isLetter(text.charAt(j)) || (text.charAt(j) >= '0' && text.charAt(j) <= '9')))
            {
                j++;
            }

            String name = text.substring(start, j).toLowerCase(Locale.ROOT);
            if(end)
            {
                int close = text.indexOf('>', j);
                if(close < 0)
                {
                    literal = true;
                    continue;
                }

                closeTo(stack, name);
                i = close + 1;
                continue;
            }

            Map<String, String> attributes = new LinkedHashMap<>();
            boolean[] slash = new boolean[1];
            int tagEnd = attributes(text, j, attributes, slash);
            if(tagEnd < 0)
            {
                literal = true;
                continue;
            }

            i = tagEnd;
            boolean selfClosed = slash[0];
            boolean isVoid = VOID.contains(name);
            Map<String, String> kept = validAttributes(name, attributes, items, checkItems);
            if(!format.allows(name) || !fits(stack, name) || elements >= ProtocolConstant.MARKUP_MAX_ELEMENTS.getInt() || !hasRequired(name, kept) ||
                    (!isVoid && (stack.size() > MAX_DEPTH || (selfClosed && name.equals("command")))))
            {
                continue;
            }

            elements++;
            flush(stack);
            Open open = new Open(name, kept);
            if(isVoid || selfClosed)
            {
                top.children.add(open.build());
            }
            else
            {
                stack.push(open);
            }
        }

        while(stack.size() > 1)
        {
            close(stack);
        }

        flush(stack);
        return List.copyOf(root.children);
    }

    /**
     * Reads the attributes of a start tag up to its {@code >}. Values are in double quotes, single quotes or none, an
     * attribute without one is empty, the first of a repeated attribute wins, and references are decoded.
     *
     * @param text The markup.
     * @param at Where the attributes start, after the element's name.
     * @param out The attributes read, names in lower case.
     * @param selfClosed Set when the tag ends with {@code />}.
     * @return The index after the tag's {@code >}, or -1 if the text ends inside the tag.
     */
    private static int attributes(String text, int at, Map<String, String> out, boolean[] selfClosed)
    {
        int n = text.length();
        int j = at;
        while(j < n)
        {
            char c = text.charAt(j);
            if(c == '>')
            {
                return j + 1;
            }

            if(c == '/' && j + 1 < n && text.charAt(j + 1) == '>')
            {
                selfClosed[0] = true;
                return j + 2;
            }

            if(isSpace(c) || c == '/')
            {
                j++;
                continue;
            }

            int start = j;
            while(j < n && !isSpace(text.charAt(j)) && text.charAt(j) != '=' && text.charAt(j) != '>' && text.charAt(j) != '/')
            {
                j++;
            }

            String name = text.substring(start, j).toLowerCase(Locale.ROOT);
            while(j < n && isSpace(text.charAt(j)))
            {
                j++;
            }

            StringBuilder value = new StringBuilder();
            if(j < n && text.charAt(j) == '=')
            {
                j++;
                while(j < n && isSpace(text.charAt(j)))
                {
                    j++;
                }

                char quote = j < n && (text.charAt(j) == '"' || text.charAt(j) == '\'') ? text.charAt(j) : 0;
                if(quote != 0)
                {
                    j++;
                }

                while(true)
                {
                    if(j >= n)
                    {
                        return -1;
                    }

                    char v = text.charAt(j);
                    if(quote != 0 ? v == quote : (isSpace(v) || v == '>'))
                    {
                        j += quote != 0 ? 1 : 0;
                        break;
                    }

                    if(v == '&')
                    {
                        j = reference(text, j, value);
                        continue;
                    }

                    if(isTextChar(v) && v != '\n' && v != '\r' && v != '\t')
                    {
                        value.append(v);
                    }

                    j++;
                }
            }

            out.putIfAbsent(name, value.toString());
        }

        return -1;
    }

    /**
     * Ends the pending text of the innermost open element. Whitespace between the parts of a list or table is
     * dropped, and other text there moves to the nearest element that holds text, which puts it before the list or
     * table because elements join their parent only when they close.
     *
     * @param stack The open elements.
     */
    private static void flush(Deque<Open> stack)
    {
        Open top = stack.peek();
        if(top.text.isEmpty())
        {
            return;
        }

        String value = top.text.toString();
        top.text.setLength(0);
        if(top.name == null || !CHILDREN.containsKey(top.name))
        {
            addText(top, value);
            return;
        }

        if(!value.isBlank())
        {
            for(Open open : stack)
            {
                if(open.name == null || !CHILDREN.containsKey(open.name))
                {
                    addText(open, value);
                    return;
                }
            }
        }
    }

    /**
     * Adds text to an open element's children, joined with text that ends them.
     *
     * @param open The element.
     * @param value The text.
     */
    private static void addText(Open open, String value)
    {
        if(!open.children.isEmpty() && open.children.getLast() instanceof Text last)
        {
            open.children.set(open.children.size() - 1, new Text(last.value() + value));
            return;
        }

        open.children.add(new Text(value));
    }

    /**
     * Closes the innermost open element of a name and every element opened after it. An end tag that matches no open
     * element is ignored.
     *
     * @param stack The open elements.
     * @param name The end tag's name.
     */
    private static void closeTo(Deque<Open> stack, String name)
    {
        if(stack.stream().noneMatch(open -> name.equals(open.name)))
        {
            return;
        }

        while(true)
        {
            boolean last = name.equals(stack.peek().name);
            close(stack);
            if(last)
            {
                return;
            }
        }
    }

    /**
     * Closes the innermost open element into its parent. A {@code command} that holds no command is dropped and its
     * text stays.
     *
     * @param stack The open elements.
     */
    private static void close(Deque<Open> stack)
    {
        flush(stack);
        Open open = stack.pop();
        Open parent = stack.peek();
        if(open.name.equals("command") && !closes(open))
        {
            for(Node child : open.children)
            {
                if(child instanceof Text text)
                {
                    addText(parent, text.value());
                }
                else
                {
                    parent.children.add(child);
                }
            }

            return;
        }

        parent.children.add(open.build());
    }

    /**
     * Returns whether an element may be placed inside the current open element stack. The check enforces parent and
     * child restrictions, keeps links out of links and buttons, keeps buttons out of links and buttons, allows only
     * basic inline formatting inside a button, rejects children inside literal elements, limits phrasing elements to
     * inline content, and otherwise allows inline or block content where mixed content is permitted.
     *
     * @param stack The stack of currently open elements.
     * @param name The name of the element to place.
     * @return True if the element fits at the current position.
     */
    private static boolean fits(Deque<Open> stack, String name)
    {
        String parent = stack.peek().name;
        if(PARENTS.containsKey(name))
        {
            if(name.equals("summary"))
            {
                // A summary is the first thing in its details, after blank text at most
                Open top = stack.peek();
                return "details".equals(top.name) && top.text.toString().isBlank() && top.children.stream().allMatch(child -> child instanceof Text text && text.value().isBlank());
            }

            return parent != null && PARENTS.get(name).contains(parent);
        }

        if(parent != null && CHILDREN.containsKey(parent))
        {
            return false;
        }

        if(parent != null && LITERAL.contains(parent))
        {
            return false;
        }

        if(stack.stream().anyMatch(open -> "button".equals(open.name)))
        {
            return BUTTON_CHILDREN.contains(name);
        }

        if((name.equals("a") || name.equals("button")) && stack.stream().anyMatch(open -> "a".equals(open.name)))
        {
            return false;
        }

        if(parent != null && PHRASING.contains(parent))
        {
            return INLINE.contains(name);
        }

        // The top, quotes, list items and table cells hold blocks and inline content alike
        return INLINE.contains(name) || BLOCKS.contains(name);
    }

    /**
     * Returns whether an open element may be closed at its current content.
     * Non-command elements may always close. A command element closes only when its
     * text is a valid command, the command's bot qualifier is valid when present,
     * and any {@code bot} attribute matches the command's bot qualifier when both
     * are present.
     *
     * @param open The open element to check.
     * @return True if the element may be closed.
     */
    private static boolean closes(Open open)
    {
        if(!open.name.equals("command"))
        {
            return true;
        }

        String content = open.children.isEmpty() || !(open.children.getFirst() instanceof Text text) ? "" : text.value();
        Matcher matcher = COMMAND.matcher(content);
        String bot = open.attributes.get("bot");
        return matcher.matches() && (matcher.group(2) == null || isBot(matcher.group(2))) && (bot == null || matcher.group(2) == null ||
                bot.equals(matcher.group(2)));
    }

    /**
     * Returns whether an element has the attributes it needs after its invalid ones were dropped.
     *
     * @param name The element's name.
     * @param attributes Its valid attributes.
     * @return False for a link without {@code href}, an image without {@code src} and a button without {@code action}.
     */
    private static boolean hasRequired(String name, Map<String, String> attributes)
    {
        return switch(name)
        {
            case "a" -> attributes.containsKey("href");
            case "img" -> attributes.containsKey("src");
            case "button" -> attributes.containsKey("action");
            case "time" -> attributes.containsKey("value");
            case "location" -> attributes.containsKey("lat") && attributes.containsKey("lon");
            case "progress" -> attributes.containsKey("value") && Long.parseLong(attributes.get("value")) <= Long.parseLong(attributes.getOrDefault("max", PROGRESS_MAX));
            default -> true;
        };
    }

    /**
     * Returns the attributes of an element that are valid for it, in order. An attribute the element does not have,
     * one with a bad value and the {@code data-} attributes past {@link #MAX_DATA} are dropped.
     *
     * @param name The element name.
     * @param attributes The attributes read.
     * @param items The content's items used to validate image sources.
     * @param checkItems Whether image sources must refer to image files shared by the items.
     * @return The valid attributes.
     */
    private static Map<String, String> validAttributes(String name, Map<String, String> attributes, List<Shareable> items, boolean checkItems)
    {
        Map<String, String> kept = new LinkedHashMap<>();
        int data = 0;
        for(Map.Entry<String, String> attribute : attributes.entrySet())
        {
            String key = attribute.getKey();
            String value = attribute.getValue();
            boolean valid;
            if(key.startsWith("data-"))
            {
                valid = data < MAX_DATA && key.length() > 5 && key.length() <= 5 + MAX_DATA_NAME && value.length() <= MAX_DATA_VALUE &&
                        key.chars().allMatch(c -> (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-');
                data += valid ? 1 : 0;
            }
            else
            {
                valid = switch(key)
                {
                    case "href" -> name.equals("a") && (isWebUrl(value) || hotlink(value) != null);
                    case "bot" -> name.equals("command") && isBot(value);
                    case "src" -> name.equals("img") && isImage(value, items, checkItems);
                    case "alt" -> name.equals("img") && value.length() <= MAX_ALT;
                    case "width", "height" -> name.equals("img") && isNumber(value, 1, MediaInfo.MAX_DIMENSION);
                    case "colspan", "rowspan" -> (name.equals("td") || name.equals("th")) && isNumber(value, 1, MAX_SPAN);
                    case "start" -> name.equals("ol") && isNumber(value, 0, MAX_START);
                    case "lang" -> name.equals("pre") && LANG.matcher(value).matches();
                    case "action" -> name.equals("button") && Validate.text(value, MAX_ACTION);
                    case "color" -> COLORED.contains(name) && NamedEnumInterface.fromName(AccentColor.class, value) != null;
                    case "style" -> STYLES.getOrDefault(name, Set.of()).contains(value);
                    case "value" -> (name.equals("time") && isLong(value, MAX_TIME)) || (name.equals("progress") && isNumber(value, 0, MAX_PROGRESS));
                    case "max" -> name.equals("progress") && isNumber(value, 1, MAX_PROGRESS);
                    case "lat" -> name.equals("location") && isCoordinate(value, 90);
                    case "lon" -> name.equals("location") && isCoordinate(value, 180);
                    case "zoom" -> name.equals("location") && isNumber(value, 1, MAX_ZOOM);
                    case "label" -> name.equals("location") && Validate.optionalText(value, MAX_ALT);
                    case "open" -> name.equals("details") && (value.isEmpty() || value.equals("open"));
                    default -> false;
                };
            }

            if(valid)
            {
                kept.put(key, value);
            }
        }

        return kept;
    }

    /**
     * Returns whether a value is a valid HTTP or HTTPS web URL.
     *
     * @param value The value to check.
     * @return True if the value starts with {@code http://} or {@code https://}, does not exceed the maximum URL length,
     *         contains no disallowed characters, has a non-empty authority, and does not include user information.
     */
    private static boolean isWebUrl(String value)
    {
        int scheme = value.startsWith("https://") ? 8 : (value.startsWith("http://") ? 7 : -1);
        if(scheme < 0 || value.length() > MAX_URL)
        {
            return false;
        }

        int authorityEnd = value.length();
        for(int i = 0; i < value.length(); i++)
        {
            char c = value.charAt(i);
            if(c <= ' ' || Character.isISOControl(c) || Character.isWhitespace(c) || Character.isSpaceChar(c) ||
                    Character.getType(c) == Character.FORMAT || "<>\"'`\\".indexOf(c) >= 0)
            {
                return false;
            }

            if(i >= scheme && authorityEnd == value.length() && (c == '/' || c == '?' || c == '#'))
            {
                authorityEnd = i;
            }
        }

        String authority = value.substring(scheme, authorityEnd);
        return !authority.isEmpty() && authority.indexOf('@') < 0;
    }

    /**
     * Parses a value as a hotlink only when it has no leading or trailing whitespace.
     *
     * @param value The value to parse.
     * @return The parsed hotlink, or null if the value has leading or trailing whitespace or is not a valid hotlink.
     */
    private static Hotlink hotlink(String value)
    {
        return value.equals(value.strip()) ? Hotlink.tryParse(value) : null;
    }

    /**
     * Determines whether the specified peer address value represents a bot.
     *
     * @param value the peer address value to parse and check
     * @return true if the value is a valid peer address representing a bot; false otherwise
     */
    private static boolean isBot(String value)
    {
        try
        {
            return PeerAddress.parse(value).isBot();
        }
        catch(SocialboxException e)
        {
            return false;
        }
    }

    /**
     * Determines whether the specified value references an image file.
     *
     * @param value the value to evaluate as a hotlink reference
     * @param items the shareable items to search when item validation is required
     * @param checkItems whether to verify that the referenced file exists in the provided items and is an image
     * @return true if the value references a valid image file, or if item validation is not required and the value contains a valid file UUID; false otherwise
     */
    private static boolean isImage(String value, List<Shareable> items, boolean checkItems)
    {
        Hotlink link = hotlink(value);
        if(link == null || link.fileUuid() == null)
        {
            return false;
        }

        return !checkItems || items.stream().anyMatch(item -> item != null && item.type() == ShareableType.FILE && item.file() != null &&
                item.media() != null && item.media().type() == MediaType.IMAGE && isFile(item, link));
    }

    /**
     * Determines whether the specified shareable item represents a file associated
     * with the given hotlink.
     *
     * @param item the shareable item to check
     * @param link the hotlink to compare against the item's file hotlink
     * @return true if the item's file hotlink equals the specified hotlink; false if the item is not associated with the
     *         hotlink or if the file information cannot be accessed
     */
    private static boolean isFile(Shareable item, Hotlink link)
    {
        try
        {
            return item.file().hotlink().equals(link);
        }
        catch(SocialboxException e)
        {
            return false;
        }
    }

    /**
     * Determines whether the specified value is a non-empty decimal number within the given inclusive range.
     *
     * @param value the string value to validate
     * @param min the minimum allowed numeric value, inclusive
     * @param max the maximum allowed numeric value, inclusive
     * @return true if the value contains only digits, has at most 10 characters, and its numeric value is between min and max; false otherwise
     */
    private static boolean isNumber(String value, int min, int max)
    {
        if(value.isEmpty() || value.length() > 10 || value.chars().anyMatch(c -> c < '0' || c > '9'))
        {
            return false;
        }

        long number = Long.parseLong(value);
        return number >= min && number <= max;
    }

    /**
     * Decodes the reference at an {@code &} into the output. A reference is {@code &amp;}, {@code &lt;}, {@code &gt;},
     * {@code &quot;}, {@code &apos;}, {@code &#N;} or {@code &#xH;}. Anything else leaves the {@code &} as literal text,
     * and a numeric reference to a surrogate, a control character or no code point gives U+FFFD.
     *
     * @param text The markup.
     * @param at The index of the {@code &}.
     * @param out Where the decoded character goes.
     * @return The index after the reference, or after the {@code &} when it starts none.
     */
    private static int reference(String text, int at, StringBuilder out)
    {
        int end = -1;
        for(int k = at + 1; k < text.length() && k <= at + 10; k++)
        {
            if(text.charAt(k) == ';')
            {
                end = k;
                break;
            }
        }

        String name = end < 0 ? "" : text.substring(at + 1, end);
        int codePoint;
        switch(name)
        {
            case "amp" -> codePoint = '&';
            case "lt" -> codePoint = '<';
            case "gt" -> codePoint = '>';
            case "quot" -> codePoint = '"';
            case "apos" -> codePoint = '\'';
            default ->
            {
                boolean hex = name.startsWith("#x") || name.startsWith("#X");
                String digits = name.startsWith("#") ? name.substring(hex ? 2 : 1) : "";
                if(digits.isEmpty() || digits.length() > (hex ? 6 : 7) || !digits.chars().allMatch(c -> hex ? Character.digit(c, 16) >= 0 : (c >= '0' && c <= '9')))
                {
                    out.append('&');
                    return at + 1;
                }

                codePoint = Integer.parseInt(digits, hex ? 16 : 10);
            }
        }

        if(!Character.isValidCodePoint(codePoint) || (codePoint >= 0xD800 && codePoint <= 0xDFFF) || (codePoint <= 0xFFFF && !isTextChar((char) codePoint)))
        {
            codePoint = 0xFFFD;
        }

        out.appendCodePoint(codePoint);
        return end + 1;
    }

    /**
     * Determines whether the specified character is considered a text character.
     * A character is considered text if it is a newline, tab, carriage return,
     * or any character that is not an ISO control character.
     *
     * @param c the character to evaluate
     * @return true if the character is considered a text character; false otherwise
     */
    private static boolean isTextChar(char c)
    {
        return c == '\n' || c == '\t' || c == '\r' || !Character.isISOControl(c);
    }

    /**
     * Returns whether a character is an ASCII letter of either case, the first character of a tag's name.
     *
     * @param c The character.
     * @return True for {@code A-Z} and {@code a-z}.
     */
    private static boolean isLetter(char c)
    {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /**
     * Determines whether the specified character is a recognized whitespace character.
     *
     * @param c the character to check
     * @return true if the character is a space, tab, newline, or carriage return; false otherwise
     */
    private static boolean isSpace(char c)
    {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    /**
     * Appends the plain-text representation of the supplied nodes to the output buffer.
     * Text nodes are appended directly, while element nodes are processed recursively.
     * Elements configured as block elements are separated with line breaks, line break
     * elements append a newline, image elements append their alternative text, and table
     * cells append a trailing tab after their contents.
     *
     * @param nodes the nodes to convert to plain text
     * @param out the destination buffer that receives the generated plain text
     */
    private static void plain(List<Node> nodes, StringBuilder out)
    {
        for(Node node : nodes)
        {
            if(node instanceof Text text)
            {
                out.append(text.value());
                continue;
            }

            Element element = (Element) node;
            boolean block = LINE_BREAKS.contains(element.name());
            if(block)
            {
                newLine(out);
            }

            switch(element.name())
            {
                case "br" -> out.append('\n');
                case "img" -> out.append(element.attributes().getOrDefault("alt", ""));
                case "time" -> out.append(Instant.ofEpochMilli(Long.parseLong(element.attribute("value"))));
                case "progress" -> out.append(progressText(element));
                case "location" -> out.append(element.attribute("label") != null ? element.attribute("label") : element.attribute("lat") + ", " + element.attribute("lon"));
                case "td", "th" ->
                {
                    plain(element.children(), out);
                    out.append('\t');
                }
                default -> plain(element.children(), out);
            }

            if(block)
            {
                newLine(out);
            }
        }
    }

    /**
     * Appends a newline character to the specified builder when it is not empty
     * and does not already end with a newline.
     *
     * @param out the builder to update
     */
    private static void newLine(StringBuilder out)
    {
        if(!out.isEmpty() && out.charAt(out.length() - 1) != '\n')
        {
            out.append('\n');
        }
    }

    /**
     * Scans the provided nodes for peer mentions and adds any discovered peer addresses
     * to the supplied collection.
     *
     * Text nodes are scanned for hotlinks, anchor elements are inspected through their
     * href attribute, and non-literal child elements are processed recursively.
     *
     * @param nodes the nodes to inspect for mentions
     * @param found the collection to which discovered peer addresses are added
     */
    private static void mentions(List<Node> nodes, List<PeerAddress> found)
    {
        for(Node node : nodes)
        {
            if(node instanceof Text text)
            {
                for(Hotlink.Found link : Hotlink.scan(text.value()))
                {
                    addMention(link.link(), found);
                }

                continue;
            }

            Element element = (Element) node;
            if(element.name().equals("a"))
            {
                Hotlink link = hotlink(element.attribute("href"));
                if(link != null)
                {
                    addMention(link, found);
                }
            }
            else if(!LITERAL.contains(element.name()) && !element.name().equals("button"))
            {
                mentions(element.children(), found);
            }
        }
    }

    /**
     * Adds the target peer address from the specified hotlink to the collection of found
     * addresses when the hotlink refers to an account, the target is a peer address, the
     * address is not a host address, and it has not already been collected.
     *
     * @param link the hotlink to inspect for an account peer address target
     * @param found the list of peer addresses collected so far
     */
    private static void addMention(Hotlink link, List<PeerAddress> found)
    {
        if(link.type() == HotlinkType.ACCOUNT && link.target() instanceof PeerAddress address && !address.isHost() && !found.contains(address))
        {
            found.add(address);
        }
    }

    /**
     * Scans the supplied nodes for command references and appends discovered commands to the provided collection.
     * Text nodes are searched for inline command patterns, while command elements are parsed directly. Child nodes
     * are searched recursively unless they are links or literal elements.
     *
     * @param nodes the nodes to inspect for command references
     * @param found the collection to which discovered commands are appended
     */
    private static void commands(List<Node> nodes, List<Command> found)
    {
        for(Node node : nodes)
        {
            if(node instanceof Text text)
            {
                Matcher matcher = COMMAND_IN_TEXT.matcher(text.value());
                while(matcher.find())
                {
                    PeerAddress bot = matcher.group(2) == null ? null : botOf(matcher.group(2));
                    if(matcher.group(2) == null || bot != null)
                    {
                        found.add(new Command(matcher.group(1), bot));
                    }
                }

                continue;
            }

            Element element = (Element) node;
            if(element.name().equals("command"))
            {
                Matcher matcher = COMMAND.matcher(((Text) element.children().getFirst()).value());
                if(matcher.matches())
                {
                    String bot = element.attribute("bot") != null ? element.attribute("bot") : matcher.group(2);
                    found.add(new Command(matcher.group(1), bot == null ? null : botOf(bot)));
                }
            }
            else if(!element.name().equals("a") && !element.name().equals("button") && !LITERAL.contains(element.name()))
            {
                commands(element.children(), found);
            }
        }
    }

    /**
     * Converts the specified value to a bot peer address when it represents a bot.
     *
     * @param value the value to check and parse as a bot peer address
     * @return the parsed bot peer address, or {@code null} if the value does not represent a bot
     */
    private static PeerAddress botOf(String value)
    {
        return isBot(value) ? PeerAddress.parse(value) : null;
    }

    /**
     * Determines whether the specified nodes contain a web link.
     *
     * @param nodes the nodes to inspect
     * @return true if any node or descendant node is an anchor element with a web URL in its href attribute; false otherwise
     */
    private static boolean hasWebLink(List<Node> nodes)
    {
        for(Node node : nodes)
        {
            if(node instanceof Element element && ((element.name().equals("a") && isWebUrl(element.attribute("href"))) || hasWebLink(element.children())))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Replaces what only bots and hosts may show by what anyone may, which is a button's label and a progress bar's
     * {@code value/max}, joining their text with the text around them.
     *
     * @param nodes The nodes.
     * @return The nodes without buttons or progress bars.
     */
    private static List<Node> unwrapAutomated(List<Node> nodes)
    {
        Open out = new Open(null, Map.of());
        for(Node node : nodes)
        {
            if(node instanceof Text text)
            {
                addText(out, text.value());
            }
            else if(node instanceof Element element && element.name().equals("progress"))
            {
                addText(out, progressText(element));
            }
            else if(node instanceof Element element && element.name().equals("button"))
            {
                unwrapAutomated(element.children()).forEach(child -> {
                    if(child instanceof Text text)
                    {
                        addText(out, text.value());
                    }
                    else
                    {
                        out.children.add(child);
                    }
                });
            }
            else
            {
                Element element = (Element) node;
                out.children.add(element.children().isEmpty() ? element : new Element(element.name(), element.attributes(), unwrapAutomated(element.children())));
            }
        }

        return List.copyOf(out.children);
    }

    /**
     * Returns the plain form of a progress bar.
     *
     * @param progress The {@code progress} element.
     * @return {@code value/max}.
     */
    private static String progressText(Element progress)
    {
        return progress.attribute("value") + "/" + progress.attributes().getOrDefault("max", PROGRESS_MAX);
    }

    /**
     * Returns whether a value is a whole number from 0 to a maximum, in decimal digits.
     *
     * @param value The value.
     * @param max The largest allowed.
     * @return True if valid.
     */
    private static boolean isLong(String value, long max)
    {
        if(value.isEmpty() || value.length() > 18 || value.chars().anyMatch(c -> c < '0' || c > '9'))
        {
            return false;
        }

        return Long.parseLong(value) <= max;
    }

    /**
     * Returns whether a value is a coordinate in degrees, a plain decimal with an optional sign and at most
     * {@link #MAX_DECIMALS} decimals, within plus or minus a limit.
     *
     * @param value The value.
     * @param limit 90 for a latitude, 180 for a longitude.
     * @return True if valid.
     */
    private static boolean isCoordinate(String value, int limit)
    {
        if(!COORDINATE.matcher(value).matches())
        {
            return false;
        }

        return new BigDecimal(value).abs().compareTo(BigDecimal.valueOf(limit)) <= 0;
    }
}
