package net.nosial.socialbox.objects.bots;

import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A bot as its owner manages it (bots function set).
 *
 * @param address The bot.
 * @param enabled The features its owner enabled.
 * @param features The features it has, those both enabled and allowed by its server.
 * @param commands The commands it answers.
 * @param keys The signing keys of its active sessions (its key files).
 * @param created When it was created (ms).
 * @param requirements What it asks for.
 */
public record BotInfo(PeerAddress address, List<BotFeature> enabled, List<BotFeature> features, List<BotCommand> commands, List<TypedKey> keys, long created, BotRequirements requirements)
{
}
