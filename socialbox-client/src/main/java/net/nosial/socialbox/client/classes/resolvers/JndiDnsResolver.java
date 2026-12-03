package net.nosial.socialbox.client.classes.resolvers;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.client.interfaces.DnsResolverInterface;

import javax.naming.Context;
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;

public final class JndiDnsResolver implements DnsResolverInterface
{
    private final String nameserver;

    /**
     * Creates a resolver.
     *
     * @param nameserver The nameserver as {@code host[:port]}, or null to use the system's nameservers.
     */
    public JndiDnsResolver(String nameserver)
    {
        this.nameserver = nameserver == null || nameserver.isBlank() ? null : nameserver.strip();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> resolveTxt(String name)
    {
        Hashtable<String, String> environment = new Hashtable<>();
        environment.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
        environment.put(Context.PROVIDER_URL, this.nameserver == null ? "dns:" : "dns://" + this.nameserver);
        environment.put("com.sun.jndi.dns.timeout.initial", "2000");
        environment.put("com.sun.jndi.dns.timeout.retries", "2");

        DirContext context = null;
        try
        {
            context = new InitialDirContext(environment);
            Attributes attributes = context.getAttributes(name, new String[]{"TXT"});
            Attribute txt = attributes.get("TXT");
            List<String> records = new ArrayList<>();
            if(txt == null)
            {
                return records;
            }

            NamingEnumeration<?> values = txt.getAll();
            while(values.hasMore())
            {
                records.add(String.valueOf(values.next()).replace("\"", ""));
            }

            return records;
        }
        catch(NameNotFoundException e)
        {
            return List.of();
        }
        catch(NamingException e)
        {
            throw new TransportException(StandardError.SERVER_UNAVAILABLE, String.format("DNS lookup of %s failed: %s", name, e.getMessage()), e);
        }
        finally
        {
            if(context != null)
            {
                try
                {
                    context.close();
                }
                catch(NamingException ignored)
                {
                    // Nothing to clean up
                }
            }
        }
    }
}
