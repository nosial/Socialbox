create table if not exists boards
(
    id       bigint                not null comment 'The internal id its child rows key on; never leaves the server',
    address  varchar(320)          not null comment 'The board, !name@domain'
    primary key,
    name     varchar(64)           not null comment 'The board name',
    type     varchar(16)           not null comment 'personal, community or private',
    settings blob                  null comment 'The settings (MessagePack) as the log sets them; null for private boards',
    log_seq  bigint     default -1 not null comment 'The seq of the log''s head, -1 while empty',
    log_hash binary(32)            null comment 'The hash of the log''s head',
    owner    varchar(300)          null comment 'The owner, as the log sets it (public boards)',
    admins   bigint     default 0  not null comment 'The number of administrators',
    posts    bigint     default 0  not null comment 'The number of posts',
    bytes    bigint     default 0  not null comment 'The sealed bytes of a private board''s records and files, or of a public board''s files uploaded by other domains',
    listed   tinyint(1) default 0  not null comment 'Whether the board is in the directory',
    withheld tinyint(1) default 0  not null comment 'Whether the server withheld it (management); its log and name stay, its content is gone',
    modseq   bigint     default 0  not null comment 'The last position of the board''s change sequence',
    created  bigint                not null comment 'When the board was created (ms)',
    constraint boards_id_unique
    unique (id)
    )
    comment 'Boards hosted by this server: public and personal boards as their logs describe them, private ones as opaque streams';

create index if not exists boards_listed_index
    on boards (listed, type);

create index if not exists boards_name_index
    on boards (name);

create index if not exists boards_owner_index
    on boards (owner, type);

