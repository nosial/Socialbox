package net.nosial.socialbox.enums;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

public class SessionFlagTest
{
    private static final Set<SessionFlag> EXTENSIONS = EnumSet.of(SessionFlag.VER_EMAIL, SessionFlag.VER_SMS, SessionFlag.VER_PHONE_CALL,
            SessionFlag.VER_IMAGE_CAPTCHA, SessionFlag.VER_TEXT_CAPTCHA, SessionFlag.VER_EXTERNAL_URL);

    @Test
    public void testExtensionChallenges()
    {
        for(SessionFlag flag : SessionFlag.values())
        {
            assertEquals(EXTENSIONS.contains(flag), flag.isExtension(), flag.getName());
            if(flag.isExtension())
            {
                assertEquals(StandardMethod.VERIFICATION_ANSWER_CHALLENGE, flag.getMethod());
                assertEquals(flag.getInputType() == InputType.TEXT ? "answer" : null, flag.getParameter(), flag.getName());
            }

            if(flag.isChallenge())
            {
                assertNotNull(flag.getMethod(), flag.getName());
            }
            else
            {
                assertNull(flag.getMethod(), flag.getName());
            }
        }

        assertEquals(InputType.NONE, SessionFlag.VER_EXTERNAL_URL.getInputType());
    }
}
