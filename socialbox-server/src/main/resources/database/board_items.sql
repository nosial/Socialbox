create table if not exists board_items
(
    board_id      bigint               not null comment 'The board (its internal id)',
    item_uuid     uuid                 not null comment 'The item',
    type          varchar(16)          not null comment 'post or comment',
    parent_uuid   uuid                 null comment 'The item a comment answers',
    root_uuid     uuid                 null comment 'The post of a comment''s thread',
    author        varchar(300)         not null comment 'The author',
    item          blob                 not null comment 'The signed item (MessagePack)',
    content       mediumblob           null comment 'The content (MessagePack) as last edited; null once deleted',
    edit          blob                 null comment 'The signed edit the content comes from (MessagePack)',
    depth         int        default 0 not null comment 'The depth of a comment, 0 for posts',
    upvotes       bigint     default 0 not null comment 'The up votes',
    downvotes     bigint     default 0 not null comment 'The down votes',
    score         bigint as (`upvotes` - `downvotes`) stored comment 'The up votes less the down votes, for the top sort',
    comments      bigint     default 0 not null comment 'The comments under a post',
    deleted       tinyint(1) default 0 not null comment 'Whether the author deleted it',
    withheld      tinyint(1) default 0 not null comment 'Whether the server withheld it (management); its content is gone',
    created       bigint               not null comment 'When it was signed (ms)',
    last_activity bigint     default 0 not null comment 'Posts: the newest comment, edit or vote of the thread (ms), for Auto Cleanup',
    modseq        bigint               not null comment 'The position of its latest change',
    primary key (board_id, item_uuid),
    constraint board_items_boards_id_fk
    foreign key (board_id) references boards (id)
    on delete cascade
    )
    comment 'The signed posts and comments of public and personal boards';

create index if not exists board_items_author_index
    on board_items (board_id, author, created);

create index if not exists board_items_modseq_index
    on board_items (board_id, modseq);

create index if not exists board_items_posts_index
    on board_items (board_id, type, created);

create index if not exists board_items_thread_index
    on board_items (board_id, root_uuid, created);

create index if not exists board_items_top_index
    on board_items (board_id, type, deleted, score, created);

