package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.family.application.port.in.IssueInviteCodeCommand;
import com.pawmento.family.application.port.in.IssueInviteCodeUseCase;
import com.pawmento.family.application.port.in.JoinFamilyCommand;
import com.pawmento.family.application.port.in.JoinFamilyUseCase;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.global.security.JwtClaims;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

@PawmentoSpringTest
@AutoConfigureMockMvc
class CommunityAccessScenarioTest {

	private static final String POSTS = "/api/v1/posts";
	private static final List<String> REACTION_PATHS = List.of(POSTS + "/{postId}/like", POSTS + "/{postId}/bookmark");
	private static final String PASSWORD = "correct-password";
	private static final String POST_BODY = """
		{"category":"CARE","title":"콩이 돌봄 이야기","body":"본문"}
		""";

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("pawmento.media.root", storage::toString);
	}

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired JwtEncoder jwtEncoder;
	@Autowired SignUpMemberUseCase signUp;
	@Autowired SignUpTokens signUpTokens;
	@Autowired PetRegistrationPhotos pets;
	@Autowired IssueInviteCodeUseCase inviteCodes;
	@Autowired JoinFamilyUseCase joinFamily;
	@Autowired SaveMediaAssetPort assets;

	@Test
	@DisplayName("#790-S1 소유자와 가족은 글 목록·상세·쓰기와 첨부 원본·썸네일 GET·HEAD를 쓸 수 있다")
	void ownerAndFamilyCanUsePostsAndAttachments() throws Exception {
		Member owner = login("보호자");
		Member family = login("가족");
		long petId = createPet(owner);
		join(owner, family, petId);
		var image = PostAttachmentFixtures.ready(storage, assets, owner.id(), null, "COMMUNITY_POST_ATTACHMENT");
		long postId = createPostWithImage(owner, image.id());

		for (Member member : List.of(owner, family)) {
			mvc.perform(get(POSTS + "?category=CARE").cookie(member.cookie())).andExpect(status().isOk());
			mvc.perform(get(POSTS + "/" + postId).cookie(member.cookie())).andExpect(status().isOk());
			writePost(member, POST_BODY).andExpect(status().isCreated());

			for (String variant : List.of("content", "thumbnail")) {
				String path = attachmentUrl(postId, image.id(), variant);
				mvc.perform(get(path).cookie(member.cookie())).andExpect(statusForRequest(200));
				mvc.perform(head(path).cookie(member.cookie())).andExpect(statusForRequest(200));
			}
		}
	}

	@Test
	@DisplayName("#790-S2 쿠키 없음과 만료 쿠키는 카테고리와 글 조회 경로에서 401이다")
	void missingOrExpiredCookieIsUnauthorized() throws Exception {
		Member author = login("보호자");
		createPet(author);
		long postId = createdPostId(writePost(author, POST_BODY));
		Cookie expired = expiredCookie(author);

		for (String path : postReads(author.id(), postId)) {
			mvc.perform(get(path)).andExpect(statusForRequest(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
			mvc.perform(get(path).cookie(expired)).andExpect(statusForRequest(401));
		}
	}

	@Test
	@DisplayName("#364-S6 [권한] 로그인하지 않은 좋아요·북마크 등록은 401이다")
	void reactionsRequireLogin() throws Exception {
		for (String path : REACTION_PATHS) {
			mvc.perform(put(path, 1L)).andExpect(statusForRequest(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		}
	}

	@Test
	@DisplayName("#364-S6 [권한] 반려동물이 없는 회원의 좋아요·북마크 등록은 403 PET_REQUIRED다")
	void reactionsRequirePetAccess() throws Exception {
		Member author = login("보호자");
		createPet(author);
		long postId = createdPostId(writePost(author, POST_BODY));
		Member reader = login("반려동물 없는 회원");

		for (String path : REACTION_PATHS) {
			expectPetRequired(mvc.perform(put(path, postId).cookie(reader.cookie())));
		}
		assertThat(jdbc.queryForObject("select count(*) from post_likes where post_id = ?", Long.class, postId)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from post_bookmarks where post_id = ?", Long.class, postId))
			.isZero();
	}

	@Test
	@DisplayName("#790-S3 반려동물이 없으면 403 PET_REQUIRED이고 글을 저장하거나 첨부 파일을 보내지 않는다")
	void memberWithoutPetCannotAccessPostsOrAttachments() throws Exception {
		Member author = login("보호자");
		createPet(author);
		var image = PostAttachmentFixtures.ready(storage, assets, author.id(), null, "COMMUNITY_POST_ATTACHMENT");
		long postId = createPostWithImage(author, image.id());
		Member reader = login("반려동물 없는 회원");

		for (String path : postReads(author.id(), postId)) {
			expectPetRequired(mvc.perform(get(path).cookie(reader.cookie())));
		}
		expectPetRequired(writePost(reader, POST_BODY));
		assertThat(jdbc.queryForObject("select count(*) from posts where author_id = ?", Long.class, reader.id()))
			.isZero();

		var files = Map.of("content", image.original(), "thumbnail", image.thumbnail());
		for (var file : files.entrySet()) {
			String path = attachmentUrl(postId, image.id(), file.getKey());
			var response = expectPetRequired(mvc.perform(get(path).cookie(reader.cookie())))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andReturn().getResponse();
			// 모든 바이트를 일대일로 보존해 응답에 이미지가 들어 있는지 검사한다.
			String responseBytes = new String(response.getContentAsByteArray(), StandardCharsets.ISO_8859_1);
			String fileBytes = new String(Files.readAllBytes(file.getValue()), StandardCharsets.ISO_8859_1);
			assertThat(responseBytes).as("첨부 파일 경로 %s", path).doesNotContain(fileBytes);
			mvc.perform(head(path).cookie(reader.cookie())).andExpect(statusForRequest(403));
		}
	}

	@Test
	@DisplayName("#790-S4 가족에서 나가거나 유일한 반려동물을 지우면 다음 글 상세 요청부터 403이다")
	void losingPetAccessBlocksTheNextRequest() throws Exception {
		Member owner = login("보호자");
		Member family = login("가족");
		long petId = createPet(owner);
		join(owner, family, petId);
		long postId = createdPostId(writePost(owner, POST_BODY));
		String detail = POSTS + "/" + postId;
		mvc.perform(get(detail).cookie(owner.cookie())).andExpect(status().isOk());
		mvc.perform(get(detail).cookie(family.cookie())).andExpect(status().isOk());

		// 가족이 먼저 나가야 소유자의 삭제 요청에서 가족에게 소유권이 넘어가지 않는다.
		mvc.perform(delete("/api/v1/families/members/me").param("petId", Long.toString(petId)).cookie(family.cookie()))
			.andExpect(status().isNoContent());
		expectPetRequired(mvc.perform(get(detail).cookie(family.cookie())));

		mvc.perform(delete("/api/v1/pets/{petId}", petId).cookie(owner.cookie())).andExpect(status().isNoContent());
		expectPetRequired(mvc.perform(get(detail).cookie(owner.cookie())));
	}

	@Test
	@DisplayName("#790-S5 현재 관리자는 반려동물이 없어도 글 목록과 상세를 볼 수 있다")
	void adminWithoutPetCanReadPosts() throws Exception {
		Member author = login("보호자");
		createPet(author);
		long postId = createdPostId(writePost(author, POST_BODY));
		Member admin = login("담당 회원");
		jdbc.update("update member set role = 'ADMIN' where id = ?", admin.id());

		mvc.perform(get(POSTS + "?category=CARE").cookie(admin.cookie())).andExpect(status().isOk());
		mvc.perform(get(POSTS + "/" + postId).cookie(admin.cookie())).andExpect(status().isOk());
	}

	private Member login(String nickname) throws Exception {
		String email = "community-access-" + UUID.randomUUID() + "@example.com";
		long id = signUp.signUp(signUpTokens.command(email, PASSWORD, nickname)).id();
		var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"email":"%s","password":"%s"}
				""".formatted(email, PASSWORD))).andExpect(status().isOk()).andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Member(id, cookie);
	}

	private long createPet(Member owner) {
		return pets.createReadyPet(owner.id(), "콩이", "DOG", null).petId();
	}

	private void join(Member owner, Member family, long petId) {
		String code = inviteCodes.issue(new IssueInviteCodeCommand(owner.id(), petId)).code();
		joinFamily.join(new JoinFamilyCommand(family.id(), code));
	}

	private Cookie expiredCookie(Member member) {
		// 서명과 회원은 유효하고 만료 시각만 허용 오차보다 충분히 이전이다.
		Instant issuedAt = Instant.now().minus(2, ChronoUnit.HOURS);
		var claims = JwtClaimsSet.builder().subject(Long.toString(member.id())).issuedAt(issuedAt)
			.expiresAt(issuedAt.plus(1, ChronoUnit.HOURS)).claim(JwtClaims.ROLE, "USER").claim(JwtClaims.VER, 1)
			.build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
		return new Cookie(AccessTokenCookie.NAME, token);
	}

	private ResultActions writePost(Member author, String body) throws Exception {
		return mvc.perform(post(POSTS).cookie(author.cookie()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private long createPostWithImage(Member author, long assetId) throws Exception {
		return createdPostId(writePost(author, """
			{"category":"CARE","title":"콩이 사진","body":"본문","attachmentIds":[%d]}
			""".formatted(assetId)));
	}

	private static long createdPostId(ResultActions created) throws Exception {
		var response = created.andExpect(status().isCreated()).andReturn().getResponse();
		Number id = JsonPath.read(response.getContentAsString(), "$.postId");
		return id.longValue();
	}

	private static List<String> postReads(long authorId, long postId) {
		return List.of(POSTS + "/categories", POSTS + "?category=CARE", POSTS + "?authorId=" + authorId,
			POSTS + "/" + postId, PostReactionFixtures.LIKED, PostReactionFixtures.BOOKMARKED);
	}

	private static String attachmentUrl(long postId, long assetId, String variant) {
		return POSTS + "/" + postId + "/attachments/" + assetId + "/" + variant;
	}

	private static ResultActions expectPetRequired(ResultActions result) throws Exception {
		return result.andExpect(statusForRequest(403)).andExpect(jsonPath("$.code").value("PET_REQUIRED"));
	}

	private static ResultMatcher statusForRequest(int status) {
		return result -> {
			var request = result.getRequest();
			assertThat(result.getResponse().getStatus())
				.as("%s %s (쿼리: %s)", request.getMethod(), request.getRequestURI(), request.getQueryString())
				.isEqualTo(status);
		};
	}

	private record Member(long id, Cookie cookie) {
	}
}
