DO $$
BEGIN
  LOCK TABLE pets IN SHARE ROW EXCLUSIVE MODE;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_pets_species_read_v1' AND conrelid = 'pets'::regclass) THEN
    ALTER TABLE pets DROP CONSTRAINT IF EXISTS pets_species_check;
    ALTER TABLE pets DROP CONSTRAINT IF EXISTS ck_pets_species;
    ALTER TABLE pets ADD CONSTRAINT ck_pets_species_read_v1
      CHECK (species IN ('DOG', 'CAT', 'RABBIT', 'HAMSTER', 'GUINEA_PIG', 'HEDGEHOG', 'FERRET',
        'SUGAR_GLIDER', 'CHINCHILLA', 'BIRD', 'TURTLE', 'LIZARD', 'CHAMELEON', 'SNAKE', 'IGUANA',
        'FROG', 'SALAMANDER', 'FISH', 'CUSTOM', 'OTHER')
        AND ((species = 'CUSTOM' AND custom_species_name IS NOT NULL
                AND btrim(custom_species_name) <> '' AND custom_species_name !~ '[[:cntrl:]]')
          OR (species <> 'CUSTOM' AND custom_species_name IS NULL)));
  END IF;
END $$;
