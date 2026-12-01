-- Creates the backend's runtime role, which reads and writes the owner role's objects and owns none
-- (REQ-DATA-051). Runs as the bootstrap superuser after 10-service-owner.sql: by the image's
-- entrypoint on an empty data directory, and again after the database is recreated (backup restore,
-- testing reset, major upgrade). Idempotent.
\set ON_ERROR_STOP on
\set QUIET on
\set VERBOSITY terse
SET search_path = pg_catalog, pg_temp;

\getenv owner DB_OWNER_USER
\getenv app DB_APP_USER
\getenv app_password DB_APP_PASSWORD

\if :{?owner}
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_OWNER_USER is not set'; END $$;
\endif
\if :{?app}
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_APP_USER is not set'; END $$;
\endif
\if :{?app_password}
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_APP_PASSWORD is not set'; END $$;
\endif

SELECT :'app' <> '' AND :'app_password' <> '' AS app_named,
       :'app' NOT IN (:'owner', current_user) AS app_is_separate,
       EXISTS (SELECT FROM pg_roles WHERE rolname = :'owner') AS owner_exists \gset
\if :app_named
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_APP_USER and DB_APP_PASSWORD must not be empty'; END $$;
\endif
\if :app_is_separate
\else
  DO $$ BEGIN RAISE EXCEPTION 'DB_APP_USER names the owner role or the bootstrap superuser'; END $$;
\endif
\if :owner_exists
\else
  DO $$ BEGIN RAISE EXCEPTION 'the owner role of DB_OWNER_USER does not exist: 10-service-owner.sql runs first'; END $$;
\endif

-- Keeps the ALTER ROLE ... PASSWORD text below out of pg_stat_statements.
SET pg_stat_statements.track_utility = off;

SELECT format('CREATE ROLE %I', :'app')
 WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'app') \gexec
SELECT format(
         'ALTER ROLE %I LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD %L',
         :'app', :'app_password') \gexec
SELECT format('GRANT CONNECT ON DATABASE %I TO %I', current_database(), :'app') \gexec
SELECT format('GRANT USAGE ON SCHEMA public TO %I', :'app') \gexec

-- Every object the owner role creates later (each Flyway migration) is covered at its creation.
SELECT format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public '
              'GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I', :'owner', :'app') \gexec
SELECT format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public '
              'GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO %I', :'owner', :'app') \gexec
SELECT format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public '
              'GRANT EXECUTE ON ROUTINES TO %I', :'owner', :'app') \gexec
