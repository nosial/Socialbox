create table if not exists administrators
(
    account_uuid uuid         not null comment 'The promoted account, so the role never passes to a later account of the same name'
    primary key,
    permissions  varchar(255) not null comment 'What it may do, comma separated',
    promoted_by  varchar(300) not null comment 'The administrator who set the permissions last',
    created      bigint       not null comment 'When it was first promoted (ms)',
    updated      bigint       not null comment 'When its permissions last changed (ms)',
    constraint administrators_accounts_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'The administrators promoted over the protocol; those the configuration names are not here';

