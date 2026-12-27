package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.server.enums.InvitationPolicy;

import java.util.Objects;

public final class RegistrationChoice
{
    private static final String REGISTRATION = "registration";
    private static final String INVITATIONS = "registration_invitations";

    /**
     * Applies the stored choice when the server starts.
     */
    public static void load()
    {
        String registration = DatabaseConnection.getMetadata(REGISTRATION);
        String invitations = DatabaseConnection.getMetadata(INVITATIONS);
        Configuration.overrideRegistration(registration == null ? null : Boolean.valueOf(registration), invitations == null ? null : InvitationPolicy.parse(invitations));
    }

    /**
     * Stores a choice and applies it at once.
     *
     * @param registration Whether anyone may register, null to follow the configuration.
     * @param invitations Who may create invitations, null to follow the configuration.
     * @return False if that was the choice already.
     */
    public static synchronized boolean set(Boolean registration, InvitationPolicy invitations)
    {
        boolean changed = store(REGISTRATION, registration == null ? null : registration.toString());
        changed |= store(INVITATIONS, invitations == null ? null : invitations.getName());
        if(changed)
        {
            DatabaseConnection.afterCommit(() ->
            {
                load();
                // The signed information says whether anyone may register, so others must not see the old one
                ServerIdentity.invalidate();
            });
        }

        return changed;
    }

    /**
     * Stores a metadata entry, or deletes it if the value is null.
     *
     * @param name The name of the metadata entry.
     * @param value The value of the metadata entry, or null to delete it.
     * @return True if the metadata was changed, false otherwise.
     */
    private static boolean store(String name, String value)
    {
        if(Objects.equals(DatabaseConnection.getMetadata(name), value))
        {
            return false;
        }

        if(value == null)
        {
            DatabaseConnection.update("DELETE FROM database_metadata WHERE name=?", name);
        }
        else
        {
            DatabaseConnection.setMetadata(name, value);
        }

        return true;
    }
}
