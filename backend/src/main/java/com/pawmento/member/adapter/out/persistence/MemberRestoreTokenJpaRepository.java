package com.pawmento.member.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface MemberRestoreTokenJpaRepository extends JpaRepository<MemberRestoreTokenJpaEntity, Long> {
}