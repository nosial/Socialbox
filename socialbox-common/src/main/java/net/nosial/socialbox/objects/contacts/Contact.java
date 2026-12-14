package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.enums.contacts.ContactTrust;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A contact, one record of the sealed {@code core.contacts} collection named by the peer's current address; a move renames it.
 * Contacts double as key pins. Whenever a client sees the peer's account log, the log must carry the pinned account key
 * and extend the pinned head.
 *
 * @param address The peer.
 * @param accountKey The pinned account key.
 * @param logSeq The seq of the newest log head seen.
 * @param logHash The hash of that head.
 * @param pinned When this device first saw that head (ms, its own clock). A recovery branch must be signed no earlier
 *               than the override window before it, so a backdated one cannot replace a head pinned long ago.
 * @param trust The trust.
 * @param displayName The name the user gave the contact, may be null.
 * @param notes The user's notes, may be null.
 * @param added When the contact was added (ms).
 * @param updated When it last changed (ms).
 * @param verified When the user verified the account key, 0 if never.
 * @param accountId The peer's account id, null until its log was seen with it.
 * @param addresses Every address the peer held before its current one, oldest first.
 */
public record Contact(PeerAddress address, TypedKey accountKey, long logSeq, byte[] logHash, long pinned, ContactTrust trust, String displayName, String notes, long added,
                      long updated, long verified, byte[] accountId, List<PeerAddress> addresses)
{
    /**
     * Normalizes a missing address history to an empty one.
     */
    public Contact
    {
        addresses = addresses == null ? List.of() : List.copyOf(addresses);
    }

    /**
     * Creates a contact whose account id is not known yet and that never moved.
     */
    public Contact(PeerAddress address, TypedKey accountKey, long logSeq, byte[] logHash, long pinned, ContactTrust trust, String displayName, String notes, long added, long updated, long verified)
    {
        this(address, accountKey, logSeq, logHash, pinned, trust, displayName, notes, added, updated, verified, null, null);
    }
}
