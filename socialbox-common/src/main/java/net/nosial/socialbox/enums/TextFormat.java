package net.nosial.socialbox.enums;

import java.util.Set;

public enum TextFormat
{
    /**
     * Literal text, never parsed.
     */
    NONE(Set.of()),

    /**
     * Inline markup.
     */
    BASIC(Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command", "span", "time")),

    /**
     * Inline markup with blocks, lists, tables, inline images, hotlink cards, locations, collapsible sections, and the buttons
     * and progress bars of bots and hosts.
     */
    RICH(Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command", "p", "h1", "h2", "h3", "blockquote", "pre", "ul",
            "ol", "li", "hr", "table", "thead", "tbody", "tr", "th", "td", "img", "button", "span", "time", "details", "summary", "progress", "location"));

    private final Set<String> elements;

    TextFormat(Set<String> elements)
    {
        this.elements = elements;
    }

    /**
     * Returns whether the format allows an element.
     *
     * @param name The element's name.
     * @return True if allowed.
     */
    public boolean allows(String name)
    {
        return this.elements.contains(name);
    }
}
