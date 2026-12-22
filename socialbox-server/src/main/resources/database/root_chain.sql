create table if not exists root_chain
(
    account_uuid uuid   not null comment 'The account',
    generation   bigint not null comment 'The generation whose root secret seals the link',
    sealed       blob   not null comment 'The previous generation''s root secret, sealed under this one',
    heads        blob   not null comment 'The sync heads the session that started the generation last verified, sealed under its root secret',
    primary key (account_uuid, generation),
    constraint root_chain_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'The root chain of each account: key boxes carry only the newest root secret, sessions unwind the older ones';

