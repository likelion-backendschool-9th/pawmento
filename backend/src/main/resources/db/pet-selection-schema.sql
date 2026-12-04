DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='pet_selection'::regclass AND conname='fk_pet_selection_member') THEN
    ALTER TABLE pet_selection ADD CONSTRAINT fk_pet_selection_member
      FOREIGN KEY(member_id) REFERENCES member(id) ON DELETE CASCADE;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='pet_selection'::regclass AND conname='fk_pet_selection_pet') THEN
    ALTER TABLE pet_selection ADD CONSTRAINT fk_pet_selection_pet
      FOREIGN KEY(pet_id) REFERENCES pets(id) ON DELETE SET NULL;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='pet_selection'::regclass AND conname='ck_pet_selection_version') THEN
    ALTER TABLE pet_selection ADD CONSTRAINT ck_pet_selection_version CHECK (version >= 0);
  END IF;
END $$;
