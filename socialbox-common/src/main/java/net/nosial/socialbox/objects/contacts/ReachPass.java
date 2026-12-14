package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

import java.security.MessageDigest;
import java.util.UUID;

/**
 * A pass to find an account that is not discoverable, and for contact and link passes to write to it.
 * Its token is a MAC under the account's reach key, which only the account and its home server hold, so the server
 * checks a pass without having stored it, and a pass of one type can never be shown as another.
 *
 * @param passUuid The pass, which for a contact pass is the trust grant's {@code grant_uuid}, so revoking either revokes both.
 * @param type What the pass allows.
 * @param token The MAC.
 * @param grant The trust grant of a contact pass, shown to resolve the account's CONTACTS fields; null otherwise, and
 *              always left out of a delivery, whose sender stays sealed.
 */
public record ReachPass(UUID passUuid, ReachPassType type, byte[] token, TrustGrant grant)
{
    /**
     * The length of a token and of a reach key.
     */
    public static final int LENGTH = Cryptography.KEY_LENGTH;

    /**
     * Makes a pass under an account's reach key.
     *
     * @param reachKey The account's reach key.
     * @param type What the pass allows.
     * @param passUuid The pass, the grant's {@code grant_uuid} for a contact pass.
     * @param grant The trust grant of a contact pass, null otherwise.
     * @return The pass.
     */
    public static ReachPass create(byte[] reachKey, ReachPassType type, UUID passUuid, TrustGrant grant)
    {
        return new ReachPass(passUuid, type, token(reachKey, type, passUuid), grant);
    }

    /**
     * Returns the token of a pass, {@code HMAC-SHA-256(reach_key, label("SB reach-pass") || str(type) || uuid(pass_uuid))}.
     *
     * @param reachKey The account's reach key.
     * @param type What the pass allows.
     * @param passUuid The pass.
     * @return The token.
     */
    public static byte[] token(byte[] reachKey, ReachPassType type, UUID passUuid)
    {
        return Cryptography.hmac(reachKey, LpWriter.label(DomainLabel.REACH_PASS).str(type.getName()).uuid(passUuid).toByteArray());
    }

    /**
     * Returns whether the pass is well formed: a type, a token of the right length, and a grant only on a contact
     * pass, about the same uuid and with the {@code reach} scope.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        if(this.passUuid == null || this.type == null || this.token == null || this.token.length != LENGTH)
        {
            return false;
        }

        return this.grant == null || (this.type == ReachPassType.CONTACT && this.passUuid.equals(this.grant.grantUuid()) && this.grant.has(TrustScope.REACH));
    }

    /**
     * Returns whether the pass was made under a reach key, in constant time.
     *
     * @param reachKey The account's reach key, null when it has none.
     * @return True if its token matches.
     */
    public boolean matches(byte[] reachKey)
    {
        return reachKey != null && this.isWellFormed() && MessageDigest.isEqual(this.token, token(reachKey, this.type, this.passUuid));
    }

    /**
     * Returns the pass without its grant, as it goes with a delivery.
     *
     * @return The pass.
     */
    public ReachPass withoutGrant()
    {
        return this.grant == null ? this : new ReachPass(this.passUuid, this.type, this.token, null);
    }
}
