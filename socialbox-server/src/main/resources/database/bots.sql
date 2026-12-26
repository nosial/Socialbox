create table if not exists bots
(
    bot_account_uuid   uuid   not null comment 'The bot''s account'
    primary key,
    owner_account_uuid uuid   null comment 'The account that owns it, null for the server itself; known to this server only',
    account_key        text   not null comment 'The bot''s account key, sealed under the server''s internal key',
    enabled            text   not null comment 'The features its owner enabled, comma separated',
    commands           blob   null comment 'The commands it answers (MessagePack)',
    requirements       blob   null comment 'What it asks for of spaces and users (MessagePack), null for nothing',
    created            bigint not null comment 'When it was created (ms)',
    constraint bots_bot_fk
    foreign key (bot_account_uuid) references accounts (uuid)
    on update cascade on delete cascade,
    constraint bots_owner_fk
    foreign key (owner_account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Bots: accounts made and owned by other accounts, whose keys this server holds';

create index if not exists bots_owner_index
    on bots (owner_account_uuid);

alter table bots modify owner_account_uuid uuid null comment 'The account that owns it, null for the server itself; known to this server only';
