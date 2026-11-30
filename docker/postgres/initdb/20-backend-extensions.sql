-- Creates the extensions the backend's migrations use, as the bootstrap superuser (REQ-DATA-050).
-- pg_stat_statements is not a trusted extension, so the owner role cannot create it (V240).
-- Idempotent; runs on an empty data directory and again after the database is recreated.
\set ON_ERROR_STOP on
\set QUIET on
SET search_path = pg_catalog, pg_temp;

CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public;
CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;
CREATE EXTENSION IF NOT EXISTS pg_stat_statements WITH SCHEMA public;
