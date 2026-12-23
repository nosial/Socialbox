package net.nosial.socialbox.objects.sync;

/**
 * One link of an account's root chain: the root secret of the previous generation, sealed under a key derived from
 * this generation's root secret. Key boxes carry only the newest root secret, so they stay the same size however many
 * generations an account had; a session unwinds older secrets link by link and checks each against the account log.
 *
 * @param generation The generation whose secret seals the link (the link opens generation - 1).
 * @param sealed The sealed previous root secret.
 * @param heads The heads of the account's sync collections as the session that started the generation last verified them, sealed. Null
 *              for every generation but the newest.
 */
public record RootLink(long generation, byte[] sealed, byte[] heads)
{
}
