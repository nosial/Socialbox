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

package net.nosial.socialbox.objects.server;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.Picture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A server's signed information, in three groups.
 * @param domain The domain.
 * @param protocol The protocol version, {@code major.minor}.
 * @param crypto The required algorithms.
 * @param keys The published host keys.
 * @param transports The offered transports.
 * @param capabilities The capabilities, the names of the function sets offered, sorted.
 * @param properties The properties by name, sorted: a {@code Long} or a {@code Boolean} each.
 * @param picture The server's display picture, null if none.
 * @param issued When the information was signed, in milliseconds.
 * @param hostKey The host key that signed.
 * @param signature The signature.
 * @param endorsements Endorsements of the published keys by earlier host keys.
 */
public record ServerInfo(String domain, String protocol, CryptographyParameters crypto, List<HostKey> keys, List<TransportType> transports,
                         List<String> capabilities, Map<String, Object> properties, Picture picture, long issued, TypedKey hostKey, byte[] signature,
                         List<HostKeyEndorsement> endorsements) implements SignedInterface
{
    /**
     * Normalizes the collections.
     */
    public ServerInfo
    {
        endorsements = endorsements == null ? List.of() : List.copyOf(endorsements);
        properties = properties == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(properties));
        capabilities = capabilities == null ? List.of() : List.copyOf(new TreeSet<>(capabilities));
        transports = transports == null ? List.of() : List.copyOf(transports);
    }

    /**
     * Creates and signs server information.
     *
     * @param domain The domain.
     * @param crypto The required algorithms.
     * @param keys The published host keys.
     * @param transports The offered transports.
     * @param capabilities The function sets the server runs; the core is left out.
     * @param properties The advertised properties by name ({@link ServerProperty#toAdvertised(long)}).
     * @param picture The server's display picture, null if none.
     * @param hostKeyPair The host key pair to sign with.
     * @param endorsements The endorsements of the published keys by previous host keys.
     * @return The signed information.
     */
    public static ServerInfo create(String domain, CryptographyParameters crypto, List<HostKey> keys, List<TransportType> transports,
                                    List<FunctionSet> capabilities, Map<String, Object> properties, Picture picture, SigningKeyPair hostKeyPair,
                                    List<HostKeyEndorsement> endorsements)
    {
        List<String> flags = new ArrayList<>();
        for(FunctionSet set : capabilities)
        {
            if(set != FunctionSet.CORE && set != FunctionSet.UNKNOWN)
            {
                flags.add(set.getName());
            }
        }

        long issued = System.currentTimeMillis();
        ServerInfo unsigned = new ServerInfo(domain, Protocol.VERSION, crypto, keys, transports, flags, properties, picture, issued,
                hostKeyPair.publicKey(), new byte[0], endorsements);
        return new ServerInfo(domain, Protocol.VERSION, crypto, keys, transports, flags, properties, picture, issued, hostKeyPair.publicKey(),
                hostKeyPair.sign(unsigned.tbs()), endorsements);
    }

    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.SERVER_INFORMATION).str(this.domain).str(this.protocol);
        this.crypto.writeTo(writer);
        writer.integer(this.keys.size());
        for(HostKey key : this.keys)
        {
            writer.key(key.key()).integer(key.expires());
        }

        writer.integer(this.transports.size());
        for(TransportType transport : this.transports)
        {
            writer.str(transport.getName());
        }

        writer.integer(this.capabilities.size());
        for(String capability : this.capabilities)
        {
            writer.str(capability);
        }

        writer.integer(this.properties.size());
        for(Map.Entry<String, Object> property : this.properties.entrySet())
        {
            writer.str(property.getKey());
            if(property.getValue() instanceof Boolean value)
            {
                writer.str("bool").bool(value);
            }
            else
            {
                writer.str("int").integer(property.getValue() instanceof Number number ? number.longValue() : 0);
            }
        }

        Picture.writeOptional(writer, this.picture);
        return writer.integer(this.issued).key(this.hostKey).toByteArray();
    }

    /**
     * Returns a numeric property, or its default when the server does not advertise it. The value is clamped to the
     * property's protocol bounds, so a server advertising something outside them cannot push a client past them.
     *
     * @param property The property.
     * @return The value.
     */
    public long getProperty(ServerProperty property)
    {
        Object value = this.properties.get(property.getName());
        if(value instanceof Boolean bool)
        {
            return bool ? 1 : 0;
        }

        return value instanceof Number number ? property.clamp(number.longValue()) : property.getDefault();
    }

    /**
     * Returns a boolean property, or its default when the server does not advertise it.
     *
     * @param property The property.
     * @return The value.
     */
    public boolean getFlag(ServerProperty property)
    {
        return this.getProperty(property) != 0;
    }

    /**
     * Returns whether every known property has the right type and lies within its bounds; unknown names are ignored.
     *
     * @return True if the properties are acceptable.
     */
    public boolean hasPropertiesWithinBounds()
    {
        for(ServerProperty property : ServerProperty.values())
        {
            Object value = this.properties.get(property.getName());
            if(value == null)
            {
                continue;
            }

            if(property.isBoolean() ? !(value instanceof Boolean) : !(value instanceof Number number && property.isWithinBounds(number.longValue())))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns whether the server runs a function set. The core is always run.
     *
     * @param set The function set.
     * @return True if it is offered.
     */
    public boolean supports(FunctionSet set)
    {
        return set == FunctionSet.CORE || this.capabilities.contains(set.getName());
    }

    @Override
    public TypedKey signer()
    {
        return this.hostKey;
    }
}
