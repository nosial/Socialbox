create table if not exists database_metadata
(
    name  varchar(64)  not null comment 'The metadata key'
    primary key,
    value varchar(256) not null comment 'The metadata value'
    )
    comment 'Key and value metadata of the database, such as the schema version';

