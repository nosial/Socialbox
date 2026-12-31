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

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.server.classes.configuration.DatabaseConfiguration;
import net.nosial.socialbox.server.enums.DatabaseTable;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class DatabaseConnection
{
    private static final Logger log = LoggerFactory.getLogger(DatabaseConnection.class);
    public static final String SCHEMA_VERSION = "1";

    private static final ScopedValue<Connection> TRANSACTION = ScopedValue.newInstance();
    private static final ScopedValue<List<Runnable>> AFTER_COMMIT = ScopedValue.newInstance();
    private static final Pattern STATEMENT_END = Pattern.compile(";\\s*(?:\\r?\\n|$)");
    private static final long UNAVAILABLE_WARNING_INTERVAL = 10_000L;
    private static final AtomicLong UNAVAILABLE_WARNED = new AtomicLong();
    private static volatile HikariDataSource dataSource;

    /**
     * Returns a connection from the pool; close it after use.
     *
     * @return A connection.
     * @throws SocialboxException If no connection can be obtained.
     */
    public static Connection getConnection()
    {
        try
        {
            return getDataSource().getConnection();
        }
        catch(SQLTransientConnectionException e)
        {
            Refusals.busy();
            warnUnavailable(e);
            throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "The server is busy", Map.of(SocialboxException.RETRY_AFTER, 1L));
        }
        catch(SQLException e)
        {
            throw SocialboxException.internal("Failed to obtain a database connection", e);
        }
    }

    /**
     * Warns that no connection could be had, once per interval, since every request meets it while the database is down.
     *
     * @param e The SQL exception.
     */
    private static void warnUnavailable(SQLException e)
    {
        long now = System.currentTimeMillis();
        long warned = UNAVAILABLE_WARNED.get();
        if(now - warned >= UNAVAILABLE_WARNING_INTERVAL && UNAVAILABLE_WARNED.compareAndSet(warned, now))
        {
            log.warn("No database connection, requests are refused: {}", describe(e));
        }
    }

    /**
     * Executes an insert, update or delete statement.
     *
     * @param sql The statement with '?' placeholders. The one of a collection stands for all its values, as in {@code IN (?)}.
     * @param parameters The parameter values, bound as {@link #prepare} describes, so callers pass objects as they are.
     * @return The number of affected rows.
     * @throws SocialboxException If the statement fails.
     */
    public static int update(String sql, Object... parameters)
    {
        Connection transaction = TRANSACTION.isBound() ? TRANSACTION.get() : null;
        try(Connection connection = transaction == null ? getConnection() : null;
            PreparedStatement statement = prepare(transaction == null ? connection : transaction, sql, parameters))
        {
            return statement.executeUpdate();
        }
        catch(SQLException e)
        {
            throw refused("Database update failed: ", e);
        }
    }

    /**
     * Executes one insert, update or delete statement for many rows, sent to the database as one bulk command instead
     * of one round trip per row. Inside a transaction it joins it; outside, the rows commit together.
     *
     * @param sql The statement with '?' placeholders.
     * @param rows The parameter values of each row.
     * @throws SocialboxException If the statement fails.
     */
    public static void batch(String sql, List<Object[]> rows)
    {
        if(rows.isEmpty())
        {
            return;
        }

        if(rows.size() == 1)
        {
            update(sql, rows.getFirst());
            return;
        }

        if(!TRANSACTION.isBound())
        {
            transaction(() -> batch(sql, rows));
            return;
        }

        try(PreparedStatement statement = TRANSACTION.get().prepareStatement(sql))
        {
            for(Object[] row : rows)
            {
                bind(statement, row);
                statement.addBatch();
            }

            statement.executeBatch();
        }
        catch(SQLException e)
        {
            throw refused("Database batch failed: ", e);
        }
    }

    /**
     * Returns a SocialboxException for a refused statement, with INVALID_ARGUMENTS if it is a malformed UUID.
     *
     * @param message The message.
     * @param e The SQL exception.
     * @return The SocialboxException.
     */
    static SocialboxException refused(String message, SQLException e)
    {
        return String.valueOf(e.getMessage()).contains("Incorrect uuid value") ?
                new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A UUID is not valid") : SocialboxException.internal(message + e.getMessage(), e);
    }

    /**
     * Runs work in one transaction. Every statement the current thread executes inside it commits together, or none
     * does if the work throws. Nested calls join the outer transaction.
     *
     * @param work The work.
     * @throws SocialboxException If the transaction cannot be started or committed.
     */
    public static void transaction(Runnable work)
    {
        if(TRANSACTION.isBound())
        {
            work.run();
            return;
        }

        List<Runnable> afterCommit = new ArrayList<>(2);
        try(Connection connection = getConnection())
        {
            connection.setAutoCommit(false);
            try
            {
                ScopedValue.where(TRANSACTION, connection).where(AFTER_COMMIT, afterCommit).run(work);
                connection.commit();
            }
            catch(Throwable e)
            {
                // Any failure, errors included, rolls back before autocommit is restored (which would commit)
                try
                {
                    connection.rollback();
                }
                catch(SQLException rollbackError)
                {
                    e.addSuppressed(rollbackError);
                }

                throw e;
            }
            finally
            {
                connection.setAutoCommit(true);
            }
        }
        catch(SQLException e)
        {
            throw SocialboxException.internal("Database transaction failed: " + e.getMessage(), e);
        }

        for(Runnable hook : afterCommit)
        {
            try
            {
                hook.run();
            }
            catch(RuntimeException e)
            {
                log.error("An after-commit action failed", e);
            }
        }
    }

    /**
     * Runs work in one transaction and returns its result.
     *
     * @param work The work.
     * @param <T> The result type.
     * @return The result, may be null.
     * @see #transaction(Runnable)
     */
    public static <T> T inTransaction(Supplier<T> work)
    {
        List<T> result = new ArrayList<>(1);
        transaction(() -> result.add(work.get()));
        return result.getFirst();
    }

    /**
     * Runs an action once the current transaction committed (at once outside a transaction), never if it rolls back.
     * Readers that learn of a change from the action are therefore sure to see it.
     *
     * @param action The action.
     */
    public static void afterCommit(Runnable action)
    {
        List<Runnable> hooks = AFTER_COMMIT.isBound() ? AFTER_COMMIT.get() : null;
        if(hooks == null)
        {
            action.run();
        }
        else if(!hooks.contains(action))
        {
            hooks.add(action);
        }
    }

    /**
     * Runs work in one transaction that first locks an account's row, so checks and writes concerning the account
     * (e.g. "fewer than N sessions, then add one") cannot interleave with another request of the same account.
     *
     * @param accountUuid The account.
     * @param work The work, returning a result.
     * @param <T> The result type.
     * @return The result of the work.
     * @throws SocialboxException If the transaction fails.
     */
    public static <T> T withPeerLock(UUID accountUuid, Supplier<T> work)
    {
        return withRowLock(DatabaseTable.ACCOUNTS, "uuid", accountUuid.toString(), work);
    }

    /**
     * Runs work inside a transaction that holds a board's row lock, so changes of one board are serialized (its log
     * and change sequence move one writer at a time) while different boards proceed in parallel.
     *
     * @param board The board.
     * @param work The work.
     * @param <T> The result type.
     * @return The work's result, may be null.
     */
    public static <T> T withBoardLock(BoardAddress board, Supplier<T> work)
    {
        return withRowLock(DatabaseTable.BOARDS, "address", board.toString(), work);
    }

    /**
     * Runs work inside a transaction that holds the row lock of a row identified by a key in a table, so changes of
     * one space (a private space, a group chat) are serialized while different ones proceed in parallel.
     *
     * @param table The table.
     * @param key The key column ({@code address}); never user input.
     * @param value The row's key.
     * @param work The work.
     * @param <T> The result type.
     * @return The work's result, may be null.
     */
    public static <T> T withRowLock(DatabaseTable table, String key, String value, Supplier<T> work)
    {
        if(TRANSACTION.isBound())
        {
            // Already holding a connection, so take the row lock in that transaction (never wait on an in-process lock
            // while holding a connection, or waiters could hold the whole pool)
            return lockedWork(table, key, value, work);
        }

        // Waiters queue here, without a connection; the row lock below is then taken without contention from this
        // server, so a hot row (a busy chat) never ties up more than one pooled connection
        return Locks.withLock(table.getTableName() + ":" + value, () -> lockedWork(table, key, value, work));
    }

    private static <T> T lockedWork(DatabaseTable table, String key, String value, Supplier<T> work)
    {
        List<T> result = new ArrayList<>(1);
        transaction(() ->
        {
            query("SELECT " + key + " FROM " + table.getTableName() + " WHERE " + key + "=? FOR UPDATE", resultSet -> resultSet.getString(1), value);
            result.add(work.get());
        });
        return result.getFirst();
    }

    /**
     * Gives every collection among the parameters one placeholder per value, so a statement writes {@code IN (?)} and
     * takes the collection as one parameter. An empty collection keeps its one placeholder, which is bound to NULL and
     * matches nothing.
     *
     * @param sql The statement, whose only question marks are placeholders.
     * @param parameters The parameter values.
     * @return The statement to prepare.
     */
    static String expand(String sql, Object... parameters)
    {
        if(Arrays.stream(parameters).noneMatch(Collection.class::isInstance))
        {
            return sql;
        }

        StringBuilder expanded = new StringBuilder(sql.length() + 64);
        int parameter = 0;
        for(char character : sql.toCharArray())
        {
            if(character == '?' && parameters[parameter++] instanceof Collection<?> values)
            {
                expanded.append(String.join(", ", Collections.nCopies(Math.max(1, values.size()), "?")));
            }
            else
            {
                expanded.append(character);
            }
        }

        return expanded.toString();
    }

    /**
     * Returns the values to bind to a statement of {@link #expand}, with each collection replaced by its values.
     *
     * @param parameters The parameter values.
     * @return The values, one per placeholder.
     */
    static Object[] flatten(Object... parameters)
    {
        List<Object> values = new ArrayList<>(parameters.length);
        for(Object parameter : parameters)
        {
            if(!(parameter instanceof Collection<?> collection))
            {
                values.add(parameter);
            }
            else if(collection.isEmpty())
            {
                values.add(null);
            }
            else
            {
                values.addAll(collection);
            }
        }

        return values.toArray();
    }

    /**
     * How many keys one {@link #queryPages} statement reads.
     */
    static final int PAGES_PER_STATEMENT = 64;

    /**
     * Reads the page after each key's position in one statement per {@link #PAGES_PER_STATEMENT} keys, instead of one
     * statement per key. Each key keeps its own index range and limit, as {@code UNION ALL} of one
     * {@code (select WHERE key=? AND modseq>? ORDER BY modseq LIMIT ?)} per key. Rows come back grouped in no
     * particular order, so callers sort each key's rows by {@code modseq}.
     *
     * @param select The {@code SELECT ... FROM table} part, whose columns include the key.
     * @param key The key column.
     * @param afters Each key's position.
     * @param limit The most rows per key.
     * @param mapper Maps a row to a value.
     * @param <T> The value type.
     * @return The rows of every key.
     */
    public static <T> List<T> queryPages(String select, String key, Map<?, Long> afters, int limit, RowMapper<T> mapper)
    {
        List<T> rows = new ArrayList<>();
        List<Map.Entry<?, Long>> entries = new ArrayList<>(afters.entrySet());
        for(int from = 0; from < entries.size(); from += PAGES_PER_STATEMENT)
        {
            List<Map.Entry<?, Long>> chunk = entries.subList(from, Math.min(entries.size(), from + PAGES_PER_STATEMENT));
            List<Object> parameters = new ArrayList<>(chunk.size() * 3);
            chunk.forEach(entry -> Collections.addAll(parameters, entry.getKey(), entry.getValue(), limit));
            rows.addAll(query(pagesSql(select, key, chunk.size()), mapper, parameters.toArray()));
        }

        return rows;
    }

    /**
     * Prepares the {@code SELECT ... WHERE key=? AND modseq>? ORDER BY modseq LIMIT ?} statements for every key, joined
     * by {@code UNION ALL}, so one statement reads the page after each key's position instead of one statement per key.
     *
     * @param select The {@code SELECT ... FROM table} part, whose columns include the key.
     * @param key The key column.
     * @param count The number of keys, at least 1.
     * @return The statement.
     */
    static String pagesSql(String select, String key, int count)
    {
        return String.join(" UNION ALL ", Collections.nCopies(Math.max(1, count), "(" + select + " WHERE " + key + "=? AND modseq>? ORDER BY modseq LIMIT ?)"));
    }

    /**
     * Reads a UUID column.
     *
     * @param resultSet The row.
     * @param column The column.
     * @return The UUID, null if the column is null.
     * @throws SQLException If the column cannot be read.
     */
    public static UUID uuid(ResultSet resultSet, String column) throws SQLException
    {
        String value = resultSet.getString(column);
        return value == null ? null : UUID.fromString(value);
    }

    /**
     * Executes a query and maps every row.
     *
     * @param sql The query with '?' placeholders. The one of a collection stands for all its values, as in {@code IN (?)}.
     * @param mapper Maps a row to a value.
     * @param parameters The parameter values, bound as {@link #prepare} describes, so callers pass objects as they are.
     * @param <T> The value type.
     * @return The mapped rows.
     * @throws SocialboxException If the query fails.
     */
    public static <T> List<T> query(String sql, RowMapper<T> mapper, Object... parameters)
    {
        Connection transaction = TRANSACTION.isBound() ? TRANSACTION.get() : null;
        try(Connection connection = transaction == null ? getConnection() : null;
            PreparedStatement statement = prepare(transaction == null ? connection : transaction, sql, parameters);
            ResultSet resultSet = statement.executeQuery())
        {
            List<T> results = new ArrayList<>();
            while(resultSet.next())
            {
                results.add(mapper.map(resultSet));
            }

            return results;
        }
        catch(SQLException e)
        {
            throw SocialboxException.internal("Database query failed: " + e.getMessage(), e);
        }
    }

    /**
     * Executes a query and maps the first row.
     *
     * @param sql The query with '?' placeholders.
     * @param mapper Maps a row to a value.
     * @param parameters The parameter values.
     * @param <T> The value type.
     * @return The mapped row, or null if there is none.
     * @throws SocialboxException If the query fails.
     */
    public static <T> T queryOne(String sql, RowMapper<T> mapper, Object... parameters)
    {
        List<T> results = query(sql, mapper, parameters);
        return results.isEmpty() ? null : results.getFirst();
    }

    /**
     * Executes a query for one page of rows. One row more than the page is read, which tells whether more follow.
     *
     * @param sql The query with '?' placeholders, ending with its order and without a limit.
     * @param mapper Maps a row to a value.
     * @param page The page, from 1.
     * @param size The page size.
     * @param parameters The parameter values of the query.
     * @param <T> The value type.
     * @return The page.
     * @throws SocialboxException If the query fails.
     */
    public static <T> Page<T> queryPage(String sql, RowMapper<T> mapper, int page, int size, Object... parameters)
    {
        Object[] values = Arrays.copyOf(parameters, parameters.length + 2);
        values[parameters.length] = size + 1L;
        values[parameters.length + 1] = offset(page, size);
        return Page.of(query(sql + " LIMIT ? OFFSET ?", mapper, values), page, size);
    }

    /**
     * Returns how many rows come before a page.
     *
     * @param page The page, from 1.
     * @param size The page size.
     * @return The number of rows, which may be past what an int holds.
     */
    public static long offset(int page, int size)
    {
        return (page - 1L) * size;
    }

    /**
     * Executes a counting query.
     *
     * @param sql The query selecting one number.
     * @param parameters The parameter values.
     * @return The number.
     */
    public static long count(String sql, Object... parameters)
    {
        Long count = queryOne(sql, resultSet -> resultSet.getLong(1), parameters);
        return count == null ? 0 : count;
    }

    /**
     * Creates every missing table, retrying while the database starts up. A database of another schema version is refused and
     * left as it is, because there are no migrations.
     *
     * @param reset Whether to drop what the database holds first.
     * @throws SocialboxException If the tables cannot be created.
     * @throws IllegalStateException If the database is of another schema version or domain.
     */
    public static void initializeTables(boolean reset)
    {
        SQLException lastError = null;
        for(int attempt = 1; attempt <= 30; attempt++)
        {
            try(Connection connection = getDataSource().getConnection(); Statement statement = connection.createStatement())
            {
                requireOwnDomain(statement);
                if(reset)
                {
                    dropTables(statement);
                }

                requireOwnSchema(statement);
                for(DatabaseTable table : DatabaseTable.getOrderedTables())
                {
                    for(String sql : STATEMENT_END.split(readResource(table.getResourcePath())))
                    {
                        if(!sql.isBlank())
                        {
                            statement.execute(sql);
                        }
                    }
                }

                setMetadata("schema_version", SCHEMA_VERSION);
                setMetadata("domain", ServerIdentity.getDomain());
                log.info("Database tables are ready (schema {})", SCHEMA_VERSION);
                return;
            }
            catch(SQLException e)
            {
                lastError = e;
                log.warn("Database not ready (attempt {}): {}", attempt, describe(e));
                try
                {
                    Thread.sleep(2000);
                }
                catch(InterruptedException interrupted)
                {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        throw SocialboxException.internal("Failed to initialize the database tables", lastError);
    }

    /**
     * Refuses a database whose schema version is not this server's. A database without the metadata table is new.
     *
     * @param statement A statement on a connection to the database.
     * @throws SQLException If the database cannot be read.
     * @throws IllegalStateException If it is of another version.
     */
    private static void requireOwnSchema(Statement statement) throws SQLException
    {
        String version = null;
        try(ResultSet tables = statement.executeQuery("SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='database_metadata'"))
        {
            if(!tables.next())
            {
                return;
            }
        }

        try(ResultSet value = statement.executeQuery("SELECT value FROM database_metadata WHERE name='schema_version'"))
        {
            if(value.next())
            {
                version = value.getString(1);
            }
        }

        if(version != null && !SCHEMA_VERSION.equals(version))
        {
            throw new IllegalStateException("The database has schema " + version + " and this server needs " + SCHEMA_VERSION + ". Its data was left as it is. " +
                    "Go on with the server version that made it, or drop all of it with 'initialize --reset'");
        }
    }

    /**
     * Drops every table.
     *
     * @param statement A statement on a connection to the database.
     * @throws SQLException If the database cannot be changed.
     */
    private static void dropTables(Statement statement) throws SQLException
    {
        List<DatabaseTable> tables = new ArrayList<>(DatabaseTable.getOrderedTables());
        Collections.reverse(tables);
        statement.execute("SET FOREIGN_KEY_CHECKS=0");
        try
        {
            for(DatabaseTable table : tables)
            {
                statement.execute("DROP TABLE IF EXISTS `" + table.getTableName() + "`");
            }

            statement.execute("DROP SEQUENCE IF EXISTS space_ids");
        }
        finally
        {
            statement.execute("SET FOREIGN_KEY_CHECKS=1");
        }
    }

    /**
     * Refuses a database that belongs to another domain. A server's domain never changes, because every address, signature
     * and key derivation in the database names it.
     *
     * @param statement A statement on a connection to the database.
     * @throws SQLException If the database cannot be read.
     * @throws IllegalStateException If it belongs to another domain.
     */
    private static void requireOwnDomain(Statement statement) throws SQLException
    {
        try(ResultSet tables = statement.executeQuery("SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='database_metadata'"))
        {
            if(!tables.next())
            {
                return;
            }
        }

        try(ResultSet value = statement.executeQuery("SELECT value FROM database_metadata WHERE name='domain'"))
        {
            if(value.next() && !value.getString(1).equals(ServerIdentity.getDomain()))
            {
                throw new IllegalStateException("The database belongs to " + value.getString(1) + ". A server's domain cannot change, so " +
                        ServerIdentity.getDomain() + " needs an empty database and new keys");
            }
        }
    }

    /**
     * Returns a metadata value of the database.
     *
     * @param name The metadata key.
     * @return The value, or null if unset.
     * @throws SocialboxException If the database operation fails.
     */
    public static String getMetadata(String name)
    {
        return queryOne("SELECT value FROM database_metadata WHERE name=?", resultSet -> resultSet.getString("value"), name);
    }

    /**
     * Sets a metadata value of the database.
     *
     * @param name The metadata key.
     * @param value The value.
     * @throws SocialboxException If the database operation fails.
     */
    public static void setMetadata(String name, String value)
    {
        update("INSERT INTO database_metadata (name, value) VALUES (?, ?) ON DUPLICATE KEY UPDATE value=VALUES(value)", name, value);
    }

    /**
     * Closes the pool.
     */
    public static synchronized void close()
    {
        HikariDataSource current = dataSource;
        if(current != null)
        {
            dataSource = null;
            current.close();
        }
    }

    /**
     * Returns the data source, creating it on first use. Every query passes through here, so after the first call it
     * takes no lock.
     *
     * @return The data source.
     */
    private static HikariDataSource getDataSource()
    {
        HikariDataSource current = dataSource;
        if(current != null)
        {
            return current;
        }

        synchronized(DatabaseConnection.class)
        {
            if(dataSource == null)
            {
                DatabaseConfiguration configuration = Configuration.getDatabaseConfiguration();
                HikariConfig config = new HikariConfig();
                config.setJdbcUrl(configuration.getJdbcUrl());
                config.setUsername(configuration.username());
                config.setPassword(configuration.password());
                config.setMaximumPoolSize(configuration.poolSize());
                config.setMinimumIdle(Math.max(1, configuration.poolSize() / 4));
                config.setConnectionTimeout(configuration.connectionTimeout());
                config.setPoolName("socialbox");
                config.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
                config.addDataSourceProperty("useServerPrepStmts", "true");
                config.addDataSourceProperty("cachePrepStmts", "true");
                config.addDataSourceProperty("prepStmtCacheSize", "500");
                config.addDataSourceProperty("useBulkStmts", "true");
                if(configuration.tls())
                {
                    config.addDataSourceProperty("sslMode", "verify-full");
                    if(!configuration.tlsCertificate().isEmpty())
                    {
                        config.addDataSourceProperty("serverSslCert", configuration.tlsCertificate());
                    }
                }

                if(log.isDebugEnabled())
                {
                    config.setLeakDetectionThreshold(30_000);
                }

                config.setInitializationFailTimeout(-1);
                dataSource = new HikariDataSource(config);
            }

            return dataSource;
        }
    }

    /**
     * Describes an exception with its cause chain; the pool wraps connection failures in a generic timeout.
     *
     * @param throwable The exception.
     * @return The messages of the exception and its causes.
     */
    private static String describe(Throwable throwable)
    {
        StringBuilder description = new StringBuilder();
        for(Throwable cause = throwable; cause != null; cause = cause.getCause())
        {
            if(!description.isEmpty())
            {
                description.append(" <- ");
            }

            description.append(cause.getClass().getSimpleName()).append(": ").append(cause.getMessage());
        }

        return description.toString();
    }

    /**
     * Prepares a statement and binds its parameters. Enums are bound by name, other objects by their string form
     * unless JDBC supports them natively. Collections are bound value by value.
     *
     * @param connection The connection.
     * @param sql The statement.
     * @param parameters The parameter values.
     * @return The prepared statement.
     * @throws SQLException If preparing fails.
     */
    private static PreparedStatement prepare(Connection connection, String sql, Object... parameters) throws SQLException
    {
        PreparedStatement statement = connection.prepareStatement(expand(sql, parameters));
        bind(statement, flatten(parameters));
        return statement;
    }

    /**
     * Binds a statement's parameters, as {@link #prepare} describes.
     *
     * @param statement The statement.
     * @param parameters The parameter values.
     * @throws SQLException If binding fails.
     */
    private static void bind(PreparedStatement statement, Object... parameters) throws SQLException
    {
        for(int i = 0; i < parameters.length; i++)
        {
            Object value = parameters[i];
            switch(value)
            {
                case null -> statement.setObject(i + 1, null);
                case Enum<?> enumValue -> statement.setString(i + 1, enumValue.name());
                case String string -> statement.setString(i + 1, string);
                case Long number -> statement.setLong(i + 1, number);
                case Integer number -> statement.setInt(i + 1, number);
                case Boolean bool -> statement.setBoolean(i + 1, bool);
                case byte[] bytes -> statement.setBytes(i + 1, bytes);
                case Collection<?> ignored -> throw new IllegalArgumentException("A batch takes no collections");
                default -> statement.setString(i + 1, value.toString());
            }
        }
    }

    /**
     * Reads a SQL resource.
     *
     * @param path The resource path.
     * @return The SQL.
     */
    private static String readResource(String path)
    {
        try(InputStream stream = DatabaseConnection.class.getResourceAsStream(path))
        {
            if(stream == null)
            {
                throw new IllegalStateException("Missing database resource " + path);
            }

            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch(IOException e)
        {
            throw new IllegalStateException("Failed to read database resource " + path, e);
        }
    }

    @FunctionalInterface
    public interface RowMapper<T>
    {
        /**
         * Maps the current row.
         *
         * @param resultSet The result set positioned on the row.
         * @return The value.
         * @throws SQLException If reading fails.
         */
        T map(ResultSet resultSet) throws SQLException;
    }
}
