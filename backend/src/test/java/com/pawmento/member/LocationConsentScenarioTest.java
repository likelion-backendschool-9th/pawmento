package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.member.application.exception.LocationConsentChangedException;
import com.pawmento.member.application.exception.LocationConsentRequiredException;
import com.pawmento.member.application.exception.LocationRevocationKeyConflictException;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import com.pawmento.member.application.port.in.MemberLocationGateUseCase;
import com.pawmento.member.application.port.in.ProcessLocationRevocationsUseCase;
import com.pawmento.member.application.port.in.RecordLegacyLocationRevocationUseCase;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentCommand;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.out.SaveLocationRevocationPort;
import com.pawmento.member.domain.LocationRevocationStatus;
import com.pawmento.member.application.service.RevokedLocationUsageEraser;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/signup-consent.md의 위치정보 동의(#506-S13·S14·S16의 동의 부분)에 있다.
// 위치 기능(산책·다이어리 위치·사진 위치)에서 막는 것(S15)과 철회 때 저장된 위치를 지우는 것(S16의 파기, Q3)은 작업 순서 8단계다.
// 다른 도메인은 CheckLocationConsentUseCase로 묻는다. 여기서는 입력 포트를 직접 불러 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class LocationConsentScenarioTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private CheckLocationConsentUseCase checkLocationConsent;

	@Autowired
	private GetLocationConsentUseCase getLocationConsent;

	@Autowired
	private RevokedLocationUsageEraser revokedLocationUsageEraser;

	@Autowired
	private RevokeLocationConsentUseCase revokeLocationConsent;

	@Autowired
	private MemberLocationGateUseCase memberLocationGate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private SaveMediaAssetPort saveMedia;

	@Autowired
	private ProcessLocationRevocationsUseCase processLocationRevocations;

	@Autowired
	private SaveLocationRevocationPort saveLocationRevocationPort;

	@Autowired
	private RecordLegacyLocationRevocationUseCase recordLegacyLocationRevocation;

	@Autowired
	private PetRegistrationPhotos pets;

	@Autowired
	private CreateDiaryEntryUseCase createDiary;

	@Autowired
	private TestClock clock;

	@Test
	@DisplayName("#506-S13 위치정보에 동의하지 않고 가입했거나 옛 버전에 동의한 회원은 locationConsentRequired가 true이고 위치 기능 확인에서 LocationConsentRequiredException으로 막힌다. 지금 버전에 동의한 회원은 false이고 통과한다. 동의 조회(#678)는 예외 없이 같은 판단과 지금 약관 버전을 돌려준다. 403 응답은 위치 기능 API를 막는 8단계(#506-S15)에서 확인한다")
	void locationConsentRequired() throws Exception {
		String without = signUp(false);
		String with = signUp(true);

		me(without).andExpect(status().isOk()).andExpect(jsonPath("$.locationConsentRequired").value(true));
		me(with).andExpect(status().isOk()).andExpect(jsonPath("$.locationConsentRequired").value(false));
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(idOf(without)))
			.isInstanceOf(LocationConsentRequiredException.class);
		assertThatCode(() -> checkLocationConsent.requireConsent(idOf(with))).doesNotThrowAnyException();
		// 업로드 세션처럼 값으로 고르는 곳은 막지 않고 같은 판단을 받는다 (#678)
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(without))).consented()).isFalse();
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(with))).consented()).isTrue();
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(with))).currentVersion()).isEqualTo(1);

		// 위치정보 이용약관이 개정돼 옛 버전에 동의한 회원은 다시 동의해야 한다
		jdbcTemplate.update("update member set location_consent_version = 0 where email = ?", with);
		me(with).andExpect(jsonPath("$.locationConsentRequired").value(true));
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(idOf(with)))
			.isInstanceOf(LocationConsentRequiredException.class);
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(with))).consented()).as("옛 버전 동의").isFalse();
	}

	@Test
	@DisplayName("#506-S14 나중에 지금 버전으로 동의하면 204이고 위치 동의 버전과 LOCATION 이력이 남아 위치 기능 확인을 통과한다. 옛 버전은 409 CONSENT_OUTDATED, 버전이 없으면 400이며 둘 다 저장되지 않는다")
	void agreeLater() throws Exception {
		String email = signUp(false);
		Cookie cookie = cookie(email);

		agree(cookie, "{\"version\":0}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONSENT_OUTDATED"));
		agree(cookie, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
		assertThat(locationConsentVersionOf(email)).as("거절된 요청 뒤 위치 동의 버전").isNull();
		assertThat(locationRows(email)).as("거절된 요청 뒤 LOCATION 이력").isZero();

		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());

		assertThat(locationConsentVersionOf(email)).as("위치 동의 버전").isEqualTo(1);
		assertThat(locationRows(email)).as("LOCATION 이력").isEqualTo(1);
		me(email).andExpect(jsonPath("$.locationConsentRequired").value(false));
		assertThatCode(() -> checkLocationConsent.requireConsent(idOf(email))).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("#506-S16 위치정보 동의를 철회하면 204이고 위치 동의 버전이 null이 되어 locationConsentRequired가 true이고 위치 기능 확인에서 막힌다. 동의 이력은 남는다")
	void revoke() throws Exception {
		String email = signUp(true);
		Cookie cookie = cookie(email);

		mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(cookie))
			.andExpect(status().isNoContent());

		assertThat(locationConsentVersionOf(email)).as("위치 동의 버전").isNull();
		assertThat(locationRows(email)).as("가입 때 남긴 LOCATION 이력").isEqualTo(1);
		me(email).andExpect(jsonPath("$.locationConsentRequired").value(true));
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(idOf(email)))
			.isInstanceOf(LocationConsentRequiredException.class);
	}

	@Test
	@DisplayName("#597-S6·S10 구 철회 뒤 재동의한 회원의 늦은 요청은 새 접수 ID로 대조 기록에 남고, 현재 동의·세대·지도 핀을 바꾸거나 파기 작업을 만들지 않는다")
	void recordDelayedLegacyRevocationWithoutTouchingCurrentConsent() throws Exception {
		String email = signUp(true);
		Long memberId = idOf(email);
		Cookie cookie = cookie(email);
		mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(cookie))
			.andExpect(status().isNoContent());
		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());
		long petId = pets.createReadyPet(memberId, "보리", "DOG", null).petId();
		long diaryId = createDiary.create(new CreateDiaryEntryCommand(memberId, petId, "재동의 뒤에 남긴 기록",
				LocalDate.now(clock), new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.0, "공원")),
				"산책")).diaryId();
		var pinBefore = jdbcTemplate.queryForMap("select * from diary_location where diary_id = ?", diaryId);
		Instant receivedAt = Instant.parse("2026-12-09T02:03:04.123456Z");
		clock.setInstant(receivedAt);

		UUID first = new TransactionTemplate(transactionManager).execute(status -> {
			UUID receiptId = recordLegacyLocationRevocation.record(memberId);
			status.setRollbackOnly();
			return receiptId;
		});
		UUID repeated = recordLegacyLocationRevocation.record(memberId);

		assertThat(repeated).isNotEqualTo(first);
		var recorded = jdbcTemplate.query("""
				select receipt_id, match_status, received_at from legacy_location_revocation_receipt
				where member_id = ?
				""", (rs, row) -> {
			assertThat(rs.getString("match_status")).isEqualTo("UNMATCHED");
			assertThat(rs.getTimestamp("received_at").toInstant()).isEqualTo(receivedAt);
			return rs.getObject("receipt_id", UUID.class);
		}, memberId);
		assertThat(recorded).containsExactlyInAnyOrder(first, repeated);
		assertThat(locationConsentVersionOf(email)).isEqualTo(1);
		assertThat(revisionOf(email)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForMap("select * from diary_location where diary_id = ?", diaryId))
			.isEqualTo(pinBefore);
		assertThat(revocations(memberId)).isZero();
	}

	@Test
	@DisplayName("#597-S5 위치 동의 세대는 동의할 때마다 1씩 오르고 철회해도 내려가지 않는다. 동의하지 않은 회원은 0이고, 동의 조회(#678)가 지금 세대를 돌려준다 (#774)")
	void consentRevision() throws Exception {
		String without = signUp(false);
		String email = signUp(true);
		Cookie cookie = cookie(email);
		var consentQuery = new GetLocationConsentQuery(idOf(email));

		assertThat(revisionOf(without)).as("동의하지 않은 회원").isZero();
		assertThat(revisionOf(email)).as("가입 때 동의").isEqualTo(1);
		assertThat(getLocationConsent.get(consentQuery).lastRevokedAt()).isNull();

		Instant revokedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
		try {
			clock.setInstant(revokedAt);
			mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(cookie))
				.andExpect(status().isNoContent());
			clock.setInstant(revokedAt.plusSeconds(1));
			mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(cookie))
				.andExpect(status().isNoContent());
		} finally {
			clock.reset();
		}
		assertThat(revisionOf(email)).as("철회 뒤").isEqualTo(1);
		assertThat(getLocationConsent.get(consentQuery).consented()).isFalse();

		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());
		assertThat(revisionOf(email)).as("다시 동의").isEqualTo(2);
		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());
		assertThat(revisionOf(email)).as("동의한 상태에서 한 번 더 동의").isEqualTo(3);

		// 거절된 동의는 세대를 올리지 않는다
		agree(cookie, "{\"version\":0}").andExpect(status().isConflict());
		assertThat(revisionOf(email)).as("거절된 동의 뒤").isEqualTo(3);
		var result = getLocationConsent.get(consentQuery);
		assertThat(result.consented()).isTrue();
		assertThat(result.revision()).isEqualTo(3);
		assertThat(result.lastRevokedAt()).as("#1049-S6 철회 재시도와 재동의는 실제 철회 시각을 바꾸지 않는다")
			.isEqualTo(revokedAt);
		assertThat(result.lastRevokedRevision()).as("#1049-S6 실제로 철회한 세대").isEqualTo(1L);
	}

	@Test
	@DisplayName("#597-S5 전체 철회를 받으면 동의가 무효가 되고 PROCESSING 작업이 생긴다. 처리 중 재동의는 위치만 하든 약관과 함께 하든 409이고 세대가 그대로이며, 같은 키를 다른 세대로 보내면 409, 다른 기기의 재동의 뒤 옛 세대 철회는 STALE로 새 동의를 지우지 않는다. 파기가 끝나면 다시 동의할 수 있다 (#774)")
	void revokeAllAndReagree() throws Exception {
		String email = signUp(true);
		Cookie cookie = cookie(email);
		Long id = idOf(email);
		UUID key = UUID.randomUUID();

		RevokeAllLocationConsentResult accepted = revokeAll(id, key, 1);

		assertThat(accepted.outcome()).isEqualTo(RevokeAllLocationConsentResult.Outcome.ACCEPTED);
		assertThat(accepted.status()).isEqualTo(LocationRevocationStatus.PROCESSING);
		assertThat(locationConsentVersionOf(email)).as("동의 무효").isNull();
		var state = getLocationConsent.get(new GetLocationConsentQuery(id));
		assertThat(state.consented()).isFalse();
		assertThat(state.revocationStatus()).isEqualTo(LocationRevocationStatus.PROCESSING);
		assertThat(state.lastRevokedRevision()).isEqualTo(1L);
		assertThat(state.lastRevokedAt()).isEqualTo(jdbcTemplate.queryForObject(
			"select created_at from location_revocation where id = ?", Timestamp.class, accepted.revocationId()).toInstant());
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(id))
			.isInstanceOf(LocationConsentRequiredException.class);

		agree(cookie, "{\"version\":1}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));
		assertThat(revisionOf(email)).as("처리 중 재동의 거절 뒤 세대").isEqualTo(1);
		// 약관 재동의(#506-S9)로 위치를 함께 켜는 길도 같은 409다 (#816 리뷰)
		mockMvc.perform(post("/api/v1/members/me/consents").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14","LOCATION"]}"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));
		assertThat(revisionOf(email)).as("위치를 포함한 약관 재동의 거절 뒤 세대").isEqualTo(1);
		assertThat(locationConsentVersionOf(email)).as("위치를 포함한 약관 재동의 거절 뒤 동의").isNull();
		assertThatThrownBy(() -> revokeAll(id, key, 2)).isInstanceOf(LocationRevocationKeyConflictException.class);

		// #775의 처리기가 파기를 마친 상태를 만든다
		jdbcTemplate.update("update location_revocation set status = 'COMPLETED', completed_at = now() where id = ?",
				accepted.revocationId());
		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());
		assertThat(revisionOf(email)).as("파기 뒤 재동의").isEqualTo(2);
		// 끝난 작업을 늦게 읽은 처리기는 재동의 뒤 남은 확인자료를 지우지 않는다
		jdbcTemplate.update("""
				insert into location_usage_records (member_id, purpose, source, recipient, used_at, used_on)
				values (?, 'WALK_RECORD', 'DEVICE', 'OPERATOR', now(), current_date)
				""", id);
		assertThat(revokedLocationUsageEraser.eraseIfProcessing(id, accepted.revocationId())).isFalse();
		assertThat(jdbcTemplate.queryForObject("select count(*) from location_usage_records where member_id = ?",
				Long.class, id)).as("재동의 뒤 확인자료").isEqualTo(1);
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(id)).revocationStatus())
			.isEqualTo(LocationRevocationStatus.COMPLETED);

		// 다른 기기가 옛 세대(1)로 새 키를 보내도 지금 세대(2)의 동의를 지우지 않는다
		RevokeAllLocationConsentResult stale = revokeAll(id, UUID.randomUUID(), 1);
		assertThat(stale.outcome()).isEqualTo(RevokeAllLocationConsentResult.Outcome.STALE_CONSENT_REVISION);
		assertThat(locationConsentVersionOf(email)).as("STALE 뒤 동의").isEqualTo(1);
		assertThat(revocations(id)).as("STALE은 작업을 만들지 않는다").isEqualTo(1);
		// 같은 키의 재시도는 지금 세대와 상관없이 원래 작업을 돌려주고 새 동의를 지우지 않는다
		RevokeAllLocationConsentResult retried = revokeAll(id, key, 1);
		assertThat(retried.revocationId()).isEqualTo(accepted.revocationId());
		assertThat(retried.status()).isEqualTo(LocationRevocationStatus.COMPLETED);
		assertThat(locationConsentVersionOf(email)).as("재시도 뒤 동의").isEqualTo(1);
	}

	@Test
	@DisplayName("#597-S4 같은 철회가 다시 오거나 다른 기기가 같은 세대를 다른 키로 철회해도 작업은 하나이고 같은 작업을 돌려준다. 동의는 계속 무효이고 위치 확인자료는 지워진다. 사진 파기 상한은 수락 때 올린 다이어리 사진까지로 정해지고, 그 뒤 올린 사진이 있어도 재시도로 바뀌지 않는다. 처리기는 담당이 끝나지 않은 작업(업로드를 마치지 않은 사진이 남음)을 PROCESSING으로 두고 수락 뒤 늦게 남은 확인자료를 지우며, 완료 표시는 PROCESSING일 때만 한 번 바뀐다 (#774, #775)")
	void duplicateRevokeAll() throws Exception {
		String email = signUp(true);
		Long id = idOf(email);
		jdbcTemplate.update("""
				insert into location_usage_records (member_id, purpose, source, recipient, used_at, used_on)
				values (?, 'WALK_RECORD', 'DEVICE', 'OPERATOR', now(), current_date)
				""", id);
		long photoIdBeforeRevoke = diaryPhoto(id);
		UUID key = UUID.randomUUID();

		RevokeAllLocationConsentResult first = revokeAll(id, key, 1);
		// 수락 뒤에 올라온 사진은 이 작업의 파기 대상이 아니다. 재시도해도 상한을 다시 읽지 않는다 (#775)
		long photoIdAfterRevoke = diaryPhoto(id);
		RevokeAllLocationConsentResult retried = revokeAll(id, key, 1);
		RevokeAllLocationConsentResult otherDevice = revokeAll(id, UUID.randomUUID(), 1);

		assertThat(retried.revocationId()).isEqualTo(first.revocationId());
		assertThat(otherDevice.revocationId()).isEqualTo(first.revocationId());
		assertThat(otherDevice.outcome()).isEqualTo(RevokeAllLocationConsentResult.Outcome.ACCEPTED);
		assertThat(revocations(id)).isEqualTo(1);
		assertThat(locationConsentVersionOf(email)).isNull();
		assertThat(revisionOf(email)).as("철회는 세대를 올리지 않는다").isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("select count(*) from location_usage_records where member_id = ?",
				Long.class, id)).as("확인자료").isZero();
		assertThat(photoIdAfterRevoke).isGreaterThan(photoIdBeforeRevoke);
		assertThat(jdbcTemplate.queryForObject("select media_upper_asset_id from location_revocation where id = ?",
				Long.class, first.revocationId())).as("사진 파기 상한").isEqualTo(photoIdBeforeRevoke);

		// 별도 트랜잭션으로 남는 확인자료가 철회와 겹쳐 수락 뒤에 남은 상황 (#510 약관 대조)
		jdbcTemplate.update("""
				insert into location_usage_records (member_id, purpose, source, recipient, used_at, used_on)
				values (?, 'NEAR_ME', 'DEVICE', 'OPERATOR', now(), current_date)
				""", id);
		processLocationRevocations.processPending();
		// 업로드를 마치지 않은 사진이 남아 사진 담당이 끝나지 않는다. 산책 담당이 연결돼도 작업은 그대로다 (#775)
		assertThat(revocationStatusOf(first.revocationId())).as("사진이 남은 처리기 뒤 상태").isEqualTo("PROCESSING");
		assertThat(jdbcTemplate.queryForObject("select count(*) from location_usage_records where member_id = ?",
				Long.class, id)).as("처리기가 지운 늦은 확인자료").isZero();
		// 모든 담당이 끝났을 때 처리기가 부르는 완료 표시. 두 번 불려도 처음 완료 시각을 바꾸지 않는다
		saveLocationRevocationPort.complete(first.revocationId(), Instant.parse("2026-12-07T00:00:00Z"));
		saveLocationRevocationPort.complete(first.revocationId(), Instant.parse("2026-12-08T00:00:00Z"));
		assertThat(revocationStatusOf(first.revocationId())).isEqualTo("COMPLETED");
		assertThat(jdbcTemplate.queryForObject("select completed_at from location_revocation where id = ?",
				Timestamp.class, first.revocationId()).toInstant()).isEqualTo(Instant.parse("2026-12-07T00:00:00Z"));
	}

	@Test
	@DisplayName("#597-S3 [동시성] 위치 쓰기가 회원 위치 게이트를 쥔 동안 전체 철회는 게이트에서 기다렸다가 쓰기가 끝난 뒤 수락된다. 수락 뒤 이전 세대로 온 쓰기는 게이트 안 재검사에서 막힌다 (#774)")
	void revokeAllWaitsForMemberGate() throws Exception {
		String email = signUp(true);
		Long id = idOf(email);
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			// 쓰기 쪽: 시작할 때 읽은 세대(1)로 게이트 안 재검사를 통과한 뒤, 외부 요청을 보내는 것처럼 게이트를 쥐고 머문다
			Future<?> writing = executor.submit(() -> memberLocationGate.execute(id, () -> {
				checkLocationConsent.requireConsent(id, 1);
				entered.countDown();
				awaitQuietly(release);
				return null;
			}));
			assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

			Future<RevokeAllLocationConsentResult> revoking = executor.submit(() -> revokeAll(id, UUID.randomUUID(), 1));
			// 재검사 트랜잭션은 이미 끝나 회원 행 잠금은 없다. 철회는 게이트에서 기다리고 동의는 그대로다
			await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(3)).until(() -> !revoking.isDone());
			assertThat(locationConsentVersionOf(email)).as("게이트를 기다리는 동안 동의").isEqualTo(1);

			release.countDown();
			writing.get(5, TimeUnit.SECONDS);
			assertThat(revoking.get(10, TimeUnit.SECONDS).outcome())
				.isEqualTo(RevokeAllLocationConsentResult.Outcome.ACCEPTED);
		}
		finally {
			release.countDown();
			executor.shutdownNow();
		}

		assertThat(locationConsentVersionOf(email)).as("수락 뒤 동의").isNull();
		assertThatThrownBy(() -> memberLocationGate.execute(id, () -> {
			checkLocationConsent.requireConsent(id, 1);
			return null;
		})).isInstanceOf(LocationConsentRequiredException.class);
	}

	@Test
	@DisplayName("#597-S3 게이트 안 재검사는 처음 읽은 세대가 지금 세대와 다르면(중간에 재동의) 409로 막는다. 회원 위치 게이트는 트랜잭션 안에서 부르면 거절한다 (#774)")
	void gateRecheckAndOrder() throws Exception {
		String email = signUp(true);
		Long id = idOf(email);

		assertThatCode(() -> memberLocationGate.execute(id, () -> {
			checkLocationConsent.requireConsent(id, 1);
			return null;
		})).doesNotThrowAnyException();
		agree(cookie(email), "{\"version\":1}").andExpect(status().isNoContent());
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(id, 1))
			.isInstanceOf(LocationConsentChangedException.class);
		assertThatCode(() -> checkLocationConsent.requireConsent(id, 2)).doesNotThrowAnyException();

		// 행 잠금을 쥔 채 게이트를 기다리면 철회와 서로 기다릴 수 있어, 트랜잭션 안에서는 게이트를 잡지 않는다
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		assertThatThrownBy(() -> transaction.executeWithoutResult(status -> memberLocationGate.execute(id, () -> null)))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("#828-S6 운영자는 메일로 받은 위치정보 동의 철회를 가입 이메일로 처리한다. 동의만 철회하면 작업 없이 동의가 무효가 되고, 저장 위치 삭제까지 요청하면 전체 철회 작업이 생기며 같은 요청 id로 다시 보내도 작업은 하나다 (#828)")
	void operatorRevokesByMail() throws Exception {
		Cookie admin = admin();
		String consentOnly = signUp(true);
		String erase = signUp(true);
		UUID requestId = UUID.randomUUID();

		operatorRevoke(admin, consentOnly, false, UUID.randomUUID()).andExpect(status().isOk())
			.andExpect(jsonPath("$.memberId").value(idOf(consentOnly)))
			.andExpect(jsonPath("$.revocationId").doesNotExist());
		assertThat(locationConsentVersionOf(consentOnly)).as("동의만 철회").isNull();
		assertThat(revocations(idOf(consentOnly))).as("동의만 철회하면 작업이 없다").isZero();

		// 메일 주소의 대소문자가 달라도 가입 이메일로 찾는다
		long revocationId = ((Number) JsonPath.read(operatorRevoke(admin, erase.toUpperCase(), true,
				requestId).andExpect(status().isOk())
			.andExpect(jsonPath("$.memberId").value(idOf(erase)))
			.andExpect(jsonPath("$.revocationStatus").value("PROCESSING"))
			.andReturn().getResponse().getContentAsString(), "$.revocationId")).longValue();
		operatorRevoke(admin, erase, true, requestId).andExpect(status().isOk())
			.andExpect(jsonPath("$.revocationId").value(revocationId));
		UUID sameRevisionId = UUID.randomUUID();
		operatorRevoke(admin, erase, true, sameRevisionId).andExpect(status().isOk())
			.andExpect(jsonPath("$.revocationId").value(revocationId));
		assertThat(locationConsentVersionOf(erase)).as("저장 위치 삭제 요청").isNull();
		assertThat(revocations(idOf(erase))).as("같은 요청 id는 작업 하나").isEqualTo(1);

		jdbcTemplate.update("update location_revocation set status = 'COMPLETED', completed_at = now() where id = ?",
				revocationId);
		agree(cookie(erase), "{\"version\":1}").andExpect(status().isNoContent());
		var query = new GetLocationConsentQuery(idOf(erase));
		var reagreed = getLocationConsent.get(query);
		assertThat(reagreed.consented()).isTrue();
		for (UUID originalId : List.of(requestId, sameRevisionId)) {
			operatorRevoke(admin, erase, false, originalId).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
			operatorRevoke(admin, erase, true, originalId).andExpect(status().isOk())
				.andExpect(jsonPath("$.revocationId").value(revocationId))
				.andExpect(jsonPath("$.revocationStatus").value("COMPLETED"));
		}
		assertThat(getLocationConsent.get(query)).isEqualTo(reagreed);
		assertThat(revocations(idOf(erase))).as("재동의 뒤에도 원래 파기 작업만 남는다").isEqualTo(1);
	}

	@Test
	@DisplayName("#828-S6 운영자의 동의 철회 요청을 재시도해도 재동의와 마지막 철회 기록이 유지된다")
	void operatorConsentOnlyRetryPreservesNewConsent() throws Exception {
		Cookie admin = admin();
		String email = signUp(true);
		Long memberId = idOf(email);
		Cookie member = cookie(email);
		var consentQuery = new GetLocationConsentQuery(memberId);
		UUID requestId = UUID.randomUUID();
		Instant revokedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
		try {
			clock.setInstant(revokedAt);
			operatorRevoke(admin, email, false, requestId).andExpect(status().isOk())
				.andExpect(jsonPath("$.memberId").value(memberId))
				.andExpect(jsonPath("$.revocationId").doesNotExist());

			clock.setInstant(revokedAt.plusSeconds(1));
			agree(member, "{\"version\":1}").andExpect(status().isNoContent());
			operatorRevoke(admin, email, false, requestId).andExpect(status().isOk())
				.andExpect(jsonPath("$.memberId").value(memberId))
				.andExpect(jsonPath("$.revocationId").doesNotExist());

			operatorRevoke(admin, email, true, requestId).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
			assertThat(revocations(memberId)).as("동의 철회 요청의 삭제 옵션을 바꿔도 파기 작업이 없다").isZero();

			var afterRetry = getLocationConsent.get(consentQuery);
			assertThat(afterRetry.consented()).isTrue();
			assertThat(afterRetry.revision()).isEqualTo(2L);
			assertThat(afterRetry.lastRevokedAt()).isEqualTo(revokedAt);
			assertThat(afterRetry.lastRevokedRevision()).isEqualTo(1L);

			operatorRevoke(admin, email, false, UUID.randomUUID()).andExpect(status().isOk());
			var afterNewRequest = getLocationConsent.get(consentQuery);
			assertThat(afterNewRequest.consented()).isFalse();
			assertThat(afterNewRequest.lastRevokedAt()).isEqualTo(revokedAt.plusSeconds(1));
			assertThat(afterNewRequest.lastRevokedRevision()).isEqualTo(2L);
		} finally {
			clock.reset();
		}
	}

	@Test
	@DisplayName("#828-S6 운영자 철회는 관리자가 아니면 403이고, 쿠키를 받은 뒤 관리자 역할을 회수해도 403이다. 가입 이메일로 찾을 수 없으면 404이고, 저장 위치 삭제 여부를 빠뜨리면 동의만 철회로 처리하지 않고 400이다. 거절은 아무 회원의 동의도 바꾸지 않는다 (#828)")
	void operatorRevokeRejected() throws Exception {
		String member = signUp(true);
		operatorRevoke(cookie(member), member, false, UUID.randomUUID()).andExpect(status().isForbidden());

		Cookie admin = admin();
		operatorRevoke(admin, "missing-" + UUID.randomUUID() + "@example.com", true, UUID.randomUUID())
			.andExpect(status().isNotFound());
		// 빠뜨린 필드가 false로 읽혀 삭제 요청이 동의만 철회로 처리되지 않게 한다 (#853 리뷰)
		mockMvc.perform(post("/api/v1/admin/location-consent-revocations").cookie(admin)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","requestId":"%s"}""".formatted(member, UUID.randomUUID())))
			.andExpect(status().isBadRequest());
		// 쿠키의 역할이 아니라 지금 역할로 확인한다
		jdbcTemplate.update("update member set role = 'USER' where email = ?", adminEmail);
		operatorRevoke(admin, member, false, UUID.randomUUID()).andExpect(status().isForbidden());
		assertThat(locationConsentVersionOf(member)).as("거절 뒤 동의").isEqualTo(1);
	}

	// 필수 3개와 함께 가입한다. location이 true면 위치정보에도 동의한다
	private String signUp(boolean location) throws Exception {
		String email = "location-" + UUID.randomUUID() + "@example.com";
		String agreed = location ? "\"TERMS_OF_SERVICE\",\"PRIVACY\",\"AGE_14\",\"LOCATION\""
				: "\"TERMS_OF_SERVICE\",\"PRIVACY\",\"AGE_14\"";
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s",
				 "consent":{"version":1,"agreed":[%s]}}
				""".formatted(email, signUpTokens.issue(email), agreed)))
			.andExpect(status().isCreated());
		return email;
	}

	private String adminEmail;

	// 관리자 역할로 바꾼 뒤 로그인해 쿠키에 ADMIN 역할을 싣는다
	private Cookie admin() throws Exception {
		adminEmail = signUp(false);
		jdbcTemplate.update("update member set role = 'ADMIN' where email = ?", adminEmail);
		return cookie(adminEmail);
	}

	private ResultActions operatorRevoke(Cookie cookie, String email, boolean erase, UUID requestId) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/location-consent-revocations").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","eraseStoredLocations":%s,"requestId":"%s"}""".formatted(email, erase, requestId)));
	}

	private Cookie cookie(String email) throws Exception {
		MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"correct-password\"}".formatted(email)))
			.andExpect(status().isOk())
			.andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	private ResultActions me(String email) throws Exception {
		return mockMvc.perform(get("/api/v1/members/me").cookie(cookie(email)));
	}

	private ResultActions agree(Cookie cookie, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/members/me/consents/location").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private Long idOf(String email) {
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private Integer locationConsentVersionOf(String email) {
		return jdbcTemplate.queryForObject("select location_consent_version from member where email = ?", Integer.class,
				email);
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	// 회원이 올린 다이어리 사진 하나를 만들고 id를 돌려준다. 상한은 업로드 상태와 상관없이 그 회원의 다이어리 이미지 id 최댓값이다.
	// media_assets는 반려동물을 외래 키로 가리키지 않고 상한도 반려동물을 보지 않아, petId는 회원마다 겹치지 않는 임의의 값(memberId + 1000)을 쓴다
	private long diaryPhoto(Long memberId) {
		MediaAsset asset = MediaAsset.create(memberId, memberId + 1000, "DIARY_ATTACHMENT", "photo.jpg", "image/jpeg",
				1024, UUID.randomUUID().toString(), Instant.now());
		return saveMedia.save(asset).getId();
	}

	private RevokeAllLocationConsentResult revokeAll(Long memberId, UUID key, long expectedRevision) {
		return revokeLocationConsent.revokeAll(new RevokeAllLocationConsentCommand(memberId, key, expectedRevision));
	}

	private String revocationStatusOf(Long revocationId) {
		return jdbcTemplate.queryForObject("select status from location_revocation where id = ?", String.class,
				revocationId);
	}

	private long revocations(Long memberId) {
		return jdbcTemplate.queryForObject("select count(*) from location_revocation where member_id = ?", Long.class,
				memberId);
	}

	private long revisionOf(String email) {
		return jdbcTemplate.queryForObject("select location_consent_revision from member where email = ?", Long.class,
				email);
	}

	private long locationRows(String email) {
		return jdbcTemplate.queryForObject("""
				select count(*) from member_consent c join member m on m.id = c.member_id
				where m.email = ? and c.item = 'LOCATION'
				""", Long.class, email);
	}
}
