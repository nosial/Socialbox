package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.enums.ServerMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.objects.methods.ReportsMethods;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.server.classes.configuration.PluginsConfiguration;
import net.nosial.socialbox.server.interfaces.ChallengeProviderInterface;
import net.nosial.socialbox.server.interfaces.MethodHandlerInterface;
import net.nosial.socialbox.server.interfaces.PluginHttpHandlerInterface;
import net.nosial.socialbox.server.interfaces.PluginInterface;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PluginsTest
{
    private static final MethodHandlerInterface FIRST = (call, next) -> next.proceed();
    private static final MethodHandlerInterface SECOND = (call, next) -> next.proceed();
    private static final ChallengeProviderInterface PROVIDER = (session, flag) -> new Challenge(flag, null, null, false, null);

    @AfterEach
    public void unload()
    {
        Plugins.stop();
    }

    @Test
    public void testHandlersRunInConfiguredOrder()
    {
        PluginInterface a = plugin("a", registry -> registry.onMethod(StandardMethod.PING, FIRST));
        PluginInterface b = plugin("b", registry ->
        {
            registry.onMethod(StandardMethod.PING, SECOND);
            registry.onMethodUnchecked(StandardMethod.PING, FIRST);
        });

        Plugins.load(List.of(a, b), List.of("b", "a"));
        assertArrayEquals(new MethodHandlerInterface[]{SECOND, FIRST}, Plugins.getHandlers(StandardMethod.PING));
        assertArrayEquals(new MethodHandlerInterface[]{FIRST}, Plugins.getUncheckedHandlers(StandardMethod.PING));
        assertEquals(0, Plugins.getHandlers(StandardMethod.SERVER_GET_INFO).length);
    }

    @Test
    public void testDisabledPluginsNeverLoad()
    {
        List<String> loaded = new ArrayList<>();
        Plugins.load(List.of(plugin("on", registry -> loaded.add("on")), plugin("off", registry -> loaded.add("off"))), List.of("on"));
        assertEquals(List.of("on"), loaded);
    }

    @Test
    public void testEveryProblemIsReported()
    {
        List<PluginInterface> discovered = List.of(plugin("Bad-Name", registry -> { }), plugin("enabled", registry -> { }),
                plugin("twin", registry -> { }), plugin("twin", registry -> { }));
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> Plugins.load(discovered, List.of("missing", "twin", "missing")));
        String message = failure.getMessage();
        assertTrue(message.contains("invalid name 'Bad-Name'"), message);
        assertTrue(message.contains("invalid name 'enabled'"), message);
        assertTrue(message.contains("are both named twin"), message);
        assertTrue(message.contains("missing is enabled but not installed"), message);
        assertTrue(message.contains("missing is enabled twice"), message);
    }

    @Test
    public void testFailedLoadStopsStartupAndLoadsNothing()
    {
        List<String> stopped = new ArrayList<>();
        PluginInterface good = new TestPlugin("good", registry -> registry.onMethod(StandardMethod.PING, FIRST), () -> stopped.add("good"));
        PluginInterface bad = plugin("bad", registry ->
        {
            throw new IllegalStateException("broken");
        });

        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> Plugins.load(List.of(good, bad), List.of("good", "bad")));
        assertTrue(failure.getMessage().contains("bad failed to load"), failure.getMessage());
        assertEquals(List.of("good"), stopped);
        assertEquals(0, Plugins.getHandlers(StandardMethod.PING).length);
    }

    @Test
    public void testRegistryClosesAfterLoad()
    {
        PluginRegistry[] kept = new PluginRegistry[1];
        Plugins.load(List.of(plugin("late", registry -> kept[0] = registry)), List.of("late"));
        assertThrows(IllegalStateException.class, () -> kept[0].onMethod(StandardMethod.PING, FIRST));
        assertThrows(IllegalStateException.class, () -> kept[0].provideChallenge(SessionFlag.VER_EMAIL, PROVIDER));
        assertEquals(0, Plugins.getHandlers(StandardMethod.PING).length);
    }

    @Test
    public void testOneProviderPerChallenge()
    {
        PluginInterface a = plugin("a", registry -> registry.provideChallenge(SessionFlag.VER_EMAIL, PROVIDER));
        PluginInterface b = plugin("b", registry -> registry.provideChallenge(SessionFlag.VER_EMAIL, PROVIDER));
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> Plugins.load(List.of(a, b), List.of("a", "b")));
        assertTrue(failure.getMessage().contains("a and b both describe the challenge"), failure.getMessage());

        Plugins.load(List.of(a), List.of("a"));
        assertSame(PROVIDER, Plugins.getChallengeProvider(SessionFlag.VER_EMAIL));
        assertNull(Plugins.getChallengeProvider(SessionFlag.VER_SMS));
    }

    @Test
    public void testProvidedMethodsTurnTheirFunctionSetOn(@TempDir Path directory) throws IOException
    {
        try
        {
            Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
            assertNull(ServerMethod.of(StandardMethod.REPORTS_CREATE));
            assertFalse(Configuration.getCapabilitiesConfiguration().advertised().contains(FunctionSet.REPORTS));
            assertFalse(Configuration.getCapabilitiesConfiguration().asList().contains(FunctionSet.REPORTS));

            Plugins.load(List.of(plugin("reports", registry -> registry.provideMethod(new ProvidedReports()))), List.of("reports"));
            assertEquals(StandardMethod.REPORTS_CREATE, ServerMethod.of(StandardMethod.REPORTS_CREATE).getStandardMethod());
            assertTrue(ServerMethod.definitions().contains(ServerMethod.of(StandardMethod.REPORTS_CREATE)));
            assertTrue(Configuration.getCapabilitiesConfiguration().advertised().contains(FunctionSet.REPORTS));
            assertNull(ServerMethod.of(StandardMethod.MANAGEMENT_LIST_REPORTS));

            Path file = directory.resolve("socialbox.yml");
            Files.writeString(file, "capabilities:\n  enabled: \"inbox\"\n");
            Configuration.initialize(file);
            assertNull(ServerMethod.of(StandardMethod.REPORTS_CREATE));
            assertFalse(Configuration.getCapabilitiesConfiguration().advertised().contains(FunctionSet.REPORTS));
        }
        finally
        {
            Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
        }
    }

    @Test
    public void testAMethodIsProvidedOnceAndNeverTheServersOwn()
    {
        PluginInterface a = plugin("a", registry -> registry.provideMethod(new ProvidedReports()));
        PluginInterface b = plugin("b", registry ->
        {
            registry.provideMethod(new ProvidedReports());
            registry.provideMethod(new ProvidedPing());
        });
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> Plugins.load(List.of(a, b), List.of("a", "b")));
        assertTrue(failure.getMessage().contains("b provides reportsCreate, which is already provided"), failure.getMessage());
        assertTrue(failure.getMessage().contains("b provides ping, which the server implements itself"), failure.getMessage());
        assertNull(Plugins.getMethod(StandardMethod.REPORTS_CREATE));

        PluginInterface undeclared = plugin("c", registry -> registry.provideMethod(new Undeclared()));
        assertThrows(IllegalStateException.class, () -> Plugins.load(List.of(undeclared), List.of("c")));
    }

    @Test
    public void testRootPathsAreClaimedOnceAndNeverTheServersOwn()
    {
        PluginHttpHandlerInterface handler = request -> null;
        PluginInterface a = plugin("a", registry -> registry.onHttp("bot", handler));
        PluginInterface b = plugin("b", registry ->
        {
            for(String root : List.of("bot", "ping", "ws", "plugins", "", "a/b"))
            {
                registry.onHttp(root, handler);
            }
        });
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> Plugins.load(List.of(a, b), List.of("a", "b")));
        assertTrue(failure.getMessage().contains("b claims the HTTP path /bot, which is already claimed"), failure.getMessage());
        for(String root : List.of("ping", "ws", "plugins", "", "a/b"))
        {
            assertTrue(failure.getMessage().contains("b cannot claim the HTTP path /" + root + "\n") ||
                    failure.getMessage().endsWith("b cannot claim the HTTP path /" + root), failure.getMessage());
        }

        Plugins.load(List.of(a), List.of("a"));
        assertSame(handler, Plugins.getHttpRootHandler("bot"));
        assertNull(Plugins.getHttpHandler("a"));
    }

    @Test
    public void testSessionFlagsHandlersChangeFlags()
    {
        Plugins.load(List.of(plugin("steps", registry -> registry.onSessionFlags((hello, account, registering, flags) ->
        {
            if(registering)
            {
                flags.add(SessionFlag.VER_EMAIL);
                flags.remove(SessionFlag.SET_DISPLAY_NAME);
            }
        }))), List.of("steps"));

        Set<SessionFlag> registering = EnumSet.of(SessionFlag.SET_DISPLAY_NAME);
        Plugins.applySessionFlags(null, null, true, registering);
        assertEquals(EnumSet.of(SessionFlag.VER_EMAIL), registering);

        Set<SessionFlag> signingIn = EnumSet.of(SessionFlag.VER_PASSWORD);
        Plugins.applySessionFlags(null, null, false, signingIn);
        assertEquals(EnumSet.of(SessionFlag.VER_PASSWORD), signingIn);
    }

    @Test
    public void testStopRunsInReverseOrder()
    {
        List<String> stopped = new ArrayList<>();
        Plugins.load(List.of(new TestPlugin("a", registry -> { }, () -> stopped.add("a")), new TestPlugin("b", registry -> { }, () ->
        {
            stopped.add("b");
            throw new IllegalStateException("a failing stop does not stop the others");
        })), List.of("a", "b"));
        Plugins.stop();
        assertEquals(List.of("b", "a"), stopped);
    }

    @Test
    public void testDiscoveryFromJar(@TempDir Path directory) throws IOException
    {
        writeJar(directory.resolve("plugin.jar"), JarPlugin.class.getName());
        Files.writeString(directory.resolve("notes.txt"), "not a jar");

        List<String> problems = new ArrayList<>();
        List<PluginInterface> found = Plugins.discover(directory, problems);
        assertEquals(List.of(), problems);
        assertEquals(1, found.size());
        assertEquals("jar_plugin", found.getFirst().getName());

        Plugins.load(new PluginsConfiguration(directory, List.of("jar_plugin")));
        assertEquals(1, Plugins.getHandlers(StandardMethod.PING).length);
    }

    @Test
    public void testBrokenJarAndMissingDirectoryFail(@TempDir Path directory) throws IOException
    {
        writeJar(directory.resolve("broken.jar"), "net.nosial.socialbox.DoesNotExist");
        List<String> problems = new ArrayList<>();
        assertEquals(List.of(), Plugins.discover(directory, problems));
        assertEquals(1, problems.size(), problems.toString());

        assertThrows(IllegalStateException.class, () -> Plugins.load(new PluginsConfiguration(directory.resolve("missing"), List.of("x"))));

        Plugins.load(new PluginsConfiguration(directory.resolve("missing"), List.of()));
    }

    private static void writeJar(Path jar, String provider) throws IOException
    {
        try(OutputStream file = Files.newOutputStream(jar); JarOutputStream out = new JarOutputStream(file))
        {
            out.putNextEntry(new JarEntry("META-INF/services/" + PluginInterface.class.getName()));
            out.write((provider + "\n").getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
    }

    private static PluginInterface plugin(String name, Consumer<PluginRegistry> load)
    {
        return new TestPlugin(name, load, () -> { });
    }

    private record TestPlugin(String name, Consumer<PluginRegistry> loader, Runnable stopper) implements PluginInterface
    {
        @Override
        public String getName()
        {
            return this.name;
        }

        @Override
        public void load(PluginRegistry registry)
        {
            this.loader.accept(registry);
        }

        @Override
        public void stop()
        {
            this.stopper.run();
        }
    }

    @RpcMethod(value = StandardMethod.REPORTS_CREATE, external = true)
    private static final class ProvidedReports implements MethodInterface<ReportsMethods.ReportsCreate, Boolean>
    {
        @Override
        public Boolean execute(RequestContext context, ReportsMethods.ReportsCreate parameters)
        {
            return true;
        }
    }

    @RpcMethod(StandardMethod.PING)
    private static final class ProvidedPing implements MethodInterface<CoreMethods.Ping, Boolean>
    {
        @Override
        public Boolean execute(RequestContext context, CoreMethods.Ping parameters)
        {
            return true;
        }
    }

    private static final class Undeclared implements MethodInterface<ReportsMethods.ReportsCreate, Boolean>
    {
        @Override
        public Boolean execute(RequestContext context, ReportsMethods.ReportsCreate parameters)
        {
            return true;
        }
    }

    public static final class JarPlugin implements PluginInterface
    {
        @Override
        public String getName()
        {
            return "jar_plugin";
        }

        @Override
        public void load(PluginRegistry registry)
        {
            registry.onMethod(StandardMethod.PING, FIRST);
        }
    }
}
