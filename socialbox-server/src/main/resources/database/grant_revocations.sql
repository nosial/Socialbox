create table if not exists grant_revocations
(
    account_uuid uuid   not null comment 'The local account that revoked',
    seq          bigint not null comment 'The position of the entry in the list',
    grant_uuid   uuid   not null comment 'The revoked trust grant; opaque, names nobody',
    entry        blob   not null comment 'The signed, chained revocation (MessagePack)',
    created      bigint not null comment 'When the entry was stored (ms)',
    primary key (account_uuid, seq),
    constraint grant_revocations_grant_index
    unique (account_uuid, grant_uuid),
    constraint grant_revocations_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Grant revocation lists: opaque grant ids signed and chained by the account; who was trusted is never stored';

