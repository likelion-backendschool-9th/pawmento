package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.community.application.port.in.CreateCommentCommand;
import com.pawmento.community.application.port.in.CreateCommentUseCase;
import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.adapter.in.web.RestoreCookie;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

@PawmentoSpringTest
@AutoConfigureMockMvc
class PostCommentScenarioTest {

	private static final String POSTS = "/api/v1/posts";
	private static final String COMMENTS = POSTS + "/{postId}/comments";
	private static final String COMMENT = COMMENTS + "/{commentId}";
	private static final String PASSWORD = "correct-password";
	private static final String COMMENT_BODY = "토닥토닥, 저도 같은 마음이었어요";

	@Autowired private MockMvc mockMvc;
	@Autowired private SignUpTokens signUpTokens;
	@Autowired private PetRegistrationPhotos registrationPhotos;
	@Autowired private JdbcTemplate jdbcTemplate;
	@Autowired private TransactionTemplate transaction;
	@Autowired private CreateCommentUseCase createComment;
	@Autowired private PurgeMemberPostsUseCase purge;

	@BeforeEach
	void clearCommentsAndPosts() {
		jdbcTemplate.update("DELETE FROM comments");
		jdbcTemplate.update("DELETE FROM posts");
	}

	@Test
	@DisplayName("#365-S1 다른 회원의 글에 댓글을 쓰면 201과 댓글 ID를 받고 목록 맨 뒤에 댓글이 보인다")
	void createsCommentOnAnotherMembersPost() throws Exception {
		Member author = loginWithPet("글쓴이");
		Member commenter = loginWithPet("댓글 작성자");
		long postId = createPost(author);
		createComment(author, postId, "먼저 쓴 댓글");

		long commentId = createComment(commenter, postId, COMMENT_BODY);

		mockMvc.perform(get(COMMENTS, postId).cookie(commenter.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments.length()").value(2))
			.andExpect(jsonPath("$.comments[1].commentId").value(commentId))
			.andExpect(jsonPath("$.comments[1].authorId").value(commenter.id()))
			.andExpect(jsonPath("$.comments[1].body").value(COMMENT_BODY))
			.andExpect(jsonPath("$.comments[1].createdAt").isNotEmpty());
	}

	@Test
	@DisplayName("#365-S2 공백뿐인 본문은 400 VALIDATION이고 댓글 행과 댓글 수가 그대로다")
	void rejectsBlankCommentWithoutChangingCount() throws Exception {
		Member author = loginWithPet("보호자");
		long postId = createPost(author);
		createComment(author, postId, "가");

		mockMvc.perform(commentRequest(postId, "   ").cookie(author.cookie()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("댓글은 1~500자로 입력해 주세요."));

		assertThat(commentRowCount()).isEqualTo(1L);
		expectDetailCount(author, postId, 1);
	}

	@Test
	@DisplayName("#365-S3 쿠키가 없으면 401이고 없는 글과 지운 글에는 댓글을 쓸 수 없다")
	void rejectsCommentWithoutLoginOrVisiblePost() throws Exception {
		Member author = loginWithPet("보호자");
		long postId = createPost(author);

		mockMvc.perform(commentRequest(postId, COMMENT_BODY)).andExpect(status().isUnauthorized());
		expectNotFound(mockMvc.perform(commentRequest(Long.MAX_VALUE, COMMENT_BODY).cookie(author.cookie())));
		deletePost(author, postId);
		expectNotFound(mockMvc.perform(commentRequest(postId, COMMENT_BODY).cookie(author.cookie())));

		assertThat(commentRowCount()).isZero();
	}

	@Test
	@DisplayName("#365-S4 댓글을 오래된 순으로 읽고 커서 뒤에 댓글이 추가되어도 중복되지 않는다")
	void listsCommentsWithCursor() throws Exception {
		Member reader = loginWithPet("글쓴이");
		Member commenter = loginWithPet("초코");
		long postId = createPost(reader);
		List<Long> createdIds = new ArrayList<>();
		for (int number = 1; number <= 25; number++) {
			createdIds.add(createComment(commenter, postId, "댓글 " + number));
		}

		MvcResult first = mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie()).param("size", "20"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments.length()").value(20))
			.andExpect(jsonPath("$.comments[0].authorNickname").value("초코"))
			.andExpect(jsonPath("$.comments[0].authorTag").value(commenter.tag()))
			.andExpect(jsonPath("$.comments[0].edited").value(false))
			.andReturn();
		List<Long> firstIds = readCommentIds(first);
		assertThat(firstIds).containsExactlyElementsOf(createdIds.subList(0, 20));
		long nextCursor = readLong(first, "$.nextCursor");
		assertThat(nextCursor).isEqualTo(createdIds.get(19));

		MvcResult second = mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie())
				.param("size", "20").param("cursor", Long.toString(nextCursor)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments.length()").value(5))
			.andExpect(jsonPath("$.nextCursor").value(nullValue()))
			.andReturn();
		assertThat(readCommentIds(second)).containsExactlyElementsOf(createdIds.subList(20, 25));

		createdIds.add(createComment(commenter, postId, "새 댓글"));
		MvcResult afterInsert = mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie())
				.param("size", "20").param("cursor", Long.toString(nextCursor)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nextCursor").value(nullValue()))
			.andReturn();
		assertThat(readCommentIds(afterInsert)).containsExactlyElementsOf(createdIds.subList(20, 26))
			.doesNotContainAnyElementsOf(firstIds);

		mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie()).param("size", "0"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie()).param("size", "51"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie()).param("cursor", "0"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
	}

	@Test
	@DisplayName("#365-S5 지운 댓글 본문은 목록 응답에 없고 없는 글과 지운 글의 목록은 404다")
	void hidesDeletedCommentAndRejectsInvisiblePosts() throws Exception {
		Member author = loginWithPet("보호자");
		long postId = createPost(author);
		String deletedBody = "hidden-comment-body";
		long first = createComment(author, postId, "첫 댓글");
		markCommentDeleted(createComment(author, postId, deletedBody));
		long last = createComment(author, postId, "셋째 댓글");

		MvcResult listed = mockMvc.perform(get(COMMENTS, postId).cookie(author.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments.length()").value(2))
			.andReturn();
		assertThat(readCommentIds(listed)).containsExactly(first, last);
		assertThat(listed.getResponse().getContentAsString()).doesNotContain(deletedBody);

		long deletedPostId = createPost(author);
		deletePost(author, deletedPostId);
		expectNotFound(mockMvc.perform(get(COMMENTS, Long.MAX_VALUE).cookie(author.cookie())));
		expectNotFound(mockMvc.perform(get(COMMENTS, deletedPostId).cookie(author.cookie())));
	}

	@Test
	@DisplayName("#365-S6 글 목록과 상세는 지운 댓글을 빼고 세며 댓글 없는 글은 0이다")
	void countsVisibleCommentsInPostResponses() throws Exception {
		Member author = loginWithPet("보호자");
		long withComments = createPost(author);
		long withoutComments = createPost(author);
		createComment(author, withComments, "첫 댓글");
		markCommentDeleted(createComment(author, withComments, "지운 댓글"));
		createComment(author, withComments, "셋째 댓글");

		mockMvc.perform(get(POSTS).cookie(author.cookie()).param("category", "CARE"))
			.andExpect(status().isOk())
			.andExpect(listedCommentCount(withComments, 2))
			.andExpect(listedCommentCount(withoutComments, 0));
		mockMvc.perform(get(POSTS).cookie(author.cookie()).param("authorId", Long.toString(author.id())))
			.andExpect(status().isOk())
			.andExpect(listedCommentCount(withComments, 2))
			.andExpect(listedCommentCount(withoutComments, 0));
		expectDetailCount(author, withComments, 2);
		expectDetailCount(author, withoutComments, 0);
	}

	@Test
	@DisplayName("#365-S7 댓글을 고치면 수정됨으로 표시되고 작성 시각은 그대로다")
	void editsCommentAndKeepsCreationTime() throws Exception {
		Member commenter = loginWithPet("댓글 작성자");
		long postId = createPost(commenter);
		long commentId = createComment(commenter, postId, "처음 글");
		long uneditedId = createComment(commenter, postId, "둘째 댓글");
		MvcResult before = mockMvc.perform(get(COMMENTS, postId).cookie(commenter.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[0].createdAt").isNotEmpty())
			.andReturn();
		String createdAt = JsonPath.read(before.getResponse().getContentAsString(), "$.comments[0].createdAt");

		mockMvc.perform(editCommentRequest(postId, commentId, "고친 글").cookie(commenter.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.body").value("고친 글"))
			.andExpect(jsonPath("$.edited").value(true))
			.andExpect(jsonPath("$.createdAt").value(createdAt));
		mockMvc.perform(get(COMMENTS, postId).cookie(commenter.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[1].commentId").value(uneditedId))
			.andExpect(jsonPath("$.comments[1].edited").value(false));

		mockMvc.perform(editCommentRequest(postId, uneditedId, "둘째 댓글").cookie(commenter.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.edited").value(true));
	}

	@Test
	@DisplayName("#365-S8 다른 회원의 댓글은 고치거나 지울 수 없고 본문과 순서는 그대로다")
	void rejectsCommentChangesWithoutOwnershipLoginOrMatchingPost() throws Exception {
		Member commenter = loginWithPet("댓글 작성자");
		Member other = loginWithPet("다른 회원");
		long postId = createPost(commenter);
		long otherPostId = createPost(commenter);
		long commentId = createComment(commenter, postId, "처음 글");
		long nextCommentId = createComment(commenter, postId, "둘째 댓글");

		mockMvc.perform(editCommentRequest(postId, commentId, "고친 글").cookie(other.cookie()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(delete(COMMENT, postId, commentId).cookie(other.cookie()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(editCommentRequest(postId, commentId, "고친 글")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete(COMMENT, postId, commentId)).andExpect(status().isUnauthorized());
		expectNotFound(mockMvc.perform(editCommentRequest(otherPostId, commentId, "고친 글").cookie(commenter.cookie())));
		expectNotFound(mockMvc.perform(delete(COMMENT, otherPostId, commentId).cookie(commenter.cookie())));

		MvcResult listed = mockMvc.perform(get(COMMENTS, postId).cookie(commenter.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[0].body").value("처음 글"))
			.andReturn();
		assertThat(readCommentIds(listed)).containsExactly(commentId, nextCommentId);
	}

	@Test
	@DisplayName("#365-S9 지운 댓글은 목록과 댓글 수에서 빠지고 DB에는 본문과 삭제 시각이 남는다")
	void deletesCommentWithoutRemovingItsRow() throws Exception {
		Member commenter = loginWithPet("댓글 작성자");
		long postId = createPost(commenter);
		long commentId = createComment(commenter, postId, "처음 글");
		long remainingId = createComment(commenter, postId, "남길 댓글");

		mockMvc.perform(delete(COMMENT, postId, commentId).cookie(commenter.cookie()))
			.andExpect(status().isNoContent());
		MvcResult listed = mockMvc.perform(get(COMMENTS, postId).cookie(commenter.cookie()))
			.andExpect(status().isOk()).andReturn();
		assertThat(readCommentIds(listed)).containsExactly(remainingId);
		expectDetailCount(commenter, postId, 1);

		expectNotFound(mockMvc.perform(delete(COMMENT, postId, commentId).cookie(commenter.cookie())));
		expectNotFound(mockMvc.perform(editCommentRequest(postId, commentId, "고친 글").cookie(commenter.cookie())));
		var row = jdbcTemplate.queryForMap("SELECT body, deleted_at FROM comments WHERE id = ?", commentId);
		assertThat(row.get("deleted_at")).isNotNull();
		assertThat(row.get("body")).isEqualTo("처음 글");
	}

	@Test
	@DisplayName("#365-S11 글을 지우면 댓글 목록은 404이고 DB의 댓글 행은 그대로다")
	void hidesCommentsWithoutDeletingRowsWhenPostIsDeleted() throws Exception {
		Member author = loginWithPet("글쓴이");
		Member commenter = loginWithPet("댓글 작성자");
		long postId = createPost(author);
		createComment(commenter, postId, "첫 댓글");
		createComment(commenter, postId, "둘째 댓글");
		String selectComments = "SELECT * FROM comments WHERE post_id = ? ORDER BY id";
		var before = jdbcTemplate.queryForList(selectComments, postId);
		assertThat(before).hasSize(2);

		deletePost(author, postId);

		expectNotFound(mockMvc.perform(get(COMMENTS, postId).cookie(commenter.cookie())));
		assertThat(jdbcTemplate.queryForList(selectComments, postId)).isEqualTo(before);
	}

	@Test
	@DisplayName("#864-S9 글을 숨기면 글쓴이와 다른 회원 모두 댓글을 읽거나 쓸 수 없다")
	void rejectsListingAndCreatingCommentsOnHiddenPost() throws Exception {
		Member author = loginWithPet("글쓴이");
		Member commenter = loginWithPet("댓글 작성자");
		Member withoutPet = login("반려동물 없는 회원");
		long postId = createPost(author);
		long commentId = createComment(commenter, postId, COMMENT_BODY);
		jdbcTemplate.update("UPDATE posts SET hidden_at = CURRENT_TIMESTAMP WHERE id = ?", postId);

		for (Member reader : List.of(author, commenter)) {
			expectNotFound(mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie())));
			expectNotFound(mockMvc.perform(commentRequest(postId, "새 댓글").cookie(reader.cookie())));
		}
		assertThat(jdbcTemplate.queryForList("SELECT id FROM comments WHERE post_id = ?", Long.class, postId))
			.containsExactly(commentId);

		mockMvc.perform(get(COMMENTS, postId)).andExpect(status().isUnauthorized());
		mockMvc.perform(commentRequest(postId, "새 댓글")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(COMMENTS, postId).cookie(withoutPet.cookie()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PET_REQUIRED"));
		mockMvc.perform(commentRequest(postId, "새 댓글").cookie(withoutPet.cookie()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PET_REQUIRED"));
	}

	@Test
	@DisplayName("#864-S10 숨긴 글의 댓글 수정은 404이고 댓글 작성자만 지울 수 있다")
	void allowsOnlyDeletionByCommentAuthorOnHiddenPost() throws Exception {
		Member author = loginWithPet("글쓴이");
		Member commenter = loginWithPet("댓글 작성자");
		Member other = loginWithPet("다른 회원");
		long postId = createPost(author);
		long commentId = createComment(commenter, postId, COMMENT_BODY);
		jdbcTemplate.update("UPDATE posts SET hidden_at = CURRENT_TIMESTAMP WHERE id = ?", postId);

		expectNotFound(mockMvc.perform(editCommentRequest(postId, commentId, "고친 댓글").cookie(commenter.cookie())));
		String selectComment = "SELECT * FROM comments WHERE id = ?";
		var unchanged = jdbcTemplate.queryForMap(selectComment, commentId);
		assertThat(unchanged.get("body")).isEqualTo(COMMENT_BODY);
		assertThat(unchanged.get("edited_at")).isNull();
		assertThat(unchanged.get("deleted_at")).isNull();

		expectNotFound(mockMvc.perform(delete(COMMENT, postId, commentId).cookie(author.cookie())));
		expectNotFound(mockMvc.perform(delete(COMMENT, postId, commentId).cookie(other.cookie())));
		assertThat(jdbcTemplate.queryForMap(selectComment, commentId)).isEqualTo(unchanged);

		mockMvc.perform(delete(COMMENT, postId, commentId).cookie(commenter.cookie())).andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForMap("SELECT deleted_at FROM comments WHERE id = ?", commentId).get("deleted_at"))
			.isNotNull();
	}

	@Test
	@DisplayName("#859-S2 복구하면 글·댓글에 원래 작성자 정보가 나오고 작성자가 고치고 지울 수 있다")
	void restoresPostAndCommentAuthorAndPermissions() throws Exception {
		String nickname = "복구할 회원";
		Member author = loginWithPet(nickname);
		Member reader = loginWithPet("읽는 회원");
		long postId = createPost(author);
		long commentId = createComment(author, postId, COMMENT_BODY);
		// 탈퇴 API와 같은 회원 상태를 만들고, 반려동물 접근권은 복구 후 권한 검사에 쓴다.
		jdbcTemplate.update("""
			UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now(), auth_version = auth_version + 1 WHERE id = ?
			""", author.id());

		MvcResult pending = mockMvc.perform(loginRequest(author.email()))
			.andExpect(status().isConflict()).andReturn();
		Cookie restoreCookie = pending.getResponse().getCookie(RestoreCookie.NAME);
		assertThat(restoreCookie).isNotNull();
		String restoreKey = JsonPath.read(pending.getResponse().getContentAsString(), "$.restoreKey");
		Cookie restoredCookie = mockMvc.perform(post("/api/v1/auth/restore").cookie(restoreCookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"restoreKey\":\"%s\"}".formatted(restoreKey)))
			.andExpect(status().isOk()).andReturn().getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(restoredCookie).isNotNull();

		mockMvc.perform(get(POSTS).cookie(reader.cookie()).param("category", "CARE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[0].postId").value(postId))
			.andExpect(jsonPath("$.posts[0].authorId").value(author.id()))
			.andExpect(jsonPath("$.posts[0].authorNickname").value(nickname))
			.andExpect(jsonPath("$.posts[0].authorTag").value(author.tag()));
		mockMvc.perform(get(POSTS + "/{postId}", postId).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorId").value(author.id()))
			.andExpect(jsonPath("$.authorNickname").value(nickname))
			.andExpect(jsonPath("$.authorTag").value(author.tag()));
		mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[0].commentId").value(commentId))
			.andExpect(jsonPath("$.comments[0].authorId").value(author.id()))
			.andExpect(jsonPath("$.comments[0].authorNickname").value(nickname))
			.andExpect(jsonPath("$.comments[0].authorTag").value(author.tag()));

		mockMvc.perform(put(POSTS + "/{postId}", postId).cookie(restoredCookie).contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"category":"CARE","title":"고친 제목","body":"고친 글"}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorId").value(author.id()));
		mockMvc.perform(editCommentRequest(postId, commentId, "고친 댓글").cookie(restoredCookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authorId").value(author.id()));
		mockMvc.perform(delete(COMMENT, postId, commentId).cookie(restoredCookie))
			.andExpect(status().isNoContent());
		mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments.length()").value(0));
	}

	@Test
	@DisplayName("#365-S12 보관 중에는 댓글 작성자가 탈퇴로 표시되고 복구하면 돌아오며 하드 삭제하면 작성한 댓글과 자기 글에 달린 댓글이 사라진다")
	void purgesCommentsWrittenByMemberAndOnMembersPosts() throws Exception {
		Member reader = loginWithPet("글쓴이");
		Member withdrawing = loginWithPet("탈퇴할 회원");
		Member commentOnly = loginWithPet("댓글만 쓴 회원");
		long keptPost = createPost(reader);
		long purgedPost = createPost(withdrawing);
		long withdrawnComment = createComment(withdrawing, keptPost, COMMENT_BODY);

		jdbcTemplate.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?",
			withdrawing.id());
		mockMvc.perform(get(COMMENTS, keptPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments.length()").value(1))
			.andExpect(jsonPath("$.comments[0].commentId").value(withdrawnComment))
			.andExpect(jsonPath("$.comments[0].body").value(COMMENT_BODY))
			.andExpect(jsonPath("$.comments[0].authorNickname").value("탈퇴한 회원입니다"))
			.andExpect(jsonPath("$.comments[0].authorTag").value(nullValue()));
		jdbcTemplate.update("UPDATE member SET status = 'ACTIVE', withdrawn_at = NULL WHERE id = ?", withdrawing.id());
		mockMvc.perform(get(COMMENTS, keptPost).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.comments[0].authorNickname").value("탈퇴할 회원"))
			.andExpect(jsonPath("$.comments[0].authorTag").value(withdrawing.tag()));

		createComment(reader, purgedPost, "탈퇴할 회원의 글에 남긴 댓글");
		long keptComment = createComment(reader, keptPost, "남길 댓글");
		long commentOnlyVisible = createComment(commentOnly, keptPost, "아직 보이는 댓글");
		long commentOnlyDeleted = createComment(commentOnly, keptPost, "먼저 지운 댓글");
		mockMvc.perform(delete(COMMENT, keptPost, commentOnlyDeleted).cookie(commentOnly.cookie()))
			.andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForMap("SELECT deleted_at FROM comments WHERE id = ?", commentOnlyDeleted)
			.get("deleted_at")).isNotNull();
		jdbcTemplate.update("""
			UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() - interval '31 days' WHERE id IN (?, ?)
			""", withdrawing.id(), commentOnly.id());

		transaction.executeWithoutResult(status -> purge.deleteWrittenBy(withdrawing.id()));

		assertThat(jdbcTemplate.queryForList("SELECT id FROM comments", Long.class))
			.containsExactlyInAnyOrder(keptComment, commentOnlyVisible, commentOnlyDeleted);
		MvcResult remaining = mockMvc.perform(get(COMMENTS, keptPost).cookie(reader.cookie()))
			.andExpect(status().isOk()).andReturn();
		assertThat(readCommentIds(remaining)).containsExactly(keptComment, commentOnlyVisible);

		transaction.executeWithoutResult(status -> purge.deleteWrittenBy(commentOnly.id()));

		assertThat(jdbcTemplate.queryForList("SELECT id FROM comments", Long.class)).containsExactly(keptComment);
	}

	@Test
	@DisplayName("#365-S15 [동시성] 글 하드 삭제가 먼저면 기다리던 댓글 등록은 404이고 행이 남지 않는다")
	void rejectsCommentAfterInFlightPurge() throws Exception {
		Member author = loginWithPet("글쓴이");
		Member commenter = loginWithPet("댓글 작성자");
		long postId = createPost(author);

		ResultActions response = overlapWhilePostIsLocked(transaction, jdbcTemplate, () -> purge.deleteWrittenBy(author.id()),
			() -> mockMvc.perform(commentRequest(postId, COMMENT_BODY).cookie(commenter.cookie())));

		expectNotFound(response);
		assertThat(commentRowCount()).isZero();
	}

	@Test
	@DisplayName("#365-S15 [동시성] 댓글 등록이 먼저면 기다리던 글 하드 삭제가 새 댓글도 지운다")
	void purgesCommentCreatedInFlight() throws Exception {
		Member author = loginWithPet("글쓴이");
		Member commenter = loginWithPet("댓글 작성자");
		long postId = createPost(author);

		overlapWhilePostIsLocked(transaction, jdbcTemplate, () -> {
			long commentId = createComment.create(new CreateCommentCommand(commenter.id(), postId, COMMENT_BODY));
			assertThat(jdbcTemplate.queryForObject("SELECT body FROM comments WHERE id = ?", String.class, commentId))
				.isEqualTo(COMMENT_BODY);
		}, () -> {
			transaction.executeWithoutResult(status -> purge.deleteWrittenBy(author.id()));
			return null;
		});

		expectNotFound(mockMvc.perform(get(COMMENTS, postId).cookie(commenter.cookie())));
		assertThat(commentRowCount()).isZero();
	}

	@Test
	@DisplayName("#790-S6 댓글 목록은 로그인해야 하고 반려동물이 없으면 목록과 쓰기가 403 PET_REQUIRED다")
	void commentsRequireLoginAndPetAccess() throws Exception {
		Member author = loginWithPet("보호자");
		Member reader = login("반려동물 없는 회원");
		long postId = createPost(author);
		createComment(author, postId, COMMENT_BODY);

		mockMvc.perform(get(COMMENTS, postId)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(COMMENTS, postId).cookie(reader.cookie()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PET_REQUIRED"));
		mockMvc.perform(commentRequest(postId, COMMENT_BODY).cookie(reader.cookie()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PET_REQUIRED"));
		assertThat(commentRowCount()).isEqualTo(1L);
	}

	static <T> T overlapWhilePostIsLocked(TransactionTemplate transaction, JdbcTemplate jdbcTemplate, Runnable first,
			Callable<T> second) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(2);
		CompletableFuture<Integer> holderPid = new CompletableFuture<>();
		CountDownLatch release = new CountDownLatch(1);
		try {
			CompletableFuture<Void> holding = CompletableFuture.runAsync(() -> transaction.executeWithoutResult(status -> {
				first.run();
				holderPid.complete(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
				try {
					assertThat(release.await(20, TimeUnit.SECONDS)).as("첫 트랜잭션 커밋 신호").isTrue();
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new IllegalStateException(e);
				}
			}), executor).whenComplete((result, failure) -> {
				if (failure != null) {
					holderPid.completeExceptionally(failure);
				}
			});
			int pid = holderPid.get(10, TimeUnit.SECONDS);
			Future<T> waiting = executor.submit(second);
			// 두 번째 트랜잭션이 DB에서 첫 번째 잠금을 기다리는 것을 확인한 뒤 커밋시킨다
			await().atMost(10, TimeUnit.SECONDS).until(() -> jdbcTemplate.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid)))
				""", Boolean.class, pid));
			release.countDown();
			holding.get(10, TimeUnit.SECONDS);
			return waiting.get(10, TimeUnit.SECONDS);
		}
		finally {
			release.countDown();
			executor.shutdownNow();
		}
	}

	private Member loginWithPet(String nickname) throws Exception {
		Member member = login(nickname);
		registrationPhotos.createReadyPet(member.id(), "콩이", "DOG", null);
		return member;
	}

	private Member login(String nickname) throws Exception {
		String email = "community-comment-" + UUID.randomUUID() + "@example.com";
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"%s","verificationToken":"%s"}
						""".formatted(email, PASSWORD, nickname, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		MvcResult login = mockMvc.perform(loginRequest(email))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.tag").isString())
			.andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		String tag = JsonPath.read(login.getResponse().getContentAsString(), "$.tag");
		return new Member(readLong(login, "$.id"), email, tag, cookie);
	}

	private static MockHttpServletRequestBuilder loginRequest(String email) {
		return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"%s"}
					""".formatted(email, PASSWORD));
	}

	private long createPost(Member author) throws Exception {
		MvcResult result = mockMvc.perform(post(POSTS).cookie(author.cookie()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"category":"CARE","title":"콩이 돌봄 이야기","body":"본문"}
						"""))
			.andExpect(status().isCreated()).andReturn();
		return readLong(result, "$.postId");
	}

	private long createComment(Member commenter, long postId, String body) throws Exception {
		MvcResult result = mockMvc.perform(commentRequest(postId, body).cookie(commenter.cookie()))
			.andExpect(status().isCreated()).andExpect(jsonPath("$.commentId").isNumber()).andReturn();
		return readLong(result, "$.commentId");
	}

	private static MockHttpServletRequestBuilder commentRequest(long postId, String body) {
		return post(COMMENTS, postId).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"body":"%s"}
					""".formatted(body));
	}

	private static MockHttpServletRequestBuilder editCommentRequest(long postId, long commentId, String body) {
		return put(COMMENT, postId, commentId).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"body":"%s"}
					""".formatted(body));
	}

	private void deletePost(Member author, long postId) throws Exception {
		mockMvc.perform(delete(POSTS + "/{postId}", postId).cookie(author.cookie())).andExpect(status().isNoContent());
	}

	private static void expectNotFound(ResultActions response) throws Exception {
		response.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	private void markCommentDeleted(long commentId) {
		jdbcTemplate.update("UPDATE comments SET deleted_at = CURRENT_TIMESTAMP WHERE id = ?", commentId);
	}

	private long commentRowCount() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM comments", Long.class);
	}

	private void expectDetailCount(Member reader, long postId, int count) throws Exception {
		mockMvc.perform(get(POSTS + "/{postId}", postId).cookie(reader.cookie()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.commentCount").value(count));
	}

	private static ResultMatcher listedCommentCount(long postId, int count) {
		return jsonPath("$.posts[?(@.postId == " + postId + ")].commentCount").value(contains(count));
	}

	private static long readLong(MvcResult result, String path) throws Exception {
		Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
		return value.longValue();
	}

	private static List<Long> readCommentIds(MvcResult result) throws Exception {
		List<Number> ids = JsonPath.read(result.getResponse().getContentAsString(), "$.comments[*].commentId");
		return ids.stream().map(Number::longValue).toList();
	}

	private record Member(long id, String email, String tag, Cookie cookie) {
	}

}
