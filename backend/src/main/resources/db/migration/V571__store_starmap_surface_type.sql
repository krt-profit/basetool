-- REQ-P4K-118: how the starmap draws a planet or moon shown large. Only an administrator writes it.
ALTER TABLE starmap_object
    ADD COLUMN surface_type VARCHAR(16),
    ADD CONSTRAINT ck_starmap_object_surface_type
        CHECK (surface_type IN ('ROCK', 'ICE', 'DESERT', 'GAS', 'CITY', 'TEMPERATE', 'VOLCANIC')),
    ADD CONSTRAINT ck_starmap_object_surface_body
        CHECK (surface_type IS NULL OR (type IS NOT NULL AND lower(type) IN ('planet', 'moon')));

-- The first values, keyed by the P4K GUID. A body this database does not hold is left out.
UPDATE starmap_object o
SET surface_type = v.surface_type
FROM (VALUES
        ('551af60b-7727-4936-acc7-763d25d7a1de'::uuid, 'DESERT'), -- Hurston
        ('f3fa9d13-3fdc-41f3-b5e5-25f0b74c0728'::uuid, 'VOLCANIC'), -- Arial
        ('f8f07f5b-1c0e-47c9-aa50-46963065bf18'::uuid, 'DESERT'), -- Aberdeen
        ('6f22b292-38d6-4429-b504-99b39514a2f8'::uuid, 'ROCK'), -- Magda
        ('11368ee6-a2de-4948-a9b0-608ce565f3e3'::uuid, 'ROCK'), -- Ita
        ('c15033ab-2eb3-4d6d-b882-0cb336e67ed8'::uuid, 'GAS'), -- Crusader
        ('b41a1bc9-5bca-489b-8273-de90f18ec60d'::uuid, 'VOLCANIC'), -- Cellin
        ('e658b2b1-fae7-4945-89b8-b332f235d59b'::uuid, 'DESERT'), -- Daymar
        ('ee63a520-43df-4e1c-8af7-8b8df06b3dd2'::uuid, 'ICE'), -- Yela
        ('35a9f8f5-8f80-4796-83db-7d7362baeb9a'::uuid, 'CITY'), -- ArcCorp
        ('452de0e6-e31d-4e2c-b249-1c4244cb713b'::uuid, 'ICE'), -- Lyria
        ('d6f1ccd9-fbfb-4086-9608-8466ef2c1c93'::uuid, 'ROCK'), -- Wala
        ('5a529db7-1a4e-45b0-bdcb-a5a0c7a7fc57'::uuid, 'ICE'), -- microTech
        ('3304263b-f133-41f8-85e7-79693e5bb2de'::uuid, 'ICE'), -- Calliope
        ('2a21d86f-ebf0-4052-a134-c414c9998592'::uuid, 'ICE'), -- Clio
        ('732dedf3-9530-4972-98ab-2fcae64669db'::uuid, 'ICE'), -- Euterpe
        ('bd473b11-e20d-415f-bac3-e9e8099582b2'::uuid, 'ROCK'), -- Pyro I
        ('ee842006-2374-4fe9-939d-8f02ac8cd4f3'::uuid, 'DESERT'), -- Monox
        ('59637d5a-c67a-47eb-96dc-b648298f0023'::uuid, 'TEMPERATE'), -- Bloom
        ('ac826dfb-7142-4a15-bcdd-8e15d337ad1f'::uuid, 'ROCK'), -- Pyro IV
        ('c8cd0adb-d75e-483e-aa5c-027495c83cdc'::uuid, 'GAS'), -- Pyro V
        ('88c11b95-0d17-4d48-ad6f-2bbaad4a472f'::uuid, 'VOLCANIC'), -- Ignis
        ('baccdeb5-1960-487e-beab-d7b51f1871d1'::uuid, 'ROCK'), -- Vatra
        ('d8935d2e-1b10-4b50-b188-80e35dd0876a'::uuid, 'DESERT'), -- Adir
        ('73733370-d920-4056-9326-8c1f8b5a8a04'::uuid, 'ICE'), -- Fairo
        ('5a680a01-11c3-40f9-a200-42832cf8707a'::uuid, 'VOLCANIC'), -- Fuego
        ('b5240b3a-ee0e-4c3f-b93c-f7aaadc81b2e'::uuid, 'VOLCANIC'), -- Vuur
        ('8c462714-a82e-4d91-8d13-33b325a8efa5'::uuid, 'ICE'), -- Terminus
        ('2a8a3554-b2f2-489d-a50c-5adff46cbf1b'::uuid, 'ROCK') -- Nyx I
     ) AS v (p4k_uuid, surface_type)
WHERE o.p4k_uuid = v.p4k_uuid
  AND lower(o.type) IN ('planet', 'moon');
