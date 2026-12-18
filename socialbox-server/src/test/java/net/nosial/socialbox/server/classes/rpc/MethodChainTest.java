package net.nosial.socialbox.server.classes.rpc;

import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.interfaces.MethodHandlerInterface;
import net.nosial.socialbox.server.objects.MethodCall;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class MethodChainTest
{
    private static final CoreMethods.SettingsAddInformationField ORIGINAL =
            new CoreMethods.SettingsAddInformationField(InformationFieldName.DISPLAY_NAME, "original", null);

    @Test
    public void testHandlersRunInOrderAroundTheMethod()
    {
        List<String> trace = new ArrayList<>();
        MethodHandlerInterface outer = (call, next) ->
        {
            trace.add("outer before");
            Object result = next.proceed();
            trace.add("outer after");
            return result + "!";
        };
        MethodHandlerInterface inner = (call, next) ->
        {
            trace.add("inner");
            return next.proceed();
        };

        Object result = MethodChain.run(new MethodHandlerInterface[]{outer, inner}, call(new AtomicInteger()), call ->
        {
            trace.add("method");
            return "result";
        });
        assertEquals("result!", result);
        assertEquals(List.of("outer before", "inner", "method", "outer after"), trace);
    }

    @Test
    public void testOverrideSkipsTheRest()
    {
        AtomicInteger reached = new AtomicInteger();
        MethodHandlerInterface override = (call, next) -> "plugin";
        MethodHandlerInterface later = (call, next) ->
        {
            reached.incrementAndGet();
            return next.proceed();
        };

        assertEquals("plugin", MethodChain.run(new MethodHandlerInterface[]{override, later}, call(new AtomicInteger()), call ->
        {
            reached.incrementAndGet();
            return "method";
        }));
        assertEquals(0, reached.get());
    }

    @Test
    public void testReplacedParametersReachTheMethod()
    {
        CoreMethods.SettingsAddInformationField replaced = new CoreMethods.SettingsAddInformationField(InformationFieldName.DISPLAY_NAME, "replaced", null);
        MethodHandlerInterface rewrite = (call, next) -> next.proceed(replaced);
        Object seen = MethodChain.run(new MethodHandlerInterface[]{rewrite}, call(new AtomicInteger()), MethodCall::getParameters);
        assertSame(replaced, seen);
    }

    @Test
    public void testWrongParametersAreRefused()
    {
        AtomicInteger reached = new AtomicInteger();
        MethodHandlerInterface wrongType = (call, next) -> next.proceed(new CoreMethods.SettingsGetInformationField(InformationFieldName.DISPLAY_NAME));
        MethodHandlerInterface nothing = (call, next) -> next.proceed(null);
        for(MethodHandlerInterface handler : List.of(wrongType, nothing))
        {
            assertThrows(IllegalStateException.class, () -> MethodChain.run(new MethodHandlerInterface[]{handler}, call(new AtomicInteger()), call ->
            {
                reached.incrementAndGet();
                return null;
            }));
        }

        assertEquals(0, reached.get());
    }

    @Test
    public void testExceptionsPropagate()
    {
        MethodHandlerInterface failing = (call, next) ->
        {
            throw new IllegalStateException("plugin bug");
        };
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> MethodChain.run(new MethodHandlerInterface[]{failing}, call(new AtomicInteger()), call -> null));
        assertEquals("plugin bug", e.getMessage());
    }

    @Test
    public void testParametersAreReadLazilyAndOnce()
    {
        AtomicInteger reads = new AtomicInteger();
        MethodCall call = call(reads);
        MethodChain.run(new MethodHandlerInterface[]{(c, next) -> next.proceed()}, call, c -> null);
        assertEquals(0, reads.get());

        MethodChain.run(new MethodHandlerInterface[]{(c, next) ->
        {
            c.getParameters();
            return next.proceed();
        }}, call, MethodCall::getParameters);
        assertEquals(1, reads.get());
    }

    @Test
    public void testNoHandlersRunsTheMethodDirectly()
    {
        assertEquals("method", MethodChain.run(new MethodHandlerInterface[0], call(new AtomicInteger()), call -> "method"));
    }

    private static MethodCall call(AtomicInteger reads)
    {
        return new MethodCall(StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, null, () ->
        {
            reads.incrementAndGet();
            return ORIGINAL;
        });
    }
}
