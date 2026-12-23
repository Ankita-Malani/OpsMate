-- Function failures arrive as EXCEPTIONS events carrying how many new errors SBA saw since its last poll.
alter table raw_event add column if not exists error_delta bigint not null default 0;

create index if not exists raw_event_app_received_idx on raw_event (app_name, received_at desc);
create index if not exists anomaly_event_app_major_created_idx on anomaly_event (app_name, major, created_at desc);
