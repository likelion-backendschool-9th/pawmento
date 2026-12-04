package com.pawmento.pet.adapter.out.persistence;

import com.pawmento.pet.domain.PetSelection;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "pet_selection", indexes = @Index(name = "ix_pet_selection_pet", columnList = "pet_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class PetSelectionJpaEntity {
  @Id private Long memberId;
  private Long petId;
  @Version
  @Column(nullable = false, columnDefinition = "bigint default 0")
  private Long version;

  static PetSelectionJpaEntity empty(Long memberId) {
    var entity = new PetSelectionJpaEntity(); entity.memberId = memberId; return entity;
  }

  void select(Long petId) { this.petId = petId; }
  PetSelection toDomain() { return new PetSelection(petId, version); }
}
