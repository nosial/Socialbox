create table if not exists account_state
(
    account_uuid       uuid             not null comment 'The account'
    primary key,
    sync_modseq        bigint default 0 not null comment 'The last position of the account''s sync change sequence',
    sync_purged_modseq bigint default 0 not null comment 'The highest position of a purged sync tombstone; older cursors must reset',
    sync_records       bigint default 0 not null comment 'The number of live sync records',
    sync_bytes         bigint default 0 not null comment 'The total size of the live sealed sync values',
    sync_tombstones    bigint default 0 not null comment 'The number of sync tombstones not yet purged',
    files              bigint default 0 not null comment 'The number of the account''s files, unfinished uploads included',
    files_bytes        bigint default 0 not null comment 'The sealed bytes of those files',
    files_pending      bigint default 0 not null comment 'The number of unfinished uploads',
    profile_modseq     bigint default 0 not null comment 'The position of the account''s profile as anyone who may resolve it sees it, raised by every such change',
    contact_modseq     bigint default 0 not null comment 'The position of its profile as its contacts see it, raised by every change others may see',
    inbox_accept       int              null comment 'The categories of messages it accepts, a bit set: 1 message, 2 share, 4 invitation, 8 notification, 16 refuses bots; null for the defaults',
    inbox_retention    bigint           null comment 'How long mail every active device archived stays on the server (ms), 0 until deleted',
    updated            bigint default 0 not null comment 'When the settings last changed (ms)',
    constraint account_state_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'One row of counters and settings per account: sync and file quotas, cursors, and which incoming mail it accepts';

