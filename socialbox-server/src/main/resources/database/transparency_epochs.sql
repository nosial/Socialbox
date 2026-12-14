create table if not exists transparency_epochs
(
    idx      bigint     not null comment 'The map''s place in the history'
    primary key,
    map_root binary(32) not null comment 'The root of the map of account log heads',
    created  bigint     not null comment 'When the map was committed (ms)'
    )
    comment 'The history of this domain''s transparency map: one root per change, rebuilt into a Merkle log at startup';

