create table if not exists pictures
(
    subject      varchar(400) not null comment 'Whose picture it is, an account''s address, host@<domain>, a space''s address, or a bot''s address, | and the image''s hash for a picture it shows with aliases'
    primary key,
    picture_uuid uuid         not null comment 'The random identifier readers fetch it by',
    hash         binary(32)   null comment 'The SHA-256 of the image; null for a private space''s picture, which the server cannot open',
    image        mediumblob   not null comment 'The image, or the sealed image of a private space',
    size         int          not null comment 'The bytes of the image',
    updated      bigint       not null comment 'When the picture was set (ms)',
    constraint pictures_uuid_unique
    unique (picture_uuid)
    )
    comment 'Display pictures, one for each account, space and the server itself, and those bots show with aliases';

create index if not exists pictures_usage_index
    on pictures (subject, updated, size);
