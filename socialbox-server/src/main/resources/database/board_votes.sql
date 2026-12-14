create table if not exists board_votes
(
    board_id  bigint       not null comment 'The board (its internal id)',
    item_uuid uuid         not null comment 'The item voted on',
    voter     varchar(300) not null comment 'The voter',
    value     int          not null comment '1, -1 or 0',
    vote      blob         not null comment 'The signed vote (MessagePack)',
    primary key (board_id, item_uuid, voter),
    constraint board_votes_boards_id_fk
    foreign key (board_id) references boards (id)
    on delete cascade
    )
    comment 'The signed votes of public and personal boards, one per item and voter';

create index if not exists board_votes_voter_index
    on board_votes (board_id, voter);

