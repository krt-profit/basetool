-- REQ-P4K-040: the display name of each ship port in English and German, resolved from the
-- catalogue's texts; written by the P4K import only. The tree digest covers them, so the next APPLY
-- rewrites every tree its catalogue lists and fills them.
ALTER TABLE ship_type_loadout_port
    ADD COLUMN display_name_en TEXT;
ALTER TABLE ship_type_loadout_port
    ADD COLUMN display_name_de TEXT;
