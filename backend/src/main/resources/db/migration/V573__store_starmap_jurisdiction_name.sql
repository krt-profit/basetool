-- REQ-P4K-034, REQ-MAP-016: the public name of a starmap object's jurisdiction in English and
-- German, from definitions.jurisdictions; written by the P4K import only. NULL is a name the
-- catalogue has not stated.
ALTER TABLE starmap_object
    ADD COLUMN jurisdiction_name    TEXT,
    ADD COLUMN jurisdiction_name_de TEXT;
