create table if not exists name_holds
(
    name_hash binary(32) not null comment 'H(address) of an erased account, the only thing kept of it'
    primary key,
    until     bigint     not null comment 'When the name may be registered again (ms)'
    )
    comment 'Names of erased accounts nobody may register for a while, so nobody passes for them';

