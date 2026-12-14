create table if not exists space_records
(
    space_id    bigint                        not null comment 'The private space (its internal id)',
    record_uuid uuid                          not null comment 'The record',
    epoch       bigint                        not null comment 'The epoch whose content key sealed it',
    class       varchar(16) default 'content' not null comment 'log (kept) or content (subject to the space''s cleanup), as its writer marked it',
    created     bigint      default 0         not null comment 'When it was stored (ms)',
    sealed      mediumblob                    not null comment 'The sealed, padded record',
    modseq      bigint                        not null comment 'Its position in the space''s record stream',
    writer      uuid                          null comment 'The session that stored it, so a full space evicts its busiest writer first',
    primary key (space_id, record_uuid),
    constraint space_records_spaces_id_fk
    foreign key (space_id) references spaces (id)
    on delete cascade
    )
    comment 'The opaque record streams of private spaces';

create index if not exists space_records_cleanup_index
    on space_records (space_id, class, created);

create index if not exists space_records_modseq_index
    on space_records (space_id, modseq);

create index if not exists space_records_writer_index
    on space_records (space_id, writer, created);

