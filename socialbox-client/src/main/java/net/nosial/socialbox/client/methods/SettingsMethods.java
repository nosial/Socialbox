package net.nosial.socialbox.client.methods;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.ReachSettings;
import net.nosial.socialbox.objects.sync.RootLink;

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
        this.reach = null;
        return this.callBoolean(StandardMethod.SETTINGS_SET_REACH, parameters("key", key == null ? Cryptography.randomBytes(ReachPass.LENGTH) : key));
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
     * Publishes one of this account's files as its display picture (core section 12.1). The server checks and decodes
     * it first; see {@link PicturesMethods#set} to upload and publish an image in one step.
     *
     * @param picture The file's reference, with its key.
     * @return True on success.
     */
    public boolean setPicture(FileReference picture)
    {
        return this.callBoolean(StandardMethod.SETTINGS_SET_PICTURE, parameters("picture", picture));
    }

    /**
     * Removes this account's display picture; its file stays among the account's files.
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
        return this.callBoolean(StandardMethod.SETTINGS_SET_PASSWORD, parameters("password", this.client.authenticator(password),
                "authorization", this.client.authorizeFactorChange(StandardMethod.SETTINGS_SET_PASSWORD)));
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
        return this.callBoolean(StandardMethod.SETTINGS_UPDATE_PASSWORD, parameters("password", this.client.authenticator(password),
                "existing_password", this.client.authenticator(existingPassword),
                "authorization", this.client.authorizeFactorChange(StandardMethod.SETTINGS_UPDATE_PASSWORD)));
    }

    /**
     * Removes the password second factor.
     *
     * @param password The current password.
     * @return True on success.
     */
    public boolean deletePassword(String password)
    {
        return this.callBoolean(StandardMethod.SETTINGS_DELETE_PASSWORD, parameters("password", this.client.authenticator(password),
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
        return this.call(StandardMethod.SETTINGS_SET_OTP, parameters("password", password == null ? null : this.client.authenticator(password),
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
                password == null ? null : this.client.authenticator(password), "authorization",
                this.client.authorizeFactorChange(StandardMethod.SETTINGS_DELETE_OTP)));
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
            // Appended or refused (the log moved), the cached own state is behind either way
            this.client.invalidateOwnState();
        }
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
