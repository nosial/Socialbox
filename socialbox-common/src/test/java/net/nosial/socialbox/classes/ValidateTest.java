package net.nosial.socialbox.classes;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ValidateTest
{
    @Test
    public void testText()
    {
        assertTrue(Validate.text("Coffee lovers", 20));
        assertTrue(Validate.text("Family \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", 40));
        assertFalse(Validate.text(null, 20));
        assertFalse(Validate.text("   ", 20));
        assertFalse(Validate.text("x".repeat(21), 20));
        assertFalse(Validate.text("invoice\u202Efdp.exe", 40));
        assertFalse(Validate.text("a\u2067b", 20));
        assertFalse(Validate.text("two\nlines", 20));
        assertTrue(Validate.optionalText(null, 20));
        assertFalse(Validate.optionalText("", 20));
    }

    @Test
    public void testDomain()
    {
        assertTrue(Validate.domain("coffee.com"));
        assertTrue(Validate.domain("a.b.c.example"));
        assertTrue(Validate.domain("xn--bcher-kva.example"));
        assertTrue(Validate.domain("a".repeat(63) + ".com"));

        for(String bad : new String[]{null, "", "com", "Coffee.com", "coffee..com", ".coffee.com", "coffee.com.", "-coffee.com",
                "coffee-.com", "cof_fee.com", "coffee.com ", " coffee.com", "coffee.com\n", "cöffee.com", "١٢.com",
                "coffee․com", "a".repeat(64) + ".com", "coffee.com/path", "user@coffee.com"})
        {
            assertFalse(Validate.domain(bad), String.valueOf(bad));
        }

        // Valid labels throughout, so only the total length decides
        String longest = ("a".repeat(63) + ".").repeat(3) + "a".repeat(61);
        assertEquals(Validate.MAX_DOMAIN_LENGTH, longest.length());
        assertTrue(Validate.domain(longest));
        assertFalse(Validate.domain(longest + "a"));
    }

    @Test
    public void testUsername()
    {
        assertTrue(Validate.username("a"));
        assertTrue(Validate.username("alice"));
        assertTrue(Validate.username("alice.smith-2"));
        assertTrue(Validate.username("alice_"));
        assertTrue(Validate.username("a".repeat(Validate.MAX_USERNAME_LENGTH)));

        for(String bad : new String[]{null, "", "Alice", "alice.", "alice-", ".alice", "_alice", "al..ice", "al ice", "alice\n", "al@ice",
                "аlice", "a".repeat(Validate.MAX_USERNAME_LENGTH + 1)})
        {
            assertFalse(Validate.username(bad), String.valueOf(bad));
        }
    }

    @Test
    public void testHttpUrl()
    {
        assertTrue(Validate.httpUrl("https://coffee.com/about"));
        assertTrue(Validate.httpUrl("HTTP://coffee.com"));
        for(String bad : new String[]{null, "", "javascript:alert(1)", "file:///etc/passwd", "ftp://coffee.com", "data:text/html,x",
                "https:///nohost", "//coffee.com", "coffee.com", "https://coffee .com"})
        {
            assertFalse(Validate.httpUrl(bad), String.valueOf(bad));
        }
    }

    @Test
    public void testPastDate()
    {
        assertTrue(Validate.pastDate("2000-02-29"));
        assertFalse(Validate.pastDate("2001-02-29"));
        assertFalse(Validate.pastDate("2000-13-01"));
        assertFalse(Validate.pastDate("2000-1-01"));
        assertFalse(Validate.pastDate(LocalDate.now().plusDays(1).toString()));
        assertFalse(Validate.pastDate(null));
    }
}
