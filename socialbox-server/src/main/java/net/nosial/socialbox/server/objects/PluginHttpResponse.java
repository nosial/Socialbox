package net.nosial.socialbox.server.objects;

import java.util.Map;

/**
 * A plugin's answer to an HTTP request.
 *
 * @param status The HTTP status.
 * @param contentType The content type.
 * @param body The body, may be empty.
 * @param headers Further response headers, such as {@code Cache-Control}, may be empty.
 */
public record PluginHttpResponse(int status, String contentType, byte[] body, Map<String, String> headers)
{
    public PluginHttpResponse
    {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    /**
     * Creates an answer without further headers.
     *
     * @param status The HTTP status.
     * @param contentType The content type.
     * @param body The body, may be empty.
     */
    public PluginHttpResponse(int status, String contentType, byte[] body)
    {
        this(status, contentType, body, null);
    }
}
