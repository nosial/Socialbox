create table if not exists container_refs
(
    container varchar(400) not null comment 'The space whose container holds the file',
    file_uuid uuid         not null comment 'The file referenced',
    item_uuid uuid         not null comment 'The post, comment, message or sealed record that references it',
    primary key (container, file_uuid, item_uuid)
    )
    comment 'Which content references which container file; files nothing references are deleted';

create index if not exists container_refs_item_index
    on container_refs (container, item_uuid);

