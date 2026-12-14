create table if not exists direct_chats
(
    account_uuid uuid         not null comment 'The local account',
    chat_uuid    uuid         not null comment 'The direct chat',
    peer         varchar(300) not null comment 'The other account, where its events are delivered',
    alias_key    char(64)     null comment 'SHA-256 (hex) of the canonical alias a bot speaks for in the chat, null for none',
    created      bigint       not null comment 'When the account registered it (ms)',
    primary key (account_uuid, chat_uuid),
    constraint direct_chats_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Direct chats accounts registered: what the server needs to route their sealed events, and nothing more';

create index if not exists direct_chats_peer_index
    on direct_chats (account_uuid, peer, alias_key);

