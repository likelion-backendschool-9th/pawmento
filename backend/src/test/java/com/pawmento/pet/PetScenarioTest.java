package com.pawmento.pet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.family.application.port.in.CheckPetAccessQuery;
import com.pawmento.family.application.port.in.CheckPetAccessUseCase;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.pet.application.port.out.HasPetRecordsPort;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/pet/manage.md 에 있다
@PawmentoSpringTest
@AutoConfigureMockMvc
class PetScenarioTest {

	private static final String PASSWORD = "correct-password";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private PetRegistrationPhotos registrationPhotos;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private HasPetRecordsPort hasPetRecords;

	@Autowired
	private SavePetFamilyMemberPort saveFamily;

	@Autowired
	private CheckPetAccessUseCase checkPetAccess;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TestClock clock;

	@BeforeEach
	void setUpClock() {
		// #46-S2 Given: 오늘(Asia/Seoul)이 2026-11-17
		clock.setInstant(Instant.parse("2026-11-16T15:00:00Z"));
	}

	@Test
	@DisplayName("#46-S1 이름·종으로 반려동물을 등록하면 201과 ACTIVE 상세를 받고 목록에 보인다")
	void createPet() throws Exception {
		Cookie cookie = loginAsNewMember();

		MvcResult created = createPet(cookie,
				"""
						{"name":"콩이","species":"BIRD","birthday":"2015-03-02"}
						""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.petId").isNumber())
			.andExpect(jsonPath("$.name").value("콩이"))
			.andExpect(jsonPath("$.species").value("BIRD"))
			.andExpect(jsonPath("$.mode").value("ACTIVE"))
			.andReturn();

		Long petId = readLong(created, "$.petId");

		mockMvc.perform(get("/api/v1/pets").cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.petId == %d)].name", petId).value("콩이"));
	}

	@Test
	@DisplayName("#46-S2 이름·종·미래 생일이 규칙에 맞지 않으면 400 VALIDATION이고 목록이 늘지 않는다")
	void createPetWithInvalidInput() throws Exception {
		Cookie cookie = loginAsNewMember();
		int before = listSize(cookie);

		createPet(cookie, """
				{"name":"","species":"DOG"}
				""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		createPet(cookie, """
				{"name":"%s","species":"DOG"}
				""".formatted("가".repeat(21)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		createPet(cookie, """
				{"name":"콩이","species":"UNKNOWN"}
				""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		createPet(cookie, """
				{"name":"콩이","species":"DOG","birthday":"2026-12-15"}
				""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		assertThat(listSize(cookie)).isEqualTo(before);
	}

	@Test
	@DisplayName("#516-S1 직접 입력한 동물 종류는 이름을 보존하고 기본 종류로 바꾸면 제거한다")
	void savesAndEditsCustomSpecies() throws Exception {
		Cookie cookie = loginAsNewMember();
		MvcResult created = createPet(cookie, """
				{"name":"콩이","species":"CUSTOM","customSpeciesName":"\u00A0수달\u3000"}
				""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.customSpeciesName").value("수달")).andReturn();
		Long petId = readLong(created, "$.petId");
		mockMvc.perform(patch("/api/v1/pets/{petId}", petId).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"콩콩"}
				"""))
			.andExpect(status().isOk()).andExpect(jsonPath("$.customSpeciesName").value("수달"));
		mockMvc.perform(patch("/api/v1/pets/{petId}", petId).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content("""
				{"species":"CUSTOM","customSpeciesName":"너구리"}
				"""))
			.andExpect(status().isOk()).andExpect(jsonPath("$.customSpeciesName").value("너구리"));
		mockMvc.perform(patch("/api/v1/pets/{petId}", petId).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content("""
				{"species":"BIRD"}
				"""))
			.andExpect(status().isOk()).andExpect(jsonPath("$.species").value("BIRD"));
		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(cookie))
			.andExpect(status().isOk()).andExpect(jsonPath("$.customSpeciesName").doesNotExist());
	}

	@Test
	@DisplayName("#85-S14 기존 그 외를 새로 지정하거나 종류와 직접 입력 이름의 조합이 틀리면 거절한다")
	void rejectsInvalidSpeciesWrites() throws Exception {
		Cookie cookie = loginAsNewMember();
		for (String invalid : List.of(
			"""
				{"name":"콩이","species":"OTHER"}
				""",
			"""
				{"name":"콩이","species":"CUSTOM","customSpeciesName":" "}
				""",
			"""
				{"name":"콩이","species":"CUSTOM"}
				""",
			"""
				{"name":"콩이","species":"BIRD","customSpeciesName":"앵무새"}
				""")) {
			assertInvalidSpeciesWrite("POST", invalid, createPet(cookie, invalid));
		}
		Long petId = createPetId(cookie, """
				{"name":"콩이","species":"CAT"}
				""");
		for (String invalid : List.of(
			"""
				{"species":"OTHER"}
				""",
			"""
				{"customSpeciesName":"수달"}
				""",
			"""
				{"name":"다른 이름","species":"CUSTOM"}
				""")) {
			assertInvalidSpeciesWrite("PATCH", invalid, mockMvc.perform(patch("/api/v1/pets/{petId}", petId)
				.cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(invalid)));
		}
		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("콩이"))
			.andExpect(jsonPath("$.species").value("CAT"));
	}

	private void assertInvalidSpeciesWrite(String method, String input, ResultActions response) {
		assertThatCode(() -> response.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION")))
			.as("%s 입력: %s", method, input)
			.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("#516-S2 등록·수정·조회에 품종을 포함하지 않고 직접 입력 종류를 보존한다")
	void retiresBreedAndPreservesCustomSpecies() throws Exception {
		Cookie cookie = loginAsNewMember();
		MvcResult created = createPet(cookie, """
				{"name":"콩이","species":"CUSTOM","customSpeciesName":"저빌"}
				""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.customSpeciesName").value("저빌"))
			.andExpect(jsonPath("$.breed").doesNotHaveJsonPath())
			.andReturn();
		Long petId = readLong(created, "$.petId");

		mockMvc.perform(patch("/api/v1/pets/{petId}", petId).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"콩콩","breed":"바꿀 품종"}
				"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("콩콩"))
			.andExpect(jsonPath("$.customSpeciesName").value("저빌"))
			.andExpect(jsonPath("$.breed").doesNotHaveJsonPath());

		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.customSpeciesName").value("저빌"))
			.andExpect(jsonPath("$.breed").doesNotHaveJsonPath());
		mockMvc.perform(get("/api/v1/pets").cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].customSpeciesName").value("저빌"))
			.andExpect(jsonPath("$[0].breed").doesNotHaveJsonPath());
	}

	@Test
	@DisplayName("#46-S3 소유자는 목록과 상세에서 같은 이름·종·모드를 본다")
	void listAndGetPet() throws Exception {
		Cookie cookie = loginAsNewMember();
		Long petId = createPetId(cookie, """
				{"name":"콩이","species":"DOG","birthday":"2015-03-02"}
				""");

		mockMvc.perform(get("/api/v1/pets").cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.petId == %d)].name", petId).value("콩이"))
			.andExpect(jsonPath("$[?(@.petId == %d)].species", petId).value("DOG"))
			.andExpect(jsonPath("$[?(@.petId == %d)].mode", petId).value("ACTIVE"));

		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("콩이"))
			.andExpect(jsonPath("$.species").value("DOG"))
			.andExpect(jsonPath("$.mode").value("ACTIVE"));
	}

	@Test
	@DisplayName("#46-S4 소유자가 이름을 수정하면 상세와 재조회에 반영된다")
	void editPet() throws Exception {
		Cookie cookie = loginAsNewMember();
		Long petId = createPetId(cookie, """
				{"name":"콩이","species":"DOG"}
				""");

		mockMvc
			.perform(patch("/api/v1/pets/{petId}", petId).cookie(cookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"콩콩","species":"DOG"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("콩콩"));

		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("콩콩"));
	}

	@Test
	@DisplayName("#46-S5 같은 이름으로 두 마리를 등록하면 태그가 서로 다르다")
	void createPetsWithSameName() throws Exception {
		Cookie cookie = loginAsNewMember();

		MvcResult first = createPet(cookie, """
				{"name":"보리","species":"DOG"}
				""").andExpect(status().isCreated()).andReturn();
		MvcResult second = createPet(cookie, """
				{"name":"보리","species":"DOG"}
				""").andExpect(status().isCreated()).andReturn();

		String tag1 = readString(first, "$.tag");
		String tag2 = readString(second, "$.tag");
		assertThat(tag1).isNotBlank();
		assertThat(tag2).isNotBlank();
		assertThat(tag1).isNotEqualTo(tag2);

		MvcResult list = mockMvc.perform(get("/api/v1/pets").cookie(cookie)).andExpect(status().isOk()).andReturn();
		assertThat(listSize(cookie)).isEqualTo(2);
		assertThat((java.util.List<?>) JsonPath.read(list.getResponse().getContentAsString(), "$[?(@.name == '보리')]"))
			.hasSize(2);
	}

	@Test
	@DisplayName("#46-S6 소유자가 모드를 GARDEN과 ACTIVE로 바꿀 수 있다")
	void changePetMode() throws Exception {
		Cookie cookie = loginAsNewMember();
		Long petId = createPetId(cookie, """
				{"name":"콩이","species":"DOG"}
				""");

		mockMvc
			.perform(patch("/api/v1/pets/{petId}/mode", petId).cookie(cookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"mode":"GARDEN"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.mode").value("GARDEN"));

		mockMvc
			.perform(patch("/api/v1/pets/{petId}/mode", petId).cookie(cookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"mode":"ACTIVE"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.mode").value("ACTIVE"));
	}

	@Test
	@DisplayName("#46-S7 잘못된 모드면 400 VALIDATION이고 모드는 그대로다")
	void changePetModeWithInvalidValue() throws Exception {
		Cookie cookie = loginAsNewMember();
		Long petId = createPetId(cookie, """
				{"name":"콩이","species":"DOG"}
				""");

		mockMvc
			.perform(patch("/api/v1/pets/{petId}/mode", petId).cookie(cookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"mode":"PARK"}
						"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("모드를 선택해 주세요."));

		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.mode").value("ACTIVE"));
	}

	@Test
	@DisplayName("#46-S8 로그인 없이 목록을 부르면 401이고 로그인 페이지로 넘기지 않는다")
	void listPetsWithoutLogin() throws Exception {
		mockMvc.perform(get("/api/v1/pets"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(header().doesNotExist(HttpHeaders.LOCATION));
	}

	@Test
	@DisplayName("#46-S9 다른 회원의 반려동물은 조회·수정·모드 변경·삭제할 수 없다")
	void accessOtherMembersPet() throws Exception {
		Cookie owner = loginAsNewMember();
		Long petId = createPetId(owner, """
				{"name":"콩이","species":"DOG"}
				""");
		Cookie other = loginAsNewMember();

		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(other)).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.message").value("권한이 없습니다."));
		assertPetManagementForbidden(petId, other);
		assertPetUnchanged(petId, owner);
	}

	@Test
	@DisplayName("#133-S9 가족 회원도 반려동물의 프로필 수정·모드 변경·삭제를 할 수 없다")
	void familyMemberCannotManagePet() throws Exception {
		Cookie owner = loginAsNewMember();
		Long petId = createPetId(owner, """
				{"name":"콩이","species":"DOG"}
				""");
		Cookie family = loginAsNewMember();
		MvcResult member = mockMvc.perform(get("/api/v1/members/me").cookie(family))
			.andExpect(status().isOk()).andReturn();
		Long familyId = readLong(member, "$.id");
		saveFamily.save(PetFamilyMember.join(petId, familyId, Instant.now()));
		assertThat(checkPetAccess.check(new CheckPetAccessQuery(petId, familyId)).role()).isEqualTo("FAMILY");

		assertPetManagementForbidden(petId, family);
		assertPetUnchanged(petId, owner);
	}

	@Test
	@DisplayName("#133-S21 기록이 있어도 가장 먼저 가입한 가족이 승계하고 전 소유주 코드는 폐기한다")
	void removeFromManagementHandsOverToEarliestFamily() throws Exception {
		Cookie owner = loginAsNewMember();
		Cookie first = loginAsNewMember();
		Cookie later = loginAsNewMember();
		long petId = createPetId(owner, "{\"name\":\"콩이\",\"species\":\"DOG\"}");
		long otherPet = createPetId(first, "{\"name\":\"다른 친구\",\"species\":\"DOG\"}");
		long firstId = memberId(first);
		long laterId = memberId(later);
		String oldTag = jdbc.queryForObject("select tag from pets where id = ?", String.class, petId);
		jdbc.update("update pets set tag = ? where id = ?", oldTag, otherPet);
		saveFamily.save(PetFamilyMember.join(petId, laterId, Instant.parse("2026-11-20T00:00:00Z")));
		saveFamily.save(PetFamilyMember.join(petId, firstId, Instant.parse("2026-11-19T00:00:00Z")));
		String formerOwnerCode = issueInvite(owner, petId);
		// 가족은 초대 코드를 만들지 않는다 (#1079)
		issueInviteCall(later, petId).andExpect(status().isForbidden());
		doReturn(true).when(hasPetRecords).existsByPetId(petId);

		mockMvc.perform(delete("/api/v1/pets/{petId}", petId).cookie(owner))
			.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(owner)).andExpect(status().isForbidden());
		var successor = mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(first))
			.andExpect(status().isOk()).andReturn();
		assertThat((String) JsonPath.read(successor.getResponse().getContentAsString(), "$.tag"))
			.isNotEqualTo(oldTag);
		assertThat(checkPetAccess.check(new CheckPetAccessQuery(petId, firstId)).role()).isEqualTo("OWNER");
		assertThat(checkPetAccess.check(new CheckPetAccessQuery(petId, laterId)).role()).isEqualTo("FAMILY");
		assertThat(jdbc.queryForObject(
			"select count(*) from pet_family_members where pet_id = ? and member_id = ?", Long.class, petId, firstId))
			.isZero();
		assertThat(jdbc.queryForObject("select count(*) from pet_invite_codes where pet_id = ?", Long.class, petId))
			.isZero();
		joinInvite(loginAsNewMember(), formerOwnerCode).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("#133-S22 가족이 없으면 기록 확인 뒤에만 프로필과 초대 코드를 함께 지운다")
	void removeWithoutFamilyClearsInvitesOnlyAfterRecordsCheck() throws Exception {
		Cookie owner = loginAsNewMember();
		Cookie guest = loginAsNewMember();
		long empty = createPetId(owner, "{\"name\":\"빈 프로필\",\"species\":\"DOG\"}");
		long withRecords = createPetId(owner, "{\"name\":\"기록 있는 프로필\",\"species\":\"DOG\"}");
		String removedCode = issueInvite(owner, empty);
		String preservedCode = issueInvite(owner, withRecords);
		doReturn(true).when(hasPetRecords).existsByPetId(withRecords);

		mockMvc.perform(delete("/api/v1/pets/{petId}", empty).cookie(owner)).andExpect(status().isNoContent());
		assertThat(jdbc.queryForObject("select count(*) from pet_invite_codes where pet_id = ?", Long.class, empty))
			.isZero();
		joinInvite(guest, removedCode).andExpect(status().isNotFound());

		mockMvc.perform(delete("/api/v1/pets/{petId}", withRecords).cookie(owner)).andExpect(status().isConflict());
		joinInvite(guest, preservedCode).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#888-S1 시작 모드를 담아 등록하면 그 모드로, 생략하면 ACTIVE로 등록된다")
	void createPetWithStartMode() throws Exception {
		Cookie cookie = loginAsNewMember();

		Long gardenId = readLong(createPet(cookie, """
				{"name":"콩이","species":"DOG","mode":"GARDEN"}
				""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.mode").value("GARDEN"))
			.andReturn(), "$.petId");
		mockMvc.perform(get("/api/v1/pets/{petId}", gardenId).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.mode").value("GARDEN"));

		createPet(cookie, """
				{"name":"보리","species":"DOG"}
				""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.mode").value("ACTIVE"));
		createPet(cookie, """
				{"name":"두부","species":"DOG","mode":null}
				""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.mode").value("ACTIVE"));
	}

	@Test
	@DisplayName("#888-S2 잘못된 시작 모드는 400이고 아이가 생기지 않으며, 이미 쓴 사진이어도 400이다")
	void createPetWithInvalidStartMode() throws Exception {
		Cookie cookie = loginAsNewMember();
		long memberId = memberId(cookie);
		long photo = registrationPhotos.ready(memberId);

		for (String mode : List.of("\"PARK\"", "\"garden\"", "\"\"")) {
			assertThatCode(() -> assertValidation(createPetWithPhoto(cookie, photo, "콩이", mode), "모드를 선택해 주세요."))
				.as("등록 모드 입력: %s", mode).doesNotThrowAnyException();
		}
		assertThat(listSize(cookie)).isZero();

		// 거절된 요청은 사진을 연결하지 않아 같은 사진으로 다시 등록할 수 있다
		createPetWithPhoto(cookie, photo, "콩이", "\"ACTIVE\"").andExpect(status().isCreated());
		assertValidation(createPetWithPhoto(cookie, photo, "콩이", "\"PARK\""), "모드를 선택해 주세요.");
		assertThat(listSize(cookie)).isEqualTo(1);
	}

	@Test
	@DisplayName("#888-S3 같은 사진으로 다시 보낸 등록은 처음 아이를 돌려주고 모드를 바꾸지 않는다")
	void retriedCreateKeepsStartMode() throws Exception {
		Cookie cookie = loginAsNewMember();
		long photo = registrationPhotos.ready(memberId(cookie));

		Long petId = readLong(createPetWithPhoto(cookie, photo, "콩이", "\"GARDEN\"")
			.andExpect(status().isCreated()).andReturn(), "$.petId");

		createPetWithPhoto(cookie, photo, "콩이", "\"ACTIVE\"")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.petId").value(petId))
			.andExpect(jsonPath("$.mode").value("GARDEN"));
		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(cookie))
			.andExpect(jsonPath("$.mode").value("GARDEN"));
		assertThat(listSize(cookie)).isEqualTo(1);
	}

	private ResultActions createPetWithPhoto(Cookie cookie, long photo, String name, String modeJson) throws Exception {
		return mockMvc.perform(post("/api/v1/pets").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"%s\",\"species\":\"DOG\",\"profilePhotoAssetId\":%d,\"mode\":%s}"
				.formatted(name, photo, modeJson)));
	}

	private long memberId(Cookie cookie) throws Exception {
		return readLong(mockMvc.perform(get("/api/v1/members/me").cookie(cookie))
			.andExpect(status().isOk()).andReturn(), "$.id");
	}

	private String issueInvite(Cookie cookie, long petId) throws Exception {
		var result = issueInviteCall(cookie, petId).andExpect(status().isCreated()).andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.code");
	}

	private ResultActions issueInviteCall(Cookie cookie, long petId) throws Exception {
		return mockMvc.perform(post("/api/v1/families/invite-codes").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content("{\"petId\":" + petId + "}"));
	}

	private ResultActions joinInvite(Cookie cookie, String code) throws Exception {
		return mockMvc.perform(post("/api/v1/families/members").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"));
	}

	@Test
	@DisplayName("#46-S10 기록이 없으면 삭제되고, 있으면 409 CONFLICT다")
	void deletePet() throws Exception {
		Cookie cookie = loginAsNewMember();
		Long withoutRecords = createPetId(cookie, """
				{"name":"콩이","species":"DOG"}
				""");
		Long withRecords = createPetId(cookie, """
				{"name":"보리","species":"DOG"}
				""");
		doReturn(true).when(hasPetRecords).existsByPetId(withRecords);

		mockMvc.perform(delete("/api/v1/pets/{petId}", withoutRecords).cookie(cookie))
			.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/v1/pets/{petId}", withoutRecords).cookie(cookie))
			.andExpect(status().isNotFound());

		mockMvc.perform(delete("/api/v1/pets/{petId}", withRecords).cookie(cookie))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value("기록이 있는 반려동물은 삭제할 수 없습니다."));
		mockMvc.perform(get("/api/v1/pets/{petId}", withRecords).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("보리"));
	}

	@Test
	@DisplayName("#72-S1 도메인 입력 오류는 공통 처리로 400과 기존 메시지를 반환한다")
	void domainValidationUsesCommonHandler() throws Exception {
		Cookie cookie = loginAsNewMember();
		assertValidation(createPet(cookie, """
				{"name":"콩이","species":"DOG","birthday":"2026-12-15"}
				"""), "생일은 오늘 이전으로 입력해 주세요.");
		assertThat(listSize(cookie)).isZero();
		assertValidation(createPet(cookie, """
				{"name":" ","species":"DOG"}
				"""), "이름은 1~20자로 입력해 주세요.");
		assertThat(listSize(cookie)).isZero();

		List<String> invalidValues = List.of("null", "\" \"", "\"UNKNOWN\"");
		for (String value : invalidValues) {
			String body = "{\"name\":\"콩이\",\"species\":" + value + "}";
			assertThatCode(() -> assertValidation(createPet(cookie, body), "반려동물의 종류를 선택해 주세요."))
				.as("등록 종류 입력: %s", value).doesNotThrowAnyException();
			assertThat(listSize(cookie)).as("등록 종류 입력: %s", value).isZero();
		}

		Long petId = createPetId(cookie, """
				{"name":"콩이","species":"DOG"}
				""");
		for (String invalid : List.of(
			"{\"name\":\" \"}",
			"{\"name\":\"" + "가".repeat(21) + "\"}",
			"{\"name\":\"바뀌면안됨\",\"birthday\":\"2026-12-15\"}",
			"{\"species\":\"UNKNOWN\"}")) {
			String message = invalid.contains("birthday") ? "생일은 오늘 이전으로 입력해 주세요."
				: invalid.contains("species") ? "반려동물의 종류를 선택해 주세요." : "이름은 1~20자로 입력해 주세요.";
			assertThatCode(() -> {
				assertValidation(mockMvc.perform(patch("/api/v1/pets/" + petId).cookie(cookie)
					.contentType(MediaType.APPLICATION_JSON).content(invalid)), message);
				assertPetUnchanged(petId, cookie);
			}).as("수정 입력: %s", invalid).doesNotThrowAnyException();
		}
		for (String value : invalidValues) {
			assertThatCode(() -> {
				assertValidation(mockMvc.perform(patch("/api/v1/pets/{petId}/mode", petId).cookie(cookie)
					.contentType(MediaType.APPLICATION_JSON).content("{\"mode\":" + value + "}")), "모드를 선택해 주세요.");
				assertPetUnchanged(petId, cookie);
			}).as("모드 변경 입력: %s", value).doesNotThrowAnyException();
		}
	}

	private void assertValidation(ResultActions response, String message) throws Exception {
		response.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value(message));
	}

	@Test
	@DisplayName("#72-S3 없는 반려동물의 조회·수정·모드·삭제는 동일한 404 응답이다")
	void missingPetResponses() throws Exception {
		Cookie cookie = loginAsNewMember();
		for (var request : List.of(
			get("/api/v1/pets/9223372036854775807"),
			patch("/api/v1/pets/9223372036854775807").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"콩이\"}"),
			patch("/api/v1/pets/9223372036854775807/mode").contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"GARDEN\"}"),
			delete("/api/v1/pets/9223372036854775807"))) {
			mockMvc.perform(request.cookie(cookie)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.message").value("반려동물을 찾을 수 없습니다."));
		}
	}

	private void assertPetManagementForbidden(Long petId, Cookie requester) throws Exception {
		mockMvc
			.perform(patch("/api/v1/pets/{petId}", petId).cookie(requester)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"훔친콩"}
						"""))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.message").value("권한이 없습니다."));
		mockMvc
			.perform(patch("/api/v1/pets/{petId}/mode", petId).cookie(requester)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"mode":"GARDEN"}
						"""))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.message").value("권한이 없습니다."));
		mockMvc.perform(delete("/api/v1/pets/{petId}", petId).cookie(requester)).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.message").value("권한이 없습니다."));
	}

	private void assertPetUnchanged(Long petId, Cookie owner) throws Exception {
		mockMvc.perform(get("/api/v1/pets/{petId}", petId).cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("콩이"))
			.andExpect(jsonPath("$.mode").value("ACTIVE"));
	}

	private Cookie loginAsNewMember() throws Exception {
		String email = "guardian-" + UUID.randomUUID() + "@example.com";
		mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"보호자","verificationToken":"%s"}
						""".formatted(email, PASSWORD, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		MvcResult login = mockMvc
			.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s"}
						""".formatted(email, PASSWORD)))
			.andExpect(status().isOk())
			.andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	private ResultActions createPet(Cookie cookie, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/pets").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content(registrationPhotos.addTo(body, cookie)));
	}

	private Long createPetId(Cookie cookie, String body) throws Exception {
		MvcResult created = createPet(cookie, body).andExpect(status().isCreated()).andReturn();
		return readLong(created, "$.petId");
	}

	private int listSize(Cookie cookie) throws Exception {
		MvcResult result = mockMvc.perform(get("/api/v1/pets").cookie(cookie)).andExpect(status().isOk()).andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.length()");
	}

	private static Long readLong(MvcResult result, String path) throws Exception {
		Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
		return value.longValue();
	}

	private static String readString(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path);
	}

}
