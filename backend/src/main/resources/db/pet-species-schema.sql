-- Hibernate가 custom_species_name 열을 추가한 뒤 기존 종류 CHECK를 교체한다.
DO $$
BEGIN
  LOCK TABLE pets IN SHARE ROW EXCLUSIVE MODE;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_pets_species_read_v1' AND conrelid = 'pets'::regclass) THEN
    ALTER TABLE pets DROP CONSTRAINT IF EXISTS pets_species_check;
    ALTER TABLE pets DROP CONSTRAINT IF EXISTS ck_pets_species;
    -- 공백만 있는 이름, 제어 문자, 줄·문단 구분자는 도메인과 프론트에서도 거부한다.
    ALTER TABLE pets ADD CONSTRAINT ck_pets_species_read_v1
      CHECK (species IN ('DOG', 'CAT', 'RABBIT', 'HAMSTER', 'GUINEA_PIG', 'HEDGEHOG', 'FERRET',
        'SUGAR_GLIDER', 'CHINCHILLA', 'BIRD', 'TURTLE', 'LIZARD', 'CHAMELEON', 'SNAKE', 'IGUANA',
        'FROG', 'SALAMANDER', 'FISH', 'CUSTOM', 'OTHER')
        AND ((species = 'CUSTOM' AND custom_species_name IS NOT NULL
                AND btrim(custom_species_name, U&'\0020\00A0\1680\2000\2001\2002\2003\2004\2005\2006\2007\2008\2009\200A\202F\205F\3000\FEFF') <> ''
                AND custom_species_name COLLATE "C" !~ U&'[\0001-\001F\007F-\009F\2028\2029]')
          OR (species <> 'CUSTOM' AND custom_species_name IS NULL)));
  END IF;
END $$;
