create table if not exists blocks
(
    account_uuid uuid       not null comment 'The local account the block list belongs to',
    seq          bigint     not null comment 'The position of the entry in the list',
    tag          char(64)   not null comment 'HMAC of the blocked address under the account''s block salt (hex); never the address',
    blocked      tinyint(1) not null comment 'Whether the entry blocks (1) or lifts a block (0)',
    entry        blob       not null comment 'The signed, chained entry (MessagePack)',
    created      bigint     not null comment 'When the entry was stored (ms)',
    primary key (account_uuid, seq),
    constraint blocks_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Block lists: blinded tags signed and chained by the account; the server enforces them but holds no address';

