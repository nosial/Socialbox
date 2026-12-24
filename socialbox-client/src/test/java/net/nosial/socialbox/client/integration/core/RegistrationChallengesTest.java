package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.interfaces.ChallengeHandlerInterface;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.objects.Challenge;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Test
    public void testRegisterThroughACaptcha()
    {
        List<String> pictures = new ArrayList<>();
        List<Boolean> results = new ArrayList<>();
        ChallengeHandlerInterface standard = registrationHandler(this.home);
        ChallengeHandlerInterface handler = new ChallengeHandlerInterface()
        {
            @Override
            public String answer(Challenge challenge)
            {
                if(challenge.flag() != SessionFlag.VER_IMAGE_CAPTCHA)
                {
                    return standard.answer(challenge);
                }

                // The user looks at the picture; the first time they misread it
                HttpResponse<byte[]> picture = send(HttpRequest.newBuilder(URI.create(challenge.input().url())).GET().build());
                assertEquals(200, picture.statusCode());
                assertEquals(challenge.input().contentType(), picture.headers().firstValue("content-type").orElse(null));
                assertArrayEquals(PNG, Arrays.copyOf(picture.body(), PNG.length));
                pictures.add(challenge.input().url());
                return pictures.size() == 1 ? "misread" : CAPTCHA_ANSWER;
            }

            @Override
            public void onResult(Challenge challenge, boolean accepted)
            {
                if(challenge.flag() == SessionFlag.VER_IMAGE_CAPTCHA)
                {
                    results.add(accepted);
                }
            }
        };

        SocialboxClient client = this.track(SocialboxClient.builder().identity(IdentityFile.generate(randomAddress(CAPTCHA_PREFIX, this.home))).recoveryKey(RecoveryCode.generate().publicKey())
                .challengeHandler(handler).connect());
        assertTrue(client.getSessionState().authenticated());
        assertEquals(List.of(false, true), results);
        assertNotEquals(pictures.get(0), pictures.get(1), "A wrong answer brings another picture");
        assertTrue(client.ping());
    }

    @Test
    public void testRegisterThroughATaskElsewhere()
    {
        List<Boolean> results = new ArrayList<>();
        ChallengeHandlerInterface standard = registrationHandler(this.home);
        ChallengeHandlerInterface handler = new ChallengeHandlerInterface()
        {
            @Override
            public String answer(Challenge challenge)
            {
                if(challenge.flag() != SessionFlag.VER_EXTERNAL_URL)
                {
                    return standard.answer(challenge);
                }

                // The first time the user says they are done before they are; then they open the page and do the task
                if(!results.isEmpty())
                {
                    URI task = URI.create(challenge.input().url());
                    assertEquals(200, send(HttpRequest.newBuilder(task).GET().build()).statusCode());
                    assertEquals(200, send(HttpRequest.newBuilder(task).POST(HttpRequest.BodyPublishers.noBody()).build()).statusCode());
                }

                return "";
            }

            @Override
            public void onResult(Challenge challenge, boolean accepted)
            {
                if(challenge.flag() == SessionFlag.VER_EXTERNAL_URL)
                {
                    results.add(accepted);
                }
            }
        };

        SocialboxClient client = this.track(SocialboxClient.builder().identity(IdentityFile.generate(randomAddress(TASK_PREFIX, this.home))).recoveryKey(RecoveryCode.generate().publicKey())
                .challengeHandler(handler).connect());
        assertTrue(client.getSessionState().authenticated());
        assertEquals(List.of(false, true), results);
    }

    @Test
    public void testTaskDoneBeforeTheClientAsks()
    {
        IdentityFile identity = IdentityFile.generate(randomAddress(TASK_PREFIX, this.home));
        SocialboxClient client = this.signIn(identity);
        Challenge task = client.getSessionState().challenges().stream().filter(challenge -> challenge.flag() == SessionFlag.VER_EXTERNAL_URL)
                .findFirst().orElseThrow();

        // Whatever ran the task, a bot say, told the server first
        assertEquals(200, send(HttpRequest.newBuilder(URI.create(task.input().url())).POST(HttpRequest.BodyPublishers.noBody()).build()).statusCode());
        ChallengeHandlerInterface standard = registrationHandler(this.home);
        List<SessionFlag> asked = new ArrayList<>();
        assertTrue(client.completeChallenges(challenge ->
        {
            asked.add(challenge.flag());
            return standard.answer(challenge);
        }).authenticated());
        assertFalse(asked.contains(SessionFlag.VER_EXTERNAL_URL), "The step was gone before the client asked");
        assertTrue(client.verification().answerChallenge(SessionFlag.VER_EXTERNAL_URL, null));
    }

    private static HttpResponse<byte[]> send(HttpRequest request)
    {
        try
        {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
