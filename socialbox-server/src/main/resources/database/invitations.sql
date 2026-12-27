create table if not exists invitations
(
    uuid         uuid             not null comment 'The invitation identifier'
    primary key,
    account_uuid uuid             null comment 'The account that created it, null for the server itself',
    code_hash    binary(32)       not null comment 'H(str("SB invitation") || lp(code bytes)); the code itself is never stored',
    max_uses     bigint           not null comment 'How many accounts may register with it, 0 for any number',
    uses         bigint default 0 not null comment 'How many did',
    expires      bigint           not null comment 'When its code stops working (ms), 0 for never',
    created      bigint           not null comment 'When it was created (ms)',
    constraint invitations_code_hash_uindex
    unique (code_hash),
    constraint invitations_accounts_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Invitations that admit accounts while registration is off';

alter table invitations modify account_uuid uuid null comment 'The account that created it, null for the server itself';

