create table if not exists accounts
(
    uuid             uuid                                                                           not null comment 'The unique identifier of the account'
    primary key,
    username         varchar(32)                                                                    not null comment 'The username, unique on this server',
    account_key      text                                                                           not null comment 'The account public key (typed key) that signs the account log',
    registration_key text                                                                           null comment 'The session key that started a pending registration; only it may continue it',
    status           enum ('PENDING', 'ACTIVE', 'SUSPENDED', 'DISABLED', 'MOVED') default 'PENDING' not null comment 'The account status',
    flags            text                                                                           null comment 'Comma separated peer flags',
    discoverable     tinyint(1)                                                   default 0         not null comment 'Whether anyone may resolve the account and write to it without a reach pass',
    reach_key        varbinary(128)                                                                 null comment 'The key reach passes of the account are checked with, sealed with the server''s internal key',
    block_salt       varbinary(128)                                                                 null comment 'The key the tags of the account''s block list are made under, sealed with the server''s internal key',
    created          bigint                                                                         not null comment 'When the account was created (ms)',
    updated          bigint                                                                         not null comment 'When the account was last updated (ms)',
    constraint peers_username_uindex
    unique (username)
    )
    comment 'Local accounts';

