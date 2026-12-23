-- Tenant registry hardening: optimistic locking, who/when columns, sane limits, tenant index, append-only audit.

alter table app_registration
    add column if not exists version    bigint      not null default 0,
    add column if not exists updated_at timestamptz not null default now(),
    add column if not exists created_by varchar(200),
    add column if not exists updated_by varchar(200);

-- Normalise legacy rows so the new constraints cannot fail the migration.
update app_registration set error_threshold  = least(greatest(error_threshold, 1), 100000);
update app_registration set window_minutes   = least(greatest(window_minutes, 1), 1440);
update app_registration set cooldown_minutes = least(greatest(cooldown_minutes, 0), 10080);

alter table app_registration
    add constraint chk_app_registration_threshold check (error_threshold between 1 and 100000),
    add constraint chk_app_registration_window    check (window_minutes between 1 and 1440),
    add constraint chk_app_registration_cooldown  check (cooldown_minutes between 0 and 10080);

create index if not exists idx_app_registration_tenant on app_registration (tenant_id, active);

-- Who did what to which registration. Append-only (enforced by trigger below).
create table registration_audit (
    id              uuid primary key,
    registration_id uuid         not null,
    tenant_id       varchar(100) not null,
    app_name        varchar(200) not null,
    action          varchar(30)  not null,
    actor           varchar(200) not null,
    details         jsonb,
    occurred_at     timestamptz  not null default now()
);
create index idx_registration_audit_reg    on registration_audit (registration_id, occurred_at desc);
create index idx_registration_audit_tenant on registration_audit (tenant_id, occurred_at desc);

create or replace function registration_audit_immutable() returns trigger
    language plpgsql as
$$
begin
    raise exception 'registration_audit is append-only';
end
$$;

create trigger trg_registration_audit_immutable
    before update or delete on registration_audit
    for each row execute function registration_audit_immutable();
