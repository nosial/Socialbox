/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.classes;

import net.nosial.socialbox.objects.Folder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class FolderTree
{
    /**
     * The deepest a folder may be nested.
     */
    public static final int MAX_DEPTH = 32;

    private final Map<UUID, Folder> folders;

    /**
     * Builds a tree.
     *
     * @param folders The folders, standard ones included.
     */
    public FolderTree(Collection<Folder> folders)
    {
        this.folders = new HashMap<>();
        folders.forEach(folder -> this.folders.put(folder.folderUuid(), folder));
    }

    /**
     * Returns a folder.
     *
     * @param folderUuid The folder.
     * @return The folder, null if unknown.
     */
    public Folder get(UUID folderUuid)
    {
        return folderUuid == null ? null : this.folders.get(folderUuid);
    }

    /**
     * Returns the parent a folder is shown under: its parent, or the top when the parent is missing or the chain
     * loops.
     *
     * @param folder The folder.
     * @return The parent, null for the top.
     */
    public UUID parentOf(Folder folder)
    {
        UUID parent = folder.parentUuid();
        return parent != null && this.folders.containsKey(parent) && this.ancestors(parent).size() < MAX_DEPTH &&
                !this.ancestors(parent).contains(folder.folderUuid()) ? parent : null;
    }

    /**
     * Returns the folders directly in a folder, by name.
     *
     * @param parentUuid The folder, null for the top.
     * @return The children.
     */
    public List<Folder> children(UUID parentUuid)
    {
        List<Folder> children = new ArrayList<>();
        for(Folder folder : this.folders.values())
        {
            if(Objects.equals(this.parentOf(folder), parentUuid))
            {
                children.add(folder);
            }
        }

        children.sort(Comparator.comparing(Folder::name, String.CASE_INSENSITIVE_ORDER));
        return children;
    }

    /**
     * Returns a folder's path of names from the top, e.g. {@code Shared/Files/Reports}.
     *
     * @param folderUuid The folder.
     * @return The path, empty for an unknown folder.
     */
    public String path(UUID folderUuid)
    {
        List<String> names = new ArrayList<>();
        Folder folder = this.get(folderUuid);
        Set<UUID> seen = new HashSet<>();
        while(folder != null && seen.add(folder.folderUuid()) && names.size() < MAX_DEPTH)
        {
            names.addFirst(folder.name());
            folder = this.get(this.parentOf(folder));
        }

        return String.join("/", names);
    }

    /**
     * Returns whether a folder may move into another: not into itself or anything below it, and not deeper than
     * {@link #MAX_DEPTH} with everything below it.
     *
     * @param folderUuid The folder to move.
     * @param parentUuid The new parent, null for the top.
     * @return True if the move is allowed.
     */
    public boolean canMove(UUID folderUuid, UUID parentUuid)
    {
        if(parentUuid == null)
        {
            return true;
        }

        if(!this.folders.containsKey(parentUuid) || parentUuid.equals(folderUuid) || this.descendants(folderUuid).contains(parentUuid))
        {
            return false;
        }

        return this.ancestors(parentUuid).size() + 1 + this.height(folderUuid) <= MAX_DEPTH;
    }

    /**
     * Returns every folder below a folder, deepest last: what a recursive delete removes besides the folder itself.
     *
     * @param folderUuid The folder.
     * @return The descendants.
     */
    public Set<UUID> descendants(UUID folderUuid)
    {
        Set<UUID> found = new LinkedHashSet<>();
        List<UUID> queue = new ArrayList<>(List.of(folderUuid));
        while(!queue.isEmpty())
        {
            UUID current = queue.removeFirst();
            for(Folder child : this.children(current))
            {
                if(found.add(child.folderUuid()))
                {
                    queue.add(child.folderUuid());
                }
            }
        }

        return found;
    }

    /**
     * Returns a folder's ancestors, nearest first.
     */
    private List<UUID> ancestors(UUID folderUuid)
    {
        List<UUID> ancestors = new ArrayList<>();
        Folder folder = this.get(folderUuid);
        Set<UUID> seen = new HashSet<>();
        while(folder != null && folder.parentUuid() != null && seen.add(folder.folderUuid()) && ancestors.size() <= MAX_DEPTH)
        {
            ancestors.add(folder.parentUuid());
            folder = this.get(folder.parentUuid());
        }

        return ancestors;
    }

    /**
     * Returns how many levels a folder spans, itself included.
     */
    private int height(UUID folderUuid)
    {
        int height = 1;
        for(Folder child : this.children(folderUuid))
        {
            height = Math.max(height, 1 + this.height(child.folderUuid()));
            if(height > MAX_DEPTH)
            {
                break;
            }
        }

        return height;
    }
}
