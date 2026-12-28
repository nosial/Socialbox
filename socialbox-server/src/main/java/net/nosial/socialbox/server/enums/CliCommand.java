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

package net.nosial.socialbox.server.enums;

public enum CliCommand
{
    /**
     * Runs the server (default).
     */
    SERVE("serve", "", "Run the server (default)"),

    /**
     * Generates everything a fresh server needs, which is its host key, the DNS record and the host's key file.
     */
    GENERATE_HOST_KEY("generate-host-key", "<domain> [--authkey <file>] [--password] [--host <host[:port]>] [--tls]",
            "Generate a server's private key, its DNS TXT record and the key file its operator signs in with"),

    /**
     * Writes the host's key file of the configured server.
     */
    EXPORT_AUTHKEY("export-authkey", "<file> [--password]", "Save the key file the configured server's operator signs in with"),

    /**
     * Prints the DNS TXT record the domain must publish.
     */
    DNS_RECORD("dns-record", "", "Print the DNS TXT record to publish"),

    /**
     * Shows or accepts the host keys of another domain whose server started over.
     */
    TRUST_HOST_KEYS("trust-host-keys", "<domain> [<fingerprint>...]",
            "Show the host keys another domain publishes and the ones known for it, or accept the published ones after its server started over"),

    /**
     * Creates the database tables.
     */
    INITIALIZE("initialize", "[--reset]", "Create the database tables, or with --reset drop everything the database holds first"),

    /**
     * Asks the server running beside it whether it answers.
     */
    HEALTH("health", "", "Check that the server running on this machine answers, for the image's health check"),

    /**
     * Prints the usage.
     */
    HELP("help", "", "Show this help");

    private final String command;
    private final String arguments;
    private final String description;

    CliCommand(String command, String arguments, String description)
    {
        this.command = command;
        this.arguments = arguments;
        this.description = description;
    }

    /**
     * Returns the command name.
     *
     * @return The command name.
     */
    public String getCommand()
    {
        return this.command;
    }

    /**
     * Returns the arguments the command takes, as its usage shows them.
     *
     * @return The arguments, empty if it takes none.
     */
    public String getArguments()
    {
        return this.arguments;
    }

    /**
     * Returns the command description.
     *
     * @return The description.
     */
    public String getDescription()
    {
        return this.description;
    }

    /**
     * Returns the command with the given name.
     *
     * @param command The command name.
     * @return The command, or null if unknown.
     */
    public static CliCommand fromCommand(String command)
    {
        for(CliCommand value : values())
        {
            if(value.command.equalsIgnoreCase(command))
            {
                return value;
            }
        }

        return null;
    }
}
