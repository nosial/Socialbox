package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.classes.cryptography.ProofOfWork;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.ProofOfWorkChallenge;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.VERIFICATION_SOLVE_PROOF_OF_WORK, allowedFlags = {SessionFlag.VER_PROOF_OF_WORK})
public final class VerificationSolveProofOfWork implements MethodInterface<CoreMethods.VerificationSolveProofOfWork, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.VerificationSolveProofOfWork parameters)
    {
        if(!context.getSession().hasFlag(SessionFlag.VER_PROOF_OF_WORK))
        {
            return true;
        }

        if(!ProofOfWork.check(ProofOfWorkChallenge.challenge(context.getSession()), parameters.solution(), ProofOfWorkChallenge.bits()))
        {
            throw new SocialboxException(StandardError.INCORRECT_ANSWER, "The proof of work does not solve the challenge");
        }

        SessionManager.updateFlow(context.getSession(), SessionFlag.VER_PROOF_OF_WORK);
        return true;
    }
}
