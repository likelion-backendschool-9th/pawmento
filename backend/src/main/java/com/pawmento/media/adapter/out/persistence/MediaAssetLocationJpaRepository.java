package com.pawmento.media.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface MediaAssetLocationJpaRepository
    extends JpaRepository<MediaAssetLocationJpaEntity, Long> {}
