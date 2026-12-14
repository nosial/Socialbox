package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.HotlinkType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.enums.shareables.ShareableType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.shareables.MediaInfo;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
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

    private static final String BOT_FORM = "[a-z0-9._-]+@[a-z0-9-]+(?:\\.[a-z0-9-]+)+";
    private static final Pattern COMMAND = Pattern.compile("^/(" + BotCommand.NAME_REGEX + ")(?::(" + BOT_FORM + "))?$");
    private static final Pattern COMMAND_IN_TEXT = Pattern.compile("(?<!\\S)/(" + BotCommand.NAME_REGEX + ")(?::(" + BOT_FORM + "))?(?![\\w@/:-]|\\.\\w)");
    private static final Pattern LANG = Pattern.compile("^[A-Za-z0-9+#._-]{1," + MAX_LANG + "}$");
    private static final Set<String> INLINE = Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command", "img");
    private static final Set<String> BLOCKS = Set.of("p", "h1", "h2", "h3", "blockquote", "pre", "ul", "ol", "hr", "table");
    private static final Set<String> PHRASING = Set.of("p", "h1", "h2", "h3", "b", "i", "u", "s", "spoiler", "a");
    private static final Set<String> LITERAL = Set.of("code", "pre", "command");
    private static final Set<String> VOID = Set.of("br", "hr", "img");
    private static final Set<String> LINE_BREAKS = Set.of("p", "h1", "h2", "h3", "blockquote", "pre", "ul", "ol", "li", "table", "tr", "hr");
    private static final Map<String, Set<String>> CHILDREN = Map.of("ul", Set.of("li"), "ol", Set.of("li"), "table",
            Set.of("thead", "tbody", "tr"), "thead", Set.of("tr"), "tbody", Set.of("tr"), "tr", Set.of("th", "td"));
    private static final Map<String, Set<String>> PARENTS = Map.of("li", Set.of("ul", "ol"), "thead", Set.of("table"), "tbody",
            Set.of("table"), "tr", Set.of("table", "thead", "tbody"), "th", Set.of("tr"), "td", Set.of("tr"));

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
     * Parses markup of a format, checking every image against the content's items.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @param items The content's items, may be null.
     * @return The nodes, or null if the markup is invalid.
     */
    public static List<Node> parse(String text, TextFormat format, List<Shareable> items)
    {
        return parse(text, format, items == null ? List.of() : items, true);
    }

    /**
     * Returns whether markup of a format is valid with the content's items.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @param items The content's items, may be null.
     * @return True if valid (or absent).
     */
    public static boolean isValid(String text, TextFormat format, List<Shareable> items)
    {
        return text == null || parse(text, format, items) != null;
    }

    /**
     * Returns the nodes a reader shows: the parsed markup, or the whole text as literal text if it is invalid.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @param items The content's items, may be null.
     * @return The nodes.
     */
    public static List<Node> render(String text, TextFormat format, List<Shareable> items)
    {
        List<Node> nodes = parse(text, format, items);
        return nodes != null ? nodes : List.of(new Text(text));
    }

    /**
     * Returns the plain text of markup, without its elements. Line breaks, blocks and list items end lines, table
     * cells end with a tab and images give their {@code alt}. Invalid markup gives the text as it is.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return The plain text, or null.
     */
    public static String plainText(String text, TextFormat format)
    {
        List<Node> nodes = parse(text, format, null, false);
        if(nodes == null || format == TextFormat.NONE)
        {
            return text;
        }

        StringBuilder out = new StringBuilder();
        plain(nodes, out);
        return out.toString().strip();
    }

    /**
     * Returns the accounts markup mentions, in order and each once. They are the account hotlinks of its text outside
     * links, code and commands, and the links to accounts. Hosts are never mentioned. Invalid markup mentions nobody.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return The accounts.
     */
    public static List<PeerAddress> mentions(String text, TextFormat format)
    {
        List<PeerAddress> found = new ArrayList<>();
        List<Node> nodes = parse(text, format, null, false);
        if(nodes != null)
        {
            mentions(nodes, found);
        }

        return found;
    }

    /**
     * Returns the bot commands of markup, in order. They are the {@code command} elements and the words of its text,
     * outside links and code, that read {@code /name} or {@code /name:bot@domain}. Invalid markup has none.
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return The commands.
     */
    public static List<Command> commands(String text, TextFormat format)
    {
        List<Command> found = new ArrayList<>();
        List<Node> nodes = parse(text, format, null, false);
        if(nodes != null)
        {
            commands(nodes, found);
        }

        return found;
    }

    /**
     * Returns whether markup holds a URL, a web link or {@code ://} in its text (invalid markup is searched as it is).
     *
     * @param text The markup, may be null.
     * @param format The format.
     * @return True if it holds a URL.
     */
    public static boolean hasUrl(String text, TextFormat format)
    {
        List<Node> nodes = parse(text, format, null, false);
        if(nodes == null || format == TextFormat.NONE)
        {
            return text != null && text.contains("://");
        }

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

        /**
         * Ends the pending text. Lists and tables hold only whitespace between their elements, which is dropped.
         */
        private boolean flush()
        {
            if(this.text.isEmpty())
            {
                return true;
            }

            String value = this.text.toString();
            this.text.setLength(0);
            if(this.name != null && CHILDREN.containsKey(this.name))
            {
                return value.isBlank();
            }

            this.children.add(new Text(value));
            return true;
        }

        private Element build()
        {
            return new Element(this.name, Collections.unmodifiableMap(this.attributes), List.copyOf(this.children));
        }
    }

    /**
     * Parses the specified text into a list of markup nodes according to the given text format.
     * Returns an empty list when the text is null, or when the text is empty and no nodes are produced.
     * Returns null when the text contains invalid markup, disallowed elements, malformed references,
     * invalid characters, invalid attributes, excessive nesting, or more elements than allowed.
     *
     * @param text the text to parse, or null to return an empty list
     * @param format the text format that determines which markup elements are allowed
     * @param items the shareable items used to validate item-related attributes
     * @param checkItems whether item-related attributes should be validated against the provided items
     * @return an immutable list of parsed nodes, an empty list if there is no content, or null if parsing fails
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
        int i = 0;
        int n = text.length();
        while(i < n)
        {
            char c = text.charAt(i);
            Open top = stack.peek();
            if(c == '&')
            {
                i = reference(text, i, top.text);
                if(i < 0)
                {
                    return null;
                }

                continue;
            }

            if(c != '<')
            {
                if(!isTextChar(c))
                {
                    return null;
                }

                top.text.append(c);
                i++;
                continue;
            }

            if(!top.flush())
            {
                return null;
            }

            if(i + 1 < n && text.charAt(i + 1) == '/')
            {
                int end = text.indexOf('>', i + 2);
                if(end < 0 || top.name == null || !top.name.equals(text.substring(i + 2, end)) || !closes(top))
                {
                    return null;
                }

                stack.pop();
                stack.peek().children.add(top.build());
                i = end + 1;
                continue;
            }

            int j = i + 1;
            while(j < n && isNameChar(text.charAt(j)))
            {
                j++;
            }

            String name = text.substring(i + 1, j);
            if(!format.allows(name) || !fits(stack, name))
            {
                return null;
            }

            Map<String, String> attributes = new LinkedHashMap<>();
            boolean selfClosed = false;
            while(true)
            {
                if(j >= n)
                {
                    return null;
                }

                char d = text.charAt(j);
                if(d == '>')
                {
                    j++;
                    break;
                }

                if(d == '/')
                {
                    if(j + 1 >= n || text.charAt(j + 1) != '>')
                    {
                        return null;
                    }

                    selfClosed = true;
                    j += 2;
                    break;
                }

                // Every attribute follows whitespace
                if(!isSpace(d))
                {
                    return null;
                }

                while(j < n && isSpace(text.charAt(j)))
                {
                    j++;
                }

                if(j < n && (text.charAt(j) == '>' || text.charAt(j) == '/'))
                {
                    continue;
                }

                int start = j;
                while(j < n && (isNameChar(text.charAt(j)) || text.charAt(j) == '-'))
                {
                    j++;
                }

                String attribute = text.substring(start, j);
                if(attribute.isEmpty() || j + 1 >= n || text.charAt(j) != '=' || text.charAt(j + 1) != '"')
                {
                    return null;
                }

                j += 2;
                StringBuilder value = new StringBuilder();
                while(true)
                {
                    if(j >= n)
                    {
                        return null;
                    }

                    char v = text.charAt(j);
                    if(v == '"')
                    {
                        j++;
                        break;
                    }

                    if(v == '&')
                    {
                        j = reference(text, j, value);
                        if(j < 0)
                        {
                            return null;
                        }

                        continue;
                    }

                    if(v == '<' || Character.isISOControl(v))
                    {
                        return null;
                    }

                    value.append(v);
                    j++;
                }

                if(attributes.put(attribute, value.toString()) != null)
                {
                    return null;
                }
            }

            if((selfClosed && !VOID.contains(name)) || ++elements > ProtocolConstant.MARKUP_MAX_ELEMENTS.getInt() ||
                    !isValidAttributes(name, attributes, items, checkItems))
            {
                return null;
            }

            Open open = new Open(name, attributes);
            if(VOID.contains(name))
            {
                top.children.add(open.build());
            }
            else
            {
                if(stack.size() > MAX_DEPTH)
                {
                    return null;
                }

                stack.push(open);
            }

            i = j;
        }

        if(stack.size() != 1 || !root.flush())
        {
            return null;
        }

        return List.copyOf(root.children);
    }

    /**
     * Returns whether an element may be placed inside the current open element stack.
     * The check enforces parent and child restrictions, prevents nested links, rejects
     * children inside literal elements, limits phrasing elements to inline content, and
     * otherwise allows inline or block content where mixed content is permitted.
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
            return parent != null && PARENTS.get(name).contains(parent);
        }

        if(parent != null && CHILDREN.containsKey(parent))
        {
            return false;
        }

        if(name.equals("a") && stack.stream().anyMatch(open -> "a".equals(open.name)))
        {
            return false;
        }

        if(parent != null && LITERAL.contains(parent))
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

        String content = open.children.isEmpty() ? "" : ((Text) open.children.getFirst()).value();
        Matcher matcher = COMMAND.matcher(content);
        String bot = open.attributes.get("bot");
        return matcher.matches() && (matcher.group(2) == null || isBot(matcher.group(2))) && (bot == null || matcher.group(2) == null ||
                bot.equals(matcher.group(2)));
    }

    /**
     * Returns whether all attributes are valid for an element.
     *
     * @param name The element name.
     * @param attributes The attributes to validate.
     * @param items The content's items used to validate image sources.
     * @param checkItems Whether image sources must refer to image files shared by the items.
     * @return True if every attribute is allowed for the element, all attribute values are valid, required attributes are
     *         present for elements that need them, and data attributes stay within their count, name and value limits.
     */
    private static boolean isValidAttributes(String name, Map<String, String> attributes, List<Shareable> items, boolean checkItems)
    {
        int data = 0;
        for(Map.Entry<String, String> attribute : attributes.entrySet())
        {
            String key = attribute.getKey();
            String value = attribute.getValue();
            if(key.startsWith("data-"))
            {
                if(++data > MAX_DATA || key.length() == 5 || key.length() > 5 + MAX_DATA_NAME || value.length() > MAX_DATA_VALUE)
                {
                    return false;
                }

                continue;
            }

            boolean valid = switch(key)
            {
                case "href" -> name.equals("a") && (isWebUrl(value) || hotlink(value) != null);
                case "bot" -> name.equals("command") && isBot(value);
                case "src" -> name.equals("img") && isImage(value, items, checkItems);
                case "alt" -> name.equals("img") && value.length() <= MAX_ALT;
                case "width", "height" -> name.equals("img") && isNumber(value, 1, MediaInfo.MAX_DIMENSION);
                case "colspan", "rowspan" -> (name.equals("td") || name.equals("th")) && isNumber(value, 1, MAX_SPAN);
                case "start" -> name.equals("ol") && isNumber(value, 0, MAX_START);
                case "lang" -> name.equals("pre") && LANG.matcher(value).matches();
                default -> false;
            };

            if(!valid)
            {
                return false;
            }
        }

        return switch(name)
        {
            case "a" -> attributes.containsKey("href");
            case "img" -> attributes.containsKey("src");
            default -> true;
        };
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
     * @return true if the value contains only digits, has at most 9 characters, and its numeric value is between min and max; false otherwise
     */
    private static boolean isNumber(String value, int min, int max)
    {
        if(value.isEmpty() || value.length() > 9 || value.chars().anyMatch(c -> c < '0' || c > '9'))
        {
            return false;
        }

        int number = Integer.parseInt(value);
        return number >= min && number <= max;
    }

    /**
     * Parses an XML-style character or entity reference starting at the specified index and appends the
     * resolved character to the output buffer.
     *
     * @param text the source text containing the reference
     * @param at the index of the ampersand that begins the reference
     * @param out the buffer to which the resolved code point is appended
     * @return the index immediately after the terminating semicolon when the reference is valid, or -1 if the reference is invalid
     */
    private static int reference(String text, int at, StringBuilder out)
    {
        int end = text.indexOf(';', at + 1);
        if(end < 0 || end - at > 10)
        {
            return -1;
        }

        String name = text.substring(at + 1, end);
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
                boolean hex = name.startsWith("#x");
                String digits = name.startsWith("#") ? name.substring(hex ? 2 : 1) : "";
                if(digits.isEmpty() || digits.length() > (hex ? 6 : 7) || !digits.chars().allMatch(c -> hex ? Character.digit(c, 16) >= 0 : (c >= '0' && c <= '9')))
                {
                    return -1;
                }

                codePoint = Integer.parseInt(digits, hex ? 16 : 10);
            }
        }

        if(!Character.isValidCodePoint(codePoint) || (codePoint >= 0xD800 && codePoint <= 0xDFFF) || (codePoint <= 0xFFFF && !isTextChar((char) codePoint)))
        {
            return -1;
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
     * Determines whether the specified character is a valid name character. A valid name character is a lowercase ASCII
     * letter from {@code 'a'} to {@code 'z'}or a digit from {@code '0'} to {@code '9'}.
     *
     * @param c the character to test
     * @return {@code true} if the character is a lowercase ASCII letter or digit; {@code false} otherwise
     */
    private static boolean isNameChar(char c)
    {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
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
            else if(!LITERAL.contains(element.name()))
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
            else if(!element.name().equals("a") && !LITERAL.contains(element.name()))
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
}
