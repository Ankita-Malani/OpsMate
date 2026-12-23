-- Table 1: config captured at application onboarding
create table app_registration (
    id               uuid primary key,
    tenant_id        varchar(100) not null,
    app_name         varchar(200) not null unique,
    error_threshold  int          not null default 10,
    window_minutes   int          not null default 15,
    cooldown_minutes int          not null default 30,
    sources          varchar(200) not null default 'SBA',
    splunk_index     varchar(200),
    cf_app_guid      varchar(100),
    active           boolean      not null default true,
    created_at       timestamptz  not null default now()
);

-- Table 2: raw failure events (purged after opsmate.raw-event-retention-days)
create table raw_event (
    id          uuid primary key,
    event_id    varchar(100) not null unique,
    app_name    varchar(200) not null,
    payload     jsonb        not null,
    received_at timestamptz  not null default now()
);
create index idx_raw_event_received on raw_event (received_at);
create index idx_raw_event_app on raw_event (app_name, received_at);

-- Table 3: investigation summary / result
create table investigation (
    id                  uuid primary key,
    tenant_id           varchar(100) not null,
    app_name            varchar(200) not null,
    trigger_event_id    varchar(100),
    error_count         bigint       not null default 0,
    confidence          varchar(20),
    root_cause          text,
    recommended_actions text,
    where_to_look_next  text,
    model               varchar(100),
    created_at          timestamptz  not null default now()
);
create index idx_investigation_app on investigation (app_name, created_at desc);

-- Chunk table: created by Spring AI (spring.ai.vectorstore.pgvector.initialize-schema=true)
-- as "vector_store" (id, content, metadata jsonb, embedding vector(1536)) with an HNSW index.
-- Modulith event publication table: created by spring.modulith.events.jdbc.schema-initialization.enabled.
