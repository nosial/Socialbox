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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.TicketProof;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.classes.protocol.ReplayWindow;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.files.TransferMode;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.transfer.Transfer;
import net.nosial.socialbox.server.classes.configuration.FilesConfiguration;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.protocol.EnvelopeProcessor;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.classes.transport.TicketedRequest;
import net.nosial.socialbox.server.interfaces.TransferTargetInterface;
import net.nosial.socialbox.server.objects.SessionRow;
import net.nosial.socialbox.server.objects.TransferTicket;

import java.net.InetAddress;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

public final class DataTransfers
{
    private static final String ERROR_INVALID = "The transfer ticket is unknown, expired or no longer allowed";
    private static final String ERROR_BUSY = "Too many transfers at once";

    private static final Map<String, TransferTargetInterface> TARGETS = new ConcurrentHashMap<>();
    private static final Map<String, AtomicInteger> RUNNING = new ConcurrentHashMap<>();
    private static final StoreMap<TransferTicket> TICKETS = TransientStore.map("transfer_tickets", TransferTicket.class);
    private static final StoreMap<Boolean> BY_RESOURCE = TransientStore.map("transfer_ticket_resources", Boolean.class);
    private static final StoreMap<Numbers> NUMBERS = TransientStore.map("transfer_ticket_numbers", Numbers.class);
    private static final String ENTRY = "taken";
    private static final Object[] GUARDS = Stream.generate(Object::new).limit(64).toArray();

    /**
     * The request numbers taken for a ticket.
     *
     * @param highest The highest number.
     * @param seen Which numbers of the window were taken.
     */
    public record Numbers(long highest, byte[] seen)
    {
    }

    /**
     * Registers a transfer target.
     *
     * @param target The target.
     */
    public static void register(TransferTargetInterface target)
    {
        TARGETS.put(target.getName(), target);
    }

    /**
     * Issues a ticket. The caller has checked that the session may use the resource in this mode.
     *
     * @param target The target.
     * @param resource The resource of the target.
     * @param session The session the ticket is for.
     * @param mode What the ticket allows.
     * @return The transfer to hand to the session.
     */
    public static Transfer issue(TransferTargetInterface target, String resource, SessionRow session, TransferMode mode)
    {
        byte[] ticket = Cryptography.randomBytes(Transfer.TICKET_LENGTH);
        long expires = System.currentTimeMillis() + ProtocolConstant.TRANSFER_TICKET_LIFETIME.getValue();
        byte[] identifier = TicketProof.id(ticket);
        TransferTicket stored = new TransferTicket(identifier, Cryptography.seal(ServerIdentity.getInternalKey(), ticket, sealContext(identifier)), target.getName(), resource,
                session.getUuid(), mode, expires);
        String id = HexFormat.of().formatHex(identifier);
        TransientStore.atomically(() ->
        {
            TICKETS.put(stored.target(), id, stored, expires);
            BY_RESOURCE.put(stored.target() + "|" + resource, id, Boolean.TRUE, expires);
        });
        return new Transfer(ticket, mode, expires);
    }

    /**
     * Resolves the ticket a data request names and checks everything that must still hold. The ticket must be known,
     * unexpired and of the requested mode, the proof right and its number new, its session live, and the target must
     * still allow access. The number stays taken whatever happens afterwards.
     *
     * @param request The request.
     * @param mode The mode of the request.
     * @return The resolved ticket with its target and session.
     * @throws SocialboxException With TRANSFER_INVALID if anything does not hold.
     */
    public static Resolved resolve(TicketedRequest request, TransferMode mode)
    {
        String id = HexFormat.of().formatHex(request.id());
        TransferTicket stored = null;
        for(String target : TARGETS.keySet())
        {
            stored = TICKETS.get(target, id);
            if(stored != null)
            {
                break;
            }
        }

        if(stored == null || stored.mode() != mode || stored.isExpired(System.currentTimeMillis()) ||
                !request.isProvenBy(ServerIdentity.unseal(stored.sealed(), sealContext(stored.id()))) || !take(id, request.number(), stored.expires()))
        {
            throw new SocialboxException(StandardError.TRANSFER_INVALID, ERROR_INVALID);
        }

        TransferTargetInterface target = TARGETS.get(stored.target());
        SessionRow session = SessionManager.getSession(stored.sessionUuid());
        if(target == null || session == null || SessionManager.isExpired(session))
        {
            throw new SocialboxException(StandardError.TRANSFER_INVALID, ERROR_INVALID);
        }

        if(EnvelopeProcessor.isStandingDue(session))
        {
            try
            {
                EnvelopeProcessor.refreshStanding(session);
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                throw new SocialboxException(StandardError.TRANSFER_INVALID, ERROR_INVALID);
            }
        }

        if(!target.hasAccess(stored, session))
        {
            throw new SocialboxException(StandardError.TRANSFER_INVALID, ERROR_INVALID);
        }

        return new Resolved(stored, target, session);
    }

    /**
     * Takes the number of a request, which counts once for its ticket.
     *
     * @param id The ticket's identifier.
     * @param number The number.
     * @param expires When the ticket expires.
     * @return False if it was taken before or is too old to tell.
     */
    private static boolean take(String id, long number, long expires)
    {
        synchronized(GUARDS[(id.hashCode() & 0x7fffffff) % GUARDS.length])
        {
            int size = ProtocolConstant.REPLAY_WINDOW.getInt();
            Numbers taken = NUMBERS.get(id, ENTRY);
            ReplayWindow window = taken == null ? new ReplayWindow(0, size) : new ReplayWindow(taken.highest(), taken.seen(), size);
            if(!window.accept(number))
            {
                return false;
            }

            NUMBERS.put(id, ENTRY, new Numbers(window.getHighest(), window.seen()), expires);
            return true;
        }
    }

    private static byte[] sealContext(byte[] id)
    {
        return LpWriter.label(DomainLabel.TICKET_ID).lp(id).toByteArray();
    }

    /**
     * Revokes every ticket of a resource, such as a deleted file.
     *
     * @param target The target's name.
     * @param resource The resource.
     */
    public static void revoke(String target, String resource)
    {
        String owner = target + "|" + resource;
        for(String id : BY_RESOURCE.list(owner).keySet())
        {
            TransientStore.atomically(() ->
            {
                TICKETS.remove(target, id);
                BY_RESOURCE.remove(owner, id);
                NUMBERS.remove(id, ENTRY);
            });
        }
    }

    /**
     * Takes a slot for one running data request of a network address. The slot is released by closing the permit.
     *
     * @param remote The client's network address, may be null.
     * @return The permit.
     * @throws SocialboxException With RATE_LIMITED if the address runs too many.
     */
    public static Permit acquireAddress(InetAddress remote)
    {
        FilesConfiguration configuration = Configuration.getFilesConfiguration();
        String network = RateLimiter.networkKey(remote);
        String domain = PeerAttestations.domainKey();
        if(domain == null)
        {
            return acquire("address:" + (network == null ? remote == null ? "unknown" : remote.getHostAddress() : network), configuration.maxTransfersPerAddress());
        }

        Permit shared = acquire("address:" + domain, (int) Math.min(Integer.MAX_VALUE, (long) configuration.maxTransfersPerAddress() * PeerAttestations.peerScale()));
        try
        {
            Permit own = acquire("address:" + network, configuration.maxTransfersPerAddress());
            return own.with(shared);
        }
        catch(RuntimeException e)
        {
            shared.close();
            throw e;
        }
    }

    /**
     * Takes a slot for one running data request of an identity (a local account or a remote peer).
     *
     * @param session The ticket's session.
     * @return The permit.
     * @throws SocialboxException With RATE_LIMITED if the identity runs too many.
     */
    public static Permit acquireIdentity(SessionRow session)
    {
        String identity = session.getAddress() == null ? "session:" + session.getUuid() : "identity:" + session.getAddress();
        return acquire(identity, Configuration.getLimitsConfiguration().getInt(ServerProperty.MAX_TRANSFERS));
    }

    /**
     * Takes a slot of a counter.
     *
     * @param key The counter.
     * @param maximum The most slots.
     * @return The permit.
     */
    private static Permit acquire(String key, int maximum)
    {
        boolean[] taken = {false};
        RUNNING.compute(key, (k, running) ->
        {
            if(running != null && running.get() >= maximum)
            {
                return running;
            }

            AtomicInteger counter = running == null ? new AtomicInteger() : running;
            counter.incrementAndGet();
            taken[0] = true;
            return counter;
        });

        if(!taken[0])
        {
            throw new SocialboxException(StandardError.RATE_LIMITED, ERROR_BUSY, Map.of(SocialboxException.RETRY_AFTER, 1));
        }

        return () -> release(key);
    }

    /**
     * Releases a slot and forgets idle counters.
     *
     * @param key The counter.
     */
    private static void release(String key)
    {
        RUNNING.computeIfPresent(key, (k, running) -> running.decrementAndGet() <= 0 ? null : running);
    }

    /**
     * A ticket that resolved, with what it points at.
     *
     * @param ticket The stored ticket.
     * @param target The target.
     * @param session The session.
     */
    public record Resolved(TransferTicket ticket, TransferTargetInterface target, SessionRow session)
    {
        /**
         * Returns the session's identifier.
         *
         * @return The identifier.
         */
        public UUID sessionUuid()
        {
            return this.session.getUuid();
        }
    }

    @FunctionalInterface
    public interface Permit extends AutoCloseable
    {
        @Override
        void close();

        /**
         * Returns a permit that releases this one and another.
         *
         * @param other The other permit.
         * @return The combined permit.
         */
        default Permit with(Permit other)
        {
            return () ->
            {
                try
                {
                    this.close();
                }
                finally
                {
                    other.close();
                }
            };
        }
    }
}
