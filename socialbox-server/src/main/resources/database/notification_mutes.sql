create table if not exists notification_mutes
(
    address     varchar(300) not null comment 'The account (of any domain) that unsubscribed',
    thread_uuid char(36)     not null comment 'The notification thread of this server (a version 8 UUID, kept as text)',
    created     bigint       not null comment 'When (ms)',
    primary key (address, thread_uuid)
    )
    comment 'Notification threads of this server accounts unsubscribed from; nothing is queued for them';

create index if not exists notification_mutes_created_index
    on notification_mutes (created);

