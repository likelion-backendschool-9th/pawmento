package com.pawmento.pet.adapter.out.persistence;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface PetSelectionJpaRepository extends JpaRepository<PetSelectionJpaEntity, Long> {
  @Modifying(flushAutomatically = true)
  @Query("update PetSelectionJpaEntity s set s.petId=null, s.version=s.version+1 where s.petId=:petId")
  int clearPet(@Param("petId") Long petId);
}
