create table if not exists pictures
(
    subject   varchar(400) not null comment 'Whose picture: an account''s address, host@<domain>, or a public space''s address'
    primary key,
    file_uuid uuid         not null comment 'The published file',
    reference blob         not null comment 'The file reference (with its key) as readers receive it, MessagePack',
    digest    binary(32)   null comment 'For the host''s picture: the SHA-256 of the configured image, to skip republishing it',
    updated   bigint       not null comment 'When the picture was set (ms)',
    constraint pictures_file_unique
    unique (file_uuid)
    )
    comment 'Display pictures: published files whose references are shown with accounts, spaces and the server itself';

