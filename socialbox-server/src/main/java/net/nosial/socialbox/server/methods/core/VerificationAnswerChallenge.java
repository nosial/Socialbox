package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.ChallengeCheckInterface;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.SessionRow;

@RateLimit(scope = RateLimitScope.SESSION, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.VERIFICATION_ANSWER_CHALLENGE, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED, SessionFlag.AUTHENTICATION_REQUIRED})
public final class VerificationAnswerChallenge implements MethodInterface<CoreMethods.VerificationAnswerChallenge, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.VerificationAnswerChallenge parameters)
    {
        SessionFlag flag = parameters.flag();
        if(flag == null || !flag.isExtension())
        {
            throw new SocialboxException(StandardError.BAD_REQUEST, "Only extension challenges are answered with verificationAnswerChallenge");
        }

        SessionRow session = context.getSession();
        if(!session.hasFlag(flag))
        {
            // Done already, by an earlier answer or by whatever ran the task
            return true;
        }

        if(flag == SessionFlag.VER_EXTERNAL_URL)
        {
            throw new SocialboxException(StandardError.INCORRECT_ANSWER, "The task is not done yet");
        }

        ChallengeCheckInterface checker = Plugins.getChallengeCheck(flag);
        if(checker == null)
        {
            throw new SocialboxException(StandardError.UNSUPPORTED_CHALLENGE, "This server cannot check " + flag.getName());
        }

        if(parameters.answer() == null || !checker.check(session, parameters.answer()))
        {
            throw new SocialboxException(StandardError.INCORRECT_ANSWER, "The answer is not right");
        }

        SessionManager.updateFlow(session, flag);
        return true;
    }
}
