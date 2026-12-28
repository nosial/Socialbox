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

package net.nosial.socialbox.server.classes.protocol;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.protocol.Transcript;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.TransportKey;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.server.classes.AccountErasure;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.configuration.RegistrationConfiguration;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.server.classes.managers.OtpManager;
import net.nosial.socialbox.server.classes.managers.PasswordManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.SessionKeyManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.ProofOfWorkChallenge;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.PendingHandshake;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class SessionEstablisher
{
    private static final Logger log = LoggerFactory.getLogger(SessionEstablisher.class);

    /**
     * Creates the session of a finished handshake.
     *
     * @param handshake The handshake.
     * @return The session.
     * @throws SocialboxException If the identity is not accepted.
     */
    public static SessionRow establish(PendingHandshake handshake)
    {
        ClientFinish finish = handshake.finish();
        PeerAddress address = finish.identifyAs();
        long now = System.currentTimeMillis();
        if(address == null)
        {
            RateLimiter.acquireNetwork("sessions/anonymous", handshake.remote(), Configuration.getRateLimitsConfiguration().anonymousSessionsPerHour(), 3600);
            return create(handshake, null, EnumSet.noneOf(SessionFlag.class), false, 0, now);
        }

        if(finish.renews() != null)
        {
            return renew(handshake);
        }

        if(ServerIdentity.isLocal(address))
        {
            return establishLocal(handshake, address, now);
        }

        if(address.isHost())
        {
            Federation.requireNotBlocked(address);
            RateLimiter.acquireNetwork("sessions/remote", handshake.remote(), Configuration.getRateLimitsConfiguration().remoteSessionsPerMinute(), 60);
            if(!Federation.isTrustedHostKey(address.domain(), finish.identityKey()))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, String.format("The host key is not a trusted key of %s", address.domain()));
            }

            return createRemote(handshake, now + Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_STANDING_LIFETIME), now);
        }

        RateLimiter.acquireNetwork("sessions/remote", handshake.remote(), Configuration.getRateLimitsConfiguration().remoteSessionsPerMinute(), 60);
        Standing standing = Federation.requireRemoteSession(address, finish.identityKey(), finish.visit());
        BotPolicy.requireRemoteAllowed(address);
        return createRemote(handshake, standing.expires(), now);
    }

    /**
     * Creates the session of another domain's account or server.
     *
     * @param handshake The handshake.
     * @param standingExpires When the standing expires, or a server's host key is checked again.
     * @param now The current time.
     * @return The session.
     */
    private static SessionRow createRemote(PendingHandshake handshake, long standingExpires, long now)
    {
        return requireNotBlocked(create(handshake, null, EnumSet.noneOf(SessionFlag.class), true, standingExpires, now));
    }

    /**
     * Closes a session just created if its peer was blocked in the meantime.
     *
     * @param session The session.
     * @return The session.
     * @throws SocialboxException If the peer is blocked.
     */
    private static SessionRow requireNotBlocked(SessionRow session)
    {
        if(ServerBlocks.isBlocked(session.getAddress()))
        {
            SessionManager.closeSession(session);
            throw Federation.blocked(session.getAddress());
        }

        return session;
    }

    /**
     * Establishes a session of a local username, which is a registration or a sign-in, or of the server's operator.
     *
     * @param handshake The handshake.
     * @param address The address.
     * @param now The current time.
     * @return The session.
     */
    private static SessionRow establishLocal(PendingHandshake handshake, PeerAddress address, long now)
    {
        if(address.isHost())
        {
            if(!Configuration.getManagementConfiguration().hostSignIn())
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "This server does not let its host sign in");
            }

            if(!ServerIdentity.getHostKeyPair().publicKey().equals(handshake.finish().identityKey()))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "Only the server's own host key acts as its host");
            }

            return create(handshake, null, EnumSet.noneOf(SessionFlag.class), true, 0, now);
        }

        AccountRow peer = AccountManager.getAccountByUsername(address.username());
        if(peer == null || peer.status() == AccountStatus.PENDING || !knowsAccount(peer, handshake))
        {
            RateLimiter.acquireNetwork("sessions/register", handshake.remote(), Configuration.getRateLimitsConfiguration().registrationsPerHour(), 3600);
            return Spaces.claimName(address.username(), () -> register(handshake, address, AccountManager.getAccountByUsername(address.username()), now));
        }

        if(peer.status() != AccountStatus.ACTIVE || !Configuration.getAccountsConfiguration().signIn())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The account cannot sign in");
        }

        AccountState state = AccountLogManager.getState(peer);
        Set<SessionFlag> flags = EnumSet.noneOf(SessionFlag.class);
        switch(sessionStatus(state, handshake.finish()))
        {
            case ACTIVE -> requireUsed(peer, handshake.finish());
            case NOT_FOUND -> flags.add(SessionFlag.LOG_SESSION);
            default -> throw new SocialboxException(StandardError.SESSION_NOT_ACTIVE, "The session was revoked");
        }

        if(PasswordManager.hasPassword(peer.uuid()))
        {
            flags.add(SessionFlag.VER_PASSWORD);
        }

        if(OtpManager.hasOtp(peer.uuid()))
        {
            flags.add(SessionFlag.VER_OTP);
        }

        Plugins.applySessionFlags(handshake.finish(), peer, false, flags);
        if(!flags.isEmpty())
        {
            flags.add(SessionFlag.AUTHENTICATION_REQUIRED);
        }

        return requireNotRevoked(create(handshake, peer, flags, flags.isEmpty(), 0, now), peer);
    }

    /**
     * Continues the session the finish names. The key is the one that opened it, so its second factors count as answered,
     * and whatever may have ended the account, the key or a remote peer's standing meanwhile is checked again.
     *
     * @param handshake The handshake.
     * @return The new session.
     * @throws SocialboxException With SESSION_EXPIRED if the session ended, or is not of this key and address.
     */
    private static SessionRow renew(PendingHandshake handshake)
    {
        ClientFinish finish = handshake.finish();
        SessionRow old = SessionManager.getRenewable(finish.renews());
        if(old == null || old.isHost() || !finish.identifyAs().equals(old.getAddress()) || !finish.identityKey().equals(old.getIdentityKey()))
        {
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session to renew ended");
        }

        if(old.getAccountUuid() == null)
        {
            RateLimiter.acquireNetwork("sessions/remote", handshake.remote(), Configuration.getRateLimitsConfiguration().remoteSessionsPerMinute(), 60);
            Standing standing = Federation.requireRemoteSession(old.getAddress(), old.getIdentityKey(), finish.visit());
            BotPolicy.requireRemoteAllowed(old.getAddress());
            return requireNotBlocked(SessionManager.renew(old, handshake, standing.expires()));
        }

        AccountRow peer = AccountManager.getAccount(old.getAccountUuid());
        boolean registering = peer != null && peer.status() == AccountStatus.PENDING && !old.isAuthenticated();
        if(peer == null || (!registering && (peer.status() != AccountStatus.ACTIVE || !Configuration.getAccountsConfiguration().signIn())))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The account cannot sign in");
        }

        SessionStatus status = sessionStatus(AccountLogManager.getState(peer), finish);
        if(status != SessionStatus.ACTIVE && (status != SessionStatus.NOT_FOUND || old.isAuthenticated()))
        {
            throw new SocialboxException(StandardError.SESSION_NOT_ACTIVE, "The session was revoked");
        }

        if(status == SessionStatus.ACTIVE)
        {
            requireUsed(peer, finish);
        }

        return requireNotRevoked(SessionManager.renew(old, handshake, 0), peer);
    }

    /**
     * Refuses a session key nobody used for this server's session lifetime, and records that it was used now.
     *
     * @param peer The account.
     * @param finish The client's finish, which names the key.
     * @throws SocialboxException With SESSION_EXPIRED if nobody did.
     */
    private static void requireUsed(AccountRow peer, ClientFinish finish)
    {
        if(SessionKeyManager.isExpired(peer.uuid(), finish.identityKey()))
        {
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session was not used within this server's session lifetime");
        }

        SessionKeyManager.touch(peer.uuid(), finish.identityKey());
    }

    /**
     * Closes a session just created if its key was revoked in the meantime.
     *
     * @param session The session.
     * @param peer The account.
     * @return The session.
     * @throws SocialboxException With SESSION_NOT_ACTIVE if the key is revoked.
     */
    private static SessionRow requireNotRevoked(SessionRow session, AccountRow peer)
    {
        if(AccountLogManager.getState(peer).getSessionStatus(session.getIdentityKey()) == SessionStatus.REVOKED)
        {
            SessionManager.closeSessionsOfIdentity(session.getIdentityKey());
            throw new SocialboxException(StandardError.SESSION_NOT_ACTIVE, "The session was revoked");
        }

        return session;
    }

    /**
     * Returns whether a sign-in may learn that an account exists. Its session key is in the account's log, or its finish
     * carries the log's current account key's signature over this handshake's transcript, which only the identity file
     * makes and nobody can replay. Anyone else is answered as for a name nobody holds, so nobody without the identity
     * file reaches the second factors to guess them or lock them.
     *
     * @param peer The account.
     * @param handshake The handshake.
     * @return True if the claim may go on as a sign-in.
     */
    private static boolean knowsAccount(AccountRow peer, PendingHandshake handshake)
    {
        AccountState state = AccountLogManager.getState(peer);
        if(state.getSession(handshake.finish().identityKey()) != null)
        {
            return true;
        }

        byte[] proof = handshake.finish().accountProof();
        return proof != null && state.getAccountKey() != null &&
                Cryptography.verify(state.getAccountKey(), Transcript.accountProofInput(handshake.transcript(), handshake.finish()), proof);
    }

    /**
     * Starts or continues the registration of a free username. The account key comes from the genesis entry in the
     * finish; a pending registration can only be continued with the same account and session key until it times out.
     *
     * @param handshake The handshake.
     * @param address The address.
     * @param pending The pending account of an unfinished registration, null if the username is free.
     * @param now The current time.
     * @return The registration session.
     */
    private static SessionRow register(PendingHandshake handshake, PeerAddress address, AccountRow pending, long now)
    {
        RegistrationConfiguration registration = Configuration.getRegistrationConfiguration();
        AccountLogEntry genesis = handshake.finish().genesis();
        if(genesis == null)
        {
            throw new SocialboxException(StandardError.NOT_REGISTERED, String.format("%s is not registered", address));
        }

        AccountState.replay(address, List.of(genesis));
        boolean importing = !address.equals(genesis.address());
        if(importing && genesis.address().domain().equals(address.domain()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "An account moves to another domain");
        }

        boolean open = importing ? Configuration.getLimitsConfiguration().getFlag(ServerProperty.IMPORTS) : registration.enabled() || registration.invited();
        if(!open && !Administrators.isListed(address.username()))
        {
            throw new SocialboxException(StandardError.REGISTRATION_DISABLED, importing ? "This server takes no accounts in" : "Registration is disabled");
        }

        if(address.isReserved() || address.isBot())
        {
            throw new SocialboxException(StandardError.USERNAME_RESERVED, "The username is reserved");
        }

        if(pending != null && pending.status() != AccountStatus.PENDING)
        {
            throw new SocialboxException(StandardError.NAME_TAKEN, "The username is taken");
        }

        AccountRow peer = pending;
        if(peer != null && (!peer.accountKey().equals(genesis.key()) || !AccountManager.isRegistrationKey(peer.uuid(), handshake.finish().identityKey())))
        {
            if(now - peer.updated() < registration.pendingTimeout() && InvitationManager.holdsName(peer))
            {
                throw new SocialboxException(StandardError.NAME_TAKEN, "The username is being registered");
            }

            log.debug("Discarding an abandoned registration");
            AccountManager.deleteAccount(peer.uuid());
            AccountLogManager.invalidate(peer.uuid());
            peer = null;
        }

        if(peer == null && AccountErasure.isHeld(address))
        {
            throw new SocialboxException(StandardError.NAME_TAKEN, "The username belonged to an erased account");
        }

        if(peer == null && (BoardManager.exists(address.username()) || ChatManager.exists(address.username())))
        {
            throw new SocialboxException(StandardError.NAME_TAKEN, "A board or chat uses this name");
        }

        if(peer == null)
        {
            peer = AccountManager.createAccount(address.username(), genesis.key(), handshake.finish().identityKey());
            if(!importing)
            {
                AccountLogManager.append(peer, List.of(genesis), (before, after) -> { });
            }
        }

        Set<SessionFlag> flags = registrationFlags(peer, registration);
        flags.add(SessionFlag.REGISTRATION_REQUIRED);
        if(InvitationManager.isRequired(peer.username()) && !InvitationManager.hasClaim(peer.uuid()))
        {
            flags.add(SessionFlag.VER_INVITATION);
        }

        AccountState state = AccountLogManager.getState(peer);
        if(state.isEmpty() || !state.getAddress().equals(address))
        {
            flags.add(SessionFlag.LOG_IMPORT);
        }
        else if(sessionStatus(state, handshake.finish()) != SessionStatus.ACTIVE)
        {
            flags.add(SessionFlag.LOG_SESSION);
        }

        Plugins.applySessionFlags(handshake.finish(), peer, true, flags);
        SessionRow session = create(handshake, peer, flags, false, 0, now);
        if(!session.hasPendingChallenges())
        {
            SessionManager.updateFlow(session);
        }

        return session;
    }

    /**
     * Returns the status of the finish's signing key in the account log. The account key itself is never a session key.
     *
     * @param state The account log.
     * @param finish The finish.
     * @return The status.
     */
    private static SessionStatus sessionStatus(AccountState state, ClientFinish finish)
    {
        if(finish.identityKey().equals(state.getAccountKey()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The account key cannot sign a session; create a session key");
        }

        return state.getSessionStatus(finish.identityKey());
    }

    /**
     * Returns the registration steps an account still has to complete.
     *
     * @param peer The pending account.
     * @param registration The registration configuration.
     * @return The registration flags.
     */
    private static Set<SessionFlag> registrationFlags(AccountRow peer, RegistrationConfiguration registration)
    {
        Set<SessionFlag> flags = EnumSet.noneOf(SessionFlag.class);
        if(ProofOfWorkChallenge.bits() > 0)
        {
            // A server under pressure asks new accounts for a moment of work (registration.pow_bits)
            flags.add(SessionFlag.VER_PROOF_OF_WORK);
        }

        if(registration.acceptTermsOfService())
        {
            flags.add(SessionFlag.VER_TERMS_OF_SERVICE);
        }

        if(registration.acceptPrivacyPolicy())
        {
            flags.add(SessionFlag.VER_PRIVACY_POLICY);
        }

        if(registration.acceptCommunityGuidelines())
        {
            flags.add(SessionFlag.VER_COMMUNITY_GUIDELINES);
        }

        for(InformationFieldName field : registration.requiredFields())
        {
            if(field.getRegistrationFlag() != null && !InformationFieldManager.fieldExists(peer.uuid(), field))
            {
                flags.add(field.getRegistrationFlag());
            }
        }

        if(registration.passwordRequired() && !PasswordManager.hasPassword(peer.uuid()))
        {
            flags.add(SessionFlag.SET_PASSWORD);
        }

        if(registration.otpRequired() && !OtpManager.hasOtp(peer.uuid()))
        {
            flags.add(SessionFlag.SET_OTP);
        }

        return flags;
    }

    /**
     * Creates and stores a session.
     *
     * @param handshake The handshake.
     * @param peer The local account, may be null.
     * @param flags The flags.
     * @param authenticated Whether the session is authenticated.
     * @param standingExpires When the standing of a remote peer expires, 0 otherwise.
     * @param now The current time.
     * @return The session.
     */
    private static SessionRow create(PendingHandshake handshake, AccountRow peer, Set<SessionFlag> flags,
                                        boolean authenticated, long standingExpires, long now)
    {
        ClientFinish finish = handshake.finish();
        SessionRow session = new SessionRow(handshake.sessionUuid(), finish.identifyAs(), peer == null ? null : peer.uuid(),
                finish.identityKey(), finish.clientName(), finish.clientVersion(), new TransportKey(0, handshake.keys().clientToServer()),
                new TransportKey(0, handshake.keys().serverToClient()), flags, authenticated, 1, 1,
                standingExpires, now, now, false);
        session.setVisit(peer == null && standingExpires != 0 && !finish.identifyAs().isHost() ? finish.visit() : null);
        SessionManager.createSession(session);
        log.debug("Created session {} for {} with flags {}", session.getUuid(), finish.identifyAs(), flags);
        return session;
    }
}
