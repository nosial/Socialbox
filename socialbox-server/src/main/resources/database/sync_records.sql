create table if not exists sync_records
(
    account_uuid uuid                 not null comment 'The account owning the record',
    record_id    binary(32)           not null comment 'The opaque record identifier, a MAC the server cannot invert',
    revision     bigint               not null comment 'The revision, starting at 1',
    generation   bigint               not null comment 'The root secret generation the value is sealed under',
    value        mediumblob           null comment 'The sealed, padded value; null for a deleted record (tombstone)',
    deleted      tinyint(1) default 0 not null comment 'Whether the record is a tombstone',
    modseq       bigint               not null comment 'The record''s position in the account''s change sequence',
    updated      bigint               not null comment 'When the record was last written (ms)',
    primary key (account_uuid, record_id),
    constraint sync_records_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Sealed sync records; the server sees only opaque identifiers, revisions, generations and padded sizes';

create index if not exists sync_records_deleted_index
    on sync_records (account_uuid, deleted, modseq);

create index if not exists sync_records_modseq_index
    on sync_records (account_uuid, modseq);

create index if not exists sync_records_tombstone_index
    on sync_records (deleted, updated);

