package net.nosial.socialbox.testplugin;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.enums.InputType;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.ChallengeInput;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.PluginRegistry;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.ChallengeProviders;
import net.nosial.socialbox.server.objects.PluginHttpResponse;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class RegistrationChallenges
{
    static final String CAPTCHA_PREFIX = "plugincaptcha";
    static final String TASK_PREFIX = "pluginurl";
    static final String CAPTCHA_ANSWER = "socialbox";
    private static final byte[] PICTURE = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=");
    private static final Map<UUID, String> CAPTCHAS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> TASKS = new ConcurrentHashMap<>();
    private static final Map<String, UUID> TASK_SESSIONS = new ConcurrentHashMap<>();

    /**
     * Registers the challenges, if the server's configuration asks for them.
     *
     * @param registry The plugin's registry.
     */
    static void register(PluginRegistry registry)
    {
        if(!Configuration.getBoolean("plugins." + TestPlugin.NAME + ".registration_challenges"))
        {
            return;
        }

        String base = Configuration.getString("plugins." + TestPlugin.NAME + ".public_url") + "/plugins/" + TestPlugin.NAME;
        registry.onSessionFlags((hello, account, registering, flags) ->
        {
            if(registering && account.username().startsWith(CAPTCHA_PREFIX))
            {
                flags.add(SessionFlag.VER_IMAGE_CAPTCHA);
            }

            if(registering && account.username().startsWith(TASK_PREFIX))
            {
                flags.add(SessionFlag.VER_EXTERNAL_URL);
            }
        });

        registry.provideChallenge(SessionFlag.VER_IMAGE_CAPTCHA, (session, flag) -> with(ChallengeProviders.describe(session, flag),
                new ChallengeInput(InputType.TEXT, "answer", null, "image/png", base + "/captcha/" + CAPTCHAS.computeIfAbsent(session.getUuid(),
                        uuid -> token()) + ".png")));
        registry.checkChallenge(SessionFlag.VER_IMAGE_CAPTCHA, (session, answer) ->
        {
            if(CAPTCHA_ANSWER.equals(answer.trim()))
            {
                CAPTCHAS.remove(session.getUuid());
                return true;
            }

            CAPTCHAS.put(session.getUuid(), token());
            return false;
        });

        registry.provideChallenge(SessionFlag.VER_EXTERNAL_URL, (session, flag) -> with(ChallengeProviders.describe(session, flag),
                new ChallengeInput(InputType.NONE, null, null, "text/html", base + "/task/" + TASKS.computeIfAbsent(session.getUuid(), uuid ->
                {
                    String token = token();
                    TASK_SESSIONS.put(token, uuid);
                    return token;
                }))));

        registry.onHttp(request ->
        {
            String path = request.path();
            if(path.equals("/crash"))
            {
                throw new IllegalStateException(TestPlugin.CRASH_MESSAGE);
            }

            if(request.method().equals("GET") && path.startsWith("/captcha/") && path.endsWith(".png") &&
                    CAPTCHAS.containsValue(path.substring("/captcha/".length(), path.length() - ".png".length())))
            {
                return new PluginHttpResponse(200, "image/png", PICTURE);
            }

            if(!path.startsWith("/task/"))
            {
                return null;
            }

            String token = path.substring("/task/".length());
            UUID session = TASK_SESSIONS.get(token);
            if(session == null)
            {
                return null;
            }

            if(request.method().equals("GET"))
            {
                return new PluginHttpResponse(200, "text/html", ("<!DOCTYPE html><title>Test task</title><form method=\"post\">" +
                        "<button>Done</button></form>").getBytes(StandardCharsets.UTF_8));
            }

            TASK_SESSIONS.remove(token);
            TASKS.remove(session);
            try
            {
                return new PluginHttpResponse(SessionManager.completeChallenge(session, SessionFlag.VER_EXTERNAL_URL) ? 200 : 410, "text/plain", new byte[0]);
            }
            catch(SocialboxException e)
            {
                return new PluginHttpResponse(410, "text/plain", new byte[0]);
            }
        });
    }

    /**
     * Returns a challenge with the given input, keeping the rest of the standard challenge.
     *
     * @param standard The standard challenge.
     * @param input The input.
     * @return The challenge.
     */
    private static Challenge with(Challenge standard, ChallengeInput input)
    {
        return new Challenge(standard.flag(), standard.method(), standard.parameters(), standard.optional(), input);
    }

    /**
     * Returns a random token, base64url-encoded.
     *
     * @return The token.
     */
    private static String token()
    {
        return Base64Url.encode(Cryptography.randomBytes(32));
    }
}
