-- One row per anomaly evaluation (major or not), so the UI can show everything that was detected.
create table anomaly_event (
    id          uuid primary key,
    event_id    varchar(100) not null,
    tenant_id   varchar(100) not null,
    app_name    varchar(200) not null,
    error_count bigint       not null,
    threshold   int          not null,
    major       boolean      not null,
    stats       jsonb        not null default '[]',
    created_at  timestamptz  not null default now()
);
create index idx_anomaly_event_app on anomaly_event (app_name, created_at desc);
create index idx_anomaly_event_created on anomaly_event (created_at desc);

-- Investigation keeps the evidence it was based on, the triggering anomaly and the AI-proposed action.
alter table investigation add column evidence text;
alter table investigation add column anomaly_event_id uuid;
alter table investigation add column proposed_action varchar(50);
create index idx_investigation_created on investigation (created_at desc);

-- Human-approved remediation lifecycle: PROPOSED -> APPROVED|REJECTED -> EXECUTING -> SUCCEEDED|FAILED
create table remediation (
    id               uuid primary key,
    investigation_id uuid         not null,
    tenant_id        varchar(100) not null,
    app_name         varchar(200) not null,
    action           varchar(50)  not null,
    status           varchar(20)  not null,
    description      text,
    proposed_at      timestamptz  not null default now(),
    decided_by       varchar(200),
    decided_at       timestamptz,
    executed_at      timestamptz,
    result           text
);
create index idx_remediation_status on remediation (status, proposed_at desc);
create index idx_remediation_investigation on remediation (investigation_id);
