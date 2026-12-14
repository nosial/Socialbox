package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code database} section (MariaDB).
 *
 * @param host The database host.
 * @param port The database port.
 * @param username The username.
 * @param password The password.
 * @param name The database name.
 * @param poolSize The connection pool size. Requests never wait for a row lock while holding a connection (they
 *                 queue on an in-process lock first), so the pool only has to cover statements actually running.
 * @param connectionTimeout How long a request waits for a free connection before it fails, in milliseconds. Kept
 *                          short so an overloaded database sheds load instead of stacking up requests.
 */
public record DatabaseConfiguration(String host, int port, String username, String password, String name, int poolSize, long connectionTimeout)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static DatabaseConfiguration load()
    {
        return new DatabaseConfiguration(Configuration.getString("database.host"), Configuration.getInt("database.port"),
                Configuration.getString("database.username"), Configuration.getString("database.password"),
                Configuration.getString("database.name"), Math.max(1, Configuration.getInt("database.pool_size")),
                Math.clamp(Configuration.getLong("database.connection_timeout"), 250, 60_000));
    }

    /**
     * Returns the JDBC URL.
     *
     * @return The JDBC URL.
     */
    public String getJdbcUrl()
    {
        return String.format("jdbc:mariadb://%s:%d/%s", this.host, this.port, this.name);
    }
}
