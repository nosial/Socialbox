create table if not exists chat_members
(
    chat_id bigint       not null comment 'The chat (its internal id)',
    address varchar(300) not null comment 'The member (of any domain)',
    joined  bigint       not null comment 'When it joined (ms)',
    primary key (chat_id, address),
    constraint chat_members_chats_id_fk
    foreign key (chat_id) references chats (id)
    on delete cascade
    )
    comment 'The rosters of public group chats: members are not log entries, so a log stays small however many join';

create index if not exists chat_members_address_index
    on chat_members (address);

create index if not exists chat_members_joined_index
    on chat_members (chat_id, joined, address);

