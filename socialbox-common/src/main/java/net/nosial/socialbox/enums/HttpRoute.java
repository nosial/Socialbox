package net.nosial.socialbox.enums;

public enum HttpRoute
{
    /**
     * Checks that the server is reachable; answers {@code OK}.
     */
    PING("GET", "/ping"),

    /**
     * Returns the signed server information as JSON.
     */
    INFO("GET", "/info"),

    /**
     * Takes a JSON ClientHello and answers a JSON ServerHello.
     */
    HANDSHAKE("POST", "/handshake"),

    /**
     * Takes a sealed FINISH or REQUEST envelope and answers the sealed RESPONSE envelope, or 204 if every request
     * was a notification.
     */
    RPC("POST", "/rpc"),

    /**
     * Downloads one chunk of a transfer named by the {@code Socialbox-Ticket} and {@code Socialbox-Chunk} headers,
     * streamed from storage; honours {@code Range}.
     */
    DATA_GET("GET", "/data"),

    /**
     * Uploads one chunk of a transfer named by the {@code Socialbox-Ticket} and {@code Socialbox-Chunk} headers; the
     * {@code Content-Length} must be the chunk's exact sealed size.
     */
    DATA_PUT("PUT", "/data"),

    /**
     * Proxies an HTTP GET request through the {@code /proxy} endpoint.
     */
    PROXY_GET("GET", "/proxy"),

    /**
     * Proxies an HTTP POST request through the {@code /proxy} endpoint.
     */
    PROXY_POST("POST", "/proxy"),

    /**
     * Proxies an HTTP PUT request through the {@code /proxy} endpoint.
     */
    PROXY_PUT("PUT", "/proxy");

    private final String method;
    private final String path;

    /**
     * Creates an HTTP route for the specified method and path.
     *
     * @param method The HTTP method.
     * @param path The route path.
     */
    HttpRoute(String method, String path)
    {
        this.method = method;
        this.path = path;
    }

    /**
     * Returns the HTTP method.
     *
     * @return The method.
     */
    public String getMethod()
    {
        return this.method;
    }

    /**
     * Returns the path.
     *
     * @return The path.
     */
    public String getPath()
    {
        return this.path;
    }

    /**
     * Returns the route of a request.
     *
     * @param method The HTTP method.
     * @param path The request path.
     * @return The route, or null if none matches.
     */
    public static HttpRoute match(String method, String path)
    {
        for(HttpRoute route : values())
        {
            if(route.method.equalsIgnoreCase(method) && route.path.equals(path))
            {
                return route;
            }
        }

        return null;
    }
}
