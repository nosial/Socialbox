package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;
import java.util.UUID;

public interface SpaceEntryInterface extends SignedInterface
{
    SpaceAddressInterface space();

    long seq();

    byte[] prev();

    NamedEnumInterface type();

    PeerAddress actor();

    PeerAddress target();

    SpaceRole role();

    List<SpacePermission> permissions();

    SpaceSettingsInterface settings();
    
    UUID itemUuid();

    long until();

    long time();

    /**
     * Returns the bytes an entry's signature covers.
     *
     * @param label The space's entry label.
     * @param entry The entry.
     * @return The bytes.
     */
    static byte[] tbs(DomainLabel label, SpaceEntryInterface entry)
    {
        LpWriter writer = LpWriter.label(label)
                .str(entry.space())
                .integer(entry.seq())
                .lp(entry.prev())
                .str(entry.type())
                .str(entry.actor())
                .str(entry.target())
                .str(entry.role())
                .integer(entry.permissions().size());
        entry.permissions().forEach(writer::str);
        writer.bool(entry.settings() != null);
        if(entry.settings() != null)
        {
            entry.settings().writeTo(writer);
        }

        return writer.uuid(entry.itemUuid()).integer(entry.time()).integer(entry.until()).key(entry.signer()).toByteArray();
    }

    /**
     * Returns whether an entry has a sane shape.
     *
     * @param entry The entry.
     * @param unknown The type's unknown constant.
     * @return True if well formed.
     */
    static boolean isWellFormed(SpaceEntryInterface entry, NamedEnumInterface unknown)
    {
        String type = entry.type() == null ? null : ((Enum<?>) entry.type()).name();
        return entry.space() != null && entry.seq() >= 0 && type != null && entry.type() != unknown && entry.actor() != null &&
                !entry.actor().isHost() && (entry.seq() == 0) == (entry.prev().length == 0) && (entry.settings() == null || entry.settings().isValid()) &&
                (entry.itemUuid() == null || Uuids.isValid(entry.itemUuid())) && entry.until() >= 0 &&
                (entry.until() == 0 || type.equals("BAN") || type.equals("MUTE"));
    }
}
