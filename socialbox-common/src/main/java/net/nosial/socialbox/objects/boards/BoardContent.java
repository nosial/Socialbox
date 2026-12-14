package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.Arrays;
import java.util.List;

/**
 * The content of a post or comment (or of an edit), encoded as MessagePack; the item's signature covers the hash of
 * exactly those bytes. Files are hosted in the board's container on its origin server; on public boards their keys
 * are public, like the rest of the content.
 *
 * @param title The title of a post, null for comments; plain text ({@link TextFormat#NONE}).
 * @param text The text, {@link TextFormat#RICH} markup whose images are files of {@code items}; may be null.
 * @param items What the item shares (files, media, contacts, spaces); its files are in the board's container.
 * @param alias The identity of another network the item speaks for (a bridged author), shown with the author; null if none.
 * @param folder The library folder of a {@code file} item, a path of at most {@value #MAX_FOLDER_DEPTH} names separated
 *               by {@code /}; null for the library's top.
 */
public record BoardContent(String title, String text, List<Shareable> items, Alias alias, String folder)
{
    /**
     * Normalizes the files.
     */
    public BoardContent
    {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * The deepest library folder path.
     */
    public static final int MAX_FOLDER_DEPTH = 8;

    /**
     * The longest name of one library folder.
     */
    public static final int MAX_FOLDER_NAME = 128;

    /**
     * Content of a post or comment with plain files.
     *
     * @param title The title, null for comments.
     * @param text The text, Rich markup.
     * @param files The files, may be null.
     * @return The content.
     */
    public static BoardContent of(String title, String text, List<FileReference> files)
    {
        return new BoardContent(title, text, Shareable.files(files), null, null);
    }

    /**
     * Returns the same content speaking for an alias (only bots and hosts may, core section 2.7).
     *
     * @param alias The alias, null for none.
     * @return The content.
     */
    public BoardContent withAlias(Alias alias)
    {
        return new BoardContent(this.title, this.text, this.items, alias, this.folder);
    }

    /**
     * Returns every file the content references (shared files and their previews), which must all be in the board's
     * container.
     *
     * @return The references.
     */
    public List<FileReference> media()
    {
        return Shareable.references(this.items);
    }

    /**
     * Returns the text as a reader shows it, parsed as Rich markup (literal text if it is invalid).
     *
     * @return The nodes.
     */
    public List<Markup.Node> body()
    {
        return Markup.render(this.text, TextFormat.RICH, this.items);
    }

    /**
     * Returns the text without its markup.
     *
     * @return The plain text, or null.
     */
    public String plainText()
    {
        return Markup.plainText(this.text, TextFormat.RICH);
    }

    /**
     * Returns whether the content has the shape of an item of a type, within the board limits: posts have a title,
     * comments a text, library files exactly one file (and only they a folder), every shareable is well formed, and
     * the title, text and items stay within their limits, and the text is valid markup. Origins check it before storing; members of a private
     * board check it as they replay.
     *
     * @param shape The item's type (an edit has its target's type).
     * @param maxTitle The longest title.
     * @param maxText The longest text.
     * @param maxMedia The most items.
     * @return True if it fits.
     */
    public boolean fits(BoardItemType shape, long maxTitle, long maxText, long maxMedia)
    {
        boolean library = shape == BoardItemType.FILE;
        boolean post = shape == BoardItemType.POST;
        return !((post && (this.title == null || this.title.isBlank())) || (this.title != null && this.title.length() > maxTitle) ||
                (!post && !library && this.title != null) || (!post && !library && (this.text == null || this.text.isBlank())) ||
                (library && (this.items.size() != 1 || Shareable.filesOf(this.items).size() != 1)) ||
                (!library && this.folder != null) || !this.isWellFormed() || (this.text != null && this.text.length() > maxText) ||
                this.items.size() > maxMedia || !Markup.isValid(this.text, TextFormat.RICH, this.items));
    }

    /**
     * Returns whether the shareables, the alias and the folder have a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        if(this.items.stream().anyMatch(item -> item == null || !item.isWellFormed()) || (this.alias != null && !this.alias.isWellFormed()))
        {
            return false;
        }

        if(this.folder == null)
        {
            return true;
        }

        String[] names = this.folder.split("/", -1);
        return names.length <= MAX_FOLDER_DEPTH && Arrays.stream(names).allMatch(name -> !name.isBlank() && name.length() <= MAX_FOLDER_NAME &&
                name.codePoints().noneMatch(Character::isISOControl));
    }
}
