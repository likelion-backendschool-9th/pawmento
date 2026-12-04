package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.time.LocalDate;

import com.pawmento.member.domain.LocationUsage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

// 위치정보 이용·제공사실 확인자료. 좌표·장소 이름·위치를 가리키는 ID는 없다 (#510-R1).
// 넣기와 지우기는 LocationUsagePersistenceAdapter가 SQL로 하고, 이 엔티티는 테이블 모양만 정한다.
// 회원 FK를 걸지 않아 하드 삭제를 막지 않는다(신고와 같음). 인덱스는 db/location-usage-schema.sql이 만든다
// Hibernate가 테이블을 처음 만들 때 문자열 enum 칸에 허용 값 검사(check 제약)를 만들 수 있다. ddl-auto update는 그 제약을 고치지 않으므로,
// Purpose·Source·Recipient에 값을 더하는 PR에서는 제약을 SQL로 함께 고친다 (#671 리뷰)
@Entity
@Table(name = "location_usage_records")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class LocationUsageJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// 위치정보의 주인(개인위치정보주체)
	@Column(nullable = false, updatable = false)
	private Long memberId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20, updatable = false)
	private LocationUsage.Purpose purpose;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20, updatable = false)
	private LocationUsage.Source source;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20, updatable = false)
	private LocationUsage.Recipient recipient;

	// 가족에게 보여 준 기록에만 있다. 그 회원이 하드 삭제되면 비운다 (#510-R4)
	@Column
	private Long recipientMemberId;

	@Column(nullable = false, updatable = false)
	private Instant usedAt;

	// usedAt의 한국 날짜. 가족 표시를 하루 한 줄로 묶는다 (#510 Q2)
	@Column(nullable = false, updatable = false)
	private LocalDate usedOn;

}
