create table if not exists sessions
(
    uuid                uuid                 not null comment 'The session identifier'
    primary key,
    address             varchar(300)         null comment 'The address the session acts as',
    account_uuid        uuid                 null comment 'The local account; null for anonymous sessions and sessions of other domains',
    identity_key        text                 null comment 'The key that signs the session handshakes (session or host key)',
    identity_key_hash   binary(32)           null comment 'The identity key fingerprint, SHA-256(str(algorithm) || lp(raw)), for lookups',
    client_name         varchar(64)          not null comment 'The client software name',
    client_version      varchar(32)          not null comment 'The client software version',
    session_keys        blob                 null comment 'The transport keys, encrypted with the server internal key; null once they were too old',
    keys_created        bigint               not null comment 'When the handshake that made the transport keys ended (ms)',
    device_uuid         uuid                 not null comment 'The first session identifier of the device, which renewals keep',
    previous_uuid       uuid                 null comment 'The session this one renewed; null for none',
    flags               text                 null comment 'Comma separated session flags',
    authenticated       tinyint(1) default 0 not null comment 'Whether every challenge is completed',
    client_seq_reserved bigint     default 0 not null comment 'Client sequence numbers up to this are rejected after a restart',
    server_seq_reserved bigint     default 0 not null comment 'Server sequence numbers up to this may have been used',
    standing_expires    bigint               null comment 'When the standing of a remote peer session expires (ms)',
    created             bigint               not null comment 'When the session was created (ms)',
    last_request        bigint               not null comment 'When the session was last used (ms), persisted at most once a minute',
    updates             blob                 null comment 'The update streams and event types the session selected (MessagePack), null for the defaults',
    push                varbinary(640)       null comment 'The push endpoint that wakes the session while it does not listen, sealed with the server internal key; null for none',
    visit               blob                 null comment 'What the session of another domain signed to let this server ask its home server about it (MessagePack), null for others',
    constraint sessions_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Sessions';

create index if not exists sessions_identity_key_index
    on sessions (identity_key_hash);

create index if not exists sessions_last_request_index
    on sessions (last_request);

create index if not exists sessions_previous_uuid_index
    on sessions (previous_uuid);

create index if not exists sessions_keys_created_index
    on sessions (keys_created);
