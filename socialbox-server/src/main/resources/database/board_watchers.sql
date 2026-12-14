create table if not exists board_watchers
(
    board_id  bigint       not null comment 'The board (its internal id)',
    post_uuid uuid         not null comment 'The post (the discussion)',
    address   varchar(300) not null comment 'An account taking part: the post''s author or a commenter',
    since     bigint       not null comment 'When it started taking part (ms)',
    primary key (board_id, post_uuid, address),
    constraint board_watchers_boards_id_fk
    foreign key (board_id) references boards (id)
    on delete cascade
    )
    comment 'Who takes part in each post, to be notified of new comments (unless muted)';

