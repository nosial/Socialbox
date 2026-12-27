create table if not exists invitation_counts
(
    account_uuid uuid   not null comment 'The account that invites'
    primary key,
    started      bigint not null comment 'When its current period started (ms)',
    admitted     bigint not null comment 'How many accounts registered with its invitations since',
    constraint invitation_counts_accounts_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'How many accounts each account brought in during its current period, never which ones';

