package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ProfileNotices;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public final class InformationFieldManager
{
    /**
     * Adds a field.
     *
     * @param accountUuid The account.
     * @param name The field name.
     * @param value The value.
     * @param privacy The privacy.
     * @return True if it was stored, false if the account already had the field.
     */
    public static boolean addField(UUID accountUuid, InformationFieldName name, String value, PrivacyState privacy)
    {
        return DatabaseConnection.inTransaction(() ->
        {
            boolean added = DatabaseConnection.update("INSERT IGNORE INTO peer_information (account_uuid, name, value, privacy) VALUES (?, ?, ?, ?)",
                    accountUuid.toString(), name, value, privacy) > 0;
            if(added)
            {
                ProfileNotices.changed(accountUuid, privacy);
            }

            return added;
        });
    }

    /**
     * Updates a field's value.
     *
     * @param accountUuid The account.
     * @param name The field name.
     * @param value The new value.
     */
    public static void updateValue(UUID accountUuid, InformationFieldName name, String value)
    {
        DatabaseConnection.transaction(() ->
        {
            InformationField field = lockField(accountUuid, name);
            if(field != null && !value.equals(field.value()))
            {
                DatabaseConnection.update("UPDATE peer_information SET value=? WHERE account_uuid=? AND name=?", value, accountUuid.toString(), name);
                ProfileNotices.changed(accountUuid, field.privacy());
            }
        });
    }

    /**
     * Updates a field's privacy.
     *
     * @param accountUuid The account.
     * @param name The field name.
     * @param privacy The new privacy.
     */
    public static void updatePrivacy(UUID accountUuid, InformationFieldName name, PrivacyState privacy)
    {
        DatabaseConnection.transaction(() ->
        {
            InformationField field = lockField(accountUuid, name);
            if(field != null && field.privacy() != privacy)
            {
                DatabaseConnection.update("UPDATE peer_information SET privacy=? WHERE account_uuid=? AND name=?", privacy, accountUuid.toString(), name);
                // Whoever saw it before or sees it now, and the states are ordered from the widest
                ProfileNotices.changed(accountUuid, field.privacy().compareTo(privacy) < 0 ? field.privacy() : privacy);
            }
        });
    }

    /**
     * Deletes a field.
     *
     * @param accountUuid The account.
     * @param name The field name.
     * @return True if a field was deleted.
     */
    public static boolean deleteField(UUID accountUuid, InformationFieldName name)
    {
        return DatabaseConnection.inTransaction(() ->
        {
            InformationField field = lockField(accountUuid, name);
            if(field == null)
            {
                return false;
            }

            DatabaseConnection.update("DELETE FROM peer_information WHERE account_uuid=? AND name=?", accountUuid.toString(), name);
            ProfileNotices.changed(accountUuid, field.privacy());
            return true;
        });
    }

    /**
     * Locks a field for update.
     *
     * @param accountUuid The account.
     * @param name The field name.
     * @return The field, or null if not set.
     */
    private static InformationField lockField(UUID accountUuid, InformationFieldName name)
    {
        return DatabaseConnection.queryOne("SELECT * FROM peer_information WHERE account_uuid=? AND name=? FOR UPDATE", InformationFieldManager::mapField, accountUuid.toString(), name);
    }

    /**
     * Maps a result set row to a field.
     *
     * @param resultSet The result set.
     * @return The field.
     * @throws SQLException If the result set could not be read.
     */
    private static InformationField mapField(ResultSet resultSet) throws SQLException
    {
        return new InformationField(InformationFieldName.valueOf(resultSet.getString("name")), resultSet.getString("value"),
                PrivacyState.valueOf(resultSet.getString("privacy")));
    }

    /**
     * Returns a field.
     *
     * @param accountUuid The account.
     * @param name The field name.
     * @return The field, or null if not set.
     */
    public static InformationField getField(UUID accountUuid, InformationFieldName name)
    {
        return DatabaseConnection.queryOne("SELECT * FROM peer_information WHERE account_uuid=? AND name=?", InformationFieldManager::mapField, accountUuid.toString(), name);
    }

    /**
     * Returns every field of an account.
     *
     * @param accountUuid The account.
     * @return The fields.
     */
    public static List<InformationField> getFields(UUID accountUuid)
    {
        return DatabaseConnection.query("SELECT * FROM peer_information WHERE account_uuid=? ORDER BY name", InformationFieldManager::mapField, accountUuid.toString());
    }

    /**
     * Returns whether a field is set.
     *
     * @param accountUuid The account.
     * @param name The field name.
     * @return True if set.
     */
    public static boolean fieldExists(UUID accountUuid, InformationFieldName name)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM peer_information WHERE account_uuid=? AND name=?", accountUuid.toString(), name) > 0;
    }
}
