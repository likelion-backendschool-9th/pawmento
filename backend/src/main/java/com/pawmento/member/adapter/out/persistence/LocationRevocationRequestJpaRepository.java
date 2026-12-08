package com.pawmento.member.adapter.out.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface LocationRevocationRequestJpaRepository extends JpaRepository<LocationRevocationRequestJpaEntity, UUID> {
}
