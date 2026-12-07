package com.pawmento.map.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.pawmento.map.application.port.in.WalkActivityUseCase.Activity;
import com.pawmento.map.application.port.in.WalkActivityUseCase.Kind;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "walk_activities", uniqueConstraints = @UniqueConstraint(
		name = "uk_walk_activity_client_id", columnNames = {"walk_id", "client_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class WalkActivityJpaEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "walk_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private WalkJpaEntity walk;

	@Column(name = "client_id", nullable = false)
	private UUID clientId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Kind kind;

	@Column(nullable = false)
	private double latitude;

	@Column(nullable = false)
	private double longitude;

	@Column(nullable = false)
	private Instant recordedAt;

	WalkActivityJpaEntity(WalkJpaEntity walk, Activity activity) {
		this.walk = walk;
		clientId = activity.id();
		kind = activity.kind();
		latitude = activity.latitude();
		longitude = activity.longitude();
		recordedAt = activity.recordedAt();
	}

	Activity toActivity() {
		return new Activity(clientId, kind, latitude, longitude, recordedAt);
	}
}
