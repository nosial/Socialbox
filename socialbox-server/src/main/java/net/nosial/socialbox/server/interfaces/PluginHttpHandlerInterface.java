package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.server.objects.PluginHttpRequest;
import net.nosial.socialbox.server.objects.PluginHttpResponse;

@FunctionalInterface
public interface PluginHttpHandlerInterface
{
    /**
     * Answers a request.
     *
     * @param request The request; its path is the part after the plugin's prefix, starting with a slash.
     * @return The response, null for 404.
     */
    PluginHttpResponse handle(PluginHttpRequest request);
}
