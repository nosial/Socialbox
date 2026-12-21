package net.nosial.socialbox.classes.rpc;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    public void testMethodsAreNumberedAsTheSchemasNumberThem() throws IOException
    {
        // Both ends of a Java connection share StandardMethod's order, so only the schemas tell when it is wrong
        Map<String, Integer> schema = new TreeMap<>();
        Matcher matcher = Pattern.compile("(?m)^\\s+(\\w+) @(\\d+) \\w+Methods\\.").matcher(Files.readString(Path.of("src/main/capnp/interfaces.capnp")));
        while(matcher.find())
        {
            schema.put(matcher.group(1), Integer.parseInt(matcher.group(2)));
        }

        Map<String, Integer> java = new TreeMap<>();
        for(StandardMethod method : StandardMethod.values())
        {
            java.put(method.getName(), RpcMethods.entry(method).ordinal());
        }

        assertEquals(schema, java);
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
