package com.pawmento.map.adapter.out.persistence;

import com.pawmento.map.domain.PlaceRegionMapping;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "place_region_assignments",
		uniqueConstraints = @UniqueConstraint(name = "uk_place_region_version_place",
				columnNames = { "boundary_version", "place_id" }))
class PlaceRegionAssignmentJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "boundary_version", nullable = false, length = 40)
	private String boundaryVersion;

	@Column(name = "place_id", nullable = false)
	private Long placeId;

	@Column(nullable = false)
	private double latitude;

	@Column(nullable = false)
	private double longitude;

	@Column(length = 2)
	private String provinceCode;

	@Column(length = 5)
	private String districtCode;

	@Column(length = 10)
	private String neighborhoodCode;

	protected PlaceRegionAssignmentJpaEntity() {
	}

	Long placeId() {
		return placeId;
	}

	double latitude() {
		return latitude;
	}

	double longitude() {
		return longitude;
	}

	PlaceRegionMapping mapping() {
		return new PlaceRegionMapping(provinceCode, districtCode, neighborhoodCode);
	}

}
