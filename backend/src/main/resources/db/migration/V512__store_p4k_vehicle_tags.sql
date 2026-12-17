-- REQ-P4K-102: the tags a vehicle gives its own loadout ports and the tags it requires of the items
-- on them, from the reduced catalogue's ships; written by the P4K import only. NULL means the
-- catalogue has not stated them.
ALTER TABLE ship_type
    ADD COLUMN item_port_tags TEXT[];
ALTER TABLE ship_type
    ADD COLUMN required_item_tags TEXT[];
