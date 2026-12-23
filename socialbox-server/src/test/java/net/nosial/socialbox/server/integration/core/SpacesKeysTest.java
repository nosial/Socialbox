package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.CHATS, privateSpaces = true)
public class SpacesKeysTest extends SocialboxTestCase
{
    @Test
    public void testRekeyMovesOneEpoch()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        SpaceSecrets first = space.secrets;
        SpaceSecrets second = space.next();
        assertError(StandardError.ACCESS_INVALID, () -> space.rekey(session, second, space.proof(session, StandardMethod.SPACES_REKEY,
                SpaceCryptography.digestRekey(2, space.accessKey(second), space.adminKey(second)), false)));
        SpaceSecrets skipping = new SpaceSecrets(3, second.member(), second.admin());
        assertError(StandardError.CONFLICT, () -> space.rekey(session, skipping));
        SealedRecord old = space.record();

        assertTrue(space.rekey(session, second));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> space.put(session, List.of(old)));
        space.secrets = first;
        assertError(StandardError.ACCESS_INVALID, () -> space.put(session, List.of(space.record())));
        assertError(StandardError.ACCESS_INVALID, () -> space.rekey(session, new SpaceSecrets(3, second.member(), second.admin())));
        space.secrets = second;
        assertEquals(1, space.put(session, List.of(space.record())).size());
        assertError(StandardError.CONFLICT, () -> space.rekey(session, second));
    }

    @Test
    public void testRekeyEndsSubscriptions()
    {
        SocialboxClient admin = this.anonymous(this.home, TransportType.TCP);
        SocialboxClient removed = this.anonymous(this.home, TransportType.TCP);
        SocialboxClient member = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(admin);
        List<UpdatePage> toRemoved = new CopyOnWriteArrayList<>();
        List<UpdatePage> toMember = new CopyOnWriteArrayList<>();
        removed.addUpdateListener(toRemoved::add);
        member.addUpdateListener(toMember::add);
        removed.updates().subscribe(List.of(this.cursor(space, removed, 0L)), null);
        space.put(admin, List.of(space.record()));
        eventually(() -> toRemoved, pages -> pages.size() == 1);
        long position = toRemoved.getFirst().cursor();

        UpdateCursor stale = this.cursor(space, removed, position);
        space.rekey(admin, space.next());
        space.put(admin, List.of(space.record()));
        assertError(StandardError.ACCESS_INVALID, () -> removed.updates().subscribe(List.of(stale), null));

        member.updates().subscribe(List.of(this.cursor(space, member, position)), null);
        eventually(() -> toMember, pages -> pages.stream().mapToInt(page -> page.items().size()).sum() == 1);
        space.put(admin, List.of(space.record()));
        eventually(() -> toMember, pages -> pages.stream().mapToInt(page -> page.items().size()).sum() == 2);
        assertEquals(1, toRemoved.size(), "a removed member hears nothing after the rekey");
    }

    private UpdateCursor cursor(SpaceFixture space, SocialboxClient client, Long after)
    {
        return new UpdateCursor(space.space.toString(), after, space.proof(client, StandardMethod.UPDATES_SUBSCRIBE,
                SpaceCryptography.digestContainer(space.space.toString()), false));
    }

    @Test
    public void testOwnerKeyChanges()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.HTTP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        TypedKey next = SpaceCryptography.ownerKey(SpaceType.CHAT, space.nonce, SpaceCryptography.generateSecret()).publicKey();
        byte[] digest = SpaceCryptography.digestSetOwnerKey(next);
        assertError(StandardError.ACCESS_INVALID, () -> space.setOwnerKey(session, next, space.proof(session, StandardMethod.SPACES_SET_OWNER_KEY,
                digest, true)));

        List<byte[]> secrets = List.of(SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        List<SocialboxClient> sessions = List.of(session, this.anonymous(this.home, TransportType.TCP), this.anonymous(this.home, TransportType.TCP));
        List<Boolean> applied = parallel(3, index ->
        {
            TypedKey candidate = SpaceCryptography.ownerKey(SpaceType.CHAT, space.nonce, secrets.get(index)).publicKey();
            try
            {
                return space.setOwnerKey(sessions.get(index), candidate, space.ownerProof(sessions.get(index), StandardMethod.SPACES_SET_OWNER_KEY,
                        SpaceCryptography.digestSetOwnerKey(candidate)));
            }
            catch(SocialboxException e)
            {
                assertTrue(e.getError() == StandardError.CONFLICT || e.getError() == StandardError.ACCESS_INVALID, e.getMessage());
                return false;
            }
        });
        assertEquals(1, applied.stream().filter(Boolean::booleanValue).count(), "one old owner key changed the owner twice");
        assertError(StandardError.ACCESS_INVALID, () -> space.setOwnerKey(session, next, space.ownerProof(session, StandardMethod.SPACES_SET_OWNER_KEY,
                digest)));

        space.ownerSecret = secrets.get(applied.indexOf(true));
        assertTrue(space.setOwnerKey(session, next, space.ownerProof(session, StandardMethod.SPACES_SET_OWNER_KEY, digest)));
    }

    @Test
    public void testPolicy()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        byte[] digest = SpaceCryptography.digestPolicy(0, null, null);
        assertError(StandardError.ACCESS_INVALID, () -> space.setPolicy(session, 0, space.proof(session, StandardMethod.SPACES_SET_POLICY, digest,
                false)));
        assertTrue(space.setPolicy(session, 0, space.proof(session, StandardMethod.SPACES_SET_POLICY, digest, true)));
        assertTrue(space.setPolicy(session, 0, space.ownerProof(session, StandardMethod.SPACES_SET_POLICY, digest)));
        assertCleanAnswer("a negative cleanup", () -> space.setPolicy(session, -1, space.proof(session, StandardMethod.SPACES_SET_POLICY,
                SpaceCryptography.digestPolicy(-1, null, null), true)));
    }
}
