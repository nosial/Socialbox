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

package net.nosial.socialbox.enums.cryptography;

public enum DomainLabel
{
    /**
     * A standing statement signed by a host key.
     */
    STANDING("standing"),

    /**
     * A session's statement that it came to another domain.
     */
    VISIT("visit"),

    /**
     * A transparency tree head signed by a host key.
     */
    TRANSPARENCY_HEAD("transparency-head"),

    /**
     * An account's key in a domain's transparency map.
     */
    TRANSPARENCY_KEY("transparency-key"),

    /**
     * An account's value in a domain's transparency map, its account log head.
     */
    TRANSPARENCY_VALUE("transparency-value"),

    /**
     * A leaf of a domain's transparency history, one map root.
     */
    TRANSPARENCY_EPOCH("transparency-epoch"),

    /**
     * An entry of an account log, signed by the account key.
     */
    ACCOUNT_LOG_ENTRY("account-log-entry"),

    /**
     * What a compromised session's revocation names a space's log head by, which tells nothing without the space's address.
     */
    SPACE_HEAD("space-head"),

    /**
     * Chains what a member read of a private space's log.
     */
    SPACE_STREAM("space-stream"),

    /**
     * An account's identity, the hash of its genesis entry's hash, which never changes when the account moves.
     */
    ACCOUNT_ID("account-id"),

    /**
     * A host key endorsed by another host key.
     */
    HOST_KEY_ENDORSEMENT("host-key-endorsement"),

    /**
     * The signed server information.
     */
    SERVER_INFORMATION("server-information"),

    /**
     * A detached content signature.
     */
    CONTENT_SIGNATURE("content-signature"),

    /**
     * A proof of work answering a registration challenge
     */
    PROOF_OF_WORK("proof-of-work"),

    /**
     * A proof of work that refills a spent budget
     */
    REFILL("refill"),

    /**
     * A file key wrapped under a password or a secret key
     */
    FILE_KEY("file-key"),

    /**
     * A sealed section of a Socialbox file
     */
    FILE_SECTION("file-section"),

    /**
     * The owner prefix of a file identifier
     */
    FILE_OWNER("file-owner"),

    /**
     * The key an account's archives are encrypted under, derived from its root secret.
     */
    ARCHIVE_KEY("archive-key"),

    /**
     * The key a server encrypts data with that only it reads back (stored session keys, OTP secrets), derived from
     * its host key.
     */
    INTERNAL_KEY("internal-key"),

    /**
     * The key of the address validation tokens a server hands QUIC clients, derived from its internal key.
     */
    QUIC_TOKEN("quic-token"),

    /**
     * The additional data binding a stored OTP secret to its account.
     */
    OTP_SECRET("otp-secret"),

    /**
     * The additional data binding a stored reach key to its account.
     */
    REACH_KEY("reach-key"),

    /**
     * The additional data binding stored session keys to their session.
     */
    SESSION_KEYS("session-keys"),

    /**
     * The additional data binding a stored push endpoint to its device.
     */
    PUSH_ENDPOINT("push-endpoint"),

    /**
     * The handshake transcript.
     */
    TRANSCRIPT("transcript"),

    /**
     * The server's handshake signature.
     */
    SERVER_HELLO("server-hello"),

    /**
     * The client's handshake signature.
     */
    CLIENT_FINISH("client-finish"),

    /**
     * The account key's signature over a handshake transcript, which a session the account log does not list yet sends
     * in its finish to show it holds the identity file.
     */
    ACCOUNT_PROOF("account-proof"),

    /**
     * The account kex key, derived from the account key's seed. Key boxes for the identity file are sealed to it.
     */
    ACCOUNT_KEX("account-kex"),

    /**
     * The account encryption key of a generation, derived from its vault secret.
     */
    ENCRYPTION_KEY("encryption-key"),

    /**
     * The key that seals what a generation keeps only for a while, derived from its vault secret.
     */
    KEEP_KEY("keep-key"),

    /**
     * A sync value sealed a second time under a generation's keep key.
     */
    KEPT_VALUE("kept-value"),

    /**
     * The vault secret of a bot's generation, derived from its root secret.
     */
    CHAINED_VAULT("chained-vault"),

    /**
     * What shows a root secret to be the one a generation of the account log names.
     */
    ROOT_CHECK("root-check"),

    /**
     * The key that seals sync records of a generation, derived from its root secret.
     */
    SYNC_KEY("sync-key"),

    /**
     * The key that names the head records of the sync store, derived from the first root secret.
     */
    SYNC_INDEX("sync-index"),

    /**
     * A key box: the root secrets sealed to a session or to the account kex key.
     */
    ROOT_SECRET("root-secret"),

    /**
     * The key and context of a root chain link: the previous generation's root secret sealed under the next one.
     */
    ROOT_CHAIN("root-chain"),

    /**
     * The key and context of the sync heads that come with a generation, sealed under its root secret.
     */
    SYNC_HEADS("sync-heads"),

    /**
     * The key and context of an epoch chain link of a private space: the previous epoch's member secret sealed under
     * the next epoch's content key.
     */
    EPOCH_CHAIN("epoch-chain"),

    /**
     * The sealed value of a sync record.
     */
    SYNC_RECORD("sync-record"),

    /**
     * A generation's key for the digests of collections, and a term of such a digest.
     */
    SYNC_DIGEST("sync-digest"),

    /**
     * A session heartbeat, signed by the session inside its sync record.
     */
    HEARTBEAT("heartbeat"),

    /**
     * The account key's approval of a change to a second factor.
     */
    FACTOR_CHANGE("factor-change"),

    /**
     * The salt and the signing key seed of a password.
     */
    PASSWORD("password"),

    /**
     * The key that goes into every password of an account, derived from its account key.
     */
    PASSWORD_KEY("password-key"),

    /**
     * An answer for a password, signed for one server, method and session.
     */
    PASSWORD_PROOF("password-proof"),

    /**
     * The identifier of a transfer or proxy ticket, which is never sent itself.
     */
    TICKET_ID("ticket-id"),

    /**
     * The proof that a request comes from the holder of a ticket, a MAC under the ticket.
     */
    TICKET_REQUEST("ticket-request"),

    /**
     * An entry of a server's management log, which names the hash of the one before.
     */
    MANAGEMENT_LOG("management-log"),

    /**
     * The client to server session key.
     */
    SESSION_CLIENT_TO_SERVER("session-c2s"),

    /**
     * The server to client session key.
     */
    SESSION_SERVER_TO_CLIENT("session-s2c"),

    /**
     * The key of a session direction for the next 4,096 sequence numbers, derived from the one before.
     */
    SESSION_EPOCH("session-epoch"),

    /**
     * A chunk of a file, sealed under the file's key and bound to the file, its index and whether it is the last.
     */
    FILE_CHUNK("file-chunk"),

    /**
     * A private space's display picture, sealed under its own key and bound to its identifier.
     */
    PICTURE("picture"),

    /**
     * The message key of one delivery, sealed to the recipient's encryption key.
     */
    INBOX_KEY("inbox-key"),

    /**
     * The sealed summary of one delivery.
     */
    INBOX_SUMMARY("inbox-summary"),

    /**
     * The sealed body of one delivery.
     */
    INBOX_BODY("inbox-body"),

    /**
     * The stamp a sender session signs for one delivery to one recipient.
     */
    INBOX_STAMP("inbox-stamp"),

    /**
     * A leaf of a tree of inbox receipts, one accepted delivery.
     */
    INBOX_RECEIPT("inbox-receipt"),

    /**
     * The root of a tree of inbox receipts, which a recipient's server signs with its host key once for the deliveries
     * it accepted together.
     */
    INBOX_RECEIPTS("inbox-receipts"),

    /**
     * An entry of a board's log, signed by a member's session.
     */
    BOARD_ENTRY("board-entry"),

    /**
     * A post, comment, edit or deletion on a board, signed by its author's session.
     */
    BOARD_ITEM("board-item"),

    /**
     * A vote on a board item, signed by the voter's session.
     */
    BOARD_VOTE("board-vote"),

    /**
     * The derivation of a private board's name from its first keys.
     */
    BOARD_NAME("board-name"),

    /**
     * A private board's member access key, and the proofs made with it.
     */
    BOARD_ACCESS("board-access"),

    /**
     * A private board's administrator key.
     */
    BOARD_ADMIN("board-admin"),

    /**
     * A private board's owner key, which outlives epochs so the owner can always rekey.
     */
    BOARD_OWNER("board-owner"),

    /**
     * The key private board records are sealed under.
     */
    BOARD_CONTENT("board-content"),

    /**
     * The key one record of a private board is sealed under, derived from the content key.
     */
    BOARD_RECORD("board-record"),

    /**
     * The key typing and call signals of a private board are sealed under, which seals no content.
     */
    BOARD_SIGNAL_KEY("board-signal-key"),

    /**
     * The key the slots of a private board's rekey get their tags from, and those tags.
     */
    BOARD_SLOT("board-slot"),

    /**
     * Secrets of a private board sealed to one account, in a slot or beside a log entry.
     */
    BOARD_SEAL("board-seal"),

    /**
     * The thread id notifications about one topic of one sender stack under.
     */
    NOTIFICATION_THREAD("notification-thread"),

    /**
     * The fixed identifiers of the standard inbox folders.
     */
    INBOX_FOLDER("inbox-folder"),

    /**
     * A bot's account key, sealed under its server's internal key.
     */
    BOT_KEY("bot-key"),

    /**
     * An entry of a group chat's log, signed by a member's session.
     */
    CHAT_ENTRY("chat-entry"),

    /**
     * A chat message (or an edit, deletion, reaction or read marker), signed by its author's session.
     */
    CHAT_MESSAGE("chat-message"),

    /**
     * The derivation of a private group chat's name from its first keys.
     */
    CHAT_NAME("chat-name"),

    /**
     * A private group chat's member access key, and the proofs made with it.
     */
    CHAT_ACCESS("chat-access"),

    /**
     * A server's attestation that it forwards a request for one of its users
     */
    PEER_ATTESTATION("peer-attestation"),

    /**
     * A private group chat's administrator key.
     */
    CHAT_ADMIN("chat-admin"),

    /**
     * A private group chat's owner key.
     */
    CHAT_OWNER("chat-owner"),

    /**
     * The key private group chat records are sealed under.
     */
    CHAT_CONTENT("chat-content"),

    /**
     * The key one record of a private group chat is sealed under, derived from the content key.
     */
    CHAT_RECORD("chat-record"),

    /**
     * The key typing and call signals of a private group chat are sealed under, which seals no content.
     */
    CHAT_SIGNAL_KEY("chat-signal-key"),

    /**
     * The key the slots of a private group chat's rekey get their tags from, and those tags.
     */
    CHAT_SLOT("chat-slot"),

    /**
     * Secrets of a private group chat sealed to one account, in a slot or beside a log entry.
     */
    CHAT_SEAL("chat-seal"),

    /**
     * An event of a direct chat, sealed under the chat's key.
     */
    CHAT_EVENT("chat-event"),

    /**
     * A typing signal of a private or direct chat, sealed under the chat's key
     */
    CHAT_SIGNAL("chat-signal"),

    /**
     * The secret a direct chat's rekey seals to each account, and the next key derived from it and the current one
     */
    CHAT_REKEY("chat-rekey"),

    /**
     * A typing signal of a private or direct chat, signed by a session of who types before it is sealed
     */
    CHAT_TYPING("chat-typing"),

    /**
     * A signal of a device to the devices of a call, signed by the device's session
     */
    P2P_SIGNAL("p2p-signal"),

    /**
     * A broadcast signal of a call, sealed under the scope's key
     */
    P2P_SEAL("p2p-seal"),

    /**
     * A directed signal of a call, sealed to the receiving device's call key
     */
    P2P_DIRECT("p2p-direct"),

    /**
     * A sender's list of the media frames it sealed in a call, signed by the device's session
     */
    P2P_MEDIA("p2p-media"),

    /**
     * A public chat's roster event (someone joined or left), signed by its origin's host key
     */
    CHAT_ROSTER("chat-roster"),

    /**
     * A join or leave of a public chat's roster, signed by the member.
     */
    CHAT_ROSTER_CHANGE("chat-roster-change"),

    /**
     * An entry of an account's block list or grant revocation list, signed by one of its sessions
     */
    RELATIONSHIP_ENTRY("relationship-entry"),

    /**
     * A trust grant an account hands to a peer, signed by one of its sessions
     */
    TRUST_GRANT("trust-grant"),

    /**
     * The per-account key a server derives to blind the addresses an account blocks
     */
    BLOCK_SALT("block-salt"),

    /**
     * The token of a reach pass, a MAC under the account's reach key
     */
    REACH_PASS("reach-pass"),

    /**
     * The scope of a pass that works in one thread only, which tells the server nothing of the thread.
     */
    REACH_SCOPE("reach-scope"),

    /**
     * The token of a scoped pass, a MAC under the token of the pass it was made from.
     */
    REACH_SHARE("reach-share"),

    /**
     * The expansion of a key encapsulation seed into its ML-KEM seed and X25519 private key.
     */
    KEM_SEED("kem-seed"),

    /**
     * The combination of the ML-KEM and X25519 shared secrets of a hybrid key encapsulation.
     */
    HYBRID_KEM("hybrid-kem"),

    /**
     * The hash of an invitation code, the only form a server stores it in
     */
    INVITATION("invitation"),

    /**
     * Seals what a linking device answers a new install.
     */
    LINK("link");

    public static final String PREFIX = "SB ";

    private final String label;

    /**
     * Creates a domain label from the specified name by applying the standard label prefix.
     *
     * @param name The domain-specific name to include in the label.
     */
    DomainLabel(String name)
    {
        this.label = PREFIX + name;
    }

    /**
     * Returns the label.
     *
     * @return The label, e.g. {@code "SB standing"}.
     */
    public String getLabel()
    {
        return this.label;
    }

    @Override
    public String toString()
    {
        return this.label;
    }
}
