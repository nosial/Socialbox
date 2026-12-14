create table if not exists database_metadata
(
    name  varchar(64)  not null comment 'The metadata key'
    primary key,
    value varchar(256) not null comment 'The metadata value'
    )
    comment 'Key and value metadata of the database, such as the schema version';


create sequence if not exists space_ids comment 'The internal ids of boards, public chats and private spaces, which their child rows key on';