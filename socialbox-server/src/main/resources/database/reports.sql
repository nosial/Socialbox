create table if not exists reports
(
    subject         varchar(400)  not null comment 'What is reported, as its notification topic (report:<account> or report:<space>#<item>)',
    reporter        varchar(300)  not null comment 'Who reported it',
    reporter_domain varchar(255)  not null comment 'The reporter''s domain, whose reporters count at most reports.per_domain times',
    reason          varchar(32)   not null comment 'spam, harassment, illegal, impersonation or other',
    note            varchar(1024) null comment 'What the reporter added, shown to the server''s reviewers',
    created         bigint        not null comment 'When it was last reported (ms); reports older than 30 days are dropped',
    primary key (subject, reporter)
    )
    comment 'Abuse reports, counted per reporter and subject';

create index if not exists reports_created_index
    on reports (created);

