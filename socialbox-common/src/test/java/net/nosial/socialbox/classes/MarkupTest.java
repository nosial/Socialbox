package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.MediaInfo;
import net.nosial.socialbox.objects.shareables.Shareable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MarkupTest
{
    private static final UUID FILE = UUID.fromString("01a22772-9276-7ded-9c96-e180d30b1f88");
    private static final char RLO = (char) 0x202E;
    private static final String SRC = "alice@coffee.com/" + FILE;
    private static final List<Shareable> IMAGE = List.of(Shareable.media(new FileReference("alice@coffee.com", FILE, new byte[32], "a.jxl",
            "image/jxl", 10, 10), new MediaInfo(MediaType.IMAGE, 10, 10, null, null, null)));

    private static boolean rich(String text)
    {
        return Markup.isValid(text, TextFormat.RICH, IMAGE);
    }

    @Test
    public void testFormats()
    {
        String table = "<table><tr><th colspan=\"2\">A</th></tr>\n<tr><td>1</td><td><b>2</b></td></tr></table>";
        assertTrue(rich(table));
        assertFalse(Markup.isValid(table, TextFormat.BASIC, null));
        assertTrue(Markup.isValid("<b>bold</b> <i>it</i> <code>x &lt; y</code><br>", TextFormat.BASIC, null));
        assertTrue(rich("<p>One<br/>two</p><ul> <li>a</li> <li><p>b</p></li> </ul><blockquote><pre lang=\"java\">int x;</pre></blockquote><hr>"));

        // None is never parsed
        assertEquals(List.of(new Markup.Text("<script>")), Markup.parse("<script>", TextFormat.NONE, null));
        assertEquals("a < b & c", Markup.plainText("a < b & c", TextFormat.NONE));
    }

    @Test
    public void testDangerousMarkupIsInvalid()
    {
        for(String text : List.of("<script>x</script>", "<style>p{}</style>", "<iframe></iframe>", "<svg></svg>", "<B>x</B>",
                "<b onclick=\"x\">x</b>", "<b style=\"color:red\">x</b>", "<b class=\"x\">x</b>", "<a href=\"javascript:alert(1)\">x</a>",
                "<a href=\"data:text/html,x\">x</a>", "<a href=\"https://good.com@evil.com\">x</a>", "<a href=\"https://good.com\\@evil.com\">x</a>",
                "<a href=\"https://a.com/" + RLO + "gnp\">x</a>", "<a href=\" https://a.com\">x</a>", "<a>x</a>", "<a href=\"https://a.com\"><a href=\"https://b.com\">x</a></a>",
                "<img src=\"https://tracker.com/p.png\">", "<img src=\"alice@coffee.com/01a22772-9276-7ded-9c96-e180d30b1f89\">", "<img>",
                "<b>x", "x</b>", "<b><i>x</b></i>", "<br></br>", "<b/>", "<!-- x -->", "<![CDATA[x]]>", "<?xml?>", "&nbsp;", "a & b", "&#0;",
                "&#xD800;", "\u0000", "<b x=y>x</b>", "<b data-x=\"1\" data-x=\"2\">x</b>", "<b data-=\"1\">x</b>", "<td>x</td>",
                "<ul>text<li>x</li></ul>", "<p><p>x</p></p>", "<b><p>x</p></b>", "<code><b>x</b></code>", "<table><tr><td colspan=\"65\">x</td></tr></table>",
                "<img src=\"" + SRC + "\" width=\"0\">", "<a href=\"https://a.com\" onmouseover=\"x\">x</a>", "<b\">x</b>"))
        {
            assertFalse(rich(text), text);
        }

        assertFalse(rich("<b>".repeat(Markup.MAX_DEPTH + 1) + "x" + "</b>".repeat(Markup.MAX_DEPTH + 1)));
        assertTrue(rich("<b>".repeat(Markup.MAX_DEPTH) + "x" + "</b>".repeat(Markup.MAX_DEPTH)));
    }

    @Test
    public void testLinksAndImages()
    {
        assertTrue(rich("<a href=\"https://example.com/a?b=1&amp;c=2#d\">x</a> <a href=\"john@coffee.com\">John</a> <a href=\"!tech@coffee.com\">t</a>"));
        assertTrue(rich("<img src=\"" + SRC + "\" alt=\"A cat\" width=\"10\" height=\"10\" data-blurhash=\"x\">"));
        // An image is a file the content shares as an image, and nothing else
        assertFalse(Markup.isValid("<img src=\"" + SRC + "\">", TextFormat.RICH, List.of()));
        assertFalse(Markup.isValid("<img src=\"" + SRC + "\">", TextFormat.BASIC, IMAGE));
    }

    @Test
    public void testRenderFallsBackToLiteral()
    {
        assertEquals(List.of(new Markup.Text("<script>x</script>")), Markup.render("<script>x</script>", TextFormat.RICH, null));
        List<Markup.Node> nodes = Markup.render("a <b>b</b> &amp; c", TextFormat.BASIC, null);
        assertEquals(3, nodes.size());
        assertEquals(new Markup.Text(" & c"), nodes.get(2));
        assertNull(Markup.parse("<b>", TextFormat.BASIC, null));
        assertNotNull(Markup.parse("", TextFormat.RICH, null));
    }

    @Test
    public void testPlainText()
    {
        assertEquals("Title\nOne & two\na\nb\nA cat", Markup.plainText("<h1>Title</h1><p>One &amp; two</p><ul><li>a</li><li>b</li></ul><img src=\"" + SRC +
                "\" alt=\"A cat\">", TextFormat.RICH));
        assertEquals("<b>broken", Markup.plainText("<b>broken", TextFormat.RICH));
        assertEquals("x < y \"z\"", Markup.plainText(Markup.escape("x < y \"z\""), TextFormat.BASIC));
        assertTrue(Markup.isValid(Markup.escape("<script>&amp;</script>"), TextFormat.BASIC, null));
    }

    @Test
    public void testMentions()
    {
        String text = "Hi @alice@coffee.com, <a href=\"bob@teapot.com\">Bob</a>, <code>carol@coffee.com</code>, host@coffee.com, " +
                "<a href=\"https://x.com\">dave@coffee.com</a> and <b>erin@coffee.com</b>";
        assertEquals(List.of(new PeerAddress("alice", "coffee.com"), new PeerAddress("bob", "teapot.com"), new PeerAddress("erin", "coffee.com")),
                Markup.mentions(text, TextFormat.RICH));
        assertEquals(List.of(), Markup.mentions("<b>alice@coffee.com", TextFormat.RICH));
    }

    @Test
    public void testCommands()
    {
        assertEquals(List.of(new Markup.Command("start", null), new Markup.Command("help", new PeerAddress("echobot", "coffee.com")),
                new Markup.Command("ping", new PeerAddress("echobot", "coffee.com"))), Markup.commands("/start then /help:echobot@coffee.com, " +
                "<command bot=\"echobot@coffee.com\">/ping</command> but not /usr/bin, a/b, /x:alice@coffee.com or <code>/stop</code>", TextFormat.RICH));
        assertFalse(rich("<command>hello</command>"));
        assertFalse(rich("<command bot=\"alice@coffee.com\">/x</command>"));
        assertFalse(rich("<command bot=\"echobot@coffee.com\">/x:otherbot@coffee.com</command>"));
        assertFalse(rich("<command><b>/x</b></command>"));
    }

    @Test
    public void testUrls()
    {
        assertTrue(Markup.hasUrl("see https://x.com", TextFormat.RICH));
        assertTrue(Markup.hasUrl("<a href=\"https://x.com\">here</a>", TextFormat.RICH));
        assertTrue(Markup.hasUrl("https&#58;//x.com", TextFormat.RICH));
        assertFalse(Markup.hasUrl("<a href=\"alice@coffee.com\">Alice</a>", TextFormat.RICH));
    }
}
