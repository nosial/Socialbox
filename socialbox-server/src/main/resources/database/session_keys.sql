create table if not exists session_keys
(
    account_uuid   uuid       not null comment 'The account',
    recipient_hash binary(32) not null comment 'The recipient key fingerprint, SHA-256(str(algorithm) || lp(raw))',
    recipient      text       not null comment 'A session signing key, or the account kex key',
    generation     bigint     null comment 'The newest generation in the key box, null without a box',
    key_box        blob       null comment 'The sealed root secrets (MessagePack); only the recipient can open it',
    last_active    bigint     not null comment 'When the session was last used here (ms); only availability depends on it',
    primary key (account_uuid, recipient_hash),
    constraint session_keys_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'One row per active session key (and the account kex key): its key box and server-side activity';

create index if not exists session_keys_last_active_index
    on session_keys (last_active);

