create table if not exists management_log
(
    seq      bigint        not null comment 'The entry''s position, from 1 without a gap'
    primary key,
    previous binary(32)    not null comment 'The hash of the entry before, zero for the first',
    hash     binary(32)    not null comment 'The entry''s hash, so one that was changed or removed shows',
    uuid     uuid          not null comment 'The entry',
    actor    varchar(300)  not null comment 'The administrator who acted',
    method   varchar(64)   not null comment 'The management method called',
    target   varchar(400)  not null comment 'What it acted on: an address, space or report subject',
    detail   varchar(1024) null comment 'What it changed, null if the method says it all',
    reason   varchar(500)  null comment 'Why, as the administrator put it',
    created  bigint        not null comment 'When (ms)',
    constraint management_log_uuid_uindex unique (uuid)
    )
    comment 'The actions this server''s administrators took (management), readable by every administrator';
