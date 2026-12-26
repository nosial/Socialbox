package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotInfo;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.bots.BotProfile;
import net.nosial.socialbox.objects.bots.BotRequirements;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;
import java.util.UUID;

/**
 * The parameter records of the {@code bots} function set's methods, mirroring {@code objects/methods/bots.capnp}.
 * Each record is named after its method, so method {@code fooBar} takes {@code BotsMethods.FooBar},
 * bound to the struct {@code FooBarParameters}.
 */
public final class BotsMethods
{
    private BotsMethods()
    {
    }

    /**
     * The parameters of {@code botsCreate}.
     */
    public record BotsCreate(@Param(value = "username", maxLength = Validate.MAX_USERNAME_LENGTH) String username,
                             @Param(value = "display_name", required = false, maxLength = 256) String displayName)
            implements MethodParametersInterface<BotCreated>
    {
    }

    /**
     * The parameters of {@code botsDelete}.
     */
    public record BotsDelete(@Param("bot") PeerAddress bot) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code botsGet}.
     */
    public record BotsGet(@Param("bot") PeerAddress bot) implements MethodParametersInterface<BotInfo>
    {
    }

    /**
     * The parameters of {@code botsIssueKey}.
     */
    public record BotsIssueKey(@Param("bot") PeerAddress bot) implements MethodParametersInterface<BotKey>
    {
    }

    /**
     * The parameters of {@code botsList}.
     */
    public record BotsList(@Param(value = "page", required = false) Integer page)
            implements MethodParametersInterface<List<BotInfo>>
    {
    }

    /**
     * The parameters of {@code botsPress}.
     */
    public record BotsPress(@Param("bot") PeerAddress bot,
                            @Param(value = "action", maxLength = Markup.MAX_ACTION) String action,
                            @Param("message_uuid") UUID messageUuid,
                            @Param(value = "chat_uuid", required = false) UUID chatUuid,
                            @Param(value = "space", required = false, maxLength = Validate.MAX_ADDRESS_LENGTH) String space,
                            @Param(value = "content_sha256", required = false) byte[] contentSha256)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code botsRevokeKey}.
     */
    public record BotsRevokeKey(@Param("bot") PeerAddress bot,
                                @Param("session_key") TypedKey sessionKey)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code botsSetCommands}.
     */
    public record BotsSetCommands(@Param("bot") PeerAddress bot,
                                  @Param(value = "commands", maxItems = 100) List<BotCommand> commands)
            implements MethodParametersInterface<BotProfile>
    {
    }

    /**
     * The parameters of {@code botsUpdate}.
     */
    public record BotsUpdate(@Param("bot") PeerAddress bot,
                             @Param(value = "features", maxItems = 64) List<BotFeature> features)
            implements MethodParametersInterface<BotInfo>
    {
    }

    /**
     * The parameters of {@code botsSetRequirements}.
     */
    public record BotsSetRequirements(@Param("bot") PeerAddress bot,
                                      @Param("requirements") BotRequirements requirements)
            implements MethodParametersInterface<BotProfile>
    {
    }

    /**
     * The parameters of {@code botsPutPicture}.
     */
    public record BotsPutPicture(@Param("image") byte[] image) implements MethodParametersInterface<Picture>
    {
    }
}
