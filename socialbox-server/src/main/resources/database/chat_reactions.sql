create table if not exists chat_reactions
(
    chat_id      bigint       not null comment 'The chat (its internal id)',
    message_uuid uuid         not null comment 'The message reacted to',
    reactor      varchar(300) not null comment 'Who reacted',
    reaction     varchar(64)  not null comment 'The emoji',
    item         blob         not null comment 'The signed reaction (MessagePack), so counts can be audited',
    primary key (chat_id, message_uuid, reactor),
    constraint chat_reactions_chats_id_fk
    foreign key (chat_id) references chats (id)
    on delete cascade
    )
    comment 'The newest reaction of each account to each message of public group chats';

create index if not exists chat_reactions_message_index
    on chat_reactions (chat_id, message_uuid, reaction);

