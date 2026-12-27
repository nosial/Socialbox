create table if not exists server_blocks
(
    subject    varchar(300)  not null comment 'The blocked account of another domain, or host@domain for the whole domain'
    primary key,
    account_id varbinary(32) null comment 'The blocked account identifier, so moving does not lift the block; null for a domain or an unknown account',
    note       varchar(500)  null comment 'The administrator''s note',
    actor      varchar(300)  not null comment 'The administrator who placed it',
    created    bigint        not null comment 'When it was placed (ms)'
    )
    comment 'Accounts and domains of other servers this server refuses';

