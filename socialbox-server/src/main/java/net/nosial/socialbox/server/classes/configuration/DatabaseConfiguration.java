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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.util.Set;

/**
 * The {@code database} section (MariaDB).
 *
 * @param host The database host.
 * @param port The database port.
 * @param username The username.
 * @param password The password.
 * @param name The database name.
 * @param tls Whether connections must be encrypted, with a certificate that is checked against the host.
 * @param tlsCertificate A PEM file with the certificate, or the authority, to trust. The system's authorities when empty.
 * @param poolSize The connection pool size. Requests never wait for a row lock while holding a connection (they
 *                 queue on an in-process lock first), so the pool only has to cover statements actually running.
 * @param connectionTimeout How long a request waits for a free connection before it fails, in milliseconds. Kept
 *                          short so an overloaded database sheds load instead of stacking up requests.
 */
public record DatabaseConfiguration(String host, int port, String username, String password, String name, boolean tls, String tlsCertificate,
                                    int poolSize, long connectionTimeout)
{
    /**
     * The password in the example configuration.
     */
    public static final String DEFAULT_PASSWORD = "socialbox";

    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static DatabaseConfiguration load()
    {
        return new DatabaseConfiguration(Configuration.getString("database.host"), Configuration.getInt("database.port", 1, 65_535),
                Configuration.getString("database.username"), Configuration.getString("database.password"),
                Configuration.getString("database.name"), Configuration.getBoolean("database.tls"),
                Configuration.getString("database.tls_certificate"), Configuration.getInt("database.pool_size", 1, Integer.MAX_VALUE),
                Configuration.getLong("database.connection_timeout", 250, 60_000));
    }

    /**
     * Returns whether a database on another machine is opened with the password everyone knows.
     *
     * @return True if so.
     */
    public boolean isDefaultPassword()
    {
        return this.password.equals(DEFAULT_PASSWORD) && !Set.of("127.0.0.1", "::1", "localhost").contains(this.host);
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
