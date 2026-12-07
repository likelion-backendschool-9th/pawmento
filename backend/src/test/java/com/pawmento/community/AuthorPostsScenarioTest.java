package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/mypage/feed.md의 2. 작성자별 글 목록(#361-R2)과 7. 이미지 필터(#361-R7)에 있다.
// 작성자마다 새 회원을 만들어 다른 테스트의 글과 섞이지 않게 한다.
// #361-S18의 탈퇴·복구·하드 삭제는 회원 행만 바꿔 만든다. 그 흐름 자체는 member의 Withdrawal*ScenarioTest가 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AuthorPostsScenarioTest {

	private static final String PASSWORD = "correct-password";
	private static final String POSTS = "/api/v1/posts";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private PetRegistrationPhotos registrationPhotos;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#361-S3 작성자의 글을 카테고리와 상관없이 최신순으로 주고, 지운 글과 다른 회원의 글은 빼며, 게시물 수는 첫 페이지에만 준다")
	void listsPostsByAuthor() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMember();
		Long first = createPostId(a.cookie(), "CARE", "첫 글", "본문");
		Long deleted = createPostId(a.cookie(), "LIFE", "지울 글", "본문");
		Long third = createPostId(a.cookie(), "LIFE", "셋째 글", "본문");
		createPostId(b.cookie(), "CARE", "다른 회원 글", "본문");
		mockMvc.perform(delete(POSTS + "/" + deleted).cookie(a.cookie())).andExpect(status().isNoContent());

		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id())).param("size", "20"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(third.intValue(), first.intValue())))
			.andExpect(jsonPath("$.posts[*].category").value(contains("LIFE", "CARE")))
			.andExpect(jsonPath("$.posts[*].authorNickname").value(contains("보호자", "보호자")))
			.andExpect(jsonPath("$.posts[0].authorTag").value(matchesPattern("\\d{4}")))
			.andExpect(jsonPath("$.nextCursor").isEmpty())
			.andExpect(jsonPath("$.totalCount").value(2));

		// 한 개씩 넘기면 다음 페이지에는 개수를 다시 세지 않는다
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id())).param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(third.intValue())))
			.andExpect(jsonPath("$.nextCursor").value(third))
			.andExpect(jsonPath("$.totalCount").value(2));
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id())).param("size", "1")
				.param("cursor", String.valueOf(third)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(first.intValue())))
			.andExpect(jsonPath("$.nextCursor").isEmpty())
			.andExpect(jsonPath("$.totalCount").isEmpty());
	}

	@Test
	@DisplayName("#361-S4 category와 authorId를 둘 다 주거나 둘 다 주지 않거나, media를 authorId 없이 주거나 IMAGE·TEXT가 아닌 값·빈 값으로 주면 400 VALIDATION이고, 카테고리 목록은 그대로다")
	void requiresExactlyOneCondition() throws Exception {
		Member a = loginAsNewMember();

		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "CARE").param("authorId", String.valueOf(a.id())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("category와 authorId는 함께 보낼 수 없습니다."));
		mockMvc.perform(get(POSTS).cookie(a.cookie()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("카테고리를 선택해 주세요."));
		// media는 작성자별 목록에서만 받는다 (#361-S15)
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "CARE").param("media", "IMAGE"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("media는 authorId와 함께만 보낼 수 있습니다."));
		// 빈 값을 "필터 없음"으로 바꿔 받지 않는다. 전체 조회는 media를 생략할 때만이다 (#625 리뷰)
		for (String media : new String[] { "VIDEO", "" }) {
			mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id())).param("media", media))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"))
				.andExpect(jsonPath("$.message").value("media는 IMAGE나 TEXT로 보내 주세요."));
		}
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "CARE").param("media", ""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("category", "CARE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts").isArray())
			.andExpect(jsonPath("$.totalCount").isEmpty());
	}

	@Test
	@DisplayName("#859-S3 탈퇴 대기 작성자의 피드는 없는 번호처럼 비고 복구하면 글이 다시 나온다")
	void hidesAuthorFeedUntilRestored() throws Exception {
		Member author = loginAsNewMember();
		Member reader = loginAsNewMember();
		Long first = createPostId(author.cookie(), "CARE", "첫 글", "본문");
		Long second = createPostId(author.cookie(), "LIFE", "둘째 글", "본문");
		MvcResult beforeWithdrawal = mockMvc.perform(authorPosts(reader.cookie(), author.id()).param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nextCursor").value(second))
			.andReturn();
		Long cursor = readLong(beforeWithdrawal, "$.nextCursor");

		jdbcTemplate.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", author.id());
		expectEmptyAuthorPosts(reader.cookie(), author.id(), null);
		expectEmptyAuthorPosts(reader.cookie(), Long.MAX_VALUE, null);
		expectEmptyAuthorPosts(reader.cookie(), author.id(), cursor);
		expectEmptyAuthorPosts(reader.cookie(), Long.MAX_VALUE, cursor);

		jdbcTemplate.update("UPDATE member SET status = 'ACTIVE', withdrawn_at = NULL WHERE id = ?", author.id());
		mockMvc.perform(authorPosts(reader.cookie(), author.id()).param("size", "20"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(second.intValue(), first.intValue())))
			.andExpect(jsonPath("$.totalCount").value(2));
	}

	@Test
	@DisplayName("#361-S18 탈퇴 대기이거나 회원 행이 없는 작성자의 글은 번호·태그 없이 \"탈퇴한 회원입니다\"로 보이고, 복구하면 원래대로다")
	void withdrawnAuthorIsShownAsWithdrawn() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMember();
		Long postId = createPostId(a.cookie(), "CARE", "탈퇴할 회원의 글", "본문");
		String tag = jdbcTemplate.queryForObject("SELECT tag FROM member WHERE id = ?", String.class, a.id());

		jdbcTemplate.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", a.id());
		expectAuthor(b.cookie(), postId, null, "탈퇴한 회원입니다", null);

		jdbcTemplate.update("UPDATE member SET status = 'ACTIVE', withdrawn_at = NULL WHERE id = ?", a.id());
		expectAuthor(b.cookie(), postId, a.id(), "보호자", tag);
		mockMvc.perform(authorPosts(b.cookie(), a.id()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[0].authorNickname").value("보호자"))
			.andExpect(jsonPath("$.posts[0].authorTag").value(tag));

		jdbcTemplate.update("DELETE FROM member WHERE id = ?", a.id());
		expectAuthor(b.cookie(), postId, null, "탈퇴한 회원입니다", null);
		expectEmptyAuthorPosts(b.cookie(), a.id(), null);
		// 다른 회원의 글은 그대로다
		Long otherPost = createPostId(b.cookie(), "CARE", "남은 회원의 글", "본문");
		mockMvc.perform(get(POSTS + "/" + otherPost).cookie(b.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorNickname").value("보호자"));
	}

	@Test
	@DisplayName("#361-S15 media=IMAGE면 첨부가 있는 글만, TEXT면 없는 글만 최신순으로 주고, 게시물 수와 다음 페이지도 같은 조건을 따르며, 생략하면 모두다")
	void filtersByMedia() throws Exception {
		Member a = loginAsNewMember();
		Long text1 = createPostId(a.cookie(), "CARE", "글만 1", "본문");
		Long image1 = createPostId(a.cookie(), "LIFE", "사진 1", "본문");
		Long text2 = createPostId(a.cookie(), "LIFE", "글만 2", "본문");
		Long image2 = createPostId(a.cookie(), "CARE", "사진 2", "본문");
		// 첨부가 여러 장이어도 글은 한 번만 나온다
		attachImages(image1, 2);
		attachImages(image2, 1);
		// 다른 회원의 사진 글은 섞이지 않는다
		Member b = loginAsNewMember();
		attachImages(createPostId(b.cookie(), "CARE", "다른 회원 사진", "본문"), 1);

		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id())).param("media", "IMAGE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(image2.intValue(), image1.intValue())))
			.andExpect(jsonPath("$.nextCursor").isEmpty())
			.andExpect(jsonPath("$.totalCount").value(2));
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id())).param("media", "TEXT"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(text2.intValue(), text1.intValue())))
			.andExpect(jsonPath("$.totalCount").value(2));
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId")
				.value(contains(image2.intValue(), text2.intValue(), image1.intValue(), text1.intValue())))
			.andExpect(jsonPath("$.totalCount").value(4));

		// 한 개씩 넘겨도 같은 조건으로 다음 페이지를 고르고, 다음 페이지에는 개수를 다시 세지 않는다
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id()))
				.param("media", "IMAGE").param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(image2.intValue())))
			.andExpect(jsonPath("$.nextCursor").value(image2))
			.andExpect(jsonPath("$.totalCount").value(2));
		mockMvc.perform(get(POSTS).cookie(a.cookie()).param("authorId", String.valueOf(a.id()))
				.param("media", "IMAGE").param("size", "1").param("cursor", String.valueOf(image2)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(image1.intValue())))
			.andExpect(jsonPath("$.nextCursor").isEmpty())
			.andExpect(jsonPath("$.totalCount").isEmpty());
	}

	@Test
	@DisplayName("#864-S11 다른 회원의 목록과 전체 개수에서 숨긴 글을 빼고 커서 뒤에서도 건너뛴다")
	void excludesHiddenPostsForOtherMembers() throws Exception {
		Member author = loginAsNewMember();
		Member reader = loginAsNewMember();
		PostsWithHiddenImage posts = createPostsWithHiddenImage(author);

		mockMvc.perform(authorPosts(reader.cookie(), author.id()).param("size", "20"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(posts.text().intValue(), posts.image().intValue())))
			.andExpect(jsonPath("$.totalCount").value(2));
		mockMvc.perform(authorPosts(reader.cookie(), author.id()).param("size", "20").param("media", "IMAGE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(posts.image().intValue())))
			.andExpect(jsonPath("$.totalCount").value(1));

		mockMvc.perform(authorPosts(reader.cookie(), author.id()).param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nextCursor").value(posts.text()));
		mockMvc.perform(authorPosts(reader.cookie(), author.id()).param("size", "1").param("cursor", posts.text().toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(posts.image().intValue())))
			.andExpect(jsonPath("$.nextCursor").value(nullValue()))
			.andExpect(jsonPath("$.totalCount").value(nullValue()));
	}

	@Test
	@DisplayName("#864-S12 내 목록과 전체 개수에 숨긴 글을 포함하고 숨긴 항목에서 본문·썸네일·댓글 수를 가린다")
	void includesRedactedHiddenPostsForAuthor() throws Exception {
		Member author = loginAsNewMember();
		PostsWithHiddenImage posts = createPostsWithHiddenImage(author);

		mockMvc.perform(authorPosts(author.cookie(), author.id()).param("size", "20"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId")
				.value(contains(posts.text().intValue(), posts.hidden().intValue(), posts.image().intValue())))
			.andExpect(jsonPath("$.totalCount").value(3))
			.andExpect(jsonPath("$.posts[*].hidden").value(contains(false, true, false)))
			.andExpect(jsonPath("$.posts[1].title").value("숨긴 사진 글"))
			.andExpect(jsonPath("$.posts[1].authorId").value(author.id()))
			.andExpect(jsonPath("$.posts[1].category").value("CARE"))
			.andExpect(jsonPath("$.posts[1].preview").value(nullValue()))
			.andExpect(jsonPath("$.posts[1].thumbnailUrl").value(nullValue()))
			.andExpect(jsonPath("$.posts[1].commentCount").value(nullValue()))
			.andExpect(jsonPath("$.posts[2].preview").value("공개한 사진 본문"))
			.andExpect(jsonPath("$.posts[2].thumbnailUrl")
				.value(POSTS + "/" + posts.image() + "/attachments/" + -(posts.image() * 10) + "/thumbnail"))
			.andExpect(jsonPath("$.posts[2].commentCount").value(0));
		mockMvc.perform(authorPosts(author.cookie(), author.id()).param("size", "20").param("media", "IMAGE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[*].postId").value(contains(posts.hidden().intValue(), posts.image().intValue())))
			.andExpect(jsonPath("$.totalCount").value(2));
		mockMvc.perform(authorPosts(author.cookie(), author.id()).param("size", "1").param("cursor", posts.text().toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[0].postId").value(posts.hidden()))
			.andExpect(jsonPath("$.posts[0].hidden").value(true))
			.andExpect(jsonPath("$.totalCount").value(nullValue()));
	}

	private PostsWithHiddenImage createPostsWithHiddenImage(Member author) throws Exception {
		Long image = createPostId(author.cookie(), "CARE", "공개한 사진 글", "공개한 사진 본문");
		Long hidden = createPostId(author.cookie(), "CARE", "숨긴 사진 글", "숨긴 본문");
		Long text = createPostId(author.cookie(), "LIFE", "공개한 글", "공개한 본문");
		attachImages(image, 1);
		attachImages(hidden, 1);
		jdbcTemplate.update("UPDATE posts SET hidden_at = CURRENT_TIMESTAMP WHERE id = ?", hidden);
		return new PostsWithHiddenImage(image, hidden, text);
	}

	private record PostsWithHiddenImage(Long image, Long hidden, Long text) {
	}

	private void expectEmptyAuthorPosts(Cookie reader, long authorId, Long cursor) throws Exception {
		MockHttpServletRequestBuilder request = authorPosts(reader, authorId);
		if (cursor == null) {
			request.param("size", "20");
		}
		else {
			request.param("size", "1").param("cursor", cursor.toString());
		}
		mockMvc.perform(request)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts").isArray())
			.andExpect(jsonPath("$.posts.length()").value(0))
			.andExpect(jsonPath("$.nextCursor").value(nullValue()))
			.andExpect(jsonPath("$.totalCount").value(cursor == null ? 0 : null));
	}

	private static MockHttpServletRequestBuilder authorPosts(Cookie reader, long authorId) {
		return get(POSTS).cookie(reader).param("authorId", Long.toString(authorId));
	}

	// 상세와 카테고리 목록은 같은 작성자 표시를 준다
	private void expectAuthor(Cookie reader, Long postId, Long authorId, String nickname, String tag) throws Exception {
		mockMvc.perform(get(POSTS + "/" + postId).cookie(reader))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorId").value(authorId))
			.andExpect(jsonPath("$.authorNickname").value(nickname))
			.andExpect(jsonPath("$.authorTag").value(tag));
		mockMvc.perform(get(POSTS).cookie(reader).param("category", "CARE").param("size", "50"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[?(@.postId == " + postId + ")].authorNickname").value(contains(nickname)));
	}

	private record Member(long id, Cookie cookie) {
	}

	private Member loginAsNewMember() throws Exception {
		String email = "feed-" + UUID.randomUUID() + "@example.com";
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

	private Long createPostId(Cookie cookie, String category, String title, String body) throws Exception {
		MvcResult created = mockMvc.perform(post(POSTS).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"category":"%s","title":"%s","body":"%s"}
					""".formatted(category, title, body)))
			.andExpect(status().isCreated())
			.andReturn();
		return readLong(created, "$.postId");
	}

	// 이미지 업로드 흐름은 PostAttachmentScenarioTest가 확인한다. 여기서는 글에 첨부 행만 붙여 이미지 글을 만든다.
	// 목록은 첨부의 자산 id로 썸네일 주소만 만들고 media를 읽지 않아, 자산 행 없이 번호만 넣어도 된다
	// 진짜 자산 id와 겹치면 다른 테스트의 사진 정리가 커뮤니티 첨부로 보고 건너뛰므로 음수 번호를 쓴다
	private void attachImages(Long postId, int count) {
		for (int order = 0; order < count; order++) {
			jdbcTemplate.update("insert into post_attachment (post_id, asset_id, sort_order) values (?, ?, ?)", postId,
					-(postId * 10 + order), order);
		}
	}

	private static Long readLong(MvcResult result, String path) throws Exception {
		Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
		return value.longValue();
	}
}
