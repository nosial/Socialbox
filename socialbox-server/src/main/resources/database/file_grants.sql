create table if not exists file_grants
(
    file_uuid       uuid             not null comment 'The file',
    grantee_address varchar(300)     not null comment 'The peer allowed to download it, local or of another domain',
    created         bigint           not null comment 'When the grant was made (ms)',
    expires         bigint default 0 not null comment 'When the grant ends (ms), 0 for never',
    primary key (file_uuid, grantee_address),
    constraint file_grants_files_file_id_fk
    foreign key (file_uuid) references files (file_uuid)
    on update cascade on delete cascade
    )
    comment 'Per-peer download access to files, given by their owners';

