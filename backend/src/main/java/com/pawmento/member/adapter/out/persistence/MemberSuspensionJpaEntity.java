package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import com.pawmento.member.domain.MemberSuspension;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 회원 기간 정지 (#1017). 다른 도메인은 이 테이블을 읽지 않고 member 입력 포트로만 묻는다.
// 정지한 관리자(suspended_by·lifted_by)에는 외래 키를 걸지 않는다. 관리자가 탈퇴해도 이력은 남긴다.
// 인덱스와 해제 열 제약은 db/member-suspension-schema.sql이 만든다
@Getter
@Entity
@Table(name = "member_suspension")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class MemberSuspensionJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false, insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_member_suspension_member"))
	private MemberJpaEntity member;

	@Column(name = "member_id", nullable = false, updatable = false)
	private Long memberId;

	@Column(nullable = false, updatable = false)
	private Instant startsAt;

	@Column(nullable = false, updatable = false)
	private Instant endsAt;

	@Column(nullable = false, updatable = false, length = MemberSuspension.REASON_MAX_LENGTH)
	private String reason;

	@Column(nullable = false, updatable = false)
	private Long suspendedBy;

	private Instant liftedAt;

	private Long liftedBy;

	@Column(length = MemberSuspension.REASON_MAX_LENGTH)
	private String liftReason;

	private Instant noticeAttemptedAt;

	private Instant noticeSentAt;

	private Instant noticeFailedAt;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	static MemberSuspensionJpaEntity from(MemberSuspension suspension) {
		MemberSuspensionJpaEntity entity = new MemberSuspensionJpaEntity();
		entity.memberId = suspension.memberId();
		entity.startsAt = suspension.startsAt();
		entity.endsAt = suspension.endsAt();
		entity.reason = suspension.reason();
		entity.suspendedBy = suspension.suspendedBy();
		entity.createdAt = suspension.startsAt();
		entity.apply(suspension);
		return entity;
	}

	// 바뀌는 것은 해제와 안내 메일 열뿐이다
	void apply(MemberSuspension suspension) {
		liftedAt = suspension.liftedAt();
		liftedBy = suspension.liftedBy();
		liftReason = suspension.liftReason();
		noticeAttemptedAt = suspension.noticeAttemptedAt();
		noticeSentAt = suspension.noticeSentAt();
		noticeFailedAt = suspension.noticeFailedAt();
	}

	MemberSuspension toDomain() {
		return new MemberSuspension(id, memberId, startsAt, endsAt, reason, suspendedBy, liftedAt, liftedBy, liftReason,
				noticeAttemptedAt, noticeSentAt, noticeFailedAt);
	}
}
