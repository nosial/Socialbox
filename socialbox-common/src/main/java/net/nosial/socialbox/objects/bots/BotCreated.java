package net.nosial.socialbox.objects.bots;

/**
 * What {@code botsCreate} returns, which is the new bot and the key file of its first session.
 *
 * @param bot The bot.
 * @param key Its first key file.
 */
public record BotCreated(BotInfo bot, BotKey key)
{
}
