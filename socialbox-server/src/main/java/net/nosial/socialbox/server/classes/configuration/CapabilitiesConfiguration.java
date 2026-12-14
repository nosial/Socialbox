package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.classes.Configuration;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The {@code capabilities} section, which sets the function sets this server runs. The core is always on. A function
 * set that is off has its methods unknown to the dispatcher and is left out of the server information, so a server
 * can run only boards for users of other servers, or only files and the inbox for its own accounts.
 *
 * @param enabled The function sets this server runs, the core included.
 */
public record CapabilitiesConfiguration(Set<FunctionSet> enabled)
{
    /**
     * Loads the section. {@code capabilities.enabled} is a comma separated list of function set names
     * ({@code files}, {@code inbox}, {@code board}, {@code chat}), or {@code all}.
     *
     * @return The section.
     */
    public static CapabilitiesConfiguration load()
    {
        Set<FunctionSet> enabled = EnumSet.of(FunctionSet.CORE);
        String configured = Configuration.getString("capabilities.enabled").trim().toLowerCase(Locale.ROOT);
        for(FunctionSet set : FunctionSet.values())
        {
            if(set == FunctionSet.UNKNOWN)
            {
                continue;
            }

            if(configured.equals("all") || List.of(configured.split("\\s*,\\s*")).contains(set.getName()))
            {
                enabled.add(set);
            }
        }

        // The inbox carries attachments, boards host media and libraries, and chats their files. All of them store
        // their bytes as files
        if(enabled.contains(FunctionSet.INBOX) || enabled.contains(FunctionSet.BOARDS) || enabled.contains(FunctionSet.CHATS))
        {
            enabled.add(FunctionSet.FILES);
        }

        // Calls live in direct chats, group chats and boards, so p2p runs only beside one of them
        if(!enabled.contains(FunctionSet.CHATS) && !enabled.contains(FunctionSet.BOARDS))
        {
            enabled.remove(FunctionSet.P2P);
        }

        return new CapabilitiesConfiguration(Collections.unmodifiableSet(enabled));
    }

    /**
     * Returns whether a function set is on.
     *
     * @param set The function set.
     * @return True if this server runs it.
     */
    public boolean isEnabled(FunctionSet set)
    {
        return this.enabled.contains(set);
    }

    /**
     * Returns the function sets this server runs, in registry order.
     *
     * @return The function sets.
     */
    public List<FunctionSet> asList()
    {
        return List.copyOf(this.enabled);
    }

    /**
     * Returns the function sets this server lists in its signed server information. That is every one it runs but
     * management, which it advertises only to its administrators (sessionsListMethods).
     *
     * @return The function sets, in registry order.
     */
    public List<FunctionSet> advertised()
    {
        return this.enabled.stream().filter(set -> set != FunctionSet.MANAGEMENT).toList();
    }
}
