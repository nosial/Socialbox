package net.nosial.socialbox.objects.contacts;

/**
 * Whether an account can be found by anyone, and the key its home server checks its reach passes with, as the account's own sessions see them.
 *
 * @param key The reach key.
 * @param discoverable Whether anyone may resolve the account and write to it without a pass.
 */
public record ReachSettings(byte[] key, boolean discoverable)
{
}
