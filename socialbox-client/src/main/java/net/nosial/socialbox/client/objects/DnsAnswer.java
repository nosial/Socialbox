package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.client.enums.DnsSecurity;

import java.util.List;

/**
 * The TXT records of a name and what DNSSEC says about them.
 *
 * @param records The records, each with its strings concatenated, empty if the name has none.
 * @param security Whether they are signed.
 */
public record DnsAnswer(List<String> records, DnsSecurity security)
{
}
