-- REQ-P4K-031: the freight capacity of a ship in SCU from the reduced catalogue's
-- projections.shipBaseFacts[].cargo.freight and whether that total is complete; written by the P4K
-- import only. NULL is a value the catalogue has not stated.
ALTER TABLE ship_type
    ADD COLUMN freight_scu      NUMERIC(10, 3),
    ADD COLUMN freight_complete BOOLEAN;
