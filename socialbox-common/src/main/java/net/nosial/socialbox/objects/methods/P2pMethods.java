/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.p2p.IceServer;
import net.nosial.socialbox.objects.p2p.P2pCall;
import net.nosial.socialbox.objects.p2p.P2pDelivery;
import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.objects.spaces.SpaceProof;

import java.util.List;

public final class P2pMethods
{
    public static final int MAX_ENVELOPES = 16;

    /**
     * The parameters of {@code p2pSignal}.
     *
     * @param scope The call's scope, {@code direct:<chat_uuid>} or a space's address.
     * @param envelopes The envelopes, 1 to {@value #MAX_ENVELOPES}.
     * @param proof The access proof of a private scope, null otherwise.
     */
    public record P2pSignal(@Param(value = "scope", maxLength = Validate.MAX_ADDRESS_LENGTH) String scope,
                            @Param(value = "envelopes", maxItems = MAX_ENVELOPES) List<P2pEnvelope> envelopes,
                            @Param(value = "proof", required = false) SpaceProof proof)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code p2pDeliverSignals}.
     *
     * @param deliveries The direct chats' envelopes, for local accounts.
     */
    public record P2pDeliverSignals(@Param(value = "deliveries", maxItems = P2pDelivery.MAX_PER_CALL) List<P2pDelivery> deliveries)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code p2pGetCall}.
     *
     * @param scope The scope, a space's address.
     * @param proof The access proof of a private scope, null otherwise.
     */
    public record P2pGetCall(@Param(value = "scope", maxLength = Validate.MAX_ADDRESS_LENGTH) String scope,
                             @Param(value = "proof", required = false) SpaceProof proof)
            implements MethodParametersInterface<P2pCall>
    {
    }

    /**
     * The parameters of {@code p2pGetIceServers}, which takes none.
     */
    public record P2pGetIceServers() implements MethodParametersInterface<List<IceServer>>
    {
    }
}
