-- Spring Modulith (JPA event publication registry, 1.3.x) keeps in-flight events here so a crash
-- between two steps never loses an investigation. Schema is owned by Flyway, not Hibernate.
create table if not exists event_publication (
    id               uuid                     not null,
    listener_id      text                     not null,
    event_type       text                     not null,
    serialized_event text                     not null,
    publication_date timestamp with time zone not null,
    completion_date  timestamp with time zone,
    primary key (id)
);
create index if not exists event_publication_serialized_event_hash_idx on event_publication using hash (serialized_event);
create index if not exists event_publication_by_completion_date_idx on event_publication (completion_date);
