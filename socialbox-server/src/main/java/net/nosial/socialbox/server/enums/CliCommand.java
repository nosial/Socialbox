package net.nosial.socialbox.server.enums;

public enum CliCommand
{
    /**
     * Runs the server (default).
     */
    SERVE("serve", "Run the server"),

    /**
     * Generates a host key pair for the configuration and DNS.
     */
    GENERATE_HOST_KEY("generate-host-key", "Generate a host key pair"),

    /**
     * Prints the DNS TXT record the domain must publish.
     */
    DNS_RECORD("dns-record", "Print the DNS TXT record to publish"),

    /**
     * Creates the database tables.
     */
    INIT_DATABASE("init-database", "Create the database tables"),

    /**
     * Prints the usage.
     */
    HELP("help", "Show this help");

    private final String command;
    private final String description;

    CliCommand(String command, String description)
    {
        this.command = command;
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
