package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.proxy.ProxyTicket;

public final class ProxyMethods
{
    private ProxyMethods()
    {
    }

    /**
     * The parameters of {@code proxyOpen}.
     */
    public record ProxyOpen(@Param(value = "domain", maxLength = Validate.MAX_DOMAIN_LENGTH) String domain,
                            @Param(value = "anonymous", required = false) Boolean anonymous)
            implements MethodParametersInterface<ProxyTicket>
    {
    }
}
