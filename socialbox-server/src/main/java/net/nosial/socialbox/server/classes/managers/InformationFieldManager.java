package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.server.classes.DatabaseConnection;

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
        return DatabaseConnection.update("INSERT IGNORE INTO peer_information (account_uuid, name, value, privacy) VALUES (?, ?, ?, ?)", accountUuid.toString(), name, value, privacy) > 0;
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
        DatabaseConnection.update("UPDATE peer_information SET value=? WHERE account_uuid=? AND name=?", value, accountUuid.toString(), name);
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
        DatabaseConnection.update("UPDATE peer_information SET privacy=? WHERE account_uuid=? AND name=?", privacy, accountUuid.toString(), name);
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
        return DatabaseConnection.update("DELETE FROM peer_information WHERE account_uuid=? AND name=?", accountUuid.toString(), name) > 0;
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
        return DatabaseConnection.queryOne("SELECT * FROM peer_information WHERE account_uuid=? AND name=?", resultSet ->
                new InformationField(InformationFieldName.valueOf(resultSet.getString("name")), resultSet.getString("value"),
                        PrivacyState.valueOf(resultSet.getString("privacy"))), accountUuid.toString(), name);
    }

    /**
     * Returns every field of an account.
     *
     * @param accountUuid The account.
     * @return The fields.
     */
    public static List<InformationField> getFields(UUID accountUuid)
    {
        return DatabaseConnection.query("SELECT * FROM peer_information WHERE account_uuid=? ORDER BY name", resultSet ->
                new InformationField(InformationFieldName.valueOf(resultSet.getString("name")), resultSet.getString("value"),
                        PrivacyState.valueOf(resultSet.getString("privacy"))), accountUuid.toString());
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
