package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.family.application.port.in.LeaveFamilyCommand;
import java.time.LocalDate;
import com.pawmento.family.application.port.in.LeaveFamilyUseCase;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import java.time.Instant;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.map.application.port.out.DiaryLocationStorePort;
import com.pawmento.map.domain.DiaryLocationValue;
import com.pawmento.map.domain.LocationSource;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/map/memory-location.md에 있다.
// 위치 저장·부모 권한은 diary 시나리오가 확인한다. 여기서는 영역 경계/상한/핀 접근을 확인한다.
// 서명 키는 테스트 전용 값이다. 실제 환경의 키로 쓰지 않는다
@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.location.family-sharing-enabled=true")
@AutoConfigureMockMvc
class MapPinScenarioTest {

	private static final String PASSWORD = "correct-password";
	private long pet;

	// 테스트끼리 같은 DB를 쓰고 기록 id는 유일해야 하므로 겹치지 않게 센다
	private static final AtomicLong RECORD_IDS = new AtomicLong(1_000);

	// 서울 근처의 영역. 안쪽 좌표와 바깥 좌표를 만들 때 쓴다
	private static final String AREA = "minLatitude=37.0&minLongitude=126.0&maxLatitude=38.0&maxLongitude=128.0";

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private DiaryLocationStorePort diaryLocationStore;

	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired private PetRegistrationPhotos pets;
	@Autowired private SavePetFamilyMemberPort family;
	@Autowired private LeaveFamilyUseCase leave;
	@Autowired private CreateDiaryEntryUseCase diaries;

	private record Guardian(long id, Cookie cookie) {
	}

	@Test
	@DisplayName("#19-S5 영역 안의 핀만 조회되고 영역 밖 기록은 나오지 않는다. 경계선 위의 핀도 나오고 장소 이름이 없으면 null이며, 같은 영역의 다른 반려동물 핀은 나오지 않는다. 영역 값이 없거나 범위를 벗어나거나 최솟값이 최댓값보다 크거나 petId가 잘못되면 JSON 에러가 달린 400이다")
	void onlyPinsInsideArea() throws Exception {
		Guardian me = signUpAndLogin();
		long inside = saveLocation(me, pet, 37.5, 127.0, "강남역");
		saveLocation(me, pet, 36.9, 127.0, null); // 위도 아래
		saveLocation(me, pet, 38.1, 127.0, null); // 위도 위
		saveLocation(me, pet, 37.5, 125.9, null); // 경도 왼쪽
		saveLocation(me, pet, 37.5, 128.1, null); // 경도 오른쪽
		long onMin = saveLocation(me, pet, 37.0, 126.0, null); // 경계선 위(최솟값)
		long onMax = saveLocation(me, pet, 38.0, 128.0, null); // 경계선 위(최댓값)
		long anotherPet = pets.createReadyPet(me.id(), "나비", "CAT", null).petId();
		saveLocation(me, anotherPet, 37.5, 127.0, null); // 같은 영역의 다른 반려동물

		mockMvc.perform(pins(me, pet, AREA))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.pins.length()").value(3))
			.andExpect(jsonPath("$.pins[0].diaryId").value(inside))
			.andExpect(jsonPath("$.pins[0].latitude").value(37.5))
			.andExpect(jsonPath("$.pins[0].longitude").value(127.0))
			.andExpect(jsonPath("$.pins[0].placeName").value("강남역"))
			// 요청한 petId가 곧 핀의 반려동물이라 응답에 담지 않는다
			.andExpect(jsonPath("$.pins[0].petId").doesNotExist())
			.andExpect(jsonPath("$.pins[1].diaryId").value(onMin))
			.andExpect(jsonPath("$.pins[1].placeName").value((Object) null))
			.andExpect(jsonPath("$.pins[2].diaryId").value(onMax))
			.andExpect(jsonPath("$.truncated").value(false));

		// 요청 경로의 대표 400. 입력 조합은 MapQueryParametersTest·CoordinateRangeTest·MapAreaTest가 확인한다
		// 값이 없다
		mockMvc.perform(pins(me, pet, "minLatitude=37.0&minLongitude=126.0&maxLatitude=38.0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(pins(me, pet, "")).andExpect(status().isBadRequest());
		// 범위를 벗어났다. -91은 경도 범위 안이라, 컨트롤러가 minLatitude를 위도로 읽어야 위도 문구로 거절된다
		mockMvc.perform(pins(me, pet, "minLatitude=-91&minLongitude=126.0&maxLatitude=38.0&maxLongitude=128.0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("위도는 -90 이상 90 이하로 입력해 주세요."));
		// 영역의 최솟값이 최댓값보다 크다
		mockMvc.perform(pins(me, pet, "minLatitude=38.0&minLongitude=126.0&maxLatitude=37.0&maxLongitude=128.0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("영역의 최솟값은 최댓값보다 클 수 없습니다."));
		// double로는 같아지는 1e-400과 0도 십진수 그대로 영역에 넘겨 역전으로 거절한다
		mockMvc.perform(pins(me, pet, "minLatitude=1e-400&minLongitude=126.0&maxLatitude=0&maxLongitude=128.0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("영역의 최솟값은 최댓값보다 클 수 없습니다."));
		// 반려동물 id가 없거나 숫자가 아니면 본문 없는 400이 아니라 JSON 에러다
		mockMvc.perform(get("/api/v1/maps/pins?" + AREA).cookie(me.cookie()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("petId를 입력해 주세요."));
		mockMvc.perform(get("/api/v1/maps/pins?petId=abc&" + AREA).cookie(me.cookie()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("petId는 1 이상의 정수로 입력해 주세요."));
	}

	@Test
	@DisplayName("#19-S5 [보안] 저장된 행이 도메인 규칙에 맞지 않으면 핀 조회는 400 VALIDATION이 아니라 500 INTERNAL_ERROR이고 내부 정보는 응답에 없다")
	void storedRowBreakingDomainRuleIsServerError() throws Exception {
		Guardian me = signUpAndLogin();
		// 이모지 128개: PostgreSQL varchar(255)에는 들어가지만 Java String.length()는 256이다
		jdbcTemplate.update("""
				insert into diary_location (diary_id, pet_id, created_by, latitude, longitude, place_name, created_at, updated_at)
				values (?, ?, ?, 37.5, 127.0, ?, now(), now())
				""", RECORD_IDS.incrementAndGet(), pet, me.id(), "\uD83D\uDC36".repeat(128));

		MvcResult result = mockMvc.perform(pins(me, pet, AREA))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
			.andReturn();

		// 장소 이름 규칙 문구, 예외 이름, 행 id 같은 내부 정보를 응답에 싣지 않는다
		String body = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		assertThat(body).doesNotContain("장소 이름").doesNotContain("Exception").doesNotContain("id=");
	}

	@Test
	@DisplayName("#19-S6 영역 안의 핀이 정확히 500개이면 잘리지 않고, 500개를 넘으면 500개만 오래된 순으로 돌려주고 잘렸다고 알려 준다")
	void truncatesOverLimit() throws Exception {
		Guardian me = signUpAndLogin();
		long first = 0;
		for (int i = 0; i < 500; i++) {
			long diaryId = saveLocation(me, pet, 37.5, 127.0, null);
			if (i == 0) {
				first = diaryId;
			}
		}

		JsonNode exactly = readBody(mockMvc.perform(pins(me, pet, AREA)).andExpect(status().isOk()).andReturn());
		assertThat(exactly.get("pins")).hasSize(500);
		assertThat(exactly.get("truncated").asBoolean()).isFalse();

		saveLocation(me, pet, 37.5, 127.0, null);
		JsonNode body = readBody(mockMvc.perform(pins(me, pet, AREA)).andExpect(status().isOk()).andReturn());

		assertThat(body.get("pins")).hasSize(500);
		assertThat(body.get("truncated").asBoolean()).isTrue();
		// 가장 오래된 기록부터 500개이고, 501번째는 빠진다
		assertThat(body.get("pins").get(0).get("diaryId").asLong()).isEqualTo(first);
		assertThat(body.get("pins").get(499).get("diaryId").asLong()).isEqualTo(first + 499);
	}

	@Test
	@DisplayName("#19-S7 로그인 없이 부르면 401과 JSON 에러를 받는다")
	void withoutLogin() throws Exception {
		mockMvc.perform(get("/api/v1/maps/pins?petId=" + pet + "&" + AREA))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	@DisplayName("#19-S7 같은 아이의 현재 가족 핀은 함께 조회하고 비가족과 가족에서 나간 회원은 거부한다 (고침 #453: 승인 #448 가족 공동 조회)")
	void currentFamilySharesPins() throws Exception {
		Guardian me = signUpAndLogin();
		Guardian other = signUpAndLogin();
		family.save(PetFamilyMember.join(pet, other.id(), Instant.now()));
	jdbcTemplate.update("""
		insert into diary_location
		(diary_id, pet_id, created_by, latitude, longitude, source, created_at, updated_at)
		select id, ?, ?, 37.5, 127.0, 'MANUAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
		from generate_series(1000000, 1000500) as hidden(id)
		""", pet, me.id());
		long mine = sharedPin(me, other, 37.5, 127.0, "내 기록", LocationSource.MANUAL, null);
		long theirs = sharedPin(other, me, 37.5, 127.0, "남의 기록", LocationSource.MANUAL, null);

	mockMvc.perform(pins(other, pet, AREA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pins.length()").value(2))
				.andExpect(jsonPath("$.pins[0].diaryId").value(mine))
				.andExpect(jsonPath("$.pins[1].diaryId").value(theirs))
				.andExpect(jsonPath("$.truncated").value(false));
	mockMvc.perform(pins(me, pet, AREA))
		.andExpect(status().isOk())
		.andExpect(jsonPath("$.pins.length()").value(500))
		.andExpect(jsonPath("$.truncated").value(true));

		Guardian outsider = signUpAndLogin();
		mockMvc.perform(pins(outsider, pet, AREA)).andExpect(status().isForbidden());
		mockMvc.perform(pins(me, Long.MAX_VALUE, AREA)).andExpect(status().isNotFound());
		// 핀 읽기와 기존 산책 시작 권한은 분리한다.
		mockMvc.perform(post("/api/v1/maps/walks").cookie(other.cookie())
			.contentType(MediaType.APPLICATION_JSON).content("{\"petId\":" + pet + "}"))
			.andExpect(status().isForbidden());
		// 가족에서 나가면 함께 보던 핀도 실제 가족 접근 확인에서 거절된다(#682 리뷰: 지운 #585-S1의 이탈 확인)
		leave.leave(new LeaveFamilyCommand(other.id(), pet));
		mockMvc.perform(pins(other, pet, AREA)).andExpect(status().isForbidden());
		mockMvc.perform(pins(me, pet, AREA)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#510-S6 가족의 핀을 받으면 조회 뒤 그 가족의 위치를 보여 준 확인자료가 출처(사진·고른 위치)마다 같은 날 한 줄만 남고, 내 핀에는 남지 않는다")
	void familyViewUsage() throws Exception {
		Guardian owner = signUpAndLogin();
		Guardian viewer = signUpAndLogin();
		family.save(PetFamilyMember.join(pet, viewer.id(), Instant.now()));
		sharedPin(owner, viewer, 37.5, 127.0, "공원", LocationSource.MANUAL, null);
		sharedPin(owner, viewer, 37.55, 127.05, "공원 입구", LocationSource.MANUAL, null);
		sharedPin(owner, viewer, 37.6, 127.1, "카페", LocationSource.PHOTO_EXIF, pets.ready(owner.id()));
		saveLocation(viewer, pet, 37.7, 127.2, "산책로");

		for (int call = 0; call < 3; call++) {
			mockMvc.perform(pins(viewer, pet, AREA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pins.length()").value(4));
		}

		assertThat(familyViews(owner.id()))
			.as("주인의 고른 위치 핀 둘과 사진 위치 핀 하나를 세 번 받아도 출처마다 하루 한 줄")
			.containsExactlyInAnyOrder("FAMILY_VIEW,MANUAL,FAMILY," + viewer.id(), "FAMILY_VIEW,PHOTO,FAMILY," + viewer.id());
		assertThat(familyViews(viewer.id())).as("본인 핀은 남기지 않는다").isEmpty();
	}

	private List<String> familyViews(long ownerId) {
		return jdbcTemplate.queryForList("""
				select purpose || ',' || source || ',' || recipient || ',' || recipient_member_id
				from location_usage_records where member_id = ? and purpose = 'FAMILY_VIEW' order by id
				""", String.class, ownerId);
	}

  private long sharedPin(Guardian author, Guardian recipient, double latitude, double longitude,
      String placeName, LocationSource source, Long assetId) {
    long diaryId = diaries.create(new CreateDiaryEntryCommand(
        author.id(), pet, "함께 본 위치", LocalDate.now(), "지도 테스트")).diaryId();
    diaryLocationStore.lock(diaryId);
    diaryLocationStore.write(diaryId, pet, author.id(), 0,
        new DiaryLocationValue(latitude, longitude, placeName, source, assetId));
    jdbcTemplate.update("insert into diary_location_shares values (?,?,?,CURRENT_TIMESTAMP)",
        diaryId, recipient.id(), "diary-family-location-v1");
    return diaryId;
  }

	private long saveLocation(Guardian guardian, long petId, double latitude, double longitude, String placeName) {
		long diaryId = RECORD_IDS.incrementAndGet();
		diaryLocationStore.lock(diaryId);
		diaryLocationStore.write(diaryId, petId, guardian.id(), 0, new DiaryLocationValue(latitude, longitude, placeName));
		return diaryId;
	}

	private RequestBuilder pins(Guardian guardian, long petId, String query) {
		return get("/api/v1/maps/pins?petId=" + petId + (query.isEmpty() ? "" : "&" + query))
			.cookie(guardian.cookie());
	}

	private Guardian signUpAndLogin() throws Exception {
		String email = "guardian-" + UUID.randomUUID() + "@example.com";
		String body = "{\"email\":\"%s\",\"password\":\"%s\",\"nickname\":\"보호자\",\"verificationToken\":\"%s\"}"
			.formatted(email, PASSWORD, signUpTokens.issue(email));
		MvcResult signUp = mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated())
			.andReturn();
		long id = readBody(signUp).get("id").asLong();
		ResultActions login = mockMvc.perform(post("/api/v1/auth/login")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)));
		Cookie cookie = login.andExpect(status().isOk()).andReturn().getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		if (pet == 0) pet = pets.createReadyPet(id, "보리", "DOG", null).petId();
		return new Guardian(id, new Cookie(AccessTokenCookie.NAME, cookie.getValue()));
	}

	private JsonNode readBody(MvcResult result) throws Exception {
		return jsonMapper.readTree(result.getResponse().getContentAsString());
	}

}
