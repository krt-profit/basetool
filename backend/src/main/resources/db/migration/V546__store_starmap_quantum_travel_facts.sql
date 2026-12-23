-- REQ-P4K-034: what the catalogue states about quantum travel to and past a starmap object, from
-- definitions.starmapObjects (quantumTravelData, blockTravel) and the object's
-- definitions.starmapTypes row; radii in metres. Written by the P4K import only; NULL is a value the
-- catalogue does not state.
ALTER TABLE starmap_object
    ADD COLUMN obstruction_radius  DOUBLE PRECISION,
    ADD COLUMN arrival_radius      DOUBLE PRECISION,
    ADD COLUMN adoption_radius     DOUBLE PRECISION,
    ADD COLUMN quantum_destination BOOLEAN,
    ADD COLUMN ignored_as_obstacle BOOLEAN,
    ADD COLUMN block_travel        BOOLEAN;
