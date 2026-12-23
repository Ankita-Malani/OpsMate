-- Spring Modulith 2.x event_publication schema (v2): status tracking and resubmission columns.
alter table event_publication add column if not exists status text;
alter table event_publication add column if not exists completion_attempts int;
alter table event_publication add column if not exists last_resubmission_date timestamp with time zone;