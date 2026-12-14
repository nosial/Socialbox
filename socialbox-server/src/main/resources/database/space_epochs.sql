create table if not exists space_epochs
(
    space_id   bigint not null comment 'The private space (its internal id)',
    epoch      bigint not null comment 'The epoch',
    access_key text   not null comment 'The epoch''s member access key',
    admin_key  text   not null comment 'The epoch''s administrator key',
    created    bigint not null comment 'When the epoch started (ms)',
    primary key (space_id, epoch),
    constraint space_epochs_spaces_id_fk
    foreign key (space_id) references spaces (id)
    on delete cascade
    )
    comment 'The public keys of private spaces'' epochs';

