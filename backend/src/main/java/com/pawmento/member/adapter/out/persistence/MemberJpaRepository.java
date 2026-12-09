package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.member.domain.MemberRole;
import com.pawmento.member.domain.MemberStatus;

import jakarta.persistence.LockModeType;

interface MemberJpaRepository extends JpaRepository<MemberJpaEntity, Long> {
	Optional<MemberJpaEntity> findByEmail(String email);

	// 엔티티가 아닌 값 조회라 영속성 컨텍스트에 있는 회원을 쓰지 않고 지금 DB 역할을 읽는다 (#865 리뷰)
	@Query("select m.role from MemberJpaEntity m where m.id = :id")
	Optional<MemberRole> findCurrentRole(@Param("id") Long id);

	boolean existsByEmail(String email);
	boolean existsByNicknameAndTag(String nickname, String tag);
	// #361-S1 공개 프로필. uk_member_nickname_tag 때문에 많아야 한 명이다
	Optional<MemberJpaEntity> findByNicknameAndTag(String nickname, String tag);
	boolean existsByEmailAndStatus(String email, MemberStatus status);

	// 같은 회원의 월 1회 변경 요청을 직렬화한다. 잠금은 영속성 어댑터 안에서만 안다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MemberJpaEntity m where m.id = :id")
	Optional<MemberJpaEntity> findForNicknameChange(@Param("id") Long id);

	// #155-S1 탈퇴가 저장할 때 그 사이 커밋된 다른 변경을 옛 값으로 덮지 않도록 잠그고 읽는다
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MemberJpaEntity m where m.id = :id")
	Optional<MemberJpaEntity> findForWithdrawal(@Param("id") Long id);

	// #155-S21 PostgreSQL에서는 FOR SHARE. 탈퇴의 FOR UPDATE와는 서로 기다린다
	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select m from MemberJpaEntity m where m.id = :id")
	Optional<MemberJpaEntity> findForShare(@Param("id") Long id);

	// #155-S12 복구 요청끼리, 복구와 하드 삭제가 서로 기다리게 잠그고 읽는다
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MemberJpaEntity m where m.id = :id")
	Optional<MemberJpaEntity> findForRestore(@Param("id") Long id);

	// #506-S9 동의 저장과 탈퇴가 서로 기다리게 잠그고 읽는다
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MemberJpaEntity m where m.id = :id")
	Optional<MemberJpaEntity> findForConsent(@Param("id") Long id);

	// #109-S14 같은 회원의 소셜 계정 해제끼리 줄을 세운다
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MemberJpaEntity m where m.id = :id")
	Optional<MemberJpaEntity> findForLoginMethodChange(@Param("id") Long id);

	// #1017-R1 같은 회원의 정지 요청끼리 줄을 세운다
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MemberJpaEntity m where m.id = :id")
	Optional<MemberJpaEntity> findForSuspension(@Param("id") Long id);

	// #280-R8 비밀번호 해시만 바꾼다. 소셜 전용 회원은 null에서 처음 채워진다
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("update MemberJpaEntity m set m.passwordHash = :passwordHash where m.id = :id")
	int updatePasswordHash(@Param("id") Long id, @Param("passwordHash") String passwordHash);

	// #815 관리자 가입 집계. 가입을 마친 회원의 완료 시각만 범위로 읽는다
	@Query("""
			select m.signupCompletedAt from MemberJpaEntity m
			where m.signupCompletion = com.pawmento.member.domain.SignupCompletion.COMPLETED
			  and m.signupCompletedAt >= :from and m.signupCompletedAt < :toExclusive
			order by m.signupCompletedAt
			""")
	List<Instant> findSignupCompletedAtBetween(@Param("from") Instant from, @Param("toExclusive") Instant toExclusive);

	// #959 관리자 회원 목록. 탈퇴하지 않았거나 탈퇴 시각이 cutoff보다 뒤인 회원을 id 내림차순으로 읽는다.
	// 보관 기한을 쿼리에서 걸러, 읽은 뒤 거르느라 페이지가 덜 차는 일이 없게 한다
	@Query("""
			select m from MemberJpaEntity m
			where m.id < :beforeId and (m.status <> :withdrawn or m.withdrawnAt > :cutoff)
			order by m.id desc
			""")
	List<MemberJpaEntity> findRetainedBefore(@Param("beforeId") long beforeId, @Param("withdrawn") MemberStatus withdrawn,
			@Param("cutoff") Instant cutoff, Pageable pageable);
}

