-- Creates the service's owner role and hands it the database and the public schema (REQ-DATA-050).
-- Runs as the bootstrap superuser: by the image's entrypoint on an empty data directory, and again
-- after a database is recreated (backup restore, testing reset, major upgrade). Idempotent.
\set ON_ERROR_STOP on
\set QUIET on
\set VERBOSITY terse
SET search_path = pg_catalog, pg_temp;

\getenv owner DB_OWNER_USER
\getenv owner_password DB_OWNER_PASSWORD

\if :{?owner}
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_OWNER_USER is not set'; END $$;
\endif
\if :{?owner_password}
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_OWNER_PASSWORD is not set'; END $$;
\endif

SELECT :'owner' <> '' AND :'owner_password' <> '' AS owner_named,
       :'owner' <> current_user AS owner_is_not_bootstrap \gset
\if :owner_named
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_OWNER_USER and DB_OWNER_PASSWORD must not be empty'; END $$;
\endif
\if :owner_is_not_bootstrap
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_OWNER_USER names the bootstrap superuser'; END $$;
\endif

-- Keeps the ALTER ROLE ... PASSWORD text below out of pg_stat_statements.
SET pg_stat_statements.track_utility = off;

SELECT format('CREATE ROLE %I', :'owner')
 WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'owner') \gexec
SELECT format(
         'ALTER ROLE %I LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD %L',
         :'owner', :'owner_password') \gexec
SELECT format('ALTER DATABASE %I OWNER TO %I', current_database(), :'owner') \gexec
SELECT format('ALTER SCHEMA public OWNER TO %I', :'owner') \gexec
