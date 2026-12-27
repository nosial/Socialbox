create table if not exists account_erasures
(
    account_uuid uuid   not null comment 'The account to erase'
    primary key,
    erase_at     bigint not null comment 'When it is erased (ms)',
    requested    bigint not null comment 'When the erasure was asked (ms)',
    session_uuid uuid   null comment 'The session that asked, null for what a moved account left here',
    constraint account_erasures_accounts_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Erasures accounts asked for, and of what moved accounts left, each waiting until it is due';

create index if not exists account_erasures_erase_at_index
    on account_erasures (erase_at);

