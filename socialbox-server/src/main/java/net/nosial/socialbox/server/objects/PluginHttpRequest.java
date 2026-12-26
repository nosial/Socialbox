package net.nosial.socialbox.server.objects;

import java.net.InetAddress;
import java.util.Map;

/**
 * An HTTP request to a plugin's own path.
 *
 * @param method The HTTP method, GET or POST.
 * @param path The path after {@code /plugins/<plugin name>} or the root the plugin claimed, starting with a slash.
 * @param query The query string without the question mark, empty for none.
 * @param headers The request headers, names in lower case.
 * @param body The body, empty for none.
 * @param remote The client's address.
 */
public record PluginHttpRequest(String method, String path, String query, Map<String, String> headers, byte[] body, InetAddress remote)
{
}
