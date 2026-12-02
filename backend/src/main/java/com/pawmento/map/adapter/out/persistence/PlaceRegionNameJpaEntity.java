package com.pawmento.map.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "place_region_names",
		uniqueConstraints = @UniqueConstraint(name = "uk_place_region_name_version_code",
				columnNames = { "boundary_version", "code" }))
class PlaceRegionNameJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "boundary_version", nullable = false, length = 40)
	private String boundaryVersion;

	@Column(nullable = false, length = 10)
	private String code;

	@Column(nullable = false, length = 100)
	private String name;

	protected PlaceRegionNameJpaEntity() {
	}

}
