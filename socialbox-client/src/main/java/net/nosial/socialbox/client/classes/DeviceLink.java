/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SealCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.LinkedAccount;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.LinkCode;
import net.nosial.socialbox.objects.accounts.LinkReply;
import net.nosial.socialbox.objects.accounts.LinkRequest;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

public final class DeviceLink implements AutoCloseable
{
    private final SocialboxClient server;
    private final SigningKeyPair signingKeyPair = SigningKeyPair.generate();
    private final KeyExchangeKeyPair kexKeyPair = KeyExchangeKeyPair.generate();
    private final KeyExchangeKeyPair replyKeyPair = KeyExchangeKeyPair.generate();
    private final UUID replyMailbox = randomMailbox();
    private final LinkCode code;

    /**
     * Asks to be linked, over an anonymous session.
     *
     * @param domain The domain of the account's server.
     * @param resolver The resolver, null for the default one.
     */
    public DeviceLink(String domain, ServerResolver resolver)
    {
        byte[] request = Codec.encode(Encoding.MSGPACK, new LinkRequest(this.signingKeyPair.publicKey(), this.kexKeyPair.publicKey(),
                this.replyKeyPair.publicKey(), this.replyMailbox));
        this.code = new LinkCode(domain, randomMailbox(), Cryptography.hash(request), Cryptography.randomBytes(Cryptography.KEY_LENGTH));
        this.server = SocialboxClient.builder().server(domain).resolver(resolver).connect();
        try
        {
            this.server.call(StandardMethod.PROVISIONING_PUT, Map.of("mailbox", this.code.mailbox(), "value", request), Boolean.class);
        }
        catch(RuntimeException e)
        {
            this.server.close();
            throw e;
        }
    }

    /**
     * Generates a random mailbox identifier as a UUID.
     *
     * @return A randomly generated UUID representing a mailbox identifier.
     */
    private static UUID randomMailbox()
    {
        return Uuids.of(Cryptography.randomBytes(16));
    }

    /**
     * Returns the code a device of the account scans.
     *
     * @return The code.
     */
    public LinkCode getCode()
    {
        return this.code;
    }

    /**
     * Returns the safety code of the new session's key, which the user compares with the one the other device shows.
     *
     * @return The safety code.
     */
    public String getSafetyCode()
    {
        return Cryptography.safetyCode(this.signingKeyPair.publicKey().toString());
    }

    /**
     * Looks for the answer. The app calls it every few seconds, shows the account's address, and signs in with
     * {@link SocialboxClient.Builder#linked(LinkedAccount)} once the user confirmed that the account is theirs.
     *
     * @return The account, null if no device answered yet.
     * @throws VerificationException If the server's account log is not the one the other device named.
     */
    public LinkedAccount poll()
    {
        byte[] value = this.server.call(StandardMethod.PROVISIONING_GET, Map.of("mailbox", this.replyMailbox), byte[].class);
        if(value == null)
        {
            return null;
        }

        LinkReply reply = Codec.decode(Encoding.MSGPACK, SealCryptography.unseal(DomainLabel.LINK, this.code.context(this.replyMailbox),
                Codec.decode(Encoding.MSGPACK, value, SealedKey.class), this.replyKeyPair), LinkReply.class);
        if(reply.address() == null || reply.head() == null || reply.passwordKey() == null || !reply.address().domain().equals(this.code.domain()))
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "The answer names no account of " + this.code.domain());
        }

        AccountState state = this.server.resolveAccountState(reply.address(), this.signingKeyPair.publicKey());
        if(!Arrays.equals(state.getAccountId(), reply.accountId()) || !state.extendsHead(reply.head().seq(), reply.head().hash()) ||
                state.getSessionStatus(this.signingKeyPair.publicKey()) != SessionStatus.ACTIVE)
        {
            throw new VerificationException(VerificationException.Reason.LOG_INVALID, "The account's log is not the one the other device named");
        }

        return new LinkedAccount(new SessionIdentity(reply.address(), this.signingKeyPair, this.kexKeyPair), state.getOrigin(), reply.head(), reply.passwordKey());
    }

    @Override
    public void close()
    {
        this.server.close();
    }
}
