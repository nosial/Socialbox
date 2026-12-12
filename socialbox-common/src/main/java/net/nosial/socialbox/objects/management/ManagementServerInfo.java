package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;

/**
 * What a server holds, as its administrators see it. Counts of function sets the server does not run are 0.
 *
 * @param domain The server's domain.
 * @param capabilities The function sets it runs, as its server information lists them.
 * @param administrators The administrators its configuration names.
 * @param accounts The active accounts, bots included.
 * @param pendingAccounts The registrations not finished yet.
 * @param disabledAccounts The disabled accounts.
 * @param bots The bots.
 * @param sessions The open sessions of local accounts.
 * @param files The completed files.
 * @param fileBytes The bytes of the completed files.
 * @param boards The public and personal boards.
 * @param chats The public group chats.
 * @param privateSpaces The private boards and group chats.
 * @param reports The reported subjects.
 */
public record ManagementServerInfo(String domain, List<String> capabilities, List<PeerAddress> administrators, long accounts, long pendingAccounts,
                                   long disabledAccounts, long bots, long sessions, long files, long fileBytes, long boards, long chats,
                                   long privateSpaces, long reports)
{
}
