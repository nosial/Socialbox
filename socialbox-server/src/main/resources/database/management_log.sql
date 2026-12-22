create table if not exists management_log
(
    uuid    uuid          not null comment 'The entry'
    primary key,
    actor   varchar(300)  not null comment 'The administrator who acted',
    method  varchar(64)   not null comment 'The management method called',
    target  varchar(400)  not null comment 'What it acted on: an address, space or report subject',
    detail  varchar(1024) null comment 'What it changed, null if the method says it all',
    reason  varchar(500)  null comment 'Why, as the administrator put it',
    created bigint        not null comment 'When (ms)'
    )
    comment 'The actions this server''s administrators took (management), readable by every administrator';

create index if not exists management_log_created_index
    on management_log (created);

