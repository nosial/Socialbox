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

package net.nosial.socialbox.server.classes.managers;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.JxlHeader;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.Locks;
import net.nosial.socialbox.server.classes.PictureDecoder;
import net.nosial.socialbox.server.classes.PngFrames;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.enums.ServerLimit;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class PictureManager
{
    private static final String ALIAS_SEPARATOR = "|";
    private static final Cache<String, Optional<Picture>> CACHE = Caffeine.newBuilder()
            .maximumSize(200_000)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();
    private static final AtomicLong CHANGES = new AtomicLong();

    /**
     * Checks that an image may be a display picture, decoding it in full.
     *
     * @param image The image.
     * @throws SocialboxException With PICTURE_INVALID (and {@code data.reason}) if it may not, FEATURE_DISABLED when
     *                            pictures are off, or RATE_LIMITED when the decoders are busy.
     */
    public static void requireValid(byte[] image)
    {
        requireEnabled();
        PictureProblem problem = check(image);
        if(problem != null)
        {
            throw refusal(problem);
        }
    }

    /**
     * Checks an image against the protocol's limits, decoding it in full.
     *
     * @param image The image.
     * @return The problem, or null if it may be a display picture.
     */
    public static PictureProblem check(byte[] image)
    {
        if(image == null || image.length < 3 || image.length > ProtocolConstant.MAX_PICTURE_SIZE.getValue())
        {
            return PictureProblem.SIZE;
        }

        PictureProblem problem = Pictures.checkImage(image);
        return problem != null ? problem : checkDecode(image);
    }

    /**
     * Keeps a picture a bot shows with an alias. An image the bot has already is not checked or stored again. The
     * pictures put longest ago make room for new ones.
     *
     * @param bot The bot.
     * @param image The image.
     * @return The picture.
     * @throws SocialboxException As {@link #requireValid}, by the bounds of alias pictures.
     */
    public static Picture putAlias(PeerAddress bot, byte[] image)
    {
        requireEnabled();
        PictureProblem problem = Pictures.checkAliasImage(image);
        if(problem != null)
        {
            throw refusal(problem);
        }

        String subject = bot + ALIAS_SEPARATOR + Cryptography.hashHex(image);
        Picture kept = touch(subject);
        if(kept != null)
        {
            return kept;
        }

        problem = checkDecode(image);
        if(problem != null)
        {
            throw refusal(problem);
        }

        return Locks.withLock("alias-pictures:" + bot, () ->
        {
            Picture raced = touch(subject);
            if(raced != null)
            {
                return raced;
            }

            Picture picture = Pictures.describe(image, null);
            set(subject, picture, image);
            DatabaseConnection.query("""
                    SELECT subject
                    FROM (SELECT subject, SUM(size) OVER (ORDER BY updated DESC, subject) AS total FROM pictures WHERE subject LIKE ?) AS kept
                    WHERE total > ?
                    """, resultSet -> resultSet.getString("subject"), aliasPattern(bot.toString()),
                    Configuration.getLimitsConfiguration().get(ServerLimit.BOTS_MAX_PICTURE_BYTES)).forEach(PictureManager::clear);
            return picture;
        });
    }

    /**
     * Returns how much the pictures a bot shows with aliases take.
     *
     * @param bot The bot.
     * @return The number of pictures and their bytes.
     */
    public static long[] aliasUsage(PeerAddress bot)
    {
        return DatabaseConnection.queryOne("SELECT COUNT(*) AS pictures, IFNULL(SUM(size), 0) AS bytes FROM pictures WHERE subject LIKE ?",
                resultSet -> new long[]{resultSet.getLong("pictures"), resultSet.getLong("bytes")}, aliasPattern(bot.toString()));
    }

    /**
     * Marks an alias picture as put now.
     *
     * @param subject The subject.
     * @return The picture, null if the server does not have it.
     */
    private static Picture touch(String subject)
    {
        return DatabaseConnection.update("UPDATE pictures SET updated=? WHERE subject=?", System.currentTimeMillis(), subject) > 0 ? get(subject) : null;
    }

    /**
     * Returns the LIKE pattern of a bot's alias pictures.
     *
     * @param bot The bot's address.
     * @return The pattern.
     */
    private static String aliasPattern(String bot)
    {
        return Spaces.escapeLike(bot + ALIAS_SEPARATOR) + "%";
    }

    /**
     * Removes the pictures of an account, its own and those it showed with aliases as a bot.
     *
     * @param account The account.
     * @return True if it had any.
     */
    public static boolean clearAccount(PeerAddress account)
    {
        boolean cleared = clear(account.toString());
        if(account.isBot())
        {
            cleared |= DatabaseConnection.update("DELETE FROM pictures WHERE subject LIKE ?", aliasPattern(account.toString())) > 0;
            DatabaseConnection.afterCommit(() ->
            {
                CHANGES.incrementAndGet();
                CACHE.asMap().keySet().removeIf(subject -> subject.startsWith(account + ALIAS_SEPARATOR));
            });
        }

        return cleared;
    }

    /**
     * Decodes a codestream whose header passed and checks what it decoded to.
     *
     * @param codestream The picture's bytes.
     * @return The problem, or null if it decodes within the limits.
     */
    private static PictureProblem checkDecode(byte[] codestream)
    {
        JxlHeader.Info header = JxlHeader.parse(codestream);
        PngFrames.Info decoded = PictureDecoder.decode(codestream, header.width(), header.height());
        if(decoded == null)
        {
            return PictureProblem.UNDECODABLE;
        }

        return Pictures.checkAnimation(decoded.frames(), decoded.duration(), header.width(), header.height());
    }

    /**
     * Refuses the call when the server does not publish pictures.
     *
     * @throws SocialboxException With FEATURE_DISABLED.
     */
    public static void requireEnabled()
    {
        if(!PictureDecoder.isEnabled())
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, "This server does not publish display pictures");
        }
    }

    /**
     * Makes a checked image a subject's picture, in place of the one it had.
     *
     * @param subject The subject, which is an account's, a public space's or the host's address.
     * @param picture The picture.
     * @param image Its image.
     */
    public static void set(String subject, Picture picture, byte[] image)
    {
        store(subject, picture.pictureUuid(), picture.hash(), image);
    }

    /**
     * Makes a sealed image a private space's picture. The server cannot open it, so only its shape is checked.
     *
     * @param space The space.
     * @param pictureUuid The picture.
     * @param sealed The sealed image.
     * @throws SocialboxException With PICTURE_INVALID if it has another shape than a sealed picture of this server.
     */
    public static void setSealed(String space, UUID pictureUuid, byte[] sealed)
    {
        requireEnabled();
        int largest = SyncCryptography.bucketSize(ProtocolConstant.MAX_PICTURE_SIZE.getInt()) + Cryptography.SEAL_OVERHEAD;
        if(!SyncCryptography.isWellFormedSealedValue(sealed.length, largest))
        {
            throw refusal(PictureProblem.SIZE);
        }

        store(space, pictureUuid, null, sealed);
    }

    /**
     * Stores a subject's picture in place of the one it had.
     *
     * @param subject The subject.
     * @param pictureUuid The picture's new identifier.
     * @param hash The hash of the image, null for a sealed one.
     * @param image The image.
     * @throws SocialboxException With CONFLICT if the identifier is invalid or taken.
     */
    private static void store(String subject, UUID pictureUuid, byte[] hash, byte[] image)
    {
        DatabaseConnection.transaction(() ->
        {
            if(!Uuids.isValid(pictureUuid) || DatabaseConnection.count("SELECT COUNT(*) FROM pictures WHERE picture_uuid=?", pictureUuid) > 0)
            {
                throw new SocialboxException(StandardError.CONFLICT, "A new picture has a new identifier");
            }

            DatabaseConnection.update("""
                    INSERT INTO pictures (subject, picture_uuid, hash, image, size, updated)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE picture_uuid=VALUES(picture_uuid), hash=VALUES(hash), image=VALUES(image), size=VALUES(size),
                        updated=VALUES(updated)
                    """, subject, pictureUuid, hash, image, image.length, System.currentTimeMillis());
            DatabaseConnection.afterCommit(() -> forget(subject));
        });
    }

    /**
     * Removes a subject's picture.
     *
     * @param subject The subject.
     * @return True if it had one.
     */
    public static boolean clear(String subject)
    {
        boolean cleared = DatabaseConnection.update("DELETE FROM pictures WHERE subject=?", subject) > 0;
        DatabaseConnection.afterCommit(() -> forget(subject));
        return cleared;
    }

    /**
     * Drops a subject's picture from the cache.
     *
     * @param subject The subject.
     */
    private static void forget(String subject)
    {
        CHANGES.incrementAndGet();
        CACHE.invalidate(subject);
    }

    /**
     * Returns a picture's bytes, sealed for a private space's picture.
     *
     * @param pictureUuid The picture.
     * @return The bytes, null if this server has no such picture.
     */
    public static byte[] read(UUID pictureUuid)
    {
        return DatabaseConnection.queryOne("SELECT image FROM pictures WHERE picture_uuid=?", resultSet -> resultSet.getBytes("image"), pictureUuid);
    }

    /**
     * Returns whether a picture is a subject's current one.
     *
     * @param subject The subject.
     * @param pictureUuid The picture.
     * @param hash Its hash, null for a private space's.
     * @return True if it is.
     */
    public static boolean isCurrent(String subject, UUID pictureUuid, byte[] hash)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM pictures WHERE subject=? AND picture_uuid=? AND hash<=>?", subject, pictureUuid, hash) > 0;
    }

    /**
     * Returns a subject's picture.
     *
     * @param subject The subject.
     * @return The picture, null if none.
     */
    public static Picture get(String subject)
    {
        return getMany(List.of(subject)).get(subject);
    }

    /**
     * Returns the pictures of many subjects with one query for those not cached.
     *
     * @param subjects The subjects.
     * @return The pictures by subject; subjects without one are left out.
     */
    public static Map<String, Picture> getMany(Collection<String> subjects)
    {
        Map<String, Picture> found = new HashMap<>();
        Set<String> missing = new LinkedHashSet<>();
        for(String subject : subjects)
        {
            Optional<Picture> cached = CACHE.getIfPresent(subject);
            if(cached == null)
            {
                missing.add(subject);
            }
            else
            {
                cached.ifPresent(picture -> found.put(subject, picture));
            }
        }

        if(!missing.isEmpty())
        {
            long changes = CHANGES.get();
            List<String> read = List.copyOf(missing);
            List<Object[]> rows = DatabaseConnection.query("SELECT subject, picture_uuid, hash, size FROM pictures WHERE hash IS NOT NULL AND subject IN (?)",
                    resultSet ->
                    new Object[]{resultSet.getString("subject"), new Picture(DatabaseConnection.uuid(resultSet, "picture_uuid"), resultSet.getBytes("hash"),
                            resultSet.getLong("size"), null)}, missing);
            for(Object[] row : rows)
            {
                Picture picture = (Picture) row[1];
                found.put((String) row[0], picture);
                CACHE.put((String) row[0], Optional.of(picture));
                missing.remove((String) row[0]);
            }

            missing.forEach(subject -> CACHE.put(subject, Optional.empty()));
            if(CHANGES.get() != changes)
            {
                CACHE.invalidateAll(read);
            }
        }

        return found;
    }

    /**
     * Creates the exception used to refuse a picture operation for a validation problem.
     *
     * @param problem The picture validation problem that caused the refusal.
     * @return A SocialboxException with PICTURE_INVALID and the problem name as the refusal reason.
     */
    public static SocialboxException refusal(PictureProblem problem)
    {
        return new SocialboxException(StandardError.PICTURE_INVALID, "The image cannot be a display picture (" + problem.getName() + ")",
                Map.of("reason", problem.getName()));
    }
}
