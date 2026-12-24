package net.nosial.socialbox.server.enums;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.server.classes.rpc.MethodDefinition;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerMethodsTest
{
    @Test
    public void testRegistryMatchesStandardMethods()
    {
        Set<StandardMethod> implemented = EnumSet.noneOf(StandardMethod.class);
        for(ServerMethod method : ServerMethod.values())
        {
            StandardMethod standard = method.getDefinition().getStandardMethod();
            assertEquals(standard.name(), method.name(), "constant of " + standard.getName());
            String name = standard.getName();
            assertEquals(Character.toUpperCase(name.charAt(0)) + name.substring(1), method.getDefinition().getImplementationName(), "class of " + name);
            assertTrue(implemented.add(standard), "implemented twice: " + name);
        }

        assertEquals(EnumSet.of(StandardMethod.REPORTS_CREATE, StandardMethod.MANAGEMENT_LIST_REPORTS, StandardMethod.MANAGEMENT_GET_REPORTS,
                StandardMethod.MANAGEMENT_DELETE_REPORTS), EnumSet.complementOf(EnumSet.copyOf(implemented)), "left to plugins");
    }

    @Test
    public void testOpenMethods()
    {
        assertEquals(Set.of(ServerMethod.PING, ServerMethod.SERVER_GET_INFO, ServerMethod.SESSIONS_LIST_METHODS, ServerMethod.SESSIONS_GET_STATE,
                ServerMethod.SESSIONS_CLOSE, ServerMethod.PEERS_RESOLVE, ServerMethod.PEERS_RESOLVE_MANY, ServerMethod.ACCOUNTS_GET_LOG,
                ServerMethod.ACCOUNTS_APPEND_LOG,
                ServerMethod.TRANSPARENCY_GET_PROOF, ServerMethod.TRANSPARENCY_GET_CONSISTENCY, ServerMethod.TRANSPARENCY_GET_HEAD, ServerMethod.SIGNATURES_VERIFY, ServerMethod.ACCOUNTS_GET_STANDING,
                ServerMethod.DOCUMENTS_GET_TERMS_OF_SERVICE, ServerMethod.DOCUMENTS_GET_PRIVACY_POLICY, ServerMethod.DOCUMENTS_GET_COMMUNITY_GUIDELINES,
                ServerMethod.RELATIONSHIPS_CHECK, ServerMethod.SPACES_CREATE, ServerMethod.SPACES_PUT_RECORDS, ServerMethod.SPACES_GET_RECORDS,
                ServerMethod.INBOX_SEND_ALERT, ServerMethod.PROVISIONING_PUT, ServerMethod.PROVISIONING_GET, ServerMethod.SPACES_PUT_KEYS, ServerMethod.SPACES_GET_KEYS, ServerMethod.SPACES_REKEY, ServerMethod.SPACES_DELETE_RECORDS, ServerMethod.SPACES_SET_OWNER_KEY, ServerMethod.SPACES_SET_POLICY,
                ServerMethod.SPACES_GET_USAGE, ServerMethod.SPACES_DELETE, ServerMethod.SPACES_GET_STANDINGS, ServerMethod.UPDATES_POLL, ServerMethod.UPDATES_SUBSCRIBE,
                ServerMethod.UPDATES_UNSUBSCRIBE, ServerMethod.FILES_CREATE, ServerMethod.FILES_GET_UPLOAD, ServerMethod.FILES_COMPLETE,
                ServerMethod.FILES_OPEN, ServerMethod.FILES_GET_INFO, ServerMethod.BOARDS_RESOLVE, ServerMethod.BOARDS_GET_LOG,
                ServerMethod.BOARDS_LIST_POSTS, ServerMethod.BOARDS_LIST_COMMENTS, ServerMethod.BOARDS_GET_ITEMS, ServerMethod.BOARDS_LIST_DIRECTORY,
                ServerMethod.BOARDS_LIST_CHANGES, ServerMethod.BOARDS_LIST_FILES, ServerMethod.CHATS_LIST_HISTORY, ServerMethod.CHATS_GET_MESSAGES,
                ServerMethod.CHATS_LIST_CHANGES, ServerMethod.CHATS_RESOLVE, ServerMethod.CHATS_GET_LOG, ServerMethod.CHATS_LIST_DIRECTORY,
                ServerMethod.CHATS_LIST_MEMBERS, ServerMethod.CHATS_LIST_FILES, ServerMethod.CHATS_SIGNAL,
                ServerMethod.SESSIONS_REFILL, ServerMethod.PICTURES_GET, ServerMethod.P2P_SIGNAL, ServerMethod.P2P_GET_CALL),
                select(declaration -> !declaration.requireAuthentication() && !declaration.hostOnly()));
    }

    @Test
    public void testHostOnlyMethods()
    {
        assertEquals(Set.of(ServerMethod.INBOX_DELIVER, ServerMethod.CHATS_DELIVER, ServerMethod.CHATS_DELIVER_SIGNAL, ServerMethod.CHATS_ADMIT_DIRECT,
                        ServerMethod.P2P_DELIVER_SIGNALS),
                select(RpcMethod::hostOnly));
        for(ServerMethod method : select(RpcMethod::hostOnly))
        {
            assertTrue(declaration(method).requireAuthentication(), method.name());
        }
    }

    @Test
    public void testExternalMethods()
    {
        assertEquals(Set.of(ServerMethod.ACCOUNTS_GET_SELF, ServerMethod.NOTIFICATIONS_MUTE, ServerMethod.NOTIFICATIONS_LIST_MUTED, ServerMethod.ACCOUNTS_GET_USAGE,
                ServerMethod.FILES_DELETE, ServerMethod.FILES_GRANT, ServerMethod.FILES_REVOKE, ServerMethod.FILES_LIST_GRANTS,
                ServerMethod.INBOX_REQUEST, ServerMethod.BOARDS_GET_MY_VOTES, ServerMethod.BOARDS_CREATE, ServerMethod.BOARDS_APPEND, ServerMethod.BOARDS_SEND,
                ServerMethod.BOARDS_VOTE, ServerMethod.CHATS_CREATE, ServerMethod.CHATS_APPEND, ServerMethod.CHATS_JOIN, ServerMethod.CHATS_LEAVE,
                ServerMethod.CHATS_SEND, ServerMethod.CHATS_REQUEST_JOIN, ServerMethod.CHATS_LIST_REQUESTS, ServerMethod.CHATS_DELETE_REQUEST,
                ServerMethod.BOTS_PRESS),
                select(declaration -> declaration.requireAuthentication() && declaration.external() && !declaration.hostOnly()));
    }

    @Test
    public void testManagementMethodsAreLocalOnly()
    {
        for(ServerMethod method : ServerMethod.values())
        {
            if(method.getDefinition().getFunctionSet() == FunctionSet.MANAGEMENT)
            {
                RpcMethod declaration = declaration(method);
                assertTrue(declaration.requireAuthentication(), method.name());
                assertFalse(declaration.external(), method.name());
                assertFalse(declaration.hostOnly(), method.name());
                assertEquals(0, declaration.allowedFlags().length, method.name());
            }
        }
    }

    @Test
    public void testManagementMethodsNameTheirPermission()
    {
        assertEquals(Set.of(ServerMethod.MANAGEMENT_GET_SERVER, ServerMethod.MANAGEMENT_LIST_ADMINISTRATORS, ServerMethod.MANAGEMENT_LIST_LOG),
                select(declaration -> declaration.value().getFunctionSet() == FunctionSet.MANAGEMENT && declaration.permission() == ManagementPermission.UNKNOWN),
                "open to every administrator");
        assertEquals(Set.of(ServerMethod.MANAGEMENT_PROMOTE, ServerMethod.MANAGEMENT_DEMOTE), select(declaration -> declaration.permission() == ManagementPermission.PROMOTE));
    }

    private static Set<ServerMethod> select(Predicate<RpcMethod> condition)
    {
        Set<ServerMethod> selected = EnumSet.noneOf(ServerMethod.class);
        for(ServerMethod method : ServerMethod.values())
        {
            if(condition.test(declaration(method)))
            {
                selected.add(method);
            }
        }

        return selected;
    }

    private static RpcMethod declaration(ServerMethod method)
    {
        try
        {
            Field field = MethodDefinition.class.getDeclaredField("declaration");
            field.setAccessible(true);
            return (RpcMethod) field.get(method.getDefinition());
        }
        catch(ReflectiveOperationException e)
        {
            throw new AssertionError(e);
        }
    }
}
