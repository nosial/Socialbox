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
    BASIC(Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command")),

    /**
     * Inline markup with blocks, lists, tables, inline images and hotlink cards.
     */
    RICH(Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command", "p", "h1", "h2", "h3", "blockquote", "pre", "ul",
            "ol", "li", "hr", "table", "thead", "tbody", "tr", "th", "td", "img"));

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
