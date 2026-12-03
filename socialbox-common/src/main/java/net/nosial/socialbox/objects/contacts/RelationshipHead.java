package net.nosial.socialbox.objects.contacts;

/**
 * The head of a relationship list: its newest entry's position, hash and time. Devices keep the newest head they saw in
 * the sealed {@code core.relationships} collection, and refuse a list that does not reach it with that hash.
 *
 * @param seq The newest entry's position.
 * @param hash The newest entry's hash.
 * @param timestamp The newest entry's time (ms).
 */
public record RelationshipHead(long seq, byte[] hash, long timestamp)
{
}
