create table if not exists transparency_heads
(
    domain varchar(253) not null comment 'The other domain'
    primary key,
    head   blob         not null comment 'The newest transparency head it signed that extends the ones before (MessagePack)'
    )
    comment 'What other domains'' transparency logs looked like from here, so their users can compare';

