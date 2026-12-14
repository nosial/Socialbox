package net.nosial.socialbox.classes.rpc;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RpcMethodsTest
{
    @Test
    public void testEveryMethodIsBound()
    {
        Set<String> places = new HashSet<>();
        for(StandardMethod method : StandardMethod.values())
        {
            RpcMethods.Entry entry = RpcMethods.entry(method);
            assertNotNull(entry, method.getName());
            assertEquals(RpcMethods.interfaceOf(method.getFunctionSet()), entry.interfaceId(), method.getName());
            assertEquals(method, RpcMethods.method(entry.interfaceId(), entry.ordinal()), method.getName());
            assertEquals(RpcMethods.parameterClass(method), entry.parameterType(), method.getName());
            assertTrue(places.add(entry.interfaceId() + "/" + entry.ordinal()), method.getName());
        }
    }

    @Test
    public void testInterfaceIds()
    {
        assertEquals(0xb5a0c0de00000001L, RpcMethods.interfaceOf(FunctionSet.CORE));
        assertEquals(0xb5a0c0de00000007L, RpcMethods.interfaceOf(FunctionSet.BOTS));
        assertEquals(0xb5a0c0de00000008L, RpcMethods.interfaceOf(FunctionSet.REPORTS));
        assertEquals(0, RpcMethods.entry(StandardMethod.REPORTS_CREATE).ordinal());
        assertEquals(0xb5a0c0de00000009L, RpcMethods.interfaceOf(FunctionSet.MANAGEMENT));
        assertEquals(17, RpcMethods.entry(StandardMethod.MANAGEMENT_LIST_LOG).ordinal());
        assertEquals(0xb5a0c0de0000000aL, RpcMethods.interfaceOf(FunctionSet.P2P));
        assertEquals(0, RpcMethods.entry(StandardMethod.P2P_SIGNAL).ordinal());
        assertEquals(3, RpcMethods.entry(StandardMethod.P2P_GET_ICE_SERVERS).ordinal());
        for(FunctionSet set : FunctionSet.values())
        {
            if(set != FunctionSet.UNKNOWN)
            {
                assertTrue(RpcMethods.interfaceOf(set) != RpcMethods.SESSION_INTERFACE && RpcMethods.interfaceOf(set) != RpcMethods.LISTENER_INTERFACE, set.getName());
            }
        }
        assertEquals(0, RpcMethods.entry(StandardMethod.PING).ordinal());
        assertEquals(0, RpcMethods.entry(StandardMethod.FILES_CREATE).ordinal());
    }
}
