package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import com.pawmento.member.domain.VerificationPurpose;

interface EmailVerificationJpaRepository extends JpaRepository<EmailVerificationJpaEntity, Long> {
	Optional<EmailVerificationJpaEntity> findByEmailAndPurpose(String email, VerificationPurpose purpose);

    // 확인 저장 전에 이 줄을 잠근다. 다른 요청이 잡고 있으면 여기서 기다리고,
	// 잠금을 얻은 뒤에 확인 문장이 만료를 봐야 기다린 시간이 반영된다 (#279-S5)
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select v from EmailVerificationJpaEntity v where v.id = :id")
	Optional<EmailVerificationJpaEntity> findForConfirm(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update EmailVerificationJpaEntity v
			set v.codeHash = :codeHash, v.sendId = :sendId, v.failedAttempts = 0,
				v.codeExpiresAt = :codeExpiresAt, v.sentAt = :sentAt,
                v.verifiedAt = null, v.tokenHash = null, v.tokenExpiresAt = null,
				v.sendDate = :sendDate,
                v.sendCount = case when v.sendDate = :sendDate then v.sendCount + 1 else 1 end
            where v.email = :email and v.purpose = :purpose and v.sentAt <= :lastSentAtOrBefore
				and v.codeHash <> :codeHash
				and (v.sendDate is null or v.sendDate <> :sendDate or v.sendCount < :maxPerDay)
			""")
	int resend(@Param("email") String email, @Param("purpose") VerificationPurpose purpose,
			@Param("codeHash") String codeHash, @Param("sendId") String sendId,
			@Param("codeExpiresAt") Instant codeExpiresAt, @Param("sentAt") Instant sentAt,
			@Param("lastSentAtOrBefore") Instant lastSentAtOrBefore,
            @Param("sendDate") LocalDate sendDate,
			@Param("maxPerDay") int maxPerDay);

    // 보내지 못한 발송은 번호를 쓸 수 없게 하고(틀린 횟수를 최대로) 바로 다시 받을 수 있게(보낸 시각을 간격만큼 앞으로) 한다.
	// 줄을 지우면 그날 보낸 횟수도 사라져 하루 상한이 다시 시작되므로 남긴다 (#279-S4, 고침 #280)
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update EmailVerificationJpaEntity v
			set v.failedAttempts = :max, v.sentAt = :releasedSentAt
			where v.id = :id and v.sendId = :sendId
			""")
	int releaseSent(@Param("id") Long id, @Param("sendId") String sendId,
			@Param("releasedSentAt") Instant releasedSentAt, @Param("max") int max);

    // 틀린 횟수를 한 문장으로 올린다. 동시에 여러 번 틀려도 max에서 멈춘다 (#279-S6)
	@Modifying (clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update EmailVerificationJpaEntity v
			set v.failedAttempts = v.failedAttempts + 1
			where v.id = :id and v.sendId = :sendId and v.verifiedAt is null and v.failedAttempts < :max
			""")
	int recordFailure(@Param("id") Long id, @Param("sendId") String sendId, @Param("max") int max);

		// 확인할 수 있는 조건을 저장하는 순간에 다시 본다. 그 사이 다시 받기·5번째 실패·다른 확인이 있었으면 0줄이다.
	// 만료는 서비스가 읽은 시각이 아니라 이 문장이 줄을 바꾸는 순간의 DB 시각(clock_timestamp)으로 본다.
	// now()·current_timestamp는 트랜잭션 시작 시각이라 줄 잠금을 기다린 시간이 빠진다. JPQL에 없는 함수라 이 문장만 SQL로 쓴다
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			update email_verification
			set verified_at = :verifiedAt, token_hash = :tokenHash, token_expires_at = :tokenExpiresAt
			where id = :id and send_id = :sendId and verified_at is null
				and failed_attempts < :max and code_expires_at > clock_timestamp()
			""", nativeQuery = true)
	int confirm(@Param("id") Long id, @Param("sendId") String sendId, @Param("verifiedAt") Instant verifiedAt,
			@Param("tokenHash") String tokenHash, @Param("tokenExpiresAt") Instant tokenExpiresAt,
			@Param("max") int max);
    // 가입에 쓴 토큰은 줄째 지운다. 같은 토큰으로 두 번 가입할 수 없고, 가입이 롤백되면 줄도 되살아난다 (#279-S8~S10)
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			delete from EmailVerificationJpaEntity v
			where v.email = :email and v.purpose = :purpose and v.tokenHash = :tokenHash
				and v.verifiedAt is not null and v.tokenExpiresAt > :now
			""")
	int useToken(@Param("email") String email, @Param("purpose") VerificationPurpose purpose,
			@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    // 비밀번호 바꾸기에 쓴 토큰은 비우기만 하고 줄은 남긴다. 보낸 시각과 그날 보낸 횟수가 남아야
	// 바꾼 뒤 바로 다시 요청해도 다시 받기 간격과 하루 상한이 이어진다. 옛 번호로 다시 확인하지 못하게 틀린 횟수는 최대로 둔다
	// 조건은 useToken과 같다. 같은 토큰으로 동시에 와도 먼저 바꾼 쪽만 1줄이다 (#280-S10·S14, 고침 #280: 리뷰)
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update EmailVerificationJpaEntity v
			set v.verifiedAt = null, v.tokenHash = null, v.tokenExpiresAt = null, v.failedAttempts = :max
			where v.email = :email and v.purpose = :purpose and v.tokenHash = :tokenHash
				and v.verifiedAt is not null and v.tokenExpiresAt > :now
			""")
	int spendToken(@Param("email") String email, @Param("purpose") VerificationPurpose purpose,
			@Param("tokenHash") String tokenHash, @Param("now") Instant now, @Param("max") int max);
}
