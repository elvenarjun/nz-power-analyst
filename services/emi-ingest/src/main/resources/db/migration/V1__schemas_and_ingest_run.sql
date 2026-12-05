-- market: facts loaded from EMI. ops: bookkeeping for the loader. batch: Spring Batch job history.
create schema if not exists market;
create schema if not exists ops;
create schema if not exists batch;

-- One row per attempt to load one EMI file. The loader skips a file when its last
-- successful run has the same ETag and already covered the requested date window.
create table ops.ingest_run (
    id            bigint generated always as identity primary key,
    dataset       text        not null,
    file_name     text        not null,
    source_url    text        not null,
    etag          text,
    size_bytes    bigint,
    last_modified timestamptz,
    window_from   date        not null,
    window_to     date        not null,
    rows_read     bigint,
    rows_changed  bigint,
    status        text        not null check (status in ('RUNNING', 'SUCCESS', 'FAILED')),
    error         text,
    started_at    timestamptz not null default now(),
    finished_at   timestamptz
);

create index ingest_run_file_idx on ops.ingest_run (file_name, status, finished_at desc);
