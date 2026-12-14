create table if not exists chats
(
    id         bigint                not null comment 'The internal id its child rows key on; never leaves the server',
    address    varchar(320)          not null comment 'The public group chat, #name@domain'
    primary key,
    name       varchar(64)           not null comment 'The chat name',
    settings   blob                  null comment 'The settings (MessagePack) as the log sets them',
    owner      varchar(300)          null comment 'The owner, as the log sets it',
    log_seq    bigint     default -1 not null comment 'The seq of the log''s head',
    log_hash   binary(32)            null comment 'The hash of the log''s head',
    admins     bigint     default 0  not null comment 'The number of administrators',
    members    bigint     default 0  not null comment 'The number of accounts on the roster',
    seq        bigint     default 0  not null comment 'The newest message''s position',
    modseq     bigint     default 0  not null comment 'The last position of the chat''s change sequence',
    bytes      bigint     default 0  not null comment 'The bytes of its messages, which chats_max_history_bytes bounds',
    file_bytes bigint     default 0  not null comment 'The bytes of files uploaded by other domains, which chats_max_file_bytes bounds',
    listed     tinyint(1) default 0  not null comment 'Whether the chat is in the directory',
    withheld   tinyint(1) default 0  not null comment 'Whether the server withheld it (management); its log and name stay, its content is gone',
    created    bigint                not null comment 'When the chat was created (ms)',
    constraint chats_id_unique
    unique (id)
    )
    comment 'Public group chats hosted by this server, as their logs describe them';

create index if not exists chats_listed_index
    on chats (listed);

create index if not exists chats_name_index
    on chats (name);

create index if not exists chats_owner_index
    on chats (owner);

