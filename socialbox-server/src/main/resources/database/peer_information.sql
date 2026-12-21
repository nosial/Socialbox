create table if not exists peer_information
(
    account_uuid uuid                                                                                                                                                       not null comment 'The account the field belongs to',
    name         enum ('DISPLAY_NAME', 'FIRST_NAME', 'MIDDLE_NAME', 'LAST_NAME', 'EMAIL_ADDRESS', 'PHONE_NUMBER', 'BIRTHDAY', 'URL', 'STATUS', 'LAST_SEEN', 'ACCENT_COLOR', 'BIOGRAPHY', 'LOCATION') not null comment 'The field name',
    value        text                                                                                                                                                       not null comment 'The field value',
    privacy      enum ('PUBLIC', 'CONTACTS', 'PRIVATE') default 'PRIVATE'                                                                                                   not null comment 'Who other peers may see the field',
    primary key (account_uuid, name),
    constraint peer_information_peers_uuid_fk
    foreign key (account_uuid) references accounts (uuid)
    on update cascade on delete cascade
    )
    comment 'Profile information fields';

