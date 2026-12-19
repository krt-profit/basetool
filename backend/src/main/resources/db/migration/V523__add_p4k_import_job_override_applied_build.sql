-- REQ-P4K-106: an APPLY of the newest applied run's Build runs only on the admin's override.
ALTER TABLE p4k_import_job ADD COLUMN override_applied_build BOOLEAN NOT NULL DEFAULT FALSE;
