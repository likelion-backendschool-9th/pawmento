package com.pawmento.map.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 적재와 검증이 끝나 집계에 사용할 수 있는 경계 버전이다. */
@Entity
@Table(name = "published_place_boundaries")
class PublishedPlaceBoundaryJpaEntity {

	@Id
	@Column(name = "boundary_version", length = 40)
	private String boundaryVersion;

	protected PublishedPlaceBoundaryJpaEntity() {
	}

}
