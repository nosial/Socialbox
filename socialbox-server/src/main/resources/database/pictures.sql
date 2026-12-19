create table if not exists pictures
(
    subject      varchar(400) not null comment 'Whose picture it is, an account''s address, host@<domain>, or a space''s address'
    primary key,
    picture_uuid uuid         not null comment 'The random identifier readers fetch it by',
    hash         binary(32)   null comment 'The SHA-256 of the image; null for a private space''s picture, which the server cannot open',
    image        mediumblob   not null comment 'The image, or the sealed image of a private space',
    updated      bigint       not null comment 'When the picture was set (ms)',
    constraint pictures_uuid_unique
    unique (picture_uuid)
    )
    comment 'Display pictures, one for each account, space and the server itself';
