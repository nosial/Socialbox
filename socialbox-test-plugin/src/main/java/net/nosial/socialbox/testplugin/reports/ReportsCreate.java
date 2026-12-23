package net.nosial.socialbox.testplugin.reports;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.boards.BoardState;
import java.util.stream.Stream;
import java.util.stream.Collectors;
import java.util.UUID;
import java.util.Set;
import java.util.Objects;
import java.util.List;
import java.net.URISyntaxException;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.methods.ReportsMethods;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

@RpcMethod(value = StandardMethod.REPORTS_CREATE, external = true)
@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 20, seconds = 86_400)
public final class ReportsCreate implements MethodInterface<ReportsMethods.ReportsCreate, Boolean>
{
    private static final Set<String> REASONS = Set.of("spam", "harassment", "illegal", "impersonation", "other");
    private static final int MAX_LINK = 2048;

    @Override
    public Boolean execute(RequestContext context, ReportsMethods.ReportsCreate parameters)
    {
        PeerAddress reporter = context.getAddress();
        if(reporter == null || reporter.isHost())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Accounts report, hosts do not");
        }

        if(!REASONS.contains(parameters.reason()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The reason is one of " + String.join(", ", REASONS));
        }

        boolean item = parameters.space() != null || parameters.itemUuid() != null;
        boolean host = parameters.host() != null;
        boolean link = parameters.link() != null;
        boolean mail = parameters.mail() != null && !host;
        boolean message = parameters.message() != null || parameters.content() != null;
        if((item ? 1 : 0) + (mail ? 1 : 0) + (message ? 1 : 0) + (host ? 1 : 0) + (link ? 1 : 0) != 1)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A report names one space's item, mail file, signed message, host or link");
        }

        if((host || link) && !ServerIdentity.isLocal(reporter))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Hosts and links are reported to the reporter's own server");
        }

        Reports.Subject subject = item ? spaceItem(parameters, reporter) : mail ? mail(parameters.mail(), reporter) :
                message ? message(parameters.message(), parameters.content()) : host ? host(parameters.host(), parameters.mail(), reporter) :
                        link(parameters.link());
        if(reporter.equals(subject.author()) || (subject.author() == null && subject.url() == null && reporter.domain().equals(subject.host())))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Accounts do not report themselves or their own server");
        }

        Reports.record(subject, reporter, parameters.reason(), parameters.note());
        return true;
    }

    private static Reports.Subject spaceItem(ReportsMethods.ReportsCreate parameters, PeerAddress reporter)
    {
        String space = parameters.space();
        if(space == null || parameters.itemUuid() == null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A space's item is named by the space and the item");
        }

        try
        {
            if(space.startsWith("#"))
            {
                ChatAddress chat = ChatAddress.parse(space);
                requireSet(FunctionSet.CHATS);
                requirePublicHere(chat.isPrivate(), chat.domain());
                ChatState state = ChatManager.requireReader(chat, reporter);
                ChatMessageView view = ChatManager.messages(chat, List.of(parameters.itemUuid()), reporter).stream().filter(found -> !found.deleted())
                        .findFirst().orElseThrow(() -> new SocialboxException(StandardError.NOT_FOUND, "No such message"));
                return spaceSubject(view.message().author(), chat.toString(), Hotlink.item(chat, parameters.itemUuid()), parameters.itemUuid(),
                        view.content() == null ? null : view.content().text(), state.getOwner(), state.getAdmins().keySet());
            }

            if(space.startsWith("!"))
            {
                BoardAddress board = BoardAddress.parse(space);
                requireSet(FunctionSet.BOARDS);
                requirePublicHere(board.isPrivate(), board.domain());
                BoardState state = BoardManager.requireReader(board, reporter);
                BoardItemView view = BoardManager.items(board, List.of(parameters.itemUuid()), reporter).stream().filter(found -> !found.deleted())
                        .findFirst().orElseThrow(() -> new SocialboxException(StandardError.NOT_FOUND, "No such item"));
                String text = view.content() == null ? null : Stream.of(view.content().title(), view.content().text()).filter(Objects::nonNull)
                        .collect(Collectors.joining("\n"));
                return spaceSubject(view.item().author(), board.toString(), Hotlink.item(board, parameters.itemUuid()), parameters.itemUuid(), text, state.getOwner(),
                        state.getAdmins().keySet());
            }
        }
        catch(IllegalArgumentException e)
        {
            // Falls through to the refusal below
        }

        throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Not the address of a public chat or board");
    }

    private static Reports.Subject spaceSubject(PeerAddress author, String space, Hotlink link, UUID itemUuid, String text, PeerAddress owner, Set<PeerAddress> administrators)
    {
        List<PeerAddress> reviewers = Stream.concat(Stream.of(owner), administrators.stream()).distinct().toList();
        return new Reports.Subject(author, author.domain(), null, "report:" + space + "#" + itemUuid, link, text, reviewers);
    }

    private static boolean vouched(PeerAddress author, TypedKey signer, long time)
    {
        AccountRow account = author == null || !ServerIdentity.isLocal(author) ? null : AccountManager.getAccountByUsername(author.username());
        AccountState state = account == null ? null : AccountLogManager.getState(account);
        AccountSession session = state == null ? null : state.getSession(signer);
        return session != null && session.vouchesFor(time, System.currentTimeMillis());
    }

    private static URI checked(String link)
    {
        if(link == null || link.isEmpty() || link.length() > MAX_LINK)
        {
            return null;
        }

        try
        {
            URI uri = new URI(link);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if(!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null || uri.getHost().isEmpty() || uri.getRawUserInfo() != null)
            {
                return null;
            }

            return new URI(scheme, null, uri.getHost().toLowerCase(Locale.ROOT), uri.getPort(), uri.getPath(), uri.getQuery(), null);
        }
        catch(URISyntaxException e)
        {
            return null;
        }
    }

    private static void requireSet(FunctionSet set)
    {
        if(!Configuration.getCapabilitiesConfiguration().isEnabled(set))
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, "This server does not run " + set.getName());
        }
    }

    private static void requirePublicHere(boolean isPrivate, String domain)
    {
        if(isPrivate || !ServerIdentity.getDomain().equals(domain))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Report a private space's message to its author's server, with the signed message");
        }
    }

    private static Reports.Subject mail(byte[] bytes, PeerAddress reporter)
    {
        MailFileInterface file = mailFile(bytes);
        if(!file.check() || !reporter.equals(file.recipient()) || file.stamp().isFromHost())
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The mail file was not signed by its sender for the reporter");
        }

        PeerAddress sender = file.stamp().sender();
        if(!vouched(sender, file.stamp().signer(), file.stamp().time()))
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The sender is not an account of this server, or did not sign it");
        }

        return new Reports.Subject(sender, sender.domain(), null, "report:" + sender, Hotlink.of(sender), mailText(file), Administrators.addresses(ManagementPermission.REPORTS));
    }

    private static Reports.Subject host(String domain, byte[] bytes, PeerAddress reporter)
    {
        String host = domain.strip().toLowerCase(Locale.ROOT);
        if(!Validate.domain(host))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Not a domain");
        }

        String text = null;
        if(bytes != null)
        {
            MailFileInterface file = mailFile(bytes);
            PeerAddress sender = file.stamp() == null ? null : file.stamp().sender();
            boolean signed = sender != null && sender.domain().equals(host) && reporter.equals(file.recipient()) &&
                    (sender.isHost() ? hostSigned(file) : file.check());
            if(!signed)
            {
                throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The mail file was not signed by " + host + " for the reporter");
            }

            text = mailText(file);
        }

        return new Reports.Subject(null, host, null, "report:" + host, null, text, Administrators.addresses(ManagementPermission.REPORTS));
    }

    private static Reports.Subject link(String value)
    {
        URI link = checked(value);
        if(link == null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Not an http or https link");
        }

        String url = link.toString();
        String topic = "report:link:" + HexFormat.of().formatHex(Cryptography.hash(url.getBytes(StandardCharsets.UTF_8)));
        return new Reports.Subject(null, link.getHost(), url, topic, null, null, Administrators.addresses(ManagementPermission.REPORTS));
    }

    private static boolean hostSigned(MailFileInterface file)
    {
        if(!file.stamp().verifySignature() || !file.stamp().recipient().equals(file.recipient()) ||
                !Arrays.equals(Cryptography.hash(file.summary()), file.stamp().summarySha256()) ||
                !Arrays.equals(Cryptography.hash(file.message()), file.stamp().bodySha256()))
        {
            return false;
        }

        Message message = file.decodeMessage();
        if(message == null || !file.stamp().sender().equals(message.from()))
        {
            return false;
        }

        try
        {
            return Federation.isTrustedHostKey(file.stamp().sender().domain(), file.stamp().signer());
        }
        catch(SocialboxException e)
        {
            return false;
        }
    }

    private static MailFileInterface mailFile(byte[] bytes)
    {
        try
        {
            return MailFileInterface.fromBytes(bytes, null);
        }
        catch(RuntimeException e)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Not an unsealed mail file");
        }
    }

    private static String mailText(MailFileInterface file)
    {
        Message decoded = file.decodeMessage();
        if(decoded == null)
        {
            return null;
        }

        Object text = decoded.content().get("text");
        String body = text instanceof String string ? string : null;
        return decoded.subject() == null ? body : body == null ? decoded.subject() : decoded.subject() + "\n" + body;
    }

    private static Reports.Subject message(ChatMessage message, byte[] content)
    {
        if(message == null || content == null || !message.verifySignature() || !message.matches(content))
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The message is not signed or its content is not what was signed");
        }

        if(!vouched(message.author(), message.signer(), message.time()))
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The author is not an account of this server, or did not sign it");
        }

        ChatContent decoded = Spaces.decodeQuietly(content, ChatContent.class);
        return new Reports.Subject(message.author(), message.author().domain(), null, "report:" + message.author(), Hotlink.of(message.author()), decoded == null ? null : decoded.text(),
                Administrators.addresses(ManagementPermission.REPORTS));
    }
}
