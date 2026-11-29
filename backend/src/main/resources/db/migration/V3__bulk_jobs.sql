-- ---------------------------------------------------------------------------------------
-- Bulk change: set or clear one attribute on many products, as a background job.
-- The selection is snapshotted into bulk_job_item when the job is submitted, so products
-- edited or added afterwards don't change which products the job touches. Items double as
-- the progress record (PENDING → result) and the report.
-- ---------------------------------------------------------------------------------------
CREATE TABLE bulk_job (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    status       varchar(16) NOT NULL DEFAULT 'QUEUED'
                 CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED')),
    attribute_id bigint      NOT NULL REFERENCES attribute (id),
    operation    varchar(8)  NOT NULL CHECK (operation IN ('SET', 'CLEAR')),
    -- SET: the values, in the same JSON shape as the product form (strings, numbers, booleans, entry ids)
    payload      jsonb       NOT NULL DEFAULT '[]',
    -- What the user selected, for display: {"type": "IDS"} or {"type": "FILTER", "filter": {...}}
    selection    jsonb       NOT NULL,
    total        integer     NOT NULL DEFAULT 0,
    processed    integer     NOT NULL DEFAULT 0,
    updated      integer     NOT NULL DEFAULT 0,
    unchanged    integer     NOT NULL DEFAULT 0,
    skipped      integer     NOT NULL DEFAULT 0,
    failed       integer     NOT NULL DEFAULT 0,
    error        text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    started_at   timestamptz,
    finished_at  timestamptz,
    -- Refreshed after every chunk; a RUNNING job with an old heartbeat lost its worker and is resumed.
    heartbeat_at timestamptz,
    CONSTRAINT ck_bulk_job_counts CHECK (processed = updated + unchanged + skipped + failed AND processed <= total)
);
-- The worker's queue: few rows ever match, so the partial index stays tiny.
CREATE INDEX ix_bulk_job_active ON bulk_job (id) WHERE status IN ('QUEUED', 'RUNNING');

-- No foreign keys here, on purpose: FK checks fire once per row and made snapshotting all 200k
-- products take 5.9 s instead of 0.9 s. Integrity holds without them: items are inserted in the
-- job's own transaction, selected from product in the same statement, and neither jobs nor products
-- are deleted by the application.
CREATE TABLE bulk_job_item (
    job_id     bigint      NOT NULL,
    product_id bigint      NOT NULL,
    status     varchar(16) NOT NULL DEFAULT 'PENDING'
               CHECK (status IN ('PENDING', 'UPDATED', 'UNCHANGED', 'SKIPPED', 'FAILED')),
    -- SKIPPED: NOT_APPLICABLE | WOULD_BREAK_ACTIVE; FAILED: ERROR
    reason     varchar(32),
    -- Also the worker's path through a job: chunks are read in product id order (keyset).
    PRIMARY KEY (job_id, product_id)
);
-- The report's "what was not changed and why". Partial: inserting PENDING items doesn't touch it.
CREATE INDEX ix_bulk_job_item_problems ON bulk_job_item (job_id, status, product_id)
    WHERE status IN ('SKIPPED', 'FAILED');
