package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(openRegistration = true)
public class RegistrationChallengesTest extends SocialboxTestCase
{
    private static final String CAPTCHA_PREFIX = "plugincaptcha";
    private static final String TASK_PREFIX = "pluginurl";
    private static final String CAPTCHA_ANSWER = "socialbox";
    private static final String CRASH_MESSAGE = "test plugin crash secret";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Test
    public void testImageCaptcha() throws Exception
    {
        SocialboxClient client = this.signIn(IdentityFile.generate(randomAddress(CAPTCHA_PREFIX, this.home)));
        Challenge captcha = challenge(client, SessionFlag.VER_IMAGE_CAPTCHA);
        assertEquals(StandardMethod.VERIFICATION_ANSWER_CHALLENGE.getName(), captcha.method());
        assertEquals(SessionFlag.VER_IMAGE_CAPTCHA.getName(), captcha.parameters().get("flag"));
        assertEquals("answer", captcha.input().parameter());
        assertEquals("image/png", captcha.input().contentType());

        HttpResponse<byte[]> image = get(captcha.input().url());
        assertEquals(200, image.statusCode());
        assertEquals("image/png", image.headers().firstValue("content-type").orElse(null));
        assertArrayEquals(PNG, Arrays.copyOf(image.body(), PNG.length));

        // A wrong answer brings another picture, and the old one is gone
        assertFalse(client.verification().answerChallenge(SessionFlag.VER_IMAGE_CAPTCHA, "wrong"));
        Challenge fresh = challenge(client, SessionFlag.VER_IMAGE_CAPTCHA);
        assertNotEquals(captcha.input().url(), fresh.input().url());
        assertEquals(404, get(captcha.input().url()).statusCode());
        assertEquals(200, get(fresh.input().url()).statusCode());

        assertTrue(client.verification().answerChallenge(SessionFlag.VER_IMAGE_CAPTCHA, CAPTCHA_ANSWER));
        assertFalse(client.getSessionState().flags().contains(SessionFlag.VER_IMAGE_CAPTCHA));
        assertTrue(client.verification().answerChallenge(SessionFlag.VER_IMAGE_CAPTCHA, "anything"), "A finished step is answered as done");
        assertFalse(client.getSessionState().authenticated(), "The other steps are still there");
    }

    @Test
    public void testExternalTaskFinishesOnlyItsOwnSession() throws Exception
    {
        SocialboxClient first = this.signIn(IdentityFile.generate(randomAddress(TASK_PREFIX, this.home)));
        SocialboxClient second = this.signIn(IdentityFile.generate(randomAddress(TASK_PREFIX, this.home)));
        Challenge task = challenge(first, SessionFlag.VER_EXTERNAL_URL);
        assertEquals(SessionFlag.VER_EXTERNAL_URL.getName(), task.parameters().get("flag"));
        assertEquals(null, task.input().parameter());
        assertNotEquals(task.input().url(), challenge(second, SessionFlag.VER_EXTERNAL_URL).input().url());

        // Asking before the task is done is refused, and opening the page does not do the task
        assertFalse(first.verification().answerChallenge(SessionFlag.VER_EXTERNAL_URL, null));
        assertEquals(200, get(task.input().url()).statusCode());
        assertTrue(first.getSessionState().flags().contains(SessionFlag.VER_EXTERNAL_URL));

        // Doing it tells the server, which finishes this session's step and nobody else's, once
        assertEquals(200, post(task.input().url()).statusCode());
        assertFalse(first.getSessionState().flags().contains(SessionFlag.VER_EXTERNAL_URL));
        assertTrue(first.verification().answerChallenge(SessionFlag.VER_EXTERNAL_URL, null));
        assertTrue(second.getSessionState().flags().contains(SessionFlag.VER_EXTERNAL_URL));
        assertEquals(404, post(task.input().url()).statusCode());
    }

    @Test
    public void testOnlyExtensionChallenges()
    {
        SocialboxClient client = this.signIn(IdentityFile.generate(randomAddress(TASK_PREFIX, this.home)));
        assertError(StandardError.BAD_REQUEST, () -> client.call(StandardMethod.VERIFICATION_ANSWER_CHALLENGE,
                Map.of("flag", SessionFlag.VER_TERMS_OF_SERVICE.getName()), Boolean.class));
        assertError(StandardError.BAD_REQUEST, () -> client.call(StandardMethod.VERIFICATION_ANSWER_CHALLENGE,
                Map.of("flag", SessionFlag.VER_INVITATION.getName(), "answer", "anything"), Boolean.class));
        assertTrue(client.getSessionState().flags().contains(SessionFlag.VER_TERMS_OF_SERVICE));

        // Nothing offers the email step here, so it is never pending and answers as done without changing anything
        assertTrue(client.verification().answerChallenge(SessionFlag.VER_EMAIL, "123456"));
        assertFalse(client.getSessionState().authenticated());
    }

    @Test
    public void testOtherServersOfferNothing()
    {
        String other = this.servers.stream().filter(domain -> !domain.equals(this.home)).findFirst().orElseThrow();
        assertFalse(this.signIn(IdentityFile.generate(randomAddress(CAPTCHA_PREFIX, other))).getSessionState().flags().contains(SessionFlag.VER_IMAGE_CAPTCHA));
        assertFalse(this.signIn(IdentityFile.generate(randomAddress("plainreg", this.home))).getSessionState().flags().contains(SessionFlag.VER_EXTERNAL_URL));
    }

    @Test
    public void testPluginPaths() throws Exception
    {
        SocialboxClient client = this.signIn(IdentityFile.generate(randomAddress(CAPTCHA_PREFIX, this.home)));
        String url = challenge(client, SessionFlag.VER_IMAGE_CAPTCHA).input().url();
        String base = url.substring(0, url.indexOf("/plugins/"));

        assertEquals(404, get(base + "/plugins/test_plugin/nothing").statusCode());
        assertEquals(404, get(base + "/plugins/no_such_plugin/captcha").statusCode());
        assertEquals(404, get(base + "/plugins/test_plugin/captcha/forged.png").statusCode());
        HttpResponse<byte[]> crash = get(base + "/plugins/test_plugin/crash");
        assertEquals(500, crash.statusCode());
        assertFalse(new String(crash.body(), StandardCharsets.UTF_8).contains(CRASH_MESSAGE));
        assertEquals(200, get(base + "/ping").statusCode(), "The protocol's own routes stay the server's");
        assertTrue(client.ping());
    }

    private static Challenge challenge(SocialboxClient client, SessionFlag flag)
    {
        return client.getSessionState().challenges().stream().filter(challenge -> challenge.flag() == flag).findFirst().orElseThrow();
    }

    private static HttpResponse<byte[]> get(String url) throws IOException, InterruptedException
    {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static HttpResponse<byte[]> post(String url) throws IOException, InterruptedException
    {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url)).POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofByteArray());
    }
}
