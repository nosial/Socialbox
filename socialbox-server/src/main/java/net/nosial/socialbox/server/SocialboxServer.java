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

package net.nosial.socialbox.server;

import net.nosial.socialbox.server.classes.RegistrationChoice;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.enums.InvitationPolicy;
import net.nosial.socialbox.server.classes.configuration.ManagementConfiguration;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.server.classes.Calls;
import net.nosial.socialbox.server.classes.ChatRosters;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.streams.AccountStream;
import net.nosial.socialbox.server.classes.streams.AlertStream;
import net.nosial.socialbox.server.classes.streams.BoardStream;
import net.nosial.socialbox.server.classes.streams.ChatStream;
import net.nosial.socialbox.server.classes.streams.DirectStream;
import net.nosial.socialbox.server.classes.streams.P2pStream;
import net.nosial.socialbox.server.classes.streams.ProfileStream;
import net.nosial.socialbox.server.classes.streams.InboxStream;
import net.nosial.socialbox.server.classes.streams.SyncStream;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.classes.BoardFileProvider;
import net.nosial.socialbox.server.classes.ChatDelivery;
import net.nosial.socialbox.server.classes.ChatFileProvider;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.HostPicture;
import net.nosial.socialbox.server.classes.OutboundGuard;
import net.nosial.socialbox.server.classes.PictureDecoder;
import net.nosial.socialbox.server.classes.InboxDelivery;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.server.classes.Maintenance;
import net.nosial.socialbox.server.classes.MoveDelivery;
import net.nosial.socialbox.server.classes.Notifier;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.WriteBehind;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.transport.NettyServer;
import net.nosial.socialbox.server.enums.ServerMethod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public final class SocialboxServer
{
    private static final Logger log = LoggerFactory.getLogger(SocialboxServer.class);
    public static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
    private final NettyServer nettyServer;

    /**
     * Creates the server from the loaded configuration.
     */
    public SocialboxServer()
    {
        this.nettyServer = new NettyServer(Configuration.getTransportConfiguration());
    }

    /**
     * Starts the server.
     *
     * @throws InterruptedException If interrupted while binding.
     */
    public void start() throws InterruptedException
    {
        long started = System.currentTimeMillis();
        Configuration.loadAll();
        log.info("Starting Socialbox for {} with {} methods", ServerIdentity.getDomain(), ServerMethod.values().length);
        OutboundGuard.enable();
        DatabaseConnection.initializeTables(false);
        TransientStore.open(Configuration.getStoreConfiguration());
        RegistrationChoice.load();
        Administrators.load();
        Plugins.load(Configuration.getPluginsConfiguration());
        PictureDecoder.checkAvailable();
        HostPicture.sync();
        ServerIdentity.getServerInfo();
        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.FILES))
        {
            DataTransfers.register(FileStorage.getInstance());
        }

        UpdateHub.register(new AccountStream());
        UpdateHub.register(new ProfileStream());
        UpdateHub.register(new SyncStream());
        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.INBOX))
        {
            UpdateHub.register(new InboxStream());
            UpdateHub.register(new AlertStream());
        }

        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.BOARDS))
        {
            FileManager.registerProvider(new BoardFileProvider());
            UpdateHub.register(new BoardStream());
        }

        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.CHATS))
        {
            FileManager.registerProvider(new ChatFileProvider());
            UpdateHub.register(new ChatStream());
            UpdateHub.register(new DirectStream());
        }

        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.P2P))
        {
            UpdateHub.register(new P2pStream());
            Calls.start();
        }

        AccountLogManager.completeReceipts();
        printBanner();
        this.nettyServer.start();
        Maintenance.start();
        Notifier.start();
        MoveDelivery.start();
        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.INBOX))
        {
            InboxDelivery.start();
        }

        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.CHATS))
        {
            ChatDelivery.start();
            ChatRosters.start();
        }

        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        log.info("Function sets: {} (registration {}, boards of other domains {}, chats of other domains {})",
                Configuration.getCapabilitiesConfiguration().asList().stream().map(FunctionSet::getName).collect(Collectors.joining(", ")),
                onOff(limits.getFlag(ServerProperty.REGISTRATION)), onOff(limits.getFlag(ServerProperty.BOARDS_REMOTE_CREATE)),
                onOff(limits.getFlag(ServerProperty.CHATS_REMOTE_CREATE)));
        warnUnmanaged();
        if(Configuration.getDatabaseConfiguration().isDefaultPassword())
        {
            log.warn("The database on {} is opened with the password of the example configuration. Set another one in database.password", Configuration.getDatabaseConfiguration().host());
        }

        log.info("Publish this DNS TXT record at {}{}: {}", Protocol.DNS_PREFIX, ServerIdentity.getDomain(), ServerIdentity.getDnsRecord());
        log.info("Started in {} ms", System.currentTimeMillis() - started);
    }

    /**
     * Prints the logo on stdout, as the bytes it has, since the console's encoding may not hold them.
     */
    private static void printBanner()
    {
        try(InputStream stream = SocialboxServer.class.getResourceAsStream("/nosial.txt"))
        {
            if(stream != null)
            {
                stream.transferTo(System.out);
                System.out.println();
            }
        }
        catch(IOException e)
        {
            log.debug("Could not print the logo", e);
        }
    }

    /**
     * Warns about settings that leave a server nobody can manage or, with registration off, nobody can join.
     */
    private static void warnUnmanaged()
    {
        ManagementConfiguration management = Configuration.getManagementConfiguration();
        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.MANAGEMENT) && Administrators.list().isEmpty())
        {
            log.warn("Nobody can manage this server over the protocol. Name an account in management.administrators or turn management.host_sign_in and management.host_management on");
        }

        InvitationPolicy invitations = Configuration.getRegistrationConfiguration().invitations();
        boolean administrators = invitations == InvitationPolicy.ADMINISTRATORS && !Administrators.addresses(ManagementPermission.INVITATIONS).isEmpty();
        if(Configuration.getRegistrationConfiguration().invited() && !management.hostSignIn() && invitations != InvitationPolicy.EVERYONE && !administrators)
        {
            log.warn("Registration is off and nobody can create invitations, because management.host_sign_in is off too. Set registration.invitations to administrators or everyone");
        }
    }

    /**
     * Names a switch for the startup banner.
     *
     * @param value Whether it is on.
     * @return {@code on} or {@code off}.
     */
    private static String onOff(boolean value)
    {
        return value ? "on" : "off";
    }

    /**
     * Blocks until the server stops.
     *
     * @throws InterruptedException If interrupted.
     */
    public void awaitTermination() throws InterruptedException
    {
        this.nettyServer.awaitTermination();
    }

    /**
     * Stops the server.
     */
    public void stop()
    {
        log.info("Stopping");
        this.nettyServer.stop();
        Maintenance.stop();
        InboxDelivery.stop();
        ChatDelivery.stop();
        MoveDelivery.stop();
        Notifier.stop();
        EXECUTOR.shutdown();
        boolean drained = false;
        try
        {
            drained = EXECUTOR.awaitTermination(30, TimeUnit.SECONDS);
            if(!drained)
            {
                log.warn("Requests still running after 30 seconds are interrupted");
                EXECUTOR.shutdownNow();
                drained = EXECUTOR.awaitTermination(5, TimeUnit.SECONDS);
            }
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }

        ChatRosters.stop();
        Federation.shutdown();
        Plugins.stop();

        WriteBehind.flush(10_000L);
        TransientStore.shutdown();
        if(drained)
        {
            SessionManager.persistAll();
        }
        else
        {
            log.warn("Keeping the stored sequence reservations: requests were still running at shutdown");
        }
        DatabaseConnection.close();
        log.info("Stopped");
    }
}
