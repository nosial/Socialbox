package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.enums.contacts.ContactTrust;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * A contact, one record of the sealed {@code core.contacts} collection named by the peer's address (section 14).
 * Contacts double as key pins. Whenever a client sees the peer's account log, the log must carry the pinned account key
 * and extend the pinned head.
 *
 * @param address The peer.
 * @param accountKey The pinned account key.
 * @param logSeq The seq of the newest log head seen.
 * @param logHash The hash of that head.
 * @param trust The trust.
 * @param displayName The name the user gave the contact, may be null.
 * @param notes The user's notes, may be null.
 * @param added When the contact was added (ms).
 * @param updated When it last changed (ms).
 * @param verified When the user verified the account key, 0 if never.
 */
public record Contact(PeerAddress address, TypedKey accountKey, long logSeq, byte[] logHash, ContactTrust trust, String displayName, String notes, long added, long updated, long verified)
{
}
