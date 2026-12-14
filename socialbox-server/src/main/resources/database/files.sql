create table if not exists files
(
    file_uuid          uuid                 not null comment 'The file''s random identifier'
    primary key,
    owner_address      varchar(300)         null comment 'The account that uploaded the file, local or of another domain; null for an anonymous upload',
    owner_session      uuid                 null comment 'The session that uploaded the file anonymously (into a private board''s container)',
    owner_account_uuid uuid                 null comment 'The local account that owns the file and pays its quota; null for a remote uploader',
    container          varchar(400)         null comment 'The container the file belongs to (a space''s address, or a direct chat''s UUID); null for the owner''s own files',
    chunk_size         bigint               not null comment 'The plaintext size of every chunk but the last',
    chunk_count        bigint               not null comment 'The number of chunks',
    final_size         bigint               not null comment 'The sealed size of the last chunk',
    sealed_size        bigint               not null comment 'The sealed size of the whole file, as counted against the quota',
    status             varchar(16)          not null comment 'uploading, complete or deleted (blobs awaiting removal)',
    created            bigint               not null comment 'When the upload started (ms)',
    completed          bigint     default 0 not null comment 'When the upload completed (ms), 0 if not yet',
    expires            bigint     default 0 not null comment 'When an unfinished upload is dropped (ms)',
    published          tinyint(1) default 0 not null comment 'Whether the owner published the file as a display picture: anyone may read it',
    keep               tinyint(1) default 0 not null comment 'Whether a private space''s owner marked the file as its picture: never auto-cleaned',
    constraint files_peers_uuid_fk
    foreign key (owner_account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Hosted files: only their owner, place, sealed shape and state; names, types and keys never reach the server';

create index if not exists files_completed_index
    on files (status, completed);

create index if not exists files_container_index
    on files (container);

create index if not exists files_owner_index
    on files (owner_account_uuid, created);

create index if not exists files_status_index
    on files (status, expires);

