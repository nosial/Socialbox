create table if not exists spaces
(
    id         bigint                        not null comment 'The internal id its child rows key on; never leaves the server',
    address    varchar(320)                  not null comment 'The private space, !<sha256>@domain (board) or #<sha256>@domain (group chat)'
    primary key,
    type       varchar(16)                   not null comment 'board or chat',
    nonce      binary(16)                    not null comment 'The creation nonce its keys and name derive from',
    epoch      bigint     default 1          not null comment 'The current epoch',
    owner_key  text                          not null comment 'The owner key, which rekeys and purges in any epoch',
    bytes      bigint     default 0          not null comment 'The sealed bytes of its records and files',
    file_bytes bigint     default 0          not null comment 'The sealed bytes of its files, at most half of its limit so records always have room',
    cleanup    bigint     default 1209600000 not null comment 'Auto Cleanup: content records older than this are removed (ms), 0 for never',
    deleted    bigint     default 0          not null comment 'When its owner deleted it (ms), 0 while it lives',
    withheld   tinyint(1) default 0          not null comment 'Whether the server withheld it (management), which also deleted it',
    modseq     bigint     default 0          not null comment 'The last position of its record stream',
    created    bigint                        not null comment 'When it was created (ms)',
    constraint spaces_id_unique
    unique (id)
    )
    comment 'Private spaces (private boards and group chats): all the server knows of them is keys, sizes and times';

