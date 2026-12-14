create table if not exists space_log
(
    space_id bigint     not null comment 'The board or group chat (its internal id)',
    seq      bigint     not null comment 'The entry''s position in the log',
    entry    mediumblob not null comment 'The signed entry (MessagePack)',
    modseq   bigint     not null comment 'Its position in the space''s change sequence',
    primary key (space_id, seq)
    )
    comment 'The signed, hash-chained governance logs of public and personal boards and public group chats';

create index if not exists space_log_modseq_index
    on space_log (space_id, modseq);

