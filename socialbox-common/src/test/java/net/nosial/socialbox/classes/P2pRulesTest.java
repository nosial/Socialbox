package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.p2p.P2pControlType;
import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.enums.p2p.P2pPolicy;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.p2p.P2pCallSettings;
import net.nosial.socialbox.objects.p2p.P2pCapacity;
import net.nosial.socialbox.objects.p2p.P2pControl;
import net.nosial.socialbox.objects.p2p.P2pPayload;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class P2pRulesTest
{
    private static final PeerAddress OWNER = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress MODERATOR = PeerAddress.parse("carol@coffee.com");
    private static final PeerAddress SETTER = PeerAddress.parse("sam@coffee.com");
    private static final PeerAddress MEMBER = PeerAddress.parse("dave@coffee.com");
    private static final PeerAddress MUTED = PeerAddress.parse("mia@coffee.com");
    private static final PeerAddress BANNED = PeerAddress.parse("grace@coffee.com");
    private static final P2pCallSettings SETTINGS = new P2pCallSettings("Standup", P2pPolicy.EVERYONE, P2pPolicy.ADMINS, P2pPolicy.EVERYONE);

    private static final class Space implements SpaceStateInterface
    {
        private final Map<PeerAddress, SpaceRole> roles = new HashMap<>();
        private final Map<PeerAddress, Set<SpacePermission>> admins = new HashMap<>();
        private boolean deleted;

        private Space()
        {
            this.roles.put(OWNER, SpaceRole.OWNER);
            this.roles.put(MODERATOR, SpaceRole.ADMIN);
            this.roles.put(SETTER, SpaceRole.ADMIN);
            this.roles.put(MEMBER, SpaceRole.MEMBER);
            this.roles.put(MUTED, SpaceRole.MEMBER);
            this.roles.put(BANNED, SpaceRole.BANNED);
            this.admins.put(MODERATOR, EnumSet.of(SpacePermission.MODERATE));
            this.admins.put(SETTER, EnumSet.of(SpacePermission.SETTINGS));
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
            return BANNED.equals(account) ? OWNER : null;
        }

        @Override
        public PeerAddress getMutedBy(PeerAddress account)
        {
            return MUTED.equals(account) ? MODERATOR : null;
        }

        @Override
        public boolean isDeleted()
        {
            return this.deleted;
        }

        @Override
        public long now()
        {
            return 1_000_000L;
        }

        @Override
        public boolean isPrivate()
        {
            return false;
        }

        @Override
        public int size()
        {
            return this.roles.size();
        }

        @Override
        public Set<PeerAddress> getMembers()
        {
            return this.roles.keySet();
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

    private static P2pPayload join(P2pCallSettings settings, boolean send)
    {
        return new P2pPayload(List.of(P2pMediaType.AUDIO), null, null, null, null, settings, null, new P2pCapacity(send, 4, 4), null, null, null, null);
    }

    @Test
    public void startingNeedsSettingsAndPosting()
    {
        Space space = new Space();
        assertNull(P2pRules.checkJoin(space, MEMBER, true, true, true, join(SETTINGS, true)));
        assertNotNull(P2pRules.checkJoin(space, MEMBER, true, true, true, join(null, true)), "a start carries settings");
        assertNotNull(P2pRules.checkJoin(space, MEMBER, true, false, true, join(SETTINGS, true)), "only posters start");
        assertNotNull(P2pRules.checkJoin(space, MEMBER, true, true, false, join(SETTINGS, true)), "a plain join carries no settings");
    }

    @Test
    public void outsidersBannedAndMutedAccountsAreLimited()
    {
        Space space = new Space();
        assertNotNull(P2pRules.checkJoin(space, MEMBER, false, true, false, join(null, false)), "non-members never join");
        assertNotNull(P2pRules.checkJoin(space, BANNED, true, true, false, join(null, false)), "banned accounts never join");
        assertNotNull(P2pRules.checkJoin(space, MUTED, true, true, false, join(null, true)), "a muted account does not send");
        assertNull(P2pRules.checkJoin(space, MUTED, true, true, false, join(null, false)), "a muted account listens");
        space.deleted = true;
        assertNotNull(P2pRules.checkJoin(space, OWNER, true, true, false, join(null, false)), "nobody joins in a deleted scope");
    }

    @Test
    public void settingsNeedThePermission()
    {
        Space space = new Space();
        assertNull(P2pRules.checkSettings(space, OWNER));
        assertNull(P2pRules.checkSettings(space, SETTER));
        assertNotNull(P2pRules.checkSettings(space, MODERATOR));
        assertNotNull(P2pRules.checkSettings(space, MEMBER));
    }

    @Test
    public void controlsNeedModerateAndRank()
    {
        Space space = new Space();
        assertNull(P2pRules.checkControl(space, MODERATOR, new P2pControl(P2pControlType.MUTE, MEMBER, null, 0)));
        assertNull(P2pRules.checkControl(space, OWNER, new P2pControl(P2pControlType.REMOVE, MODERATOR, null, 0)));
        assertNotNull(P2pRules.checkControl(space, MODERATOR, new P2pControl(P2pControlType.MUTE, SETTER, null, 0)), "administrators never act on administrators");
        assertNotNull(P2pRules.checkControl(space, MODERATOR, new P2pControl(P2pControlType.MUTE, OWNER, null, 0)), "nobody acts on the owner");
        assertNotNull(P2pRules.checkControl(space, MEMBER, new P2pControl(P2pControlType.MUTE, MUTED, null, 0)), "members do not moderate a public scope");
        assertNotNull(P2pRules.checkControl(space, SETTER, new P2pControl(P2pControlType.MUTE, MEMBER, null, 0)), "settings is not moderate");
        assertNotNull(P2pRules.checkControl(space, MODERATOR, new P2pControl(P2pControlType.VOLUME, MEMBER, null, 201)), "volume is bounded");
        assertNotNull(P2pRules.checkControl(space, MODERATOR, new P2pControl(P2pControlType.MUTE, MODERATOR, null, 0)), "a control acts on another");
    }

    @Test
    public void policiesDecideWhoSends()
    {
        Space space = new Space();
        assertTrue(P2pRules.maySend(space, SETTINGS, MEMBER, P2pMediaType.AUDIO));
        assertFalse(P2pRules.maySend(space, SETTINGS, MEMBER, P2pMediaType.SCREEN));
        assertTrue(P2pRules.maySend(space, SETTINGS, MODERATOR, P2pMediaType.SCREEN));
        assertFalse(P2pRules.maySend(space, SETTINGS, MUTED, P2pMediaType.AUDIO));
        assertFalse(P2pRules.maySend(space, new P2pCallSettings("", P2pPolicy.OFF, P2pPolicy.OFF, P2pPolicy.OFF), OWNER, P2pMediaType.VIDEO));
    }
}
