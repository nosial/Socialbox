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

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.HostKeyFile;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.configuration.TransportConfiguration;
import net.nosial.socialbox.server.enums.CliCommand;
import net.nosial.socialbox.server.objects.CliArguments;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Console;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Program
{
    private static final Logger log = LoggerFactory.getLogger(Program.class);
    private static final int HEALTH_TIMEOUT = 3_000;

    /**
     * Runs a command.
     *
     * @param args The arguments; the first is the command (defaults to serve).
     * @throws Exception If the command fails.
     */
    public static void main(String[] args) throws Exception
    {
        CliCommand command = args.length == 0 ? CliCommand.SERVE : CliCommand.fromCommand(args[0]);
        if(command == null)
        {
            System.err.println("Unknown command: " + args[0]);
            printHelp();
            System.exit(1);
            return;
        }

        List<String> arguments = List.of(args).subList(Math.min(1, args.length), args.length);
        try
        {
            if(command.getArguments().isEmpty() && !arguments.isEmpty())
            {
                throw new IllegalArgumentException(command.getCommand() + " takes no arguments");
            }

            switch(command)
            {
                case SERVE -> serve();
                case GENERATE_HOST_KEY -> generateHostKey(arguments);
                case EXPORT_AUTHKEY -> exportAuthKey(arguments);
                case DNS_RECORD -> printDnsRecord();
                case INITIALIZE -> initializeDatabase(arguments);
                case HEALTH -> checkHealth();
                case TRUST_HOST_KEYS -> trustHostKeys(arguments);
                case HELP -> printHelp();
            }
        }
        catch(IllegalArgumentException e)
        {
            if(command == CliCommand.SERVE)
            {
                throw e;
            }

            System.err.println(e.getMessage());
            System.err.println("Usage: socialbox-server " + command.getCommand() + " " + command.getArguments());
            System.exit(1);
        }
        catch(IllegalStateException e)
        {
            // A configuration that is missing or wrong, which the message names
            if(command == CliCommand.SERVE)
            {
                throw e;
            }

            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    /**
     * Runs the server until the process is stopped.
     *
     * @throws InterruptedException If interrupted.
     */
    private static void serve() throws InterruptedException
    {
        // Background work nobody waits for would otherwise fail on stderr only, outside the log
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> log.error("Uncaught failure in {}", thread, e));
        SocialboxServer server;
        try
        {
            Cryptography.selfTest();
            Configuration.initialize();
            server = new SocialboxServer();
            Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "socialbox-shutdown"));
            server.start();
        }
        catch(Exception | LinkageError e)
        {
            // Netty's threads would keep a process alive that serves nobody
            log.error("The server could not start", e);
            System.exit(1);
            return;
        }

        server.awaitTermination();
    }

    /**
     * Generates what a fresh server needs, without any configuration or database.
     *
     * @param arguments The command's arguments.
     * @throws IllegalArgumentException If they are not valid.
     */
    private static void generateHostKey(List<String> arguments)
    {
        CliArguments options = CliArguments.parse(arguments, "server's domain", Set.of("--authkey", "--host"), Set.of("--password", "--tls"));
        String domain = options.value().toLowerCase(Locale.ROOT);
        if(!Validate.domain(domain))
        {
            throw new IllegalArgumentException(options.value() + " is not a valid domain");
        }

        if(options.flags().contains("--password") && !options.options().containsKey("--authkey"))
        {
            throw new IllegalArgumentException("--password locks the file of --authkey, which is missing");
        }

        SigningKeyPair keyPair = SigningKeyPair.generate();
        DnsRecord record = dnsRecord(options.options().getOrDefault("--host", domain), options.flags().contains("--tls"), keyPair);
        String authKey = options.options().get("--authkey");
        if(authKey != null)
        {
            saveAuthKey(HostKeyFile.of(domain, keyPair), Path.of(authKey), options.flags().contains("--password"));
        }

        System.out.println("# The server's configuration. The private key is its identity, so keep it secret and backed up");
        System.out.println("instance:");
        System.out.println("  domain: \"" + domain + "\"");
        if(options.options().containsKey("--host"))
        {
            System.out.println("transport:");
            System.out.println("  public_host: \"" + record.host() + "\"");
            System.out.println("  public_port: " + record.port());
        }

        System.out.println("cryptography:");
        System.out.println("  host_private_key: \"" + keyPair.toPrivateString() + "\"");
        System.out.println();
        System.out.println("# The DNS record to publish");
        printDnsRecord(domain, record);
        if(record.tls())
        {
            System.out.println();
            System.out.println("# The record says TLS, so also set transport.tls_certificate and transport.tls_private_key");
        }
    }

    /**
     * Builds the DNS record of a server that is not configured yet.
     *
     * @param endpoint Where it is reached, a host with an optional port.
     * @param tls Whether it serves TLS.
     * @param keyPair Its host key.
     * @return The record.
     * @throws IllegalArgumentException If the endpoint is not valid.
     */
    private static DnsRecord dnsRecord(String endpoint, boolean tls, SigningKeyPair keyPair)
    {
        int separator = endpoint.lastIndexOf(':');
        int port = tls ? Protocol.HTTPS_PORT : Protocol.HTTP_PORT;
        if(separator >= 0)
        {
            try
            {
                port = Integer.parseInt(endpoint.substring(separator + 1));
            }
            catch(NumberFormatException e)
            {
                throw new IllegalArgumentException(endpoint + " does not end in a valid port", e);
            }
        }

        return new DnsRecord(separator < 0 ? endpoint : endpoint.substring(0, separator), port, tls, CryptographyParameters.DEFAULT,
                List.of(HostKeyFingerprint.of(new HostKey(keyPair.publicKey(), 0))));
    }

    /**
     * Saves the configured server's key file.
     *
     * @param arguments The command's arguments.
     * @throws IllegalArgumentException If they are not valid.
     */
    private static void exportAuthKey(List<String> arguments)
    {
        CliArguments options = CliArguments.parse(arguments, "file to save", Set.of(), Set.of("--password"));
        Configuration.initialize();
        saveAuthKey(HostKeyFile.of(ServerIdentity.getDomain(), ServerIdentity.getHostKeyPair()), Path.of(options.value()), options.flags().contains("--password"));
    }

    /**
     * Saves a server's key file. An existing file is never replaced, since it may be the only copy of another key.
     *
     * @param key The key file.
     * @param path Where to save it.
     * @param locked Whether to ask for a password that locks it.
     * @throws IllegalArgumentException If the file exists or cannot be written, or no password was entered.
     */
    private static void saveAuthKey(HostKeyFile key, Path path, boolean locked)
    {
        if(Files.exists(path))
        {
            throw new IllegalArgumentException(path + " exists already");
        }

        String password = locked ? readPassword() : null;
        try
        {
            key.save(path, password);
        }
        catch(IOException e)
        {
            throw new IllegalArgumentException("Cannot write " + path + " (" + e + ")", e);
        }

        System.err.println("Saved " + path + ", which signs in as " + key.address() + ". Whoever has it controls the server, so keep it as safe as the private key.");
    }

    /**
     * Asks for a new password on the terminal, twice.
     *
     * @return The password.
     * @throws IllegalArgumentException If there is no terminal, or the entries are empty or differ.
     */
    private static String readPassword()
    {
        Console console = System.console();
        if(console == null || !console.isTerminal())
        {
            throw new IllegalArgumentException("--password asks for one on a terminal (with docker, run -it)");
        }

        char[] password = console.readPassword("Password for the key file: ");
        char[] repeated = console.readPassword("Repeat it: ");
        if(password == null || password.length == 0 || !Arrays.equals(password, repeated))
        {
            throw new IllegalArgumentException("The passwords are empty or differ");
        }

        return new String(password);
    }

    /**
     * Prints the DNS TXT record of the configured server.
     */
    private static void printDnsRecord()
    {
        Configuration.initialize();
        printDnsRecord(ServerIdentity.getDomain(), ServerIdentity.getDnsRecord());
    }

    /**
     * Prints a DNS TXT record.
     *
     * @param domain The domain that publishes it.
     * @param record The record.
     */
    private static void printDnsRecord(String domain, DnsRecord record)
    {
        System.out.println("Name:  _socialbox." + domain);
        System.out.println("Type:  TXT");
        System.out.println("Value: " + String.join(" ", record.toTxtStrings().stream().map(text -> "\"" + text + "\"").toList()));
    }

    /**
     * Creates the database tables.
     *
     * @param arguments {@code --reset} to drop what the database holds first.
     */
    private static void initializeDatabase(List<String> arguments)
    {
        if(!arguments.isEmpty() && !arguments.equals(List.of("--reset")))
        {
            throw new IllegalArgumentException("Unknown option: " + arguments.getFirst());
        }

        Configuration.initialize();
        DatabaseConnection.initializeTables(!arguments.isEmpty());
        DatabaseConnection.close();
    }

    /**
     * Exits with 0 if the server running on this machine answers, 1 otherwise.
     */
    private static void checkHealth()
    {
        Configuration.initialize();
        TransportConfiguration transport = Configuration.getTransportConfiguration();
        String host = Set.of("0.0.0.0", "::").contains(transport.bindAddress()) ? "127.0.0.1" : transport.bindAddress();
        try(Socket socket = new Socket())
        {
            socket.connect(new InetSocketAddress(host, transport.port()), HEALTH_TIMEOUT);
            // shortcut: with TLS, or without HTTP, only the port is checked, send a ping through TLS if a server ever hangs behind an open port
            if(!transport.isTlsEnabled() && transport.enabled().contains(TransportType.HTTP))
            {
                socket.setSoTimeout(HEALTH_TIMEOUT);
                socket.getOutputStream().write(("GET /ping HTTP/1.1\r\nHost: " + ServerIdentity.getDomain() + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                String status = new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII);
                if(!status.endsWith(" 200"))
                {
                    throw new IOException("the server answered " + status);
                }
            }
        }
        catch(IOException e)
        {
            System.err.println("Not healthy: " + e.getMessage());
            System.exit(1);
        }
    }

    /**
     * Shows the host keys another domain publishes and the ones this server knows for it. Given the published ones, it accepts
     * them in place of the known ones, which is the operator's decision once they know the domain's server started over.
     *
     * @param arguments The domain, then the fingerprints to accept.
     * @throws IllegalArgumentException If they are not valid or the domain publishes others.
     */
    private static void trustHostKeys(List<String> arguments)
    {
        if(arguments.isEmpty())
        {
            throw new IllegalArgumentException("Missing the domain");
        }

        String domain = arguments.getFirst().toLowerCase(Locale.ROOT);
        Configuration.initialize();
        DatabaseConnection.initializeTables(false);
        try
        {
            ServerResolver resolver = Federation.getResolver();
            if(arguments.size() == 1)
            {
                System.out.println("Known for " + domain + ":");
                resolver.getHostKeyStore().getPinnedKeys(domain).forEach(key -> System.out.println("  " + key));
                System.out.println("Published in its DNS record:");
                resolver.resolveRecord(domain).getActiveKeys(System.currentTimeMillis()).forEach(key -> System.out.println("  " + key));
                return;
            }

            resolver.acceptHostKeys(domain, arguments.stream().skip(1).map(HostKeyFingerprint::parse).toList());
            System.out.println("Accepted. A running server follows within " + Configuration.getCacheConfiguration().ttl() / 1000 + " seconds");
        }
        catch(SocialboxException | CryptographyException | VerificationException e)
        {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
        finally
        {
            DatabaseConnection.close();
        }
    }

    /**
     * Prints the usage.
     */
    private static void printHelp()
    {
        System.out.println("Usage: socialbox-server [command] [arguments]");
        for(CliCommand command : CliCommand.values())
        {
            System.out.printf("%n  %s%n      %s%n", (command.getCommand() + " " + command.getArguments()).stripTrailing(), command.getDescription());
        }

        System.out.println();
        System.out.println("The docker image takes the same commands. To prepare a server and keep its key file here:");
        System.out.println("  docker run --rm -u \"$(id -u)\" -v \"$PWD:/out\" <image> generate-host-key example.com --authkey /out/host.sbkey");
    }
}
