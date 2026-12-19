create table if not exists chat_messages
(
    chat_id      bigint               not null comment 'The chat (its internal id)',
    seq          bigint               not null comment 'The message''s position in the chat',
    message_uuid uuid                 null comment 'The message; null for a service message',
    author       varchar(300)         not null comment 'Its author, or the actor of a service message',
    message      blob                 null comment 'The signed message (MessagePack); null for a service message',
    content      mediumblob           null comment 'The newest content (MessagePack); null once deleted',
    edit         blob                 null comment 'The newest signed edit (MessagePack)',
    service      mediumblob           null comment 'What a service message comes from, a signed log entry or roster batch (MessagePack)',
    roster       tinyint(1) default 0 not null comment 'Whether it is a service message of joins and leaves, which chats_roster_max_batches bounds',
    size         bigint               not null comment 'The bytes it counts against the chat''s history',
    deleted      tinyint(1) default 0 not null comment 'Whether its author deleted it',
    withheld     tinyint(1) default 0 not null comment 'Whether the server withheld it (management); its content is gone',
    modseq       bigint               not null comment 'The chat position of its last change',
    created      bigint               not null comment 'When it was signed (ms)',
    primary key (chat_id, seq),
    constraint chat_messages_id_index
    unique (chat_id, message_uuid),
    constraint chat_messages_chats_id_fk
    foreign key (chat_id) references chats (id)
    on delete cascade
    )
    comment 'The messages of public group chats, service messages among them: one row per message; edits, deletions and reactions update it in place';

create index if not exists chat_messages_roster_index
    on chat_messages (chat_id, roster, seq);

create index if not exists chat_messages_modseq_index
    on chat_messages (chat_id, modseq);

