create table if not exists authentication_factors
(
    account_uuid   uuid                     not null comment 'The account the factor belongs to',
    type           enum ('password', 'otp') not null comment 'The type of factor',
    secret         varchar(255)             not null comment 'password: Argon2id hash of the authenticator (the password itself is never sent); otp: the TOTP secret, encrypted with the server internal key (base64url)',
    last_used_step bigint default 0         not null comment 'otp: the time step of the last accepted code; older and equal steps are rejected',
    updated        bigint                   not null comment 'When the factor was set (ms)',
    primary key (account_uuid, type),
    constraint authentication_factors_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Second factors of accounts: a password and a one-time password secret';

