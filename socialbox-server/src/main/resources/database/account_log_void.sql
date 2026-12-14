create table if not exists account_log_void
(
    account_uuid uuid       not null comment 'The local account the entry belonged to',
    seq          bigint     not null comment 'The position the entry held in the log',
    entry        mediumblob not null comment 'The signed entry (MessagePack)',
    voided       bigint     not null comment 'When an override replaced it (ms)',
    primary key (account_uuid, seq, voided),
    constraint account_log_void_accounts_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Account log entries the recovery key overrode (section 5.3), kept as evidence of the fork';

