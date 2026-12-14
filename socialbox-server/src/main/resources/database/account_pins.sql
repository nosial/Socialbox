create table if not exists account_pins
(
    address varchar(300) not null comment 'The account of another domain'
    primary key,
    seq     bigint       not null comment 'The seq of the pinned account log head',
    hash    varchar(64)  not null comment 'The hash of the pinned head (base64url)',
    updated bigint       not null comment 'When the pin last moved (ms)'
    )
    comment 'Account log heads of remote accounts this server has seen; a remote log is only accepted if it extends its pin';

