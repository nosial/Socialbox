create table if not exists account_log
(
    account_uuid uuid        not null comment 'The local account the entry belongs to',
    seq          bigint      not null comment 'The position of the entry in the log',
    type         varchar(32) not null comment 'The entry type, for the per-day limits',
    entry        mediumblob  not null comment 'The signed entry (MessagePack)',
    created      bigint      not null comment 'When the override window of the entry began (ms). An imported entry keeps its own time',
    arrived      bigint      not null comment 'When the entry was stored here (ms)',
    constraint account_log_account_uuid_seq_uindex
    unique (account_uuid, seq) comment 'The primary key of the Account UUID',
    constraint account_log_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Account logs of local accounts: signed entries the server verifies and stores but cannot write';

create index if not exists account_log_account_uuid_created_index
    on account_log (account_uuid, created)
    comment 'The account uuid index';

