package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SpaceRolesTest
{
    private static final PeerAddress OWNER = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress PROMOTER = PeerAddress.parse("bob@coffee.com");
    private static final PeerAddress MODERATOR = PeerAddress.parse("carol@coffee.com");
    private static final PeerAddress MEMBER = PeerAddress.parse("dave@coffee.com");
    private static final PeerAddress OTHER_MEMBER = PeerAddress.parse("erin@coffee.com");
    private static final PeerAddress VISITOR = PeerAddress.parse("frank@coffee.com");
    private static final PeerAddress BANNED = PeerAddress.parse("grace@coffee.com");
    private static final PeerAddress BOT = PeerAddress.parse("helperbot@coffee.com");

    private static final class Space implements SpaceStateInterface
    {
        private final boolean isPrivate;
        private final Map<PeerAddress, SpaceRole> roles = new HashMap<>();
        private final Map<PeerAddress, Set<SpacePermission>> admins = new HashMap<>();
        private final Map<PeerAddress, PeerAddress> bannedBy = new HashMap<>();
        private final Map<PeerAddress, PeerAddress> mutedBy = new HashMap<>();

        private Space(boolean isPrivate)
        {
            this.isPrivate = isPrivate;
            this.roles.put(OWNER, SpaceRole.OWNER);
            this.roles.put(PROMOTER, SpaceRole.ADMIN);
            this.roles.put(MODERATOR, SpaceRole.ADMIN);
            this.roles.put(MEMBER, SpaceRole.MEMBER);
            this.roles.put(OTHER_MEMBER, SpaceRole.MEMBER);
            this.roles.put(BANNED, SpaceRole.BANNED);
            this.admins.put(PROMOTER, EnumSet.of(SpacePermission.PROMOTE, SpacePermission.MEMBERS, SpacePermission.BAN, SpacePermission.MODERATE));
            this.admins.put(MODERATOR, EnumSet.of(SpacePermission.MODERATE));
            this.bannedBy.put(BANNED, PROMOTER);
        }

        @Override
        public SpaceRole roleOf(PeerAddress account)
        {
            return this.roles.getOrDefault(account, SpaceRole.VISITOR);
        }

        @Override
        public PeerAddress getOwner()
        {
            return OWNER;
        }

        @Override
        public Map<PeerAddress, Set<SpacePermission>> getAdmins()
        {
            return this.admins;
        }

        @Override
        public Set<PeerAddress> getInvited()
        {
            return Set.of();
        }

        @Override
        public SpaceInvitation getInvitation(PeerAddress account)
        {
            return null;
        }

        @Override
        public PeerAddress getBannedBy(PeerAddress account)
        {
            return this.bannedBy.get(account);
        }

        @Override
        public PeerAddress getMutedBy(PeerAddress account)
        {
            return this.mutedBy.get(account);
        }

        @Override
        public boolean isDeleted()
        {
            return false;
        }

        @Override
        public long now()
        {
            return 1_000_000L;
        }

        @Override
        public boolean isPrivate()
        {
            return this.isPrivate;
        }

        @Override
        public int size()
        {
            return this.roles.size();
        }

        @Override
        public Set<PeerAddress> getMembers()
        {
            Set<PeerAddress> members = new HashSet<>();
            this.roles.forEach((account, role) ->
            {
                if(role == SpaceRole.MEMBER || role == SpaceRole.ADMIN || role == SpaceRole.OWNER)
                {
                    members.add(account);
                }
            });
            return members;
        }

        @Override
        public long getSeq()
        {
            return 1;
        }

        @Override
        public AccountLogHead getHead()
        {
            return null;
        }
    }

    @Test
    public void testPermissions()
    {
        Space open = new Space(false);
        Space closed = new Space(true);
        for(SpacePermission permission : SpacePermission.values())
        {
            assertTrue(SpaceRoles.has(open, OWNER, permission));
            assertFalse(SpaceRoles.has(open, VISITOR, permission));
            assertFalse(SpaceRoles.has(open, BANNED, permission));
            assertFalse(SpaceRoles.has(open, MEMBER, permission));
            assertFalse(SpaceRoles.has(closed, BANNED, permission));
        }

        assertTrue(SpaceRoles.has(open, MODERATOR, SpacePermission.MODERATE));
        assertFalse(SpaceRoles.has(open, MODERATOR, SpacePermission.BAN));
        assertTrue(SpaceRoles.has(closed, MEMBER, SpacePermission.MODERATE));
        assertTrue(SpaceRoles.has(closed, MEMBER, SpacePermission.PIN));
        assertFalse(SpaceRoles.has(closed, MEMBER, SpacePermission.BAN));
        assertFalse(SpaceRoles.has(closed, MEMBER, SpacePermission.PROMOTE));
    }

    @Test
    public void testRanks()
    {
        for(SpaceRole target : SpaceRole.values())
        {
            assertTrue(SpaceRoles.outranks(SpaceRole.OWNER, target) == (target != SpaceRole.OWNER));
            assertFalse(SpaceRoles.outranks(SpaceRole.MEMBER, target));
            assertFalse(SpaceRoles.outranks(SpaceRole.VISITOR, target));
            assertFalse(SpaceRoles.outranks(SpaceRole.BANNED, target));
        }

        assertFalse(SpaceRoles.outranks(SpaceRole.ADMIN, SpaceRole.ADMIN));
        assertFalse(SpaceRoles.outranks(SpaceRole.ADMIN, SpaceRole.OWNER));
        assertTrue(SpaceRoles.outranks(SpaceRole.ADMIN, SpaceRole.MEMBER));
    }

    @Test
    public void testModeration()
    {
        Space open = new Space(false);
        assertTrue(SpaceRoles.canModerate(open, MEMBER, MEMBER));
        assertFalse(SpaceRoles.canModerate(open, MEMBER, OTHER_MEMBER));
        assertTrue(SpaceRoles.canModerate(open, MODERATOR, MEMBER));
        assertFalse(SpaceRoles.canModerate(open, MODERATOR, PROMOTER));
        assertFalse(SpaceRoles.canModerate(open, MODERATOR, OWNER));
        assertTrue(SpaceRoles.canModerate(open, OWNER, PROMOTER));
        assertFalse(SpaceRoles.canModerate(open, null, MEMBER));
        assertFalse(SpaceRoles.canModerate(open, MEMBER, null));

        Space closed = new Space(true);
        assertTrue(SpaceRoles.canModerate(closed, MEMBER, OTHER_MEMBER));
        assertFalse(SpaceRoles.canModerate(closed, MEMBER, MODERATOR));

        UUID item = UUID.randomUUID();
        assertNull(SpaceRoles.checkItemAction(open, MODERATOR, MEMBER, item, SpacePermission.MODERATE, "no"));
        assertNotNull(SpaceRoles.checkItemAction(open, MODERATOR, MEMBER, item, SpacePermission.PIN, "no"));
        assertNotNull(SpaceRoles.checkItemAction(open, MODERATOR, MEMBER, null, SpacePermission.MODERATE, "no"));
    }

    @Test
    public void testRoleChanges()
    {
        Space space = new Space(false);
        assertNotNull(SpaceRoles.checkRole(space, PROMOTER, PROMOTER, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkRole(space, PROMOTER, OWNER, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkRole(space, OWNER, MEMBER, SpaceRole.OWNER, null));
        assertNotNull(SpaceRoles.checkRole(space, OWNER, BANNED, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkRole(space, OWNER, VISITOR, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkRole(space, OWNER, null, SpaceRole.MEMBER, null));

        assertNull(SpaceRoles.checkRole(space, OWNER, MEMBER, SpaceRole.ADMIN, List.of(SpacePermission.PROMOTE)));
        assertNull(SpaceRoles.checkRole(space, PROMOTER, MEMBER, SpaceRole.ADMIN, List.of(SpacePermission.BAN)));
        assertNotNull(SpaceRoles.checkRole(space, PROMOTER, MEMBER, SpaceRole.ADMIN, List.of(SpacePermission.PROMOTE)));
        assertNotNull(SpaceRoles.checkRole(space, PROMOTER, MEMBER, SpaceRole.ADMIN, List.of(SpacePermission.SETTINGS)));
        assertNotNull(SpaceRoles.checkRole(space, MODERATOR, MEMBER, SpaceRole.ADMIN, List.of(SpacePermission.MODERATE)));
        assertNotNull(SpaceRoles.checkRole(space, MEMBER, OTHER_MEMBER, SpaceRole.VISITOR, null));

        // Demoting an administrator needs every permission it holds, and never reaches one that promotes
        assertNull(SpaceRoles.checkRole(space, PROMOTER, MODERATOR, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkRole(space, MODERATOR, PROMOTER, SpaceRole.MEMBER, null));
        assertNull(SpaceRoles.checkRole(space, OWNER, PROMOTER, SpaceRole.MEMBER, null));

        space.mutedBy.put(MEMBER, OWNER);
        assertNotNull(SpaceRoles.checkRole(space, OWNER, MEMBER, SpaceRole.ADMIN, List.of()));
    }

    @Test
    public void testTransferAndDeletion()
    {
        Space space = new Space(false);
        assertNull(SpaceRoles.checkTransfer(space, OWNER, MEMBER, true));
        assertNull(SpaceRoles.checkTransfer(space, OWNER, PROMOTER, true));
        assertNotNull(SpaceRoles.checkTransfer(space, OWNER, MEMBER, false));
        assertNotNull(SpaceRoles.checkTransfer(space, PROMOTER, MEMBER, true));
        assertNotNull(SpaceRoles.checkTransfer(space, OWNER, VISITOR, true));
        assertNotNull(SpaceRoles.checkTransfer(space, OWNER, BANNED, true));
        assertNotNull(SpaceRoles.checkTransfer(space, OWNER, null, true));
        assertNotNull(SpaceRoles.checkTransfer(space, OWNER, BOT, true));
        space.mutedBy.put(MEMBER, OWNER);
        assertNotNull(SpaceRoles.checkTransfer(space, OWNER, MEMBER, true));

        assertNull(SpaceRoles.checkDelete(space, OWNER));
        assertNotNull(SpaceRoles.checkDelete(space, PROMOTER));
        assertNotNull(SpaceRoles.checkDelete(space, MEMBER));
    }

    @Test
    public void testRestrictions()
    {
        Space space = new Space(false);
        long now = space.now();
        assertNull(SpaceRoles.checkRestriction(space, "ban", PROMOTER, MEMBER, 0, now));
        assertNull(SpaceRoles.checkRestriction(space, "ban", PROMOTER, MEMBER, now + 1, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "ban", PROMOTER, MEMBER, now, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "ban", PROMOTER, MEMBER, -1, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "ban", MODERATOR, MEMBER, 0, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "ban", PROMOTER, MODERATOR, 0, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "ban", PROMOTER, OWNER, 0, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "ban", PROMOTER, BANNED, 0, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "ban", MEMBER, OTHER_MEMBER, 0, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "unban", PROMOTER, BANNED, now + 1, now));

        assertNull(SpaceRoles.checkRestriction(space, "unban", PROMOTER, BANNED, 0, now));
        assertNull(SpaceRoles.checkRestriction(space, "unban", OWNER, BANNED, 0, now));
        space.admins.put(MODERATOR, EnumSet.of(SpacePermission.BAN));
        assertNotNull(SpaceRoles.checkRestriction(space, "unban", MODERATOR, BANNED, 0, now));

        assertNotNull(SpaceRoles.checkRestriction(space, "mute", OWNER, PROMOTER, 0, now));
        assertNull(SpaceRoles.checkRestriction(space, "mute", MODERATOR, MEMBER, 0, now));
        space.mutedBy.put(MEMBER, PROMOTER);
        assertNotNull(SpaceRoles.checkRestriction(space, "mute", MODERATOR, MEMBER, now + 10, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "unmute", MODERATOR, MEMBER, 0, now));
        assertNull(SpaceRoles.checkRestriction(space, "unmute", PROMOTER, MEMBER, 0, now));
        assertNotNull(SpaceRoles.checkRestriction(space, "kick", OWNER, MEMBER, 0, now));
    }

    @Test
    public void testInvitations()
    {
        Space open = new Space(false);
        assertNull(SpaceRoles.checkInvite(open, PROMOTER, VISITOR, SpaceRole.MEMBER, null));
        assertNull(SpaceRoles.checkInvite(open, PROMOTER, BOT, SpaceRole.ADMIN, List.of(SpacePermission.MODERATE)));
        assertNull(SpaceRoles.checkInvite(open, PROMOTER, BOT, SpaceRole.ADMIN, null));
        assertNotNull(SpaceRoles.checkInvite(open, OWNER, BOT, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkInvite(open, OWNER, BOT, null, null));
        assertFalse(SpaceRoles.mayBotRead(open, BOT));
        assertNotNull(SpaceRoles.checkInvite(open, MODERATOR, VISITOR, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkInvite(open, MEMBER, VISITOR, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkInvite(open, PROMOTER, MEMBER, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkInvite(open, PROMOTER, BANNED, SpaceRole.MEMBER, null));
        assertNotNull(SpaceRoles.checkInvite(open, OWNER, VISITOR, SpaceRole.OWNER, null));
        assertNotNull(SpaceRoles.checkInvite(open, OWNER, VISITOR, SpaceRole.MEMBER, List.of(SpacePermission.BAN)));
        assertNotNull(SpaceRoles.checkInvite(open, PROMOTER, VISITOR, SpaceRole.ADMIN, List.of(SpacePermission.PROMOTE)));
        assertNull(SpaceRoles.checkInvite(open, PROMOTER, VISITOR, SpaceRole.ADMIN, List.of(SpacePermission.MODERATE)));

        assertNotNull(SpaceRoles.checkInvite(new Space(true), OWNER, BOT, SpaceRole.ADMIN, null));
    }

    @Test
    public void testPrivateMemberCap()
    {
        Space full = new Space(true);
        Space open = new Space(false);
        for(int i = full.size(); i < ProtocolConstant.MAX_PRIVATE_MEMBERS.getValue(); i++)
        {
            full.roles.put(PeerAddress.parse("member" + i + "@coffee.com"), SpaceRole.MEMBER);
            open.roles.put(PeerAddress.parse("member" + i + "@coffee.com"), SpaceRole.MEMBER);
        }

        assertNotNull(SpaceRoles.checkInvite(full, PROMOTER, VISITOR, SpaceRole.MEMBER, null));
        assertNull(SpaceRoles.checkInvite(open, PROMOTER, VISITOR, SpaceRole.MEMBER, null));
        full.roles.remove(MEMBER);
        assertNull(SpaceRoles.checkInvite(full, PROMOTER, VISITOR, SpaceRole.MEMBER, null));
    }

    @Test
    public void testLeaving()
    {
        Space space = new Space(false);
        assertNull(SpaceRoles.checkMembership(space, "leave", MEMBER, null));
        assertNull(SpaceRoles.checkMembership(space, "leave", MODERATOR, null));
        assertNotNull(SpaceRoles.checkMembership(space, "leave", OWNER, null));
        assertNotNull(SpaceRoles.checkMembership(space, "leave", VISITOR, null));
        assertNotNull(SpaceRoles.checkMembership(space, "decline", VISITOR, null));
        assertNotNull(SpaceRoles.checkMembership(space, "anything", OWNER, null));
    }
}
