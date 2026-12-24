create table if not exists space_epochs
(
    space_id   bigint not null comment 'The private space (its internal id)',
    epoch      bigint not null comment 'The epoch',
    access_key text   not null comment 'The epoch''s member access key',
    admin_key  text   not null comment 'The epoch''s administrator key',
    keys_uuid  uuid   null comment 'The set of key slots its rekey took, null for the first epoch',
    base       bigint default 0 not null comment 'The epoch the rekey started from, 0 for the first epoch',
    created    bigint not null comment 'When the epoch started (ms)',
    primary key (space_id, epoch),
    constraint space_epochs_spaces_id_fk
    foreign key (space_id) references spaces (id)
    on delete cascade
    )
    comment 'The public keys of private spaces'' epochs';

