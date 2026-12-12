package net.nosial.socialbox.server.enums;

public enum ContainerType
{
    /**
     * A board, public or private, named {@code !name@domain}.
     */
    BOARD,

    /**
     * A group chat, public or private, named {@code #name@domain}.
     */
    CHAT,

    /**
     * A direct chat on each participant's server, named by the chat's UUID.
     */
    DIRECT
}
