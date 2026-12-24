create table if not exists account_pins
(
    address varchar(300) not null comment 'The account of another domain'
    primary key,
    seq     bigint       not null comment 'The seq of the pinned account log head',
    pins    blob         not null comment 'The heads held and since when, and the recovery key at the newest one (MessagePack)',
    account_id varchar(64) not null comment 'The account id of the pinned log (base64url); another one at the address is a new account',
    updated bigint       not null comment 'When the pin last moved (ms)'
    )
    comment 'Account log heads of remote accounts this server has seen; a log of the same account is only accepted if it extends or overrides them';
