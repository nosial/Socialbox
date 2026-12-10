package net.nosial.socialbox.enums;

public enum HttpRoute
{
    /**
     * Checks that the server is reachable; answers {@code OK}.
     */
    PING("GET", "/ping", null),

    /**
     * Returns the signed server information as JSON.
     */
    INFO("GET", "/info", null),

    /**
     * Takes a JSON ClientHello and answers a JSON ServerHello.
     */
    HANDSHAKE("POST", "/handshake", null),

    /**
     * Takes a sealed FINISH or MESSAGES envelope and answers a sealed MESSAGES envelope with the returns of its calls
     * and anything else waiting for the session, or 204 if nothing waits. With {@code Socialbox-Wait} it holds the
     * request until something waits or the time runs out, which is how HTTP receives pushes.
     */
    RPC("POST", "/", "rpc"),

    /**
     * Downloads one chunk of a transfer named by the {@code Socialbox-Ticket} and {@code Socialbox-Chunk} headers,
     * streamed from storage; honours {@code Range}.
     */
    DATA_GET("GET", "/", "data"),

    /**
     * Uploads one chunk of a transfer named by the {@code Socialbox-Ticket} and {@code Socialbox-Chunk} headers; the
     * {@code Content-Length} must be the chunk's exact sealed size.
     */
    DATA_PUT("PUT", "/", "data"),

    /**
     * Proxies an HTTP GET request.
     */
    PROXY_GET("GET", "/", "proxy"),

    /**
     * Proxies an HTTP POST request.
     */
    PROXY_POST("POST", "/", "proxy"),

    /**
     * Proxies an HTTP PUT request.
     */
    PROXY_PUT("PUT", "/", "proxy");

    private final String method;
    private final String path;
    private final String mode;

    HttpRoute(String method, String path, String mode)
    {
        this.method = method;
        this.path = path;
        this.mode = mode;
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
     * Returns the {@code Socialbox-Mode} the route is chosen by, or null for routes with a path of their own.
     *
     * @return The mode.
     */
    public String getMode()
    {
        return this.mode;
    }

    /**
     * Returns the route of a request.
     *
     * @param method The HTTP method.
     * @param path The path, without the query.
     * @param mode The {@code Socialbox-Mode} header, may be null.
     * @return The route, or null if none matches.
     */
    public static HttpRoute match(String method, String path, String mode)
    {
        for(HttpRoute route : values())
        {
            if(route.method.equalsIgnoreCase(method) && route.path.equals(path) && (route.mode == null || route.mode.equals(mode)))
            {
                return route;
            }
        }

        return null;
    }
}
