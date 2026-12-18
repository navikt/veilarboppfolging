create table bigquery_outbox
(
    id         bigserial primary key,
    table_name varchar                               not null,
    row_json   jsonb                                 not null,
    created_at timestamptz default current_timestamp not null,
    updated_at timestamptz default current_timestamp not null,
    attempts   int         default 0                 not null,
    last_error text
);

create index bigquery_outbox_attempts_idx on bigquery_outbox (attempts, id);
