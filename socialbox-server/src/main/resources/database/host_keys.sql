create table if not exists host_keys
(
    domain      varchar(253)     not null comment 'The domain the key belongs to',
    fingerprint binary(32)       not null comment 'The pinned host key fingerprint, SHA-256(str(algorithm) || lp(raw))',
    expires     bigint default 0 not null comment 'The expiry of the key in seconds since the epoch, 0 for never',
    pinned      bigint           not null comment 'When the key was pinned (ms)',
    primary key (domain, fingerprint)
    )
    comment 'Host key fingerprints pinned for other domains; a key in a DNS record is only trusted when pinned or endorsed by a pinned key';

