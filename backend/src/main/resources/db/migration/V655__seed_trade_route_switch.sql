INSERT INTO system_setting (setting_key, setting_value, version)
VALUES ('traderoutes.enabled', 'false', 0)
ON CONFLICT (setting_key) DO NOTHING;
