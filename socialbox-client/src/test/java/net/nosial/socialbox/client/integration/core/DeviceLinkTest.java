package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SealCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.DeviceLink;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.LinkedAccount;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.LinkCode;
import net.nosial.socialbox.objects.accounts.LinkReply;
import net.nosial.socialbox.objects.accounts.LinkRequest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DeviceLinkTest extends SocialboxTestCase
{
    @Test
    public void testNewDeviceSignsInWithoutTheIdentityFile()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().settings().setPassword("correct horse battery");
        alice.client().sync().put("test.notes", "note", new byte[]{1, 2, 3});
        try(DeviceLink link = new DeviceLink(this.home, null))
        {
            assertNull(link.poll());
            LinkCode code = LinkCode.parse(link.getCode().toString());
            LinkRequest request = alice.client().settings().readLink(code);
            assertEquals(link.getSafetyCode(), Cryptography.safetyCode(request.identityKey().toString()));
            assertError(StandardError.NOT_FOUND, () -> alice.client().settings().readLink(code));

            alice.client().settings().linkDevice(alice.identity(), code, request);
            LinkedAccount account = link.poll();
            assertEquals(alice.address(), account.address());
            SocialboxClient phone = this.track(SocialboxClient.builder().linked(account).challengeHandler(challenge -> "correct horse battery").connect());
            assertTrue(phone.getSessionInfo().authenticated());
            assertArrayEquals(new byte[]{1, 2, 3}, phone.sync().get("test.notes", "note"));
            assertError(StandardError.UNAUTHORIZED, () -> phone.passwordKeyPair("correct horse battery"));
        }
    }

    @Test
    public void testServerCannotTakePart()
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient server = this.anonymous(this.home, TransportType.TCP);
        try(DeviceLink link = new DeviceLink(this.home, null); DeviceLink swapped = new DeviceLink(this.home, null))
        {
            // The mailbox holds another request than the code names
            LinkCode mixed = new LinkCode(this.home, swapped.getCode().mailbox(), link.getCode().requestHash(), link.getCode().secret());
            assertEquals(VerificationException.Reason.INTEGRITY, assertThrows(VerificationException.class,
                    () -> alice.client().settings().readLink(mixed)).getReason());

            // The server reads the request, and cannot answer it without the secret of the code
            LinkRequest request = Codec.decode(Encoding.MSGPACK, server.call(StandardMethod.PROVISIONING_GET, Map.of("mailbox", link.getCode().mailbox()),
                    byte[].class), LinkRequest.class);
            LinkCode guessed = new LinkCode(this.home, link.getCode().mailbox(), link.getCode().requestHash(), new byte[Cryptography.KEY_LENGTH]);
            byte[] reply = Codec.encode(Encoding.MSGPACK, new LinkReply(alice.address(), alice.client().resolveOwnState().getAccountId(),
                    alice.client().resolveOwnState().getHead(), new byte[Cryptography.KEY_LENGTH]));
            byte[] forged = Codec.encode(Encoding.MSGPACK, SealCryptography.seal(DomainLabel.LINK, guessed.context(request.replyMailbox()), alice.address(),
                    request.replyKey(), reply));
            server.call(StandardMethod.PROVISIONING_PUT, Map.of("mailbox", request.replyMailbox(), "value", forged), Boolean.class);
            assertThrows(CryptographyException.class, link::poll);
        }
    }
}
