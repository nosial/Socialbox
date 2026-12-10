package net.nosial.socialbox.classes;

import net.nosial.socialbox.objects.Folder;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FolderTreeTest
{
    private static Folder folder(String name, UUID parent)
    {
        return new Folder(UUID.randomUUID(), name, parent, 0, 0);
    }

    @Test
    public void testTree()
    {
        Folder shared = folder("Shared", null);
        Folder files = folder("files", shared.folderUuid());
        Folder reports = folder("Reports", files.folderUuid());
        Folder archive = folder("Archive", null);
        FolderTree tree = new FolderTree(List.of(shared, files, reports, archive));

        assertEquals(List.of(archive, shared), tree.children(null));
        assertEquals(List.of(files), tree.children(shared.folderUuid()));
        assertEquals("Shared/files/Reports", tree.path(reports.folderUuid()));
        assertEquals(Set.of(files.folderUuid(), reports.folderUuid()), tree.descendants(shared.folderUuid()));
        assertEquals("", tree.path(UUID.randomUUID()));
    }

    @Test
    public void testBrokenParents()
    {
        Folder orphan = folder("Orphan", UUID.randomUUID());
        UUID loopA = UUID.randomUUID();
        UUID loopB = UUID.randomUUID();
        Folder a = new Folder(loopA, "A", loopB, 0, 0);
        Folder b = new Folder(loopB, "B", loopA, 0, 0);
        UUID selfId = UUID.randomUUID();
        Folder self = new Folder(selfId, "Self", selfId, 0, 0);
        FolderTree tree = new FolderTree(List.of(orphan, a, b, self));

        assertNull(tree.parentOf(orphan));
        assertNull(tree.parentOf(a));
        assertNull(tree.parentOf(b));
        assertNull(tree.parentOf(self));
        assertEquals(4, tree.children(null).size());
        assertEquals("A", tree.path(loopA));
        assertTrue(tree.descendants(loopA).isEmpty());
    }

    @Test
    public void testMoves()
    {
        Folder top = folder("Top", null);
        Folder middle = folder("Middle", top.folderUuid());
        Folder bottom = folder("Bottom", middle.folderUuid());
        Folder other = folder("Other", null);
        FolderTree tree = new FolderTree(List.of(top, middle, bottom, other));

        assertTrue(tree.canMove(other.folderUuid(), bottom.folderUuid()));
        assertTrue(tree.canMove(bottom.folderUuid(), null));
        assertFalse(tree.canMove(top.folderUuid(), top.folderUuid()));
        assertFalse(tree.canMove(top.folderUuid(), bottom.folderUuid()));
        assertFalse(tree.canMove(other.folderUuid(), UUID.randomUUID()));
    }

    @Test
    public void testDepthLimit()
    {
        List<Folder> chain = new ArrayList<>();
        UUID parent = null;
        for(int i = 0; i < FolderTree.MAX_DEPTH - 1; i++)
        {
            Folder next = folder("Level " + i, parent);
            chain.add(next);
            parent = next.folderUuid();
        }

        Folder single = folder("Single", null);
        Folder pair = folder("Pair", null);
        Folder child = folder("Child", pair.folderUuid());
        List<Folder> all = new ArrayList<>(chain);
        all.addAll(List.of(single, pair, child));
        FolderTree tree = new FolderTree(all);

        UUID deepest = chain.getLast().folderUuid();
        assertTrue(tree.canMove(single.folderUuid(), deepest));
        assertFalse(tree.canMove(pair.folderUuid(), deepest));

        Folder tooDeep = folder("Too deep", deepest);
        all.add(tooDeep);
        FolderTree full = new FolderTree(all);
        assertEquals(deepest, full.parentOf(tooDeep));
        assertFalse(full.canMove(single.folderUuid(), tooDeep.folderUuid()));
    }
}
