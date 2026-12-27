create table if not exists invitation_claims
(
    account_uuid    uuid   not null comment 'The pending account'
    primary key,
    invitation_uuid uuid   not null comment 'The invitation it answered with',
    created         bigint not null comment 'When it answered (ms)',
    constraint invitation_claims_accounts_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade,
    constraint invitation_claims_invitations_uuid_fk
    foreign key (invitation_uuid) references invitations (uuid)
    on update cascade on delete cascade
    )
    comment 'Uses of invitations by registrations still under way; deleted once they finish, so nobody learns who invited whom';

