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

package net.nosial.socialbox.client.classes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class SpaceTimeline
{
    private final List<long[]> marks = new ArrayList<>();
    private long[] modseqs;
    private long[] entryMax;
    private long[] laterMin;

    /**
     * Adds a signed time.
     *
     * @param modseq Where the origin placed the record.
     * @param time The signed time (ms).
     * @param entry Whether it is a governance entry acting on the account (else one of its own records).
     */
    public void add(long modseq, long time, boolean entry)
    {
        this.marks.add(new long[]{modseq, time, entry ? 1 : 0});
        this.modseqs = null;
    }

    /**
     * Returns whether a record of the account fits its place.
     *
     * @param modseq Where the origin placed it.
     * @param time Its signed time (ms).
     * @param now The reader's time (ms).
     * @param skew The clock skew allowed (ms).
     * @return True if it fits.
     */
    public boolean isTimely(long modseq, long time, long now, long skew)
    {
        if(time > now + skew)
        {
            return false;
        }

        this.index(skew);
        // The newest entry placed before it, and the oldest record placed after it
        int before = lowerBound(this.modseqs, modseq) - 1;
        if(before >= 0 && this.entryMax[before] > time + skew)
        {
            return false;
        }

        int after = lowerBound(this.modseqs, modseq + 1);
        return after >= this.modseqs.length || this.laterMin[after] >= time - skew;
    }

    /**
     * Sorts the marks by place and computes the running bounds.
     */
    private void index(long skew)
    {
        if(this.modseqs != null)
        {
            return;
        }

        List<long[]> sorted = new ArrayList<>(this.marks);
        sorted.sort(Comparator.comparingLong(mark -> mark[0]));
        int size = sorted.size();
        this.modseqs = new long[size];
        this.entryMax = new long[size];
        this.laterMin = new long[size];
        long max = Long.MIN_VALUE;
        boolean[] counted = new boolean[size];
        for(int i = 0; i < size; i++)
        {
            long[] mark = sorted.get(i);
            this.modseqs[i] = mark[0];
            // A record that is itself backdated past an entry proves nothing about the ones before it
            counted[i] = mark[2] == 1 || max == Long.MIN_VALUE || max <= mark[1] + skew;
            if(mark[2] == 1)
            {
                max = Math.max(max, mark[1]);
            }

            this.entryMax[i] = max;
        }

        long min = Long.MAX_VALUE;
        for(int i = size - 1; i >= 0; i--)
        {
            if(counted[i])
            {
                min = Math.min(min, sorted.get(i)[1]);
            }

            this.laterMin[i] = min;
        }
    }

    /**
     * Returns the first index whose value is at least the key.
     */
    private static int lowerBound(long[] values, long key)
    {
        int found = Arrays.binarySearch(values, key);
        if(found < 0)
        {
            return -found - 1;
        }

        while(found > 0 && values[found - 1] == key)
        {
            found--;
        }

        return found;
    }
}
