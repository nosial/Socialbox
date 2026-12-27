create table if not exists space_slots
(
    space_id      bigint     not null comment 'The private space (its internal id)',
    epoch         bigint     not null comment 'The epoch whose secrets it holds',
    keys_uuid     uuid       not null comment 'The set it belongs to, so rekeys prepared at once do not mix theirs',
    tag           binary(16) not null comment 'What its account finds it by',
    encapsulation blob       not null comment 'The key encapsulation to the account''s encryption key',
    wrapped_key   blob       not null comment 'The sealed secrets',
    base          bigint     not null comment 'The epoch whose member secret the tag derives from',
    created       bigint     not null comment 'When it was stored (ms)',
    primary key (space_id, epoch, keys_uuid, tag),
    constraint space_slots_spaces_id_fk
    foreign key (space_id) references spaces (id)
    on delete cascade
    )
    comment 'The secrets of private spaces'' epochs, sealed to accounts this server does not learn';

create index if not exists space_slots_created_index
    on space_slots (created);

