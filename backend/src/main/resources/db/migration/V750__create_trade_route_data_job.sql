CREATE TABLE trade_route_data_job (
    job         VARCHAR(64)              PRIMARY KEY,
    started_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE NOT NULL,
    failed      BOOLEAN                  NOT NULL,
    items       BIGINT                   NOT NULL
);

COMMENT ON TABLE trade_route_data_job IS
    'The last run of each data job of the route tool (REQ-TRADE-167). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_data_job.job IS 'The job''s name in the metrics.';
COMMENT ON COLUMN trade_route_data_job.items IS 'What the run worked on; 0 when it failed.';
