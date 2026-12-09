package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.community.application.port.in.ListPostStatesUseCase;
import com.pawmento.community.application.port.in.PostStateResult;
import com.pawmento.community.application.port.in.PostStateResult.State;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/community/post.md에 있다.
// DB는 다른 테스트와 같이 쓴다. 글 개수를 세는 시나리오가 흔들리지 않게 테스트마다 글을 지우고, 카테고리는 남긴다
@PawmentoSpringTest
@AutoConfigureMockMvc
class PostScenarioTest {

	private static final String PASSWORD = "correct-password";
	private static final String POSTS = "/api/v1/posts";
	private static final String COMMENTS = POSTS + "/{postId}/comments";
	// 사용하지 않는 카테고리. 테스트에서만 넣는다
	private static final String HIDDEN = "TEST_HIDDEN";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private PetRegistrationPhotos registrationPhotos;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ListPostStatesUseCase listPostStatesUseCase;

	@BeforeEach
	void clearPosts() {
		jdbcTemplate.update("DELETE FROM posts");
	}

	@Test
	@DisplayName("#21-S1 로그인한 회원이 글을 쓰면 201과 postId를 받고, 상세가 카테고리 이름과 작성자를 돌려준다")
	void createPost() throws Exception {
		Member a = loginAsNewMember();

		MvcResult created = createPost(a.cookie(), "CARE", "노견 관절 영양제 후기", "3개월 먹였어요")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.postId").isNumber())
			.andReturn();
		Long postId = readLong(created, "$.postId");

		mockMvc.perform(get(POSTS + "/" + postId).cookie(a.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.postId").value(postId))
			.andExpect(jsonPath("$.category").value("CARE"))
			.andExpect(jsonPath("$.categoryName").value("건강·돌봄"))
			.andExpect(jsonPath("$.title").value("노견 관절 영양제 후기"))
			.andExpect(jsonPath("$.body").value("3개월 먹였어요"))
			.andExpect(jsonPath("$.authorId").value(a.id()));
	}

	@Test
	@DisplayName("#21-S2 제목이 공백이거나 101자면 400 VALIDATION이고 글이 늘지 않는다")
	void createPostWithInvalidTitle() throws Exception {
		Member a = loginAsNewMember();

		createPost(a.cookie(), "CARE", "   ", "본문").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		createPost(a.cookie(), "CARE", "가".repeat(101), "본문").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		// 줄바꿈 없는 공백만 있는 제목도 빈 제목이다 (프론트엔드 trim()과 같은 기준)
		createPost(a.cookie(), "CARE", "\u00A0\u00A0", "본문").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		// 제목과 본문이 함께 틀리면 요청 필드 순서대로 제목 오류가 나간다
		createPost(a.cookie(), "CARE", "가".repeat(101), "").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("제목은 1~100자로 입력해 주세요."));
		assertThat(postCount()).isZero();

		// 길이는 앞뒤 공백을 지운 뒤 센다
		createPost(a.cookie(), "CARE", " " + "가".repeat(100) + " ", "본문").andExpect(status().isCreated());
		// BOM만 있는 제목은 빈 제목이다. JSON 이스케이프로 보낸다
		createPost(a.cookie(), "CARE", "\\uFEFF", "본문").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("제목은 1~100자로 입력해 주세요."));
		// 프론트엔드 trim()이 남기는 제어 문자(U+001C~U+001F)만 있는 제목은 빈 제목이 아니다
		createPost(a.cookie(), "CARE", "\\u001C", "본문").andExpect(status().isCreated());
		createPost(a.cookie(), "CARE", "\\u001F", "본문").andExpect(status().isCreated());
	}

	@Test
	@DisplayName("#21-S3 없는 카테고리는 400 VALIDATION, 사용하지 않는 카테고리는 409 CONFLICT이고 글이 늘지 않는다")
	void createPostWithInvalidCategory() throws Exception {
		Member a = loginAsNewMember();
		ensureHiddenCategory();

		createPost(a.cookie(), "NOPE", "제목", "본문").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		createPost(a.cookie(), HIDDEN, "제목", "본문").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));

		assertThat(postCount()).isZero();
	}

	@Test
	@DisplayName("#21-S4 최신 글부터 20개와 다음 커서를 받고, 각 글의 조회수를 돌려준다 (#1032-S8)")
	void listWithCursor() throws Exception {
		Member a = loginAsNewMember();
		for (int i = 1; i < 25; i++) {
			createPostId(a.cookie(), "LIFE", "글 " + i, "본문 " + i);
		}

		long viewedPost = createPostId(a.cookie(), "LIFE", "글 25", "본문 25");
		mockMvc.perform(post(POSTS + "/{postId}/views", viewedPost).cookie(a.cookie()))
			.andExpect(status().isNoContent());

		// size를 보내지 않으면 20개씩 준다
		MvcResult first = mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "LIFE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts.length()").value(20))
			.andExpect(jsonPath("$.posts[0].title").value("글 25"))
			.andExpect(jsonPath("$.posts[0].viewCount").value(1))
			.andExpect(jsonPath("$.posts[1].viewCount").value(0))
			.andExpect(jsonPath("$.posts[19].title").value("글 6"))
			.andExpect(jsonPath("$.nextCursor").isNumber())
			.andReturn();
		Long nextCursor = readLong(first, "$.nextCursor");

		mockMvc
			.perform(get(POSTS).cookie(a.cookie()).param("category", "LIFE").param("size", "20")
				.param("cursor", nextCursor.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts.length()").value(5))
			.andExpect(jsonPath("$.posts[0].title").value("글 5"))
			.andExpect(jsonPath("$.posts[4].title").value("글 1"))
			.andExpect(jsonPath("$.nextCursor").isEmpty());
	}

	@Test
	@DisplayName("#859-S1 글 목록·상세와 댓글 목록에서 탈퇴 대기 작성자의 번호·닉네임·태그를 가린다")
	void hidesWithdrawnAuthorIdsInPostsAndComments() throws Exception {
		Member withdrawn = loginAsNewMember();
		Member active = loginAsNewMember();
		Member reader = loginAsNewMember();
		long withdrawnPostId = createPostId(withdrawn.cookie(), "CARE", "탈퇴 대기 회원의 글", "본문");
		long activePostId = createPostId(active.cookie(), "CARE", "활동 중인 회원의 글", "본문");
		long withdrawnCommentId = createCommentId(withdrawn.cookie(), withdrawnPostId);
		long activeCommentId = createCommentId(active.cookie(), withdrawnPostId);
		jdbcTemplate.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", withdrawn.id());

		mockMvc.perform(get(POSTS).cookie(reader.cookie()).param("category", "CARE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[0].postId").value(activePostId))
			.andExpect(jsonPath("$.posts[0].authorId").value(active.id()))
			.andExpect(jsonPath("$.posts[1].postId").value(withdrawnPostId))
			.andExpect(jsonPath("$.posts[1].authorId").value(nullValue()))
			.andExpect(jsonPath("$.posts[1].authorNickname").value("탈퇴한 회원입니다"))
			.andExpect(jsonPath("$.posts[1].authorTag").value(nullValue()));
		mockMvc.perform(get(POSTS + "/{postId}", withdrawnPostId).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorId").value(nullValue()))
			.andExpect(jsonPath("$.authorNickname").value("탈퇴한 회원입니다"))
			.andExpect(jsonPath("$.authorTag").value(nullValue()));
		mockMvc.perform(get(COMMENTS, withdrawnPostId).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[0].commentId").value(withdrawnCommentId))
			.andExpect(jsonPath("$.comments[0].authorId").value(nullValue()))
			.andExpect(jsonPath("$.comments[0].authorNickname").value("탈퇴한 회원입니다"))
			.andExpect(jsonPath("$.comments[0].authorTag").value(nullValue()))
			.andExpect(jsonPath("$.comments[1].commentId").value(activeCommentId))
			.andExpect(jsonPath("$.comments[1].authorId").value(active.id()));
	}

	@Test
	@DisplayName("#1091-S10 글과 댓글은 활동 중인 작성자의 프로필 사진 주소를 주고 탈퇴 대기 동안 가린다")
	void showsAuthorAvatarOnlyForActiveMembersWithPhotos() throws Exception {
		Member reader = loginAsNewMember();
		Member withPhoto = loginAsNewMember();
		Member withoutPhoto = loginAsNewMember();
		Member withdrawing = loginAsNewMember();
		long withPhotoPost = createPostId(withPhoto.cookie(), "CARE", "사진 있는 작성자", "본문");
		long withoutPhotoPost = createPostId(withoutPhoto.cookie(), "CARE", "사진 없는 작성자", "본문");
		long withdrawingPost = createPostId(withdrawing.cookie(), "CARE", "탈퇴할 작성자", "본문");
		createCommentId(withPhoto.cookie(), withPhotoPost);
		createCommentId(withoutPhoto.cookie(), withPhotoPost);
		createCommentId(withdrawing.cookie(), withPhotoPost);
		// 이 응답은 사진을 열지 않고 프로필에 연결된 사진 ID로 주소를 만든다.
		long activeAvatarId = Long.MAX_VALUE;
		long withdrawingAvatarId = Long.MAX_VALUE - 1;
		jdbcTemplate.update("""
				INSERT INTO member_feed_profile (member_id, bio, avatar_asset_id) VALUES (?, '', ?), (?, '', ?)
				""", withPhoto.id(), activeAvatarId, withdrawing.id(), withdrawingAvatarId);
		jdbcTemplate.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?",
				withdrawing.id());
		String activeAvatarUrl = "/api/v1/members/" + withPhoto.id() + "/profile-photos/avatar?v=" + activeAvatarId;
		String restoredAvatarUrl = "/api/v1/members/" + withdrawing.id() + "/profile-photos/avatar?v="
				+ withdrawingAvatarId;

		mockMvc.perform(get(POSTS + "/{postId}", withPhotoPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorAvatarUrl").value(activeAvatarUrl));
		mockMvc.perform(get(POSTS + "/{postId}", withoutPhotoPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorAvatarUrl").value(nullValue()));
		mockMvc.perform(get(POSTS + "/{postId}", withdrawingPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorAvatarUrl").value(nullValue()));
		mockMvc.perform(get(COMMENTS, withPhotoPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[0].authorAvatarUrl").value(activeAvatarUrl))
			.andExpect(jsonPath("$.comments[1].authorAvatarUrl").value(nullValue()))
			.andExpect(jsonPath("$.comments[2].authorAvatarUrl").value(nullValue()));

		jdbcTemplate.update("UPDATE member SET status = 'ACTIVE', withdrawn_at = NULL WHERE id = ?", withdrawing.id());
		mockMvc.perform(get(POSTS + "/{postId}", withdrawingPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorAvatarUrl").value(restoredAvatarUrl));
		mockMvc.perform(get(COMMENTS, withPhotoPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[2].authorAvatarUrl").value(restoredAvatarUrl));
	}

	@Test
	@DisplayName("#21-S5 카테고리를 골라 보면 그 카테고리 글만 받고 추모 글이 섞이지 않는다")
	void listIsSeparatedByCategory() throws Exception {
		Member a = loginAsNewMember();
		for (int i = 0; i < 3; i++) {
			createPostId(a.cookie(), "CARE", "돌봄 " + i, "본문");
		}
		for (int i = 0; i < 2; i++) {
			createPostId(a.cookie(), "LIFE", "생활 " + i, "본문");
		}
		createPostId(a.cookie(), "MEMORIAL", "추모", "본문");

		MvcResult result = mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "CARE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts.length()").value(3))
			.andReturn();
		List<String> categories = JsonPath.read(result.getResponse().getContentAsString(), "$.posts[*].category");
		assertThat(categories).containsOnly("CARE");
	}

	@Test
	@DisplayName("#21-S6 없는 카테고리로 목록을 부르거나 카테고리 없이 부르면 400 VALIDATION이다")
	void listWithInvalidCategory() throws Exception {
		Member a = loginAsNewMember();

		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "NOPE"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		mockMvc.perform(get(POSTS).cookie(a.cookie()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("카테고리를 선택해 주세요."));
	}

	@Test
	@DisplayName("#21-S13 size=0, size=51, cursor=0, size=abc이면 400 VALIDATION이다")
	void listOutOfRange() throws Exception {
		Member a = loginAsNewMember();

		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "LIFE").param("size", "0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("size는 1~50 사이로 보내 주세요."));
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "LIFE").param("size", "51"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("size는 1~50 사이로 보내 주세요."));
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "LIFE").param("cursor", "0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("cursor는 1 이상으로 보내 주세요."));
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "LIFE").param("size", "abc"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("size 값의 형식이 올바르지 않습니다."));
	}

	@Test
	@DisplayName("#21-S7 /posts/me와 /posts/1/comments는 쿠키 없이 401이다")
	void otherGetPathsNeedLogin() throws Exception {
		mockMvc.perform(get(POSTS + "/me")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(POSTS + "/1/comments")).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#21-S8 작성자가 고치면 200이고, 상세가 고친 값과 늦어진 updatedAt을 주며 목록 카테고리가 바뀐다")
	void editPost() throws Exception {
		Member a = loginAsNewMember();
		Long postId = createPostId(a.cookie(), "CARE", "제목", "본문");

		editPost(a.cookie(), postId, "MEMORIAL", "고친 제목", "고친 본문").andExpect(status().isOk())
			.andExpect(jsonPath("$.category").value("MEMORIAL"))
			.andExpect(jsonPath("$.title").value("고친 제목"));

		MvcResult detail = mockMvc.perform(get(POSTS + "/" + postId).cookie(a.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.category").value("MEMORIAL"))
			.andExpect(jsonPath("$.categoryName").value("추모 방식"))
			.andExpect(jsonPath("$.title").value("고친 제목"))
			.andExpect(jsonPath("$.body").value("고친 본문"))
			.andReturn();
		Instant createdAt = readInstant(detail, "$.createdAt");
		Instant updatedAt = readInstant(detail, "$.updatedAt");
		assertThat(updatedAt).isAfter(createdAt);

		assertThat(listedIds(a.cookie(), "MEMORIAL")).contains(postId);
		assertThat(listedIds(a.cookie(), "CARE")).doesNotContain(postId);
	}

	@Test
	@DisplayName("#21-S9 작성자가 지우면 204이고, 상세는 404, 목록에 없으며 DB 행은 deleted_at이 채워진 채 남는다")
	void deletePost() throws Exception {
		Member a = loginAsNewMember();
		Long postId = createPostId(a.cookie(), "CARE", "제목", "본문");

		mockMvc.perform(delete(POSTS + "/" + postId).cookie(a.cookie())).andExpect(status().isNoContent());

		mockMvc.perform(get(POSTS + "/" + postId).cookie(a.cookie()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(listedIds(a.cookie(), "CARE")).doesNotContain(postId);
		Instant deletedAt = jdbcTemplate.queryForObject("SELECT deleted_at FROM posts WHERE id = ?", Instant.class,
				postId);
		assertThat(deletedAt).isNotNull();

		// 지운 글을 다시 지워도 404다
		mockMvc.perform(delete(POSTS + "/" + postId).cookie(a.cookie())).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("#864-S1 공개 글과 지운 글은 현재 상태와 버전을 돌려주고, 없는 글은 결과에서 빠진다")
	void listPostStatesWithVersions() throws Exception {
		Member author = loginAsNewMember();
		long visiblePostId = 7L;
		long deletedPostId = 8L;
		jdbcTemplate.update("""
				INSERT INTO posts (id, author_id, category_id, title, body, created_at, updated_at, version)
				SELECT fixture.id, ?, c.id, '제목', '본문', now(), now(), fixture.version
				FROM post_categories c CROSS JOIN (VALUES (?, 3), (?, 1)) AS fixture(id, version)
				WHERE c.code = 'CARE'
				""", author.id(), visiblePostId, deletedPostId);
		try {
			mockMvc.perform(delete(POSTS + "/{postId}", deletedPostId).cookie(author.cookie()))
				.andExpect(status().isNoContent());

			assertThat(listPostStatesUseCase.list(Set.of(visiblePostId, deletedPostId, 999L)))
				.containsExactlyInAnyOrder(new PostStateResult(7L, State.VISIBLE, 3L),
						new PostStateResult(8L, State.DELETED, 2L));
		}
		finally {
			jdbcTemplate.update("DELETE FROM posts WHERE id IN (?, ?)", visiblePostId, deletedPostId);
		}
	}

	@Test
	@DisplayName("#864-S6 숨김 시각이 있는 글은 HIDDEN이고 삭제 시각도 있으면 DELETED다")
	void listHiddenPostStatesWithDeletionPriority() throws Exception {
		Member author = loginAsNewMember();
		Long hiddenPostId = createPostId(author.cookie(), "CARE", "숨긴 글", "본문");
		Long deletedPostId = createPostId(author.cookie(), "CARE", "숨긴 뒤 지운 글", "본문");
		jdbcTemplate.update("UPDATE posts SET hidden_at = now(), version = 4 WHERE id = ?", hiddenPostId);
		jdbcTemplate.update("UPDATE posts SET hidden_at = now(), deleted_at = now(), version = 5 WHERE id = ?",
				deletedPostId);

		assertThat(listPostStatesUseCase.list(Set.of(hiddenPostId, deletedPostId)))
			.containsExactlyInAnyOrder(new PostStateResult(hiddenPostId, State.HIDDEN, 4L),
					new PostStateResult(deletedPostId, State.DELETED, 5L));
	}

	@Test
	@DisplayName("#864-S7 숨긴 글은 카테고리 목록에서 빠지고 작성자 상세에서만 제목과 안내가 보인다")
	void showsHiddenPostDetailOnlyToAuthor() throws Exception {
		Member author = loginAsNewMember();
		Member reader = loginAsNewMember();
		Long hiddenPostId = createPostId(author.cookie(), "CARE", "숨긴 글", "숨긴 본문");
		Long visiblePostId = createPostId(author.cookie(), "CARE", "공개 글", "공개 본문");
		createCommentId(reader.cookie(), hiddenPostId);
		// 글 상세는 파일을 열지 않고 연결된 첨부 번호를 읽는다.
		jdbcTemplate.update("INSERT INTO post_attachment (post_id, asset_id, sort_order) VALUES (?, ?, 0)",
				hiddenPostId, Long.MAX_VALUE);
		hidePost(hiddenPostId);

		assertThat(listedIds(reader.cookie(), "CARE")).containsExactly(visiblePostId);
		mockMvc.perform(get(POSTS).cookie(reader.cookie()).param("category", "CARE")
				.param("cursor", visiblePostId.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts.length()").value(0));
		mockMvc.perform(get(POSTS + "/{postId}", hiddenPostId).cookie(reader.cookie()))
			.andExpect(status().isNotFound());
		mockMvc.perform(get(POSTS + "/{postId}", hiddenPostId).cookie(author.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.postId").value(hiddenPostId))
			.andExpect(jsonPath("$.category").value("CARE"))
			.andExpect(jsonPath("$.authorId").value(author.id()))
			.andExpect(jsonPath("$.title").value("숨긴 글"))
			.andExpect(jsonPath("$.hidden").value(true))
			.andExpect(jsonPath("$.hiddenNotice").value("운영 정책에 따라 숨겨진 글이에요."))
			.andExpect(jsonPath("$.body").value(nullValue()))
			.andExpect(jsonPath("$.attachments.length()").value(0))
			.andExpect(jsonPath("$.commentCount").value(nullValue()))
			.andExpect(jsonPath("$.viewCount").value(nullValue()));
		mockMvc.perform(get(POSTS + "/{postId}", visiblePostId).cookie(author.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.hidden").value(false))
			.andExpect(jsonPath("$.hiddenNotice").value(nullValue()))
			.andExpect(jsonPath("$.title").value("공개 글"))
			.andExpect(jsonPath("$.body").value("공개 본문"))
			.andExpect(jsonPath("$.attachments.length()").value(0))
			.andExpect(jsonPath("$.commentCount").value(0));
	}

	@Test
	@DisplayName("#864-S8 숨긴 글은 누구도 수정할 수 없고 작성자만 지울 수 있다")
	void onlyAuthorCanDeleteHiddenPost() throws Exception {
		Member author = loginAsNewMember();
		Member reader = loginAsNewMember();
		Long postId = createPostId(author.cookie(), "CARE", "숨긴 글", "본문");
		hidePost(postId);
		var original = jdbcTemplate.queryForMap("SELECT * FROM posts WHERE id = ?", postId);

		editPost(author.cookie(), postId, "CARE", "고친 제목", "고친 본문")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));
		editPost(reader.cookie(), postId, "CARE", "남이 고친 제목", "남이 고친 본문")
			.andExpect(status().isNotFound());
		mockMvc.perform(delete(POSTS + "/{postId}", postId).cookie(reader.cookie()))
			.andExpect(status().isNotFound());
		assertThat(jdbcTemplate.queryForMap("SELECT * FROM posts WHERE id = ?", postId)).isEqualTo(original);

		mockMvc.perform(delete(POSTS + "/{postId}", postId).cookie(author.cookie()))
			.andExpect(status().isNoContent());
		mockMvc.perform(get(POSTS + "/{postId}", postId).cookie(author.cookie()))
			.andExpect(status().isNotFound());
		var deleted = jdbcTemplate.queryForMap("SELECT hidden_at, version FROM posts WHERE id = ?", postId);
		assertThat(deleted).containsEntry("hidden_at", original.get("hidden_at"));
		assertThat(listPostStatesUseCase.list(Set.of(postId)))
			.containsExactly(new PostStateResult(postId, State.DELETED, (Long) deleted.get("version")));
	}

	@Test
	@DisplayName("#21-S10 다른 회원이 고치거나 지우면 403 FORBIDDEN이고 글은 그대로 목록에 남는다")
	void otherMemberCannotEditOrDelete() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMember();
		Long postId = createPostId(a.cookie(), "CARE", "제목", "본문");

		editPost(b.cookie(), postId, "CARE", "남이 고친 제목", "남이 고친 본문").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(delete(POSTS + "/" + postId).cookie(b.cookie()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		// 없는 카테고리나 숨긴 카테고리를 보내도 남의 글이면 403이다
		ensureHiddenCategory();
		editPost(b.cookie(), postId, "NOPE", "남이 고친 제목", "남이 고친 본문").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		editPost(b.cookie(), postId, HIDDEN, "남이 고친 제목", "남이 고친 본문").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(get(POSTS + "/" + postId).cookie(a.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("제목"))
			.andExpect(jsonPath("$.body").value("본문"));
		assertThat(listedIds(a.cookie(), "CARE")).contains(postId);
	}

	@Test
	@DisplayName("#21-S11 쿠키 없이 쓰기·고치기·지우기를 부르면 401이다")
	void writeWithoutLogin() throws Exception {
		mockMvc.perform(post(POSTS).contentType(MediaType.APPLICATION_JSON).content(postJson("CARE", "제목", "본문")))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(put(POSTS + "/1").contentType(MediaType.APPLICATION_JSON).content(postJson("CARE", "제목", "본문")))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(POSTS + "/1")).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#21-S12 반려동물이 있는 회원이 카테고리 목록을 부르면 처음 카테고리 5개를 순서대로 code와 name으로 받는다")
	void listCategories() throws Exception {
		Member a = loginAsNewMember();

		mockMvc.perform(get(POSTS + "/categories").cookie(a.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(5))
			.andExpect(jsonPath("$[*].code").value(contains("LIFE", "CARE", "FUNERAL", "MEMORIAL",
					"MEMORY")))
			.andExpect(jsonPath("$[*].name").value(contains("반려 생활", "건강·돌봄", "장례 정보",
					"추모 방식", "기억 나누기")));
	}

	private record Member(long id, Cookie cookie) {
	}

	private Member loginAsNewMember() throws Exception {
		String email = "community-" + UUID.randomUUID() + "@example.com";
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
		long id = readLong(login, "$.id");
		registrationPhotos.createReadyPet(id, "콩이", "DOG", null);
		return new Member(id, new Cookie(AccessTokenCookie.NAME, cookie.getValue()));
	}

	private ResultActions createPost(Cookie cookie, String category, String title, String body) throws Exception {
		return mockMvc.perform(post(POSTS).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content(postJson(category, title, body)));
	}

	private Long createPostId(Cookie cookie, String category, String title, String body) throws Exception {
		return readLong(createPost(cookie, category, title, body).andExpect(status().isCreated()).andReturn(),
				"$.postId");
	}

	private long createCommentId(Cookie cookie, long postId) throws Exception {
		MvcResult result = mockMvc.perform(post(COMMENTS, postId).cookie(cookie)
				.contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"댓글\"}"))
			.andExpect(status().isCreated()).andReturn();
		return readLong(result, "$.commentId");
	}

	private ResultActions editPost(Cookie cookie, Long postId, String category, String title, String body)
			throws Exception {
		return mockMvc.perform(put(POSTS + "/" + postId).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content(postJson(category, title, body)));
	}

	private static String postJson(String category, String title, String body) {
		return """
				{"category":"%s","title":"%s","body":"%s"}
				""".formatted(category, title, body);
	}

	private List<Long> listedIds(Cookie cookie, String category) throws Exception {
		MvcResult result = mockMvc.perform(get(POSTS).cookie(cookie).param("category", category).param("size", "50"))
			.andExpect(status().isOk())
			.andReturn();
		List<Number> ids = JsonPath.read(result.getResponse().getContentAsString(), "$.posts[*].postId");
		return ids.stream().map(Number::longValue).toList();
	}

	private int postCount() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM posts", Integer.class);
	}

	private void hidePost(Long postId) {
		jdbcTemplate.update("UPDATE posts SET hidden_at = now(), version = version + 1 WHERE id = ?", postId);
	}

	private void ensureHiddenCategory() {
		jdbcTemplate.update("""
				INSERT INTO post_categories (code, name, sort_order, active)
				SELECT ?, '숨긴 카테고리', 99, false
				WHERE NOT EXISTS (SELECT 1 FROM post_categories WHERE code = ?)
				""", HIDDEN, HIDDEN);
	}

	private static Long readLong(MvcResult result, String path) throws Exception {
		Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
		return value.longValue();
	}

	private static Instant readInstant(MvcResult result, String path) throws Exception {
		String value = JsonPath.read(result.getResponse().getContentAsString(), path);
		return Instant.parse(value);
	}

}
