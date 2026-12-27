create table if not exists space_signers
(
    space_id bigint     not null comment 'The public or personal board, or public chat (its internal id)',
    signer   binary(32) not null comment 'The SHA-256 of the session key that signed something the space holds',
    first    blob       not null comment 'The first standing of the key its home server signed (MessagePack)',
    newest   blob       not null comment 'The newest one',
    issued   bigint     not null comment 'When the newest one was issued (ms)',
    primary key (space_id, signer)
    )
    comment 'Shows whose session keys signed what a public space holds, once the account and its log are gone';

