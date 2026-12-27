create table if not exists account_receipts
(
    account_uuid uuid       not null comment 'The local account the log belongs to',
    seq          bigint     not null comment 'The seq of the log head the receipt names',
    receipt      mediumblob not null comment 'The transparency proof of that head (MessagePack)',
    primary key (account_uuid, seq),
    constraint account_receipts_accounts_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Override receipts: when the home server of an account took a branch the recovery key signed';

