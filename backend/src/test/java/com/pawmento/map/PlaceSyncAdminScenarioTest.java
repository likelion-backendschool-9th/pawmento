package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.map.application.exception.PublicDataSyncFailedException;
import com.pawmento.map.application.port.in.SyncPublicDataPlacesCommand;
import com.pawmento.map.application.port.in.SyncPublicDataPlacesUseCase;
import com.pawmento.map.application.port.out.LoadLocalDataPort;
import com.pawmento.map.application.port.out.LoadShelterDataPort;
import com.pawmento.map.application.port.out.ShelterSnapshot;
import com.pawmento.map.application.port.out.LocalDataSnapshot;
import com.pawmento.map.application.port.out.PlaceSyncLockPort;
import com.pawmento.map.domain.LocalDataRecord;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.ShelterRecord;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.SignUpTokens;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/map/animal-places.md(#172-S1, S4, S5, S8, S22)에 있다. 관리자 수동 가져오기 API(POST·GET /api/v1/admin/places/sync)를 요청으로 확인한다.
// 정부 서버는 가짜 포트로 대신한다. 이 테스트가 만든 places 행은 끝나면 지운다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false", "pawmento.map.public-data.sync.enabled=false" })
@AutoConfigureMockMvc
class PlaceSyncAdminScenarioTest {

	private static final String X = "199947.178659";

	private static final String Y = "453593.826987";

	private final JsonMapper json = JsonMapper.builder().build();

	@Autowired
	private MockMvc mvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private SignUpMemberUseCase signUp;

	@Autowired
	private PlaceSyncLockPort locks;

	@Autowired
	private SyncPublicDataPlacesUseCase syncUseCase;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private LoadLocalDataPort loader;

	@MockitoBean
	private LoadShelterDataPort shelterLoader;

	private long admin;

	private long user;

	@BeforeEach
	void setUp() {
		reset(loader, shelterLoader);
		jdbc.update("delete from places");
		String prefix = "sync-" + UUID.randomUUID();
		admin = signUp.signUp(signUpTokens.command(prefix + "-a@example.com", "password123", "관리자")).id();
		user = signUp.signUp(signUpTokens.command(prefix + "-u@example.com", "password123", "회원")).id();
		jdbc.update("update member set role='ADMIN' where id=?", admin);
		// 영업/정상 1곳, 폐업 1곳, 좌표 없음 1곳
		when(loader.load(any())).thenReturn(new LocalDataSnapshot(3, 3,
				List.of(new LocalDataRecord("m1", "영업/정상", "대학로동물병원", "서울특별시 종로구 대학로 1", null, "0222733233", X, Y, null),
						new LocalDataRecord("m2", "폐업", "폐업병원", "주소", null, null, X, Y, null),
						new LocalDataRecord("m3", "영업/정상", "좌표없는병원", "주소", null, null, "", "", null))));
	}

	@AfterEach
	void tearDown() {
		jdbc.update("delete from places");
	}

	private ResultActions asRole(long actor, String role, String url) throws Exception {
		return mvc.perform(post(url).with(jwt().jwt(j -> j.subject("" + actor).claim("role", role))
			.authorities(new SimpleGrantedAuthority("ROLE_" + role))));
	}

	private ResultActions asAdmin(String query) throws Exception {
		return asRole(admin, "ADMIN", "/api/v1/admin/places/sync" + query);
	}

	private ResultActions statusOf(String category) throws Exception {
		return mvc.perform(get("/api/v1/admin/places/sync?category=" + category)
			.with(jwt().jwt(j -> j.subject("" + admin).claim("role", "ADMIN"))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))));
	}

	// 가져오기는 백그라운드에서 돌아서, 끝날 때까지 상태를 조회한다
	private JsonNode awaitFinished(String category) throws Exception {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (System.nanoTime() < deadline) {
			JsonNode status = body(statusOf(category));
			if (!"RUNNING".equals(status.get("state").asText())) {
				return status;
			}
			Thread.sleep(50);
		}
		throw new AssertionError("가져오기가 20초 안에 끝나지 않았습니다: " + category);
	}

	private JsonNode body(ResultActions action) throws Exception {
		MvcResult result = action.andReturn();
		return json.readTree(result.getResponse().getContentAsString());
	}

	private long places() {
		return jdbc.queryForObject("select count(*) from places", Long.class);
	}

	@Test
	@DisplayName("#172-S22 [권한] 로그인하지 않았으면 401이고 가져오기는 시작되지 않는다")
	void requiresLogin() throws Exception {
		int status = mvc.perform(post("/api/v1/admin/places/sync?category=HOSPITAL")).andReturn().getResponse().getStatus();

		assertThat(status).isEqualTo(401);
		verify(loader, never()).load(any());
	}

	@Test
	@DisplayName("#172-S22 [권한] 일반 회원은 시작도 조회도 403이고 가져오기는 시작되지 않는다")
	void regularMemberIsForbidden() throws Exception {
		int status = asRole(user, "USER", "/api/v1/admin/places/sync?category=HOSPITAL").andReturn().getResponse().getStatus();

		assertThat(status).isEqualTo(403);
		verify(loader, never()).load(any());
		assertThat(places()).isZero();
		assertThat(asRoleGet(user, "USER").andReturn().getResponse().getStatus()).isEqualTo(403);
	}

	@Test
	@DisplayName("#172-S22 [권한] 토큰에는 ADMIN이라 적혀 있어도 지금 DB의 역할이 관리자가 아니면 시작도 조회도 403이다(역할이 바뀐 뒤에도 쓰던 토큰으로 못 쓴다)")
	void currentRoleIsCheckedAgainstTheDatabase() throws Exception {
		int status = asRole(user, "ADMIN", "/api/v1/admin/places/sync?category=HOSPITAL").andReturn().getResponse().getStatus();
		int statusQuery = asRoleGet(user, "ADMIN").andReturn().getResponse().getStatus();

		assertThat(status).isEqualTo(403);
		assertThat(statusQuery).isEqualTo(403);
		verify(loader, never()).load(any());
	}

	@Test
	@DisplayName("#172-S22 이 서버에서 돌린 적이 없는 종류는 NONE이고, 관리자가 부르면 바로 202와 RUNNING을 받으며, 끝난 뒤 조회하면 SUCCEEDED와 읽은·저장·제외·추가·갱신·삭제 건수가 있다")
	void adminStartsTheSync() throws Exception {
		assertThat(body(statusOf("GROOMING")).get("state").asText()).isEqualTo("NONE");

		ResultActions action = asAdmin("?category=GROOMING");

		assertThat(action.andReturn().getResponse().getStatus()).isEqualTo(202);
		JsonNode started = body(action);
		assertThat(started.get("category").asText()).isEqualTo("GROOMING");
		assertThat(started.get("state").asText()).isIn("RUNNING", "SUCCEEDED");

		JsonNode status = awaitFinished("GROOMING");
		assertThat(status.get("state").asText()).isEqualTo("SUCCEEDED");
		JsonNode result = status.get("result");
		for (String field : new String[] { "read", "saved", "excluded", "inserted", "updated", "deleted" }) {
			assertThat(result.has(field)).as(field).isTrue();
		}
	}

	@Test
	@DisplayName("#172-S1 병원 API의 행 3개(영업/정상, 폐업, 좌표 없음)를 가져오면 장소 1개가 HOSPITAL로 저장되고, 결과로 읽은 3·저장 1·제외 2(폐업 1, 좌표 없음 1)를 받는다")
	void importsHospitals() throws Exception {
		assertThat(asAdmin("?category=HOSPITAL").andReturn().getResponse().getStatus()).isEqualTo(202);

		JsonNode result = awaitFinished("HOSPITAL").get("result");
		assertThat(result.get("read").asInt()).isEqualTo(3);
		assertThat(result.get("saved").asInt()).isEqualTo(1);
		assertThat(result.get("excluded").asInt()).isEqualTo(2);
		assertThat(result.get("closed").asInt()).isEqualTo(1);
		assertThat(result.get("noCoordinates").asInt()).isEqualTo(1);
		assertThat(result.get("outOfRange").asInt()).isZero();
		assertThat(result.get("inserted").asInt()).isEqualTo(1);
		assertThat(result.get("updated").asInt()).isZero();
		assertThat(result.get("deleted").asInt()).isZero();
		assertThat(jdbc.queryForObject("select name from places where category='HOSPITAL' and source_id='m1'", String.class))
			.isEqualTo("대학로동물병원");
		assertThat(places()).isEqualTo(1);
		verify(shelterLoader, never()).load();
	}

	@Test
	@DisplayName("#172-S8 category=SHELTER로 부르면 보호센터를 가져와 위도·경도가 있는 곳을 SHELTER로 저장하고 좌표가 빈 곳은 제외하며, 병원 장소는 건드리지 않는다")
	void importsShelters() throws Exception {
		jdbc.update("""
				insert into places (category, source_id, name, latitude, longitude, open24h, created_at, updated_at)
				values ('HOSPITAL', 'h1', '그대로 있어야 하는 병원', 37.5, 127.0, false, now(), now())
				""");
		when(shelterLoader.load()).thenReturn(new ShelterSnapshot(500,
				List.of(new ShelterRecord("c1", "서울 센터", "서울특별시 종로구 1", "02-733-9006", "37.57", "126.98", "00:00",
						"24:00", "토요일+일요일", "2026-01-02"),
						new ShelterRecord("c2", "좌표 없는 센터", "주소", null, "", "", null, null, null, null))));

		assertThat(asAdmin("?category=SHELTER").andReturn().getResponse().getStatus()).isEqualTo(202);
		JsonNode status = awaitFinished("SHELTER");
		assertThat(status.get("state").asText()).isEqualTo("SUCCEEDED");
		JsonNode body = status.get("result");
		assertThat(body.get("category").asText()).isEqualTo("SHELTER");
		assertThat(body.get("read").asInt()).isEqualTo(2);
		assertThat(body.get("saved").asInt()).isEqualTo(1);
		assertThat(body.get("noCoordinates").asInt()).isEqualTo(1);
		assertThat(body.get("excluded").asInt()).isEqualTo(1);
		assertThat(body.get("closed").asInt()).isZero();
		assertThat(jdbc.queryForObject("select open24h from places where category='SHELTER' and source_id='c1'",
				Boolean.class))
			.isTrue();
		assertThat(jdbc.queryForObject("select closed_days from places where source_id='c1'", String.class))
			.isEqualTo("토요일+일요일");
		assertThat(jdbc.queryForObject("select count(*) from places where category='HOSPITAL' and source_id='h1'",
				Long.class))
			.isEqualTo(1);
		verify(loader, never()).load(any());
	}

	private ResultActions asRoleGet(long actor, String role) throws Exception {
		return mvc.perform(get("/api/v1/admin/places/sync?category=HOSPITAL")
			.with(jwt().jwt(j -> j.subject("" + actor).claim("role", role))
				.authorities(new SimpleGrantedAuthority("ROLE_" + role))));
	}

	@Test
	@DisplayName("#172-S4 다시 돌리면 새 장소는 추가하고 바뀐 값만 갱신하며 이번 목록에 없는 같은 종류의 장소는 지우고, 다른 종류는 같은 관리번호여도 건드리지 않는다")
	void secondRunUpdatesChangedAndDeletesMissing() throws Exception {
		asAdmin("?category=HOSPITAL");
		awaitFinished("HOSPITAL");
		// 저장된 m1의 이름이 원본과 달라져 있으면 다시 가져올 때 원본 값으로 갱신된다
		jdbc.update("update places set name='바뀐 이름' where category='HOSPITAL' and source_id='m1'");
		jdbc.update("""
				insert into places (category, source_id, name, latitude, longitude, open24h, created_at, updated_at)
				values ('HOSPITAL', 'stale-1', '사라진 병원 1', 37.5, 127.0, false, now(), now()),
				       ('HOSPITAL', 'stale-2', '사라진 병원 2', 37.5, 127.0, false, now(), now()),
				       ('HOSPITAL', 'stale-3', '사라진 병원 3', 37.5, 127.0, false, now(), now())
				""");
		// 다른 종류는 같은 관리번호(m1)여도 건드리지 않는다
		jdbc.update("""
				insert into places (category, source_id, name, latitude, longitude, open24h, created_at, updated_at)
				values ('GROOMING', 'other-kind', '다른 종류', 37.5, 127.0, false, now(), now()),
				       ('GROOMING', 'm1', '같은 관리번호의 미용', 37.5, 127.0, false, now(), now())
				""");
		// 이번 응답에는 새 병원 두 곳(m4, m5)이 더 있다. 추가·갱신·삭제가 서로 다른 값(2, 1, 3)이 되게 한다.
		// 저장할 3곳이 기존 4곳의 절반 이상이라 절반 규칙(#172-S5)에는 걸리지 않는다
		when(loader.load(any())).thenReturn(new LocalDataSnapshot(5, 5,
				List.of(new LocalDataRecord("m1", "영업/정상", "대학로동물병원", "서울특별시 종로구 대학로 1", null, "0222733233", X, Y, null),
						new LocalDataRecord("m2", "폐업", "폐업병원", "주소", null, null, X, Y, null),
						new LocalDataRecord("m3", "영업/정상", "좌표없는병원", "주소", null, null, "", "", null),
						new LocalDataRecord("m4", "영업/정상", "새 병원 4", "주소", null, null, X, Y, null),
						new LocalDataRecord("m5", "영업/정상", "새 병원 5", "주소", null, null, X, Y, null))));

		asAdmin("?category=HOSPITAL");
		JsonNode second = awaitFinished("HOSPITAL").get("result");

		assertThat(second.get("inserted").asInt()).isEqualTo(2);
		assertThat(second.get("updated").asInt()).isEqualTo(1);
		assertThat(second.get("deleted").asInt()).isEqualTo(3);
		assertThat(jdbc.queryForObject("select name from places where category='HOSPITAL' and source_id='m1'", String.class))
			.isEqualTo("대학로동물병원");
		assertThat(jdbc.queryForObject("select count(*) from places where source_id like 'stale-%'", Long.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from places where category='GROOMING'", Long.class)).isEqualTo(2);
	}

	@Test
	@DisplayName("#172-S22 category가 없거나 중복이거나 소문자이거나 모르는 종류이면 400이고, 가져오기는 시작되지 않는다")
	void invalidCategoryIsRejected() throws Exception {
		for (String query : new String[] { "", "?category=", "?category=hospital", "?category=CAFE",
				"?category=HOSPITAL&category=GROOMING", "?category=HOSPITAL,GROOMING", "?other=HOSPITAL" }) {
			ResultActions action = asAdmin(query);

			assertThat(action.andReturn().getResponse().getStatus()).as("query=%s", query).isEqualTo(400);
			assertThat(body(action).get("code").asText()).as("query=%s", query).isEqualTo("VALIDATION");
		}
		verify(loader, never()).load(any());
	}

	@Test
	@DisplayName("#172-S5 [외부] 받기가 실패하면 상태가 FAILED(FETCH_FAILED)이고 저장된 장소는 하나도 바뀌지 않으며, 다음 실행이 처음부터 다시 받을 수 있게 잠금을 놓는다")
	void failedFetchLeavesPlacesUntouched() throws Exception {
		jdbc.update("""
				insert into places (category, source_id, name, latitude, longitude, open24h, created_at, updated_at)
				values ('HOSPITAL', 'keep', '그대로 있어야 하는 병원', 37.5, 127.0, false, now(), now())
				""");
		when(loader.load(any())).thenThrow(PublicDataSyncFailedException.fetchFailed(new RuntimeException("시간 초과")));

		assertThat(asAdmin("?category=HOSPITAL").andReturn().getResponse().getStatus()).isEqualTo(202);
		JsonNode status = awaitFinished("HOSPITAL");

		assertThat(status.get("state").asText()).isEqualTo("FAILED");
		assertThat(status.get("failure").asText()).isEqualTo("FETCH_FAILED");
		assertThat(jdbc.queryForObject("select name from places where source_id='keep'", String.class))
			.isEqualTo("그대로 있어야 하는 병원");
		assertThat(places()).isEqualTo(1);
		// 다음 실행(수동 포함)이 처음부터 다시 받으려면 잠금이 풀려 있어야 한다. 안 놓으면 다음 실행이 영영 막힌다
		var lock = locks.tryAcquire(PlaceCategory.HOSPITAL);
		assertThat(lock).isPresent();
		lock.get().close();
	}

	@Test
	@DisplayName("#172-S22 [동시성] 가져오는 중에 같은 종류를 다시 시작하면 409이고, 다른 종류는 시작할 수 있으며, 끝나면 다시 시작할 수 있다")
	void rejectsSecondStartWhileRunning() throws Exception {
		CountDownLatch inLoader = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		when(loader.load(any())).thenAnswer(invocation -> {
			inLoader.countDown();
			release.await(20, TimeUnit.SECONDS);
			return new LocalDataSnapshot(0, 0, List.of());
		});

		assertThat(asAdmin("?category=HOSPITAL").andReturn().getResponse().getStatus()).isEqualTo(202);
		assertThat(inLoader.await(10, TimeUnit.SECONDS)).isTrue();

		ResultActions blocked = asAdmin("?category=HOSPITAL");
		assertThat(blocked.andReturn().getResponse().getStatus()).isEqualTo(409);
		assertThat(body(blocked).get("code").asText()).isEqualTo("CONFLICT");
		assertThat(body(statusOf("HOSPITAL")).get("state").asText()).isEqualTo("RUNNING");
		// 다른 종류는 막지 않는다
		ResultActions other = asAdmin("?category=GROOMING");
		assertThat(other.andReturn().getResponse().getStatus()).isEqualTo(202);
		assertThat(body(other).get("category").asText()).isEqualTo("GROOMING");

		release.countDown();
		assertThat(awaitFinished("HOSPITAL").get("state").asText()).isEqualTo("SUCCEEDED");
		assertThat(awaitFinished("GROOMING").get("state").asText()).isEqualTo("SUCCEEDED");
		assertThat(asAdmin("?category=HOSPITAL").andReturn().getResponse().getStatus()).isEqualTo(202);
		awaitFinished("HOSPITAL");
	}

	@Test
	@DisplayName("#172-S22 [동시성] 다른 곳(자동 실행 등)이 같은 종류의 잠금을 쥐고 있으면 받지 않고 FAILED(ALREADY_RUNNING)이며, 다른 종류는 막히지 않는다")
	void lockHeldElsewhereMakesTheRunFail() throws Exception {
		try (var lock = locks.tryAcquire(PlaceCategory.HOSPITAL).orElseThrow()) {
			assertThat(asAdmin("?category=HOSPITAL").andReturn().getResponse().getStatus()).isEqualTo(202);
			JsonNode blocked = awaitFinished("HOSPITAL");

			assertThat(blocked.get("state").asText()).isEqualTo("FAILED");
			assertThat(blocked.get("failure").asText()).isEqualTo("ALREADY_RUNNING");
			verify(loader, never()).load(any());

			assertThat(asAdmin("?category=GROOMING").andReturn().getResponse().getStatus()).isEqualTo(202);
			assertThat(awaitFinished("GROOMING").get("state").asText()).isEqualTo("SUCCEEDED");
		}
	}

	@Test
	@DisplayName("#172-S22 [동시성] 바깥 트랜잭션 안에서는 가져오기를 부를 수 없고, 받기도 잠금도 시작하지 않는다")
	void cannotRunInsideAnOuterTransaction() {
		assertThatThrownBy(() -> new TransactionTemplate(transactionManager)
			.executeWithoutResult(status -> syncUseCase.sync(new SyncPublicDataPlacesCommand("HOSPITAL"))))
			.isInstanceOf(IllegalTransactionStateException.class);

		verify(loader, never()).load(any());
		var lock = locks.tryAcquire(PlaceCategory.HOSPITAL);
		assertThat(lock).isPresent();
		lock.get().close();
	}

}
