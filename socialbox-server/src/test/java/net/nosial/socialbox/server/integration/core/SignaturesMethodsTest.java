package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.ContentSignature;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.SignatureStatus;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.SignatureVerification;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SignaturesMethodsTest extends SocialboxTestCase
{
    private static final byte[] CONTENT = "Signed content".getBytes();

    @Test
    public void testStatuses()
    {
        TestUser author = this.register("author", this.home);
        TestUser other = this.register("other", this.home);
        SocialboxClient verifier = this.register("verifier", this.remote).client();
        SigningKeyPair key = author.client().getIdentityKeyPair();
        long now = System.currentTimeMillis();
        byte[] signature = ContentSignature.sign(author.address(), key, CONTENT, now);
        byte[] hash = Cryptography.hash(CONTENT);

        assertEquals(SignatureStatus.VERIFIED, status(verifier, author, key, signature, hash, now));
        byte[] flipped = signature.clone();
        flipped[flipped.length - 1] ^= 1;
        assertEquals(SignatureStatus.INVALID, status(verifier, author, key, flipped, hash, now));
        assertEquals(SignatureStatus.INVALID, status(verifier, author, key, signature, Cryptography.hash("Other".getBytes()), now));
        assertEquals(SignatureStatus.INVALID, status(verifier, author, key, signature, hash, now + 1));
        assertEquals(SignatureStatus.NOT_FOUND, verifier.verifySignature(author.address(), Cryptography.generateSigningKeyPair().publicKey(), signature,
                hash, now).status());
        assertEquals(SignatureStatus.NOT_FOUND, verifier.verifySignature(other.address(), key.publicKey(), signature, hash, now).status());
        assertEquals(SignatureStatus.NOT_FOUND, verifier.verifySignature(randomAddress("ghost", this.home), key.publicKey(), signature, hash,
                now).status());

        long future = now + 3_600_000L;
        assertEquals(SignatureStatus.EXPIRED, status(verifier, author, key, ContentSignature.sign(author.address(), key, CONTENT, future), hash, future));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> verifier.verifySignature(author.address(), key.publicKey(), signature, new byte[5], now));
    }

    @Test
    public void testRevokedSessions()
    {
        TestUser author = this.register("author", this.remote);
        SocialboxClient verifier = this.anonymous(this.remote, TransportType.HTTP);
        SessionIdentity retired = SessionIdentity.generate(author.address());
        SessionIdentity stolen = SessionIdentity.generate(author.address());
        AccountState state = author.client().resolveAccountState(author.address());
        author.client().settings().appendAccountLog(List.of(author.identity().addSession(state, retired)));
        author.client().invalidateOwnState();
        state = author.client().resolveAccountState(author.address());
        author.client().settings().appendAccountLog(List.of(author.identity().addSession(state, stolen)));

        long before = System.currentTimeMillis();
        byte[] old = ContentSignature.sign(author.address(), retired.signingKeyPair(), CONTENT, before);
        byte[] leaked = ContentSignature.sign(author.address(), stolen.signingKeyPair(), CONTENT, before);
        author.client().settings().revokeSession(author.identity(), retired.signingKeyPair().publicKey());
        author.client().settings().revokeSession(author.identity(), stolen.signingKeyPair().publicKey(), true);

        long after = System.currentTimeMillis() + 1_000;
        byte[] late = ContentSignature.sign(author.address(), retired.signingKeyPair(), CONTENT, after);
        byte[] hash = Cryptography.hash(CONTENT);
        assertEquals(SignatureStatus.VERIFIED, verifier.verifySignature(author.address(), retired.signingKeyPair().publicKey(), old, hash, before).status());
        assertEquals(SignatureStatus.REVOKED, verifier.verifySignature(author.address(), retired.signingKeyPair().publicKey(), late, hash, after).status());
        assertEquals(SignatureStatus.REVOKED, verifier.verifySignature(author.address(), stolen.signingKeyPair().publicKey(), leaked, hash, before).status());
    }

    @Test
    public void testSameAnswerForEveryone()
    {
        TestUser author = this.register("author", this.third);
        SigningKeyPair key = author.client().getIdentityKeyPair();
        long now = System.currentTimeMillis();
        byte[] signature = ContentSignature.sign(author.address(), key, CONTENT, now);
        byte[] hash = Cryptography.hash(CONTENT);
        for(SocialboxClient caller : List.of(author.client(), this.register("stranger", this.fourth).client(), this.anonymous(this.third,
                TransportType.TCP), this.anonymous(this.third, TransportType.HTTP)))
        {
            SignatureVerification verification = caller.verifySignature(author.address(), key.publicKey(), signature, hash, now);
            assertEquals(SignatureStatus.VERIFIED, verification.status());
            assertEquals(key.publicKey(), verification.session().signingKey());
        }
    }

    private static SignatureStatus status(SocialboxClient verifier, TestUser author, SigningKeyPair key, byte[] signature, byte[] hash, long time)
    {
        return verifier.verifySignature(author.address(), key.publicKey(), signature, hash, time).status();
    }
}
