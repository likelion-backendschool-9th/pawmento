package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.member.application.exception.DuplicateSocialAccountException;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.UnlinkSocialAccountsUseCase;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.UnlinkSocialAccountPort;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)에 있다.
// 이 단계는 회원·복구 토큰·소셜 계정을 지우고, 소셜 계정은 지우기 전에 연결 끊기 대상(social_unlink_retry)으로 옮겨 적는다.
// 같은 소셜 계정으로 새로 가입하면 그 계정의 끊기 대상 행을 가입과 같은 트랜잭션에서 지운다(S16).
// 제공자 호출과 재시도는 UnlinkSocialAccountsServiceTest가, 반려동물 기록 정리·질문 답변 이름 바꾸기(S20, S14의 Q1)는 다음 단계가 확인한다.
// 스케줄러는 기본으로 꺼져 있어 서비스를 직접 부른다. 제공자 연결 끊기는 받은 값을 적어 두는 가짜 포트로 대신한다
@Import({ TestcontainersConfiguration.class, HardDeleteWithdrawnMembersTest.FakeUnlinkConfig.class })
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
class HardDeleteWithdrawnMembersTest {

	@Autowired
	private HardDeleteWithdrawnMembersUseCase hardDelete;

	@Autowired
	private CreatePetUseCase createPet;

	@Autowired
	private SaveMemberPort saveMemberPort;

	@Autowired
	private UnlinkSocialAccountsUseCase unlinkSocialAccounts;

	@Autowired
	private FakeUnlink fakeUnlink;

	@TestConfiguration
	static class FakeUnlinkConfig {

		@Bean
		@Primary
		FakeUnlink fakeUnlink() {
			return new FakeUnlink();
		}

	}

	// 카카오·구글을 부르지 않고 받은 값만 적어 두고 끊었다고 대답한다
	static class FakeUnlink implements UnlinkSocialAccountPort {

		private final List<String> calls = new CopyOnWriteArrayList<>();

		@Override
		public UnlinkResult unlink(AuthProvider provider, String providerUserId, String refreshToken) {
			calls.add(provider + ":" + providerUserId);
			return UnlinkResult.UNLINKED;
		}

	}

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#155-S14 (회원 삭제 부분) 탈퇴한 지 31일 지난 회원은 지워지고, 그 회원의 복구 토큰·소셜 계정·약관 동의 이력도 남지 않는다")
	void expiredMemberIsDeleted() {
		Long a = member();
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'KAKAO', ?, now())
				""", a, "kakao-" + UUID.randomUUID());
		jdbcTemplate.update("""
				insert into member_restore_token (member_id, token_hash, auth_version, expires_at, created_at)
				values (?, ?, 2, now(), now())
				""", a, UUID.randomUUID().toString().replace("-", ""));
		// member_consent는 FK가 없어 지우지 않으면 조용히 남는다 (#506, #519 리뷰)
		jdbcTemplate.update("""
				insert into member_consent (member_id, item, item_version, agreed_at)
				values (?, 'TERMS_OF_SERVICE', 1, now()), (?, 'PRIVACY', 1, now())
				""", a, a);
		assertThat(count("select count(*) from member_consent where member_id = ?", a)).as("삭제 전 동의 이력")
			.isEqualTo(2);

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		assertThat(count("select count(*) from social_account where member_id = ?", a)).as("소셜 계정").isZero();
		assertThat(count("select count(*) from member_restore_token where member_id = ?", a)).as("복구 토큰").isZero();
		assertThat(count("select count(*) from member_consent where member_id = ?", a)).as("동의 이력").isZero();
	}

	@Test
	@DisplayName("#155-S14 (끊기 대상 부분) 지운 회원의 카카오·구글 계정은 시도 0회로 끊기 대상에 남고, 같은 계정의 예전 행은 이번 행으로 바뀐다")
	void deletedSocialAccountsAreQueuedForUnlink() {
		Long a = member();
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		String kakaoId = "kakao-" + UUID.randomUUID();
		String googleId = "google-" + UUID.randomUUID();
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'KAKAO', ?, now())
				""", a, kakaoId);
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at, encrypted_refresh_token)
				values (?, 'GOOGLE', ?, now(), 'encrypted-google-token')
				""", a, googleId);
		// 같은 카카오 계정으로 예전에 가입했다 지워진 회원의 끊기가 실패해 남아 있다
		jdbcTemplate.update("""
				insert into social_unlink_retry (provider, provider_user_id, encrypted_token, attempts, created_at)
				values ('KAKAO', ?, null, 2, now() - interval '1 day')
				""", kakaoId);

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		List<Map<String, Object>> queued = jdbcTemplate.queryForList("""
				select provider, encrypted_token, attempts from social_unlink_retry
				where provider_user_id in (?, ?) order by provider
				""", kakaoId, googleId);
		assertThat(queued).as("끊기 대상")
			.extracting(row -> row.get("provider"), row -> row.get("encrypted_token"), row -> row.get("attempts"))
			.containsExactly(
					tuple("GOOGLE", "encrypted-google-token", 0),
					tuple("KAKAO", null, 0));
	}

	@Test
	@DisplayName("#155-S14 (끊기 부분) 하드 삭제 작업은 회원을 지운 뒤 같은 작업에서 그 회원의 카카오 연결을 회원번호로 한 번 끊고 대기열을 비운다")
	void deletedMemberIsUnlinkedInSameRun() {
		Long a = member();
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		String kakaoId = "kakao-" + UUID.randomUUID();
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'KAKAO', ?, now())
				""", a, kakaoId);

		// 스케줄러(HardDeleteScheduler.run)와 같은 순서로 부른다
		hardDelete.deleteExpired();
		unlinkSocialAccounts.unlinkPending();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		assertThat(fakeUnlink.calls).as("카카오 연결 끊기").containsOnlyOnce("KAKAO:" + kakaoId);
		assertThat(count("select count(*) from social_unlink_retry where provider_user_id = ?", kakaoId)).as("끊기 대기")
			.isZero();
	}

	@Test
	@DisplayName("#155-S15 탈퇴한 지 29일인 회원은 그대로 남고, 마감이 지났어도 아직 반려동물을 소유한 회원은 반려동물 정리(S20) 전까지 지우지 않는다")
	void notExpiredOrStillOwningPetsIsKept() {
		Long b = member();
		withdrawAt(b, Instant.now().minus(Duration.ofDays(29)));
		Long c = member();
		withdrawAt(c, Instant.now().minus(Duration.ofDays(31)));
		long pet = createPet.create(new CreatePetCommand(c, "콩이", "DOG", null, null)).petId();

		hardDelete.deleteExpired();

		assertThat(statusOf(b)).as("마감 전").isEqualTo("WITHDRAWN");
		assertThat(statusOf(c)).as("반려동물 소유").isEqualTo("WITHDRAWN");
		assertThat(count("select count(*) from pets where id = ?", pet)).as("반려동물").isEqualTo(1L);
	}

	@Test
	@DisplayName("#155-S16 끊기 대기 중인 카카오 계정으로 새 회원이 처음 소셜 가입하면 가입과 함께 그 대기 행이 없어진다")
	void socialSignUpCancelsPendingUnlink() {
		String kakaoId = "kakao-" + UUID.randomUUID();
		queueUnlink(kakaoId);

		Member n = saveMemberPort.saveSocial(socialMember(), AuthProvider.KAKAO, kakaoId);

		assertThat(count("select count(*) from social_unlink_retry where provider_user_id = ?", kakaoId)).as("끊기 대기")
			.isZero();
		assertThat(count("select count(*) from social_account where member_id = ?", n.getId())).as("새 회원의 소셜 계정")
			.isEqualTo(1L);
	}

	@Test
	@DisplayName("#155-S16 [장애] 소셜 가입이 실패해 롤백되면 끊기 대기 행도 그대로 남는다")
	void failedSocialSignUpKeepsPendingUnlink() {
		String kakaoId = "kakao-" + UUID.randomUUID();
		saveMemberPort.saveSocial(socialMember(), AuthProvider.KAKAO, kakaoId);
		// 가입과 하드 삭제 작업이 엇갈려 이미 연결된 계정의 대기 행이 남아 있다
		queueUnlink(kakaoId);

		assertThatThrownBy(() -> saveMemberPort.saveSocial(socialMember(), AuthProvider.KAKAO, kakaoId))
			.isInstanceOf(DuplicateSocialAccountException.class);

		assertThat(count("select count(*) from social_unlink_retry where provider_user_id = ?", kakaoId)).as("끊기 대기")
			.isEqualTo(1L);
	}

	private void queueUnlink(String kakaoId) {
		jdbcTemplate.update("""
				insert into social_unlink_retry (provider, provider_user_id, encrypted_token, attempts, created_at)
				values ('KAKAO', ?, null, 1, now())
				""", kakaoId);
	}

	private Member socialMember() {
		return Member.registerSocial("social-" + UUID.randomUUID() + "@example.com",
				"가입" + UUID.randomUUID().toString().substring(0, 6), "0001", Instant.now());
	}

	// 소셜로만 가입한 회원처럼 비밀번호 없이 행만 만든다
	private Long member() {
		return jdbcTemplate.queryForObject(
				"insert into member (email, nickname, tag, role, created_at) values (?, ?, '0001', 'USER', now()) returning id",
				Long.class, "hard-delete-" + UUID.randomUUID() + "@example.com",
				"삭제" + UUID.randomUUID().toString().substring(0, 6));
	}

	// 탈퇴 API와 같은 상태로 만든다: WITHDRAWN, 탈퇴 시각, 세대 1 → 2
	private void withdrawAt(Long memberId, Instant withdrawnAt) {
		jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(withdrawnAt), memberId);
	}

	private String statusOf(Long memberId) {
		return jdbcTemplate.queryForObject("select status from member where id = ?", String.class, memberId);
	}

	private long count(String sql, Object id) {
		return jdbcTemplate.queryForObject(sql, Long.class, id);
	}
}
