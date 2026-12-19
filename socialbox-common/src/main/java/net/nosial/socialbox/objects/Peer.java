package net.nosial.socialbox.objects;

import net.nosial.socialbox.objects.bots.BotProfile;
import net.nosial.socialbox.enums.PeerFlag;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;


import java.util.List;

/**
 * A peer as {@code peersResolve} and {@code accountsGetSelf} return it.
 *
 * @param address The address.
 * @param accountKey The account key.
 * @param information The information fields the viewer may see.
 * @param flags The peer's flags.
 * @param registered When the account registered (ms).
 * @param bot The bot's profile, null for people.
 * @param picture The display picture, null if none.
 * @param movedTo Where the account moved, null unless it left this domain; its log, served by {@code accountsGetLog},
 *                ends in the move.
 */
public record Peer(PeerAddress address, TypedKey accountKey, List<InformationField> information, List<PeerFlag> flags, long registered, BotProfile bot, Picture picture, PeerAddress movedTo)
{
    /**
     * Creates the view of an account that lives here.
     */
    public Peer(PeerAddress address, TypedKey accountKey, List<InformationField> information, List<PeerFlag> flags, long registered, BotProfile bot, Picture picture)
    {
        this(address, accountKey, information, flags, registered, bot, picture, null);
    }
}
