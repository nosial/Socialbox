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
