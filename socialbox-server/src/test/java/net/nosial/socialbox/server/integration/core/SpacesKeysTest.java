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
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.spaces.SpaceKeySlot;
import net.nosial.socialbox.objects.spaces.SpaceKeys;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
        assertError(StandardError.ACCESS_INVALID, () -> space.rekey(session, second, false, 0, space.slot()));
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
    public void testMembersFindTheirSlots()
    {
        SocialboxClient session = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(session);
        SpaceSecrets first = space.secrets;
        SpaceSecrets second = space.next();
        SpaceKeySlot mine = space.slot();
        SpaceKeySlot unnamed = space.slot();
        UUID keysUuid = UUID.randomUUID();
        space.putKeys(session, keysUuid, 2, true, List.of(mine, space.slot()));
        space.putKeys(session, UUID.randomUUID(), 2, true, List.of(unnamed));
        assertEquals(new SpaceKeys(1, 0, 1, List.of()), space.getKeys(session, first, List.of(mine.tag())), "slots wait for their rekey");

        // An entry the caller did not see would take the place of the rekey's, so nothing happens
        space.put(session, List.of(new SealedRecord(UUID.randomUUID(), 1, RecordClass.LOG, space.record().sealed(), 0, 0)));
        assertError(StandardError.CONFLICT, () -> space.rekey(session, second, keysUuid, 0));
        assertError(StandardError.NOT_FOUND, () -> space.rekey(session, second, UUID.randomUUID(), 1));
        assertTrue(space.rekey(session, second, keysUuid, 1));
        space.secrets = second;
        SpaceSecrets third = space.next();
        assertTrue(space.rekey(session, third));

        SpaceKeys found = space.getKeys(session, first, List.of(space.slot().tag(), mine.tag()));
        assertEquals(2, found.epoch());
        assertEquals(1, found.base());
        assertEquals(3, found.current());
        assertArrayEquals(mine.wrappedKey(), found.slots().getFirst().wrappedKey());
        assertEquals(new SpaceKeys(2, 1, 3, List.of()), space.getKeys(session, first, List.of(unnamed.tag())), "a set no rekey named is never served");
        SpaceSecrets forged = new SpaceSecrets(1, SpaceCryptography.generateSecret(), null);
        assertError(StandardError.ACCESS_INVALID, () -> space.getKeys(session, forged, List.of(mine.tag())));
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
        eventually(() -> toMember, pages -> pages.stream().mapToInt(page -> page.items().size()).sum() == 2);
        space.put(admin, List.of(space.record()));
        eventually(() -> toMember, pages -> pages.stream().mapToInt(page -> page.items().size()).sum() == 3);
        assertEquals(2, toRemoved.size(), "a removed member hears that its stream ended and nothing after it");
        assertEquals(ChatSignal.ENDED, toRemoved.getLast().signal().type());
    }

    private UpdateCursor cursor(SpaceFixture space, SocialboxClient client, Long after)
    {
        return new UpdateCursor(space.space.toString(), after, space.proof(client, StandardMethod.UPDATES_SUBSCRIBE,
                SpaceCryptography.digestContainer(space.space.toString()), false), null);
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
