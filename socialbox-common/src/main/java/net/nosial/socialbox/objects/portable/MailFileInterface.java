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

package net.nosial.socialbox.objects.portable;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.files.SocialboxFileFormat;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A message saved as a self-contained file, the {@code socialbox-mail} type of the core's file container (MessagePack,
 * optionally sealed under a passphrase). It is made on the recipient's device once the message arrived and was opened,
 * and it holds the exact bytes the sender signed, so any client opens it later without a server and checks that
 * nothing changed.
 *
 * @param origin The domain that delivered it.
 * @param received When it arrived (ms).
 * @param summary The encoded summary, as signed.
 * @param stamp The sender's stamp.
 * @param message The encoded message, as signed.
 * @param verified Whether the stamp's signer was a session of the sender's account log when exported.
 * @param exported When the file was made (ms).
 * @param files The attachments' bytes, empty when not embedded.
 * @param authors The sender's account log, so the stamp's signer checks offline too.
 */
public record MailFileInterface(PeerAddress recipient, String origin, long received, byte[] summary, InboxStamp stamp, byte[] message, boolean verified,
                                long exported, List<EmbeddedFile> files, List<AuthorProof> authors) implements PortableFileInterface
{
    public MailFileInterface
    {
        files = files == null ? List.of() : List.copyOf(files);
        authors = authors == null ? List.of() : List.copyOf(authors);
    }

    @Override
    public String mime()
    {
        return SocialboxFileFormat.MAIL;
    }

    /**
     * Reads a file.
     *
     * @param bytes The file's bytes.
     * @param passphrase The passphrase, needed if it is sealed.
     * @return The file.
     * @throws SocialboxException If it is not a mail file, the passphrase is wrong, or it is malformed.
     */
    public static MailFileInterface fromBytes(byte[] bytes, String passphrase)
    {
        try
        {
            return (MailFileInterface) PortableFileInterface.read(bytes, passphrase);
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed mail file", e);
        }
    }

    /**
     * Returns the decoded summary.
     *
     * @return The summary.
     */
    public MessageSummary decodeSummary()
    {
        return Capnp.decode(this.summary, MessageSummary.class, Capnp.MAX_UNPACKED);
    }

    /**
     * Returns the decoded message.
     *
     * @return The message.
     */
    public Message decodeMessage()
    {
        return Capnp.decode(this.message, Message.class, Capnp.MAX_UNPACKED);
    }

    @Override
    public boolean check()
    {
        if(this.stamp == null || !this.stamp.verifySignature() || !this.stamp.recipient().equals(this.recipient) ||
                !Arrays.equals(Cryptography.hash(this.summary), this.stamp.summarySha256()) ||
                !Arrays.equals(Cryptography.hash(this.message), this.stamp.bodySha256()))
        {
            return false;
        }

        MessageSummary summary = this.decodeSummary();
        Message message = this.decodeMessage();
        return summary != null && message != null && this.stamp.sender().equals(summary.from()) && this.stamp.sender().equals(message.from()) &&
                Objects.equals(this.stamp.messageUuid(), message.messageUuid()) && message.type() == summary.type() &&
                this.files.stream().allMatch(file -> file.isWellFormed() &&
                        message.attachments().stream().anyMatch(reference -> reference.fileUuid().equals(file.reference().fileUuid()))) &&
                AuthorProof.of(this.authors, this.stamp.sender()) != null &&
                AuthorProof.of(this.authors, this.stamp.sender()).vouches(this.stamp.signer(), this.stamp.time());
    }

    @Override
    public MailFileInterface withFiles(List<EmbeddedFile> files)
    {
        return new MailFileInterface(this.recipient, this.origin, this.received, this.summary, this.stamp, this.message, this.verified, this.exported, files, this.authors);
    }

    @Override
    public MailFileInterface withAuthors(List<AuthorProof> authors)
    {
        return new MailFileInterface(this.recipient, this.origin, this.received, this.summary, this.stamp, this.message, this.verified, this.exported, this.files, authors);
    }
}
