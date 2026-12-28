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

package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import java.util.Arrays;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.accounts.FactorAuthorization;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.PasswordAuthenticator;
import net.nosial.socialbox.classes.cryptography.SealCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.LinkCode;
import net.nosial.socialbox.objects.accounts.LinkReply;
import net.nosial.socialbox.objects.accounts.LinkRequest;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.ReachSettings;
import net.nosial.socialbox.objects.sync.RootLink;
import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.List;

public final class SettingsMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public SettingsMethods(SocialboxClient client)
    {
        super(client);
    }

    private volatile ReachSettings reach;

    /**
     * Returns whether this account can be found by anyone, and the key its reach passes are made with.
     * Asked once, then kept until this client changes it.
     *
     * @return The settings.
     */
    public ReachSettings getReach()
    {
        ReachSettings current = this.reach;
        if(current == null)
        {
            current = this.call(StandardMethod.SETTINGS_GET_REACH, parameters(), ReachSettings.class);
            this.reach = current;
            if(this.client.getIdentityKeyPair() != null && !Arrays.equals(current.key(), this.client.sync().get(ContactsMethods.RELATIONSHIPS, ContactsMethods.REACH_KEY)))
            {
                this.client.sync().put(ContactsMethods.RELATIONSHIPS, ContactsMethods.REACH_KEY, current.key());
            }
        }

        return current;
    }

    /**
     * Sets whether anyone may find this account and write to it without a pass. Off by default: then only the
     * account's contacts and those it shared a contact link with find it.
     *
     * @param discoverable Whether it can be found by anyone.
     * @return True on success.
     */
    public boolean setDiscoverable(boolean discoverable)
    {
        this.reach = null;
        return this.callBoolean(StandardMethod.SETTINGS_SET_REACH, parameters("discoverable", discoverable));
    }

    /**
     * Replaces this account's reach key, which ends every pass made with the old one at once: every contact grant and
     * every contact link. An account that moved sets the key it had instead, so the passes its contacts hold keep
     * working
     *
     * @param key The key, 32 bytes, null for a new random one.
     * @return True on success.
     */
    public boolean setReachKey(byte[] key)
    {
        byte[] next = key == null ? Cryptography.randomBytes(ReachPass.LENGTH) : key;
        if(next.length != ReachPass.LENGTH)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A reach key is 32 bytes");
        }

        // First, so a device never brings a key to another server that this one was told to forget
        this.client.sync().put(ContactsMethods.RELATIONSHIPS, ContactsMethods.REACH_KEY, next);
        this.reach = null;
        return this.callBoolean(StandardMethod.SETTINGS_SET_REACH, parameters("key", next));
    }

    /**
     * Adds an information field to the profile.
     *
     * @param field The field.
     * @param value The value.
     * @param privacy Who may see it, null for the field's default.
     * @return True on success.
     */
    public boolean addInformationField(InformationFieldName field, String value, PrivacyState privacy)
    {
        return this.callBoolean(StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, parameters("field", field, "value", value, "privacy", privacy));
    }

    /**
     * Sets this account's display picture. The server checks and decodes it first. See {@link PicturesMethods#set} to
     * check an image before it is sent.
     *
     * @param image The image, a bare JPEG XL codestream within the protocol's limits.
     * @return The picture.
     */
    public Picture setPicture(byte[] image)
    {
        return this.call(StandardMethod.SETTINGS_SET_PICTURE, parameters("image", image), Picture.class);
    }

    /**
     * Removes this account's display picture.
     *
     * @return True if there was one.
     */
    public boolean deletePicture()
    {
        return this.callBoolean(StandardMethod.SETTINGS_DELETE_PICTURE, null);
    }

    /**
     * Updates the value of an information field.
     *
     * @param field The field.
     * @param value The new value.
     * @return True on success.
     */
    public boolean updateInformationField(InformationFieldName field, String value)
    {
        return this.callBoolean(StandardMethod.SETTINGS_UPDATE_INFORMATION_FIELD, parameters("field", field, "value", value));
    }

    /**
     * Updates who may see an information field.
     *
     * @param field The field.
     * @param privacy The new privacy.
     * @return True on success.
     */
    public boolean updateInformationPrivacy(InformationFieldName field, PrivacyState privacy)
    {
        return this.callBoolean(StandardMethod.SETTINGS_UPDATE_INFORMATION_PRIVACY, parameters("field", field, "privacy", privacy));
    }

    /**
     * Deletes an information field.
     *
     * @param field The field.
     * @return True on success.
     */
    public boolean deleteInformationField(InformationFieldName field)
    {
        return this.callBoolean(StandardMethod.SETTINGS_DELETE_INFORMATION_FIELD, parameters("field", field));
    }

    /**
     * Returns one information field.
     *
     * @param field The field.
     * @return The field.
     */
    public InformationField getInformationField(InformationFieldName field)
    {
        return this.call(StandardMethod.SETTINGS_GET_INFORMATION_FIELD, parameters("field", field), InformationField.class);
    }

    /**
     * Returns every information field.
     *
     * @return The fields.
     */
    public List<InformationField> listInformationFields()
    {
        return this.call(StandardMethod.SETTINGS_LIST_INFORMATION_FIELDS, null, new TypeReference<>() {});
    }

    /**
     * Returns whether an information field is set.
     *
     * @param field The field.
     * @return True if set.
     */
    public boolean informationFieldExists(InformationFieldName field)
    {
        return this.callBoolean(StandardMethod.SETTINGS_CHECK_INFORMATION_FIELD, parameters("field", field));
    }

    /**
     * Sets the password second factor.
     *
     * @param password The password.
     * @return True on success.
     */
    public boolean setPassword(String password)
    {
        TypedKey key = this.client.passwordKeyPair(password).publicKey();
        return this.callBoolean(StandardMethod.SETTINGS_SET_PASSWORD, parameters("password", key,
                "authorization", this.client.authorizeFactorChange(StandardMethod.SETTINGS_SET_PASSWORD, key)));
    }

    /**
     * Changes the password second factor.
     *
     * @param password The new password.
     * @param existingPassword The current password.
     * @return True on success.
     */
    public boolean updatePassword(String password, String existingPassword)
    {
        TypedKey key = this.client.passwordKeyPair(password).publicKey();
        return this.callBoolean(StandardMethod.SETTINGS_UPDATE_PASSWORD, parameters("password", key,
                "existing_password", this.client.provePassword(StandardMethod.SETTINGS_UPDATE_PASSWORD.getName(), existingPassword),
                "authorization", this.client.authorizeFactorChange(StandardMethod.SETTINGS_UPDATE_PASSWORD, key)));
    }

    /**
     * Sets the same password again after the account key was replaced, since the key goes into it.
     *
     * @param password The current password, which stays.
     * @param previous The identity file from before the change.
     * @return True on success.
     */
    public boolean renewPassword(String password, IdentityFile previous)
    {
        TypedKey key = this.client.passwordKeyPair(password).publicKey();
        return this.callBoolean(StandardMethod.SETTINGS_UPDATE_PASSWORD, parameters("password", key,
                "existing_password", this.client.provePassword(previous, StandardMethod.SETTINGS_UPDATE_PASSWORD.getName(), password),
                "authorization", this.client.authorizeFactorChange(StandardMethod.SETTINGS_UPDATE_PASSWORD, key)));
    }

    /**
     * Removes the password of a recovered account while this session waits for it. The old account key went into it, so
     * nobody can answer for it any more.
     *
     * @param recovery The account's recovery key.
     * @return True on success.
     */
    public boolean deletePassword(SigningKeyPair recovery)
    {
        return this.callBoolean(StandardMethod.SETTINGS_DELETE_PASSWORD, parameters("authorization", FactorAuthorization.create(this.client.getAddress(),
                StandardMethod.SETTINGS_DELETE_PASSWORD, this.client.provingSession(), null, recovery)));
    }

    /**
     * Removes the password second factor.
     *
     * @param password The current password, null if the account key was replaced since it was set, which leaves nobody able to answer for it.
     * @return True on success.
     */
    public boolean deletePassword(String password)
    {
        return this.callBoolean(StandardMethod.SETTINGS_DELETE_PASSWORD, parameters("password", password == null ? null :
                this.client.provePassword(StandardMethod.SETTINGS_DELETE_PASSWORD.getName(), password),
                "authorization", this.client.authorizeFactorChange(StandardMethod.SETTINGS_DELETE_PASSWORD)));
    }

    /**
     * Sets up the one-time password second factor.
     *
     * @param password The current password, if the account has one.
     * @return The {@code otpauth://} URI holding the secret, to show as a QR code.
     */
    public String setOtp(String password)
    {
        return this.call(StandardMethod.SETTINGS_SET_OTP, parameters("password", password == null ? null : this.client.provePassword(StandardMethod.SETTINGS_SET_OTP.getName(), password),
                "authorization", this.client.authorizeFactorChange(StandardMethod.SETTINGS_SET_OTP)), String.class);
    }

    /**
     * Removes the one-time password second factor.
     *
     * @param code A current one-time password.
     * @param password The current password, if the account has one.
     * @return True on success.
     */
    public boolean deleteOtp(String code, String password)
    {
        return this.callBoolean(StandardMethod.SETTINGS_DELETE_OTP, parameters("code", code, "password",
                password == null ? null : this.client.provePassword(StandardMethod.SETTINGS_DELETE_OTP.getName(), password), "authorization",
                this.client.authorizeFactorChange(StandardMethod.SETTINGS_DELETE_OTP)));
    }

    /**
     * Schedules the erasure of this account and everything its server holds of it. It happens after the server's
     * {@code erase_grace}, until when any session of the account may cancel it. The server refuses a session younger
     * than its {@code erase_session_age}.
     *
     * @param password The password, if the account has one.
     * @param code A current one-time code, if the account has one.
     * @return When the erasure happens.
     */
    public long eraseAccount(String password, String code)
    {
        Long at = this.call(StandardMethod.SETTINGS_ERASE_ACCOUNT, parameters("authorization",
                this.client.authorizeFactorChange(StandardMethod.SETTINGS_ERASE_ACCOUNT), "password",
                password == null ? null : this.client.provePassword(StandardMethod.SETTINGS_ERASE_ACCOUNT.getName(), password), "code", code), Long.class);
        return at == null ? 0 : at;
    }

    /**
     * Cancels this account's scheduled erasure.
     *
     * @return True if one was scheduled.
     */
    public boolean cancelErase()
    {
        return this.callBoolean(StandardMethod.SETTINGS_CANCEL_ERASE, parameters());
    }

    /**
     * Returns when this account's scheduled erasure happens.
     *
     * @return The time, or 0 when none is scheduled.
     */
    public long getErase()
    {
        Long at = this.call(StandardMethod.SETTINGS_GET_ERASE, parameters(), Long.class);
        return at == null ? 0 : at;
    }

    /**
     * Appends signed entries to the account log.
     *
     * @param entries The entries, following the current head.
     * @return The new head.
     */
    public AccountLogHead appendAccountLog(List<AccountLogEntry> entries)
    {
        return this.appendAccountLog(entries, List.of());
    }

    /**
     * Appends signed entries to the account log, with the key boxes of the generation they start.
     *
     * @param entries The entries, following the current head.
     * @param boxes The key boxes, one per included session and one for the account kex key; empty without a generation.
     * @return The new head.
     */
    public AccountLogHead appendAccountLog(List<AccountLogEntry> entries, List<KeyBox> boxes)
    {
        return this.appendAccountLog(entries, boxes, null);
    }

    /**
     * Appends entries to the account log, with the key boxes and root chain link of a generation they start.
     *
     * @param entries The entries.
     * @param boxes The key boxes of a new generation, empty if none.
     * @param link The link sealing the previous generation's root secret under the new one, null if none.
     * @return The new head.
     */
    public AccountLogHead appendAccountLog(List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link)
    {
        try
        {
            return this.call(StandardMethod.ACCOUNTS_APPEND_LOG, parameters("entries", entries, "boxes", boxes.isEmpty() ? null : boxes, "link", link), AccountLogHead.class);
        }
        finally
        {
            this.client.invalidateOwnState();
        }
    }

    /**
     * Hands an account's server entries that prove, by their signatures alone, that the account moved away or was
     * recovered. It needs no session of the account.
     *
     * @param peer The account's address at this server.
     * @param entries The entries, ending in a move away or starting with one the recovery key signed.
     * @param boxes The key boxes of the generation they start when the account stays there, otherwise empty.
     * @param link That generation's root chain link, null if none.
     * @param receipts The override receipts of the log, empty for none.
     * @return The log's head there.
     */
    public AccountLogHead appendAccountLog(PeerAddress peer, List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link, List<TransparencyProof> receipts)
    {
        return this.call(StandardMethod.ACCOUNTS_APPEND_LOG, parameters("entries", entries, "boxes", boxes.isEmpty() ? null : boxes, "link", link,
                "peer", peer, "receipts", receipts.isEmpty() ? null : receipts), AccountLogHead.class);
    }

    /**
     * Reads the request behind a link code this device scanned. The user then compares
     * {@code Cryptography.safetyCode(request.identityKey().toString())} with the code the new install shows.
     *
     * @param code The code.
     * @return The request.
     * @throws SocialboxException With NOT_FOUND if the code was used or is too old.
     * @throws VerificationException With INTEGRITY if the server changed the request.
     */
    public LinkRequest readLink(LinkCode code)
    {
        if(!code.domain().equals(this.client.requireAddress().domain()))
        {
            throw new IllegalArgumentException("The code is for an account of " + code.domain());
        }

        try(SocialboxClient anonymous = this.anonymous(code))
        {
            byte[] request = anonymous.call(StandardMethod.PROVISIONING_GET, parameters("mailbox", code.mailbox()), byte[].class);
            if(request == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "The code was used already or is too old");
            }

            if(!Arrays.equals(Cryptography.hash(request), code.requestHash()))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, "The server changed the new device's request");
            }

            return Codec.decode(Encoding.MSGPACK, request, LinkRequest.class);
        }
    }

    /**
     * Links a new install to this account, after the user confirmed its safety code. The account key stays on this device.
     *
     * @param identity The account's identity.
     * @param code The scanned code.
     * @param request The request {@link #readLink} returned.
     */
    public void linkDevice(IdentityFile identity, LinkCode code, LinkRequest request)
    {
        AccountLogHead head = this.client.addSession(identity, request.identityKey(), request.kexKey());
        byte[] reply = Codec.encode(Encoding.MSGPACK, new LinkReply(identity.address(), this.client.resolveOwnState().getAccountId(), head,
                PasswordAuthenticator.passwordKey(identity.origin(), identity.accountKeyPair())));
        byte[] sealed = Codec.encode(Encoding.MSGPACK, SealCryptography.seal(DomainLabel.LINK, code.context(request.replyMailbox()), identity.address(),
                request.replyKey(), reply));
        try(SocialboxClient anonymous = this.anonymous(code))
        {
            anonymous.call(StandardMethod.PROVISIONING_PUT, parameters("mailbox", request.replyMailbox(), "value", sealed), Boolean.class);
        }
    }

    /**
     * Creates a client that connects to the account's home server anonymously, so it can read a link code's request.
     *
     * @param code The code.
     * @return The client.
     */
    private SocialboxClient anonymous(LinkCode code)
    {
        return SocialboxClient.builder().server(code.domain()).resolver(this.client.getResolver()).connect();
    }

    /**
     * Revokes one of the account's sessions and starts a new generation without it, signed with the identity, so the
     * revoked session can read nothing sealed afterwards.
     *
     * @param identity The account's identity.
     * @param sessionKey The signing key of the session to revoke.
     * @return The new head.
     */
    public AccountLogHead revokeSession(IdentityFile identity, TypedKey sessionKey)
    {
        return this.client.revokeSession(identity, sessionKey);
    }

    /**
     * Revokes one of the account's sessions as retired or compromised, starting a new generation without
     * it.
     *
     * @param identity The account's identity.
     * @param sessionKey The signing key of the session to revoke.
     * @param compromised Whether the user believes the session was taken.
     * @return The new head.
     */
    public AccountLogHead revokeSession(IdentityFile identity, TypedKey sessionKey, boolean compromised)
    {
        return this.client.revokeSession(identity, sessionKey, compromised);
    }

    /**
     * Lists the account's sessions as its account log describes them.
     *
     * @return The sessions.
     */
    public List<AccountSession> listSessions()
    {
        return this.call(StandardMethod.SETTINGS_LIST_SESSIONS, null, new TypeReference<>() {});
    }
}
