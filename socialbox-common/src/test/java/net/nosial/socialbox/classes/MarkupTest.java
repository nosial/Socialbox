package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.AccentColor;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.MediaInfo;
import net.nosial.socialbox.objects.shareables.Shareable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MarkupTest
{
    private static final UUID FILE = UUID.fromString("01a22772-9276-7ded-9c96-e180d30b1f88");
    private static final char RLO = (char) 0x202E;
    private static final String SRC = "alice@coffee.com/" + FILE;
    private static final List<Shareable> IMAGE = List.of(Shareable.media(new FileReference("alice@coffee.com", FILE, new byte[32], "a.jxl",
            "image/jxl", 10, 262144, new byte[32]), new MediaInfo(MediaType.IMAGE, 10, 10, null, null, null)));
    private static final PeerAddress BOT = new PeerAddress("echobot", "coffee.com");
    private static final PeerAddress ALICE = new PeerAddress("alice", "coffee.com");

    private static String shape(List<Markup.Node> nodes)
    {
        StringBuilder out = new StringBuilder();
        for(Markup.Node node : nodes)
        {
            if(node instanceof Markup.Text text)
            {
                out.append(text.value());
            }
            else if(node instanceof Markup.Element element)
            {
                out.append(element.name()).append('[').append(shape(element.children())).append(']');
            }
        }

        return out.toString();
    }

    private static String rich(String text)
    {
        return shape(Markup.parse(text, TextFormat.RICH, IMAGE));
    }

    private static Markup.Element first(List<Markup.Node> nodes)
    {
        return (Markup.Element) nodes.stream().filter(node -> node instanceof Markup.Element).findFirst().orElseThrow();
    }

    @Test
    public void testFormats()
    {
        String table = "<table><tr><th colspan=\"2\">A</th></tr>\n<tr><td>1</td><td><b>2</b></td></tr></table>";
        assertEquals("table[tr[th[A]]tr[td[1]td[b[2]]]]", rich(table));
        assertEquals("A\n1b[2]", shape(Markup.parse(table, TextFormat.BASIC, null)));
        assertEquals("b[bold] i[it] code[x < y]br[]", shape(Markup.parse("<b>bold</b> <i>it</i> <code>x &lt; y</code><br>", TextFormat.BASIC, null)));
        assertEquals("p[Onebr[]two]ul[li[a]li[p[b]]]blockquote[pre[int x;]]hr[]",
                rich("<p>One<br/>two</p><ul> <li>a</li> <li><p>b</p></li> </ul><blockquote><pre lang=\"java\">int x;</pre></blockquote><hr>"));

        // None is never parsed
        assertEquals(List.of(new Markup.Text("<script>")), Markup.parse("<script>", TextFormat.NONE, null));
        assertEquals("a < b & c", Markup.plainText("a < b & c", TextFormat.NONE));
        assertEquals(List.of(), Markup.parse(null, TextFormat.RICH, null));
        assertEquals(List.of(), Markup.parse("", TextFormat.RICH, null));
    }

    @Test
    public void testDangerousMarkupIsDropped()
    {
        for(String text : List.of("<script>x</script>", "<style>x</style>", "<iframe>x</iframe>", "<svg>x</svg>", "<a href=\"javascript:alert(1)\">x</a>",
                "<a href=\"data:text/html,x\">x</a>", "<a href=\"https://good.com@evil.com\">x</a>", "<a href=\"https://good.com\\@evil.com\">x</a>",
                "<a href=\"https://a.com/" + RLO + "gnp\">x</a>", "<a href=\" https://a.com\">x</a>", "<a>x</a>", "<td>x</td>", "<form>x</form>"))
        {
            assertEquals("x", rich(text), text);
        }

        for(String text : List.of("<b onclick=\"x\">x</b>", "<b style=\"color:red\">x</b>", "<b class=\"x\">x</b>", "<b x=y>x</b>", "<b\">x</b>", "<B>x</B>"))
        {
            List<Markup.Node> nodes = Markup.parse(text, TextFormat.RICH, null);
            assertEquals("b[x]", shape(nodes), text);
            assertEquals(Map.of(), first(nodes).attributes(), text);
        }

        Markup.Element link = first(Markup.parse("<a href=\"https://a.com\" onmouseover=\"x\">x</a>", TextFormat.RICH, null));
        assertEquals(Map.of("href", "https://a.com"), link.attributes());
        assertEquals("", rich("<img src=\"https://tracker.com/p.png\">"));
        assertEquals("", rich("<img src=\"alice@coffee.com/01a22772-9276-7ded-9c96-e180d30b1f89\">"));
        assertEquals("", rich("<img>"));
    }

    @Test
    public void testRecovery()
    {
        assertEquals("b[x]", rich("<b>x"));
        assertEquals("x", rich("x</b>"));
        assertEquals("b[i[x]]y", rich("<b><i>x</b>y</i>"));
        assertEquals("br[]", rich("<br></br>"));
        assertEquals("b[]x", rich("<b/>x"));
        assertEquals("y", rich("<!-- x -->y"));
        assertEquals("y", rich("<![CDATA[x]]>y"));
        assertEquals("y", rich("<?xml?>y"));
        assertEquals("&nbsp; a & b &", rich("&nbsp; a & b &"));
        assertEquals("\uFFFD\uFFFD\uFFFD", rich("&#0;&#xD800;&#9999999;"));
        assertEquals("<'\"", rich("&lt;&apos;&quot;"));
        assertEquals("x", rich("\u0000x"));
        assertEquals("a < b", rich("a < b"));
        assertEquals("a <1", rich("a <1"));

        // A tag the text ends inside makes the rest literal, its references still decoded
        assertEquals("a <b x=\"y & z", rich("a <b x=\"y &amp; z"));
        assertEquals("x</b", rich("x</b"));
        assertEquals("<!-- x", rich("<!-- x"));

        // Elements out of place are dropped and their content stays
        assertEquals("textul[li[x]]", rich("<ul>text<li>x</li></ul>"));
        assertEquals("oopstable[tr[td[x]]]", rich("<table><tr>oops<td>x</td></tr></table>"));
        assertEquals("p[x]", rich("<p><p>x</p></p>"));
        assertEquals("b[x]", rich("<b><p>x</p></b>"));
        assertEquals("code[x]", rich("<code><b>x</b></code>"));
        assertEquals("a[x]y", rich("<a href=\"https://a.com\"><a href=\"https://b.com\">x</a>y</a>"));

        // Attribute values in single quotes, without quotes or without a value
        assertEquals(Map.of("href", "https://a.com"), first(Markup.parse("<a href='https://a.com'>x</a>", TextFormat.RICH, null)).attributes());
        assertEquals(Map.of("href", "https://a.com"), first(Markup.parse("<a href=https://a.com>x</a>", TextFormat.RICH, null)).attributes());
        Markup.Element table = first(Markup.parse("<table><tr><td colspan=2 colspan=3 rowspan>x</td></tr></table>", TextFormat.RICH, null));
        assertEquals(Map.of("colspan", "2"), ((Markup.Element) ((Markup.Element) table.children().getFirst()).children().getFirst()).attributes());
        assertEquals("b[x]", rich("<b data-x=\"1\" data-x=\"2\" data-=\"3\">x</b>"));
        assertEquals(Map.of("data-x", "1"), first(Markup.parse("<b data-x=\"1\" data-x=\"2\" data-=\"3\" data-y_z=\"4\">x</b>", TextFormat.RICH, null)).attributes());

        // Limits drop what is past them
        String deep = "<b>".repeat(Markup.MAX_DEPTH + 5) + "x" + "</b>".repeat(Markup.MAX_DEPTH + 5);
        assertEquals("b[".repeat(Markup.MAX_DEPTH) + "x" + "]".repeat(Markup.MAX_DEPTH), rich(deep));
        int max = ProtocolConstant.MARKUP_MAX_ELEMENTS.getInt();
        assertEquals(max, Markup.parse("<br>".repeat(max + 10), TextFormat.RICH, null).size());

        // Every reader builds the same tree
        String messy = "<p>a<b>b<i>c</p>d</b>&e<ul>f<li>g";
        assertEquals(Markup.parse(messy, TextFormat.RICH, null), Markup.parse(messy, TextFormat.RICH, null));
        assertEquals("p[ab[bi[c]]]d&eful[li[g]]", rich(messy));
    }

    @Test
    public void testLinksAndImages()
    {
        assertEquals("a[x] a[John] a[t]", rich("<a href=\"https://example.com/a?b=1&amp;c=2#d\">x</a> <a href=\"john@coffee.com\">John</a> <a href=\"!tech@coffee.com\">t</a>"));
        Markup.Element image = first(Markup.parse("<img src=\"" + SRC + "\" alt=\"A cat\" width=\"10\" height=\"10\" width=\"0\" data-blurhash=\"x\">", TextFormat.RICH, IMAGE));
        assertEquals(Map.of("src", SRC, "alt", "A cat", "width", "10", "height", "10", "data-blurhash", "x"), image.attributes());

        // An image is a file the content shares as an image, and nothing else
        assertEquals("", shape(Markup.parse("<img src=\"" + SRC + "\">", TextFormat.RICH, List.of())));
        assertEquals("", shape(Markup.parse("<img src=\"" + SRC + "\">", TextFormat.BASIC, IMAGE)));
    }

    @Test
    public void testButtons()
    {
        String keyboard = "<p><button action=\"yes\" color=\"green\"><b>Yes</b></button> <button action=\"no\" color=\"chartreuse\">No</button></p>";
        List<Markup.Node> nodes = Markup.render(keyboard, TextFormat.RICH, null, BOT);
        assertEquals("p[button[b[Yes]] button[No]]", shape(nodes));
        Markup.Element paragraph = first(nodes);
        assertEquals(Map.of("action", "yes", "color", "green"), ((Markup.Element) paragraph.children().get(0)).attributes());
        assertEquals(Map.of("action", "no"), ((Markup.Element) paragraph.children().get(2)).attributes());

        assertEquals("p[b[Yes] No]", shape(Markup.render(keyboard, TextFormat.RICH, null, ALICE)));
        assertEquals("p[b[Yes] No]", shape(Markup.render(keyboard, TextFormat.RICH, null, null)));
        assertEquals("b[Yes] No", shape(Markup.parse(keyboard, TextFormat.BASIC, null)));

        assertEquals("table[tr[td[button[A]]td[button[B]]]]", shape(Markup.render("<table><tr><td><button action=\"a\">A</button></td>" +
                "<td><button action=\"b\">B</button></td></tr></table>", TextFormat.RICH, null, BOT)));

        assertEquals("button[l]", rich("<button action=\"x\"><a href=\"https://a.com\">l</a></button>"));
        assertEquals("a[l]", rich("<a href=\"https://a.com\"><button action=\"x\">l</button></a>"));
        assertEquals("button[l]", rich("<button action=\"x\"><button action=\"y\">l</button></button>"));
        assertEquals("button[b[]]", rich("<button action=\"x\"><b><img src=\"" + SRC + "\"></b></button>"));
        assertEquals("button[/x]", rich("<button action=\"x\"><command>/x</command></button>"));
        assertEquals("button[i[s[a]]br[]code[b]]", rich("<button action=\"x\"><i><s>a</s></i><br><code>b</code></button>"));

        assertEquals("Hi", rich("<button>Hi</button>"));
        assertEquals("Hi", rich("<button action=\"" + "a".repeat(Markup.MAX_ACTION + 1) + "\">Hi</button>"));
        assertEquals("Hi", rich("<button action=\" \">Hi</button>"));

        assertEquals("Go now", Markup.plainText("<button action=\"a\">Go</button> now", TextFormat.RICH));
        assertEquals(List.of(), Markup.mentions("<button action=\"a\">alice@coffee.com</button>", TextFormat.RICH));
        assertEquals(List.of(), Markup.commands("<button action=\"a\">/start</button>", TextFormat.RICH));

        String built = Markup.button("ok", AccentColor.GREEN, "<b>OK</b>");
        assertEquals("<button action=\"ok\" color=\"green\"><b>OK</b></button>", built);
        assertEquals("<button action=\"a&amp;b\">x</button>", Markup.button("a&b", null, "x"));
        assertEquals(Map.of("action", "a&b"), first(Markup.parse(Markup.button("a&b", null, "x"), TextFormat.RICH, null)).attributes());
        assertThrows(IllegalArgumentException.class, () -> Markup.button("", null, "x"));
    }

    @Test
    public void testStylesAndColors()
    {
        Markup.Element table = first(Markup.parse("<table style=\"invisible\" color=\"blue\"><tr color=\"teal\"><td color=\"red\">x</td></tr></table>",
                TextFormat.RICH, null));
        assertEquals(Map.of("style", "invisible", "color", "blue"), table.attributes());
        Markup.Element row = (Markup.Element) table.children().getFirst();
        assertEquals(Map.of("color", "teal"), row.attributes());
        assertEquals(Map.of("color", "red"), ((Markup.Element) row.children().getFirst()).attributes());
        assertEquals(Map.of(), first(Markup.parse("<table style=\"fancy\" color=\"chartreuse\"><tr><td>x</td></tr></table>", TextFormat.RICH, null)).attributes());
        assertEquals(Map.of("style", "dashed", "color", "gray"), first(Markup.parse("<hr style=\"dashed\" color=\"gray\">", TextFormat.RICH, null)).attributes());
        assertEquals(Map.of("style", "outline", "action", "a"), first(Markup.parse("<button style=\"outline\" action=\"a\">x</button>", TextFormat.RICH, null)).attributes());

        assertEquals(Map.of("href", "https://a.com"), first(Markup.parse("<a href=\"https://a.com\" color=\"red\">x</a>", TextFormat.RICH, null)).attributes());
        assertEquals(Map.of("color", "rose"), first(Markup.parse("<b style=\"bold\" color=\"rose\">x</b>", TextFormat.RICH, null)).attributes());
        assertEquals(Map.of("color", "green"), first(Markup.parse("<span color=\"green\">x</span>", TextFormat.BASIC, null)).attributes());
        assertEquals("p[span[i[x]]]", rich("<p><span><i>x</i></span></p>"));
    }

    @Test
    public void testTimeAndDetails()
    {
        List<Markup.Node> time = Markup.parse("At <time value=\"0\" style=\"relative\"/>", TextFormat.BASIC, null);
        assertEquals("At time[]", shape(time));
        assertEquals(Map.of("value", "0", "style", "relative"), first(time).attributes());
        assertEquals("At 1970-01-01T00:00:00Z", Markup.plainText("At <time value=\"0\">", TextFormat.BASIC));
        assertEquals("", rich("<time value=\"" + (Markup.MAX_TIME + 1) + "\">"));
        assertEquals("", rich("<time value=\"-1\">"));
        assertEquals("", rich("<time>"));

        List<Markup.Node> details = Markup.parse("<details open><summary>More</summary><p>x</p></details>", TextFormat.RICH, null);
        assertEquals("details[summary[More]p[x]]", shape(details));
        assertEquals(Map.of("open", ""), first(details).attributes());
        assertEquals("More\nx", Markup.plainText("<details open><summary>More</summary><p>x</p></details>", TextFormat.RICH));
        assertEquals("details[ summary[S]x]", rich("<details> <summary>S</summary>x</details>"));

        assertEquals("details[xS]", rich("<details>x<summary>S</summary></details>"));
        assertEquals("details[summary[A]B]", rich("<details><summary>A</summary><summary>B</summary></details>"));
        assertEquals("S", rich("<summary>S</summary>"));
        assertEquals("Sx", shape(Markup.parse("<details><summary>S</summary>x</details>", TextFormat.BASIC, null)));
    }

    @Test
    public void testProgress()
    {
        String text = "<p>Done <progress value=\"3\" max=\"10\" color=\"green\" style=\"ring\"/></p>";
        assertEquals("p[Done progress[]]", shape(Markup.render(text, TextFormat.RICH, null, BOT)));
        assertEquals("p[Done progress[]]", shape(Markup.render(text, TextFormat.RICH, null, PeerAddress.host("coffee.com"))));
        assertEquals(Map.of("value", "3", "max", "10", "color", "green", "style", "ring"),
                first(((Markup.Element) first(Markup.render(text, TextFormat.RICH, null, BOT))).children()).attributes());

        assertEquals("p[Done 3/10]", shape(Markup.render(text, TextFormat.RICH, null, ALICE)));
        assertEquals("Done 3/10", Markup.plainText(text, TextFormat.RICH));
        assertEquals("50/100", Markup.plainText("<progress value=\"50\">", TextFormat.RICH));
        assertEquals("progress[]", rich("<progress value=\"7\" max=\"" + Markup.MAX_PROGRESS + "\">"));

        assertEquals("", rich("<progress value=\"150\">"));
        assertEquals("", rich("<progress value=\"11\" max=\"10\">"));
        assertEquals("", rich("<progress max=\"10\">"));
        assertEquals("", shape(Markup.parse("<progress value=\"1\">", TextFormat.BASIC, null)));

        assertEquals("button[x]", shape(Markup.render("<button action=\"a\">x</button>", TextFormat.RICH, null, PeerAddress.host("coffee.com"))));
    }

    @Test
    public void testLocation()
    {
        Markup.Element pin = first(Markup.parse("<location lat=\"51.5007292\" lon=\"-0.1246254\" label=\"Big Ben\" zoom=\"15\" color=\"red\"/>",
                TextFormat.RICH, null));
        assertEquals(Map.of("lat", "51.5007292", "lon", "-0.1246254", "label", "Big Ben", "zoom", "15", "color", "red"), pin.attributes());
        assertEquals("Meet at Big Ben", Markup.plainText("Meet at <location lat=\"51.5\" lon=\"-0.12\" label=\"Big Ben\">", TextFormat.RICH));
        assertEquals("51.5, -0.12", Markup.plainText("<location lat=\"51.5\" lon=\"-0.12\">", TextFormat.RICH));
        assertEquals("location[]", rich("<location lat=\"-90\" lon=\"180\">"));
        assertEquals(Map.of("lat", "1", "lon", "2"), first(Markup.parse("<location lat=\"1\" lon=\"2\" zoom=\"21\" label=\"" + RLO + "\">",
                TextFormat.RICH, null)).attributes());

        for(String bad : List.of("lat=\"91\" lon=\"0\"", "lat=\"0\" lon=\"-180.0000001\"", "lat=\"1.12345678\" lon=\"0\"", "lat=\"1e5\" lon=\"0\"",
                "lat=\"0\"", "lat=\"+1\" lon=\"0\"", "lat=\".5\" lon=\"0\"", "lat=\"0\" lon=\"0x10\""))
        {
            assertEquals("", rich("<location " + bad + ">"), bad);
        }

        assertEquals("", shape(Markup.parse("<location lat=\"1\" lon=\"2\">", TextFormat.BASIC, null)));
        assertEquals("button[span[x] time[]]", rich("<button action=\"a\"><span color=\"red\">x</span> <time value=\"0\"/></button>"));
    }

    @Test
    public void testPlainText()
    {
        assertEquals("Title\nOne & two\na\nb\nA cat", Markup.plainText("<h1>Title</h1><p>One &amp; two</p><ul><li>a</li><li>b</li></ul><img src=\"" + SRC +
                "\" alt=\"A cat\">", TextFormat.RICH));
        assertEquals("broken", Markup.plainText("<b>broken", TextFormat.RICH));
        assertEquals("x < y \"z\"", Markup.plainText(Markup.escape("x < y \"z\""), TextFormat.BASIC));
        assertEquals("<script>&amp;</script>", Markup.plainText(Markup.escape("<script>&amp;</script>"), TextFormat.BASIC));
    }

    @Test
    public void testMentions()
    {
        String text = "Hi @alice@coffee.com, <a href=\"bob@teapot.com\">Bob</a>, <code>carol@coffee.com</code>, host@coffee.com, " +
                "<a href=\"https://x.com\">dave@coffee.com</a> and <b>erin@coffee.com</b>";
        assertEquals(List.of(ALICE, new PeerAddress("bob", "teapot.com"), new PeerAddress("erin", "coffee.com")), Markup.mentions(text, TextFormat.RICH));
        assertEquals(List.of(ALICE), Markup.mentions("<b>alice@coffee.com", TextFormat.RICH));
    }

    @Test
    public void testCommands()
    {
        assertEquals(List.of(new Markup.Command("start", null), new Markup.Command("help", BOT), new Markup.Command("ping", BOT)),
                Markup.commands("/start then /help:echobot@coffee.com, <command bot=\"echobot@coffee.com\">/ping</command> but not /usr/bin, a/b, " +
                        "/x:alice@coffee.com or <code>/stop</code>", TextFormat.RICH));
        assertEquals("hello", rich("<command>hello</command>"));
        assertEquals("command[/x]", rich("<command bot=\"alice@coffee.com\">/x</command>"));
        assertEquals("/x:otherbot@coffee.com", rich("<command bot=\"echobot@coffee.com\">/x:otherbot@coffee.com</command>"));
        assertEquals("command[/x]", rich("<command><b>/x</b></command>"));
        assertEquals("", rich("<command/>"));
    }

    @Test
    public void testUrls()
    {
        assertTrue(Markup.hasUrl("see https://x.com", TextFormat.RICH));
        assertTrue(Markup.hasUrl("<a href=\"https://x.com\">here</a>", TextFormat.RICH));
        assertTrue(Markup.hasUrl("https&#58;//x.com", TextFormat.RICH));
        assertTrue(Markup.hasUrl("ht<x>tp://x.com", TextFormat.RICH));
        assertFalse(Markup.hasUrl("<a href=\"alice@coffee.com\">Alice</a>", TextFormat.RICH));
    }
}
