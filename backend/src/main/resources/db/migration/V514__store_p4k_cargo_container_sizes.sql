-- REQ-P4K-104: the container sizes in SCU a ship type's cargo grids take; NULL until the P4K import states them.
ALTER TABLE ship_type ADD COLUMN cargo_container_scu DOUBLE PRECISION[];
