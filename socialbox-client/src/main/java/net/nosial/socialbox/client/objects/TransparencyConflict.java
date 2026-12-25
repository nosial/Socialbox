package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.transparency.TransparencyHead;

/**
 * Two transparency heads a domain signed that cannot belong to one history, which proves that it showed different ones
 * Anyone who holds both can check it.
 *
 * @param held The head this account was shown.
 * @param other The head another server was shown.
 */
public record TransparencyConflict(TransparencyHead held, TransparencyHead other)
{
}
