package com.pawmento.community;

import static com.pawmento.community.PostCommentScenarioTest.overlapWhilePostIsLocked;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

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
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.community.application.port.in.CreateCommentCommand;
import com.pawmento.community.application.port.in.CreateCommentUseCase;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeleteCommentCommand;
import com.pawmento.community.application.port.in.DeleteCommentUseCase;
import com.pawmento.community.application.port.in.EditCommentCommand;
import com.pawmento.community.application.port.in.EditCommentUseCase;
import com.pawmento.community.application.port.out.LoadCommentPort;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

@PawmentoSpringTest
@AutoConfigureMockMvc
class PostCommentConcurrentUpdateTest {

	private static final String PASSWORD = "correct-password";

	@Autowired private MockMvc mockMvc;
	@Autowired private SignUpTokens signUpTokens;
	@Autowired private PetRegistrationPhotos registrationPhotos;
	@Autowired private JdbcTemplate jdbcTemplate;
	@Autowired private TransactionTemplate transaction;
	@Autowired private LoadCommentPort loadCommentPort;
	@Autowired private CreatePostUseCase createPostUseCase;
	@Autowired private CreateCommentUseCase createCommentUseCase;
	@Autowired private EditCommentUseCase editCommentUseCase;
	@Autowired private DeleteCommentUseCase deleteCommentUseCase;

	private final AtomicReference<Runnable> afterNextLoad = new AtomicReference<>();

	@BeforeEach
	void clearCommentsAndPosts() {
		jdbcTemplate.update("DELETE FROM comments");
		jdbcTemplate.update("DELETE FROM posts");
	}

	@BeforeEach
	void installLoadHook() {
		// 글 조회에 쓰는 어댑터 spy는 댓글도 조회한다. 끼어든 요청이 다시 읽기 전에 훅을 비운다
		doAnswer(invocation -> {
			var found = invocation.callRealMethod();
			Runnable action = afterNextLoad.getAndSet(null);
			if (action != null) {
				action.run();
			}
			return found;
		}).when(loadCommentPort).findVisibleComment(any(), any());
	}

	@Test
	@DisplayName("#365-S10 [동시성] 댓글이 먼저 지워지면 늦은 수정은 409이고 지우기 전 본문이 남는다")
	void editAfterDeleteIsRejected() throws Exception {
		Member author = loginAsNewMember();
		Long postId = createPostUseCase.create(new CreatePostCommand(author.id(), "CARE", "제목", "본문"));
		Long commentId = createCommentUseCase.create(new CreateCommentCommand(author.id(), postId, "처음 글"));
		afterNextLoad.set(() -> inOtherThread(() -> deleteCommentUseCase
			.delete(new DeleteCommentCommand(author.id(), postId, commentId))));

		editComment(author.cookie(), postId, commentId, "늦게 고친 글").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));

		var row = jdbcTemplate.queryForMap("SELECT body, deleted_at FROM comments WHERE id = ?", commentId);
		assertThat(row.get("deleted_at")).isNotNull();
		assertThat(row.get("body")).isEqualTo("처음 글");
	}

	@Test
	@DisplayName("#365-S10 [동시성] 두 수정이 겹치면 늦은 수정은 409이고 먼저 저장한 본문이 남는다")
	void laterEditIsRejected() throws Exception {
		Member author = loginAsNewMember();
		Long postId = createPostUseCase.create(new CreatePostCommand(author.id(), "CARE", "제목", "본문"));
		Long commentId = createCommentUseCase.create(new CreateCommentCommand(author.id(), postId, "처음 글"));
		afterNextLoad.set(() -> inOtherThread(() -> editCommentUseCase
			.edit(new EditCommentCommand(author.id(), postId, commentId, "먼저 고친 글"))));

		editComment(author.cookie(), postId, commentId, "늦게 고친 글").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));

		var row = jdbcTemplate.queryForMap("SELECT body, deleted_at FROM comments WHERE id = ?", commentId);
		assertThat(row.get("body")).isEqualTo("먼저 고친 글");
		assertThat(row.get("deleted_at")).isNull();
	}

	@Test
	@DisplayName("#864-S15 [동시성] 글 숨김이 먼저 잠그면 기다리던 댓글 수정은 404이고 본문은 그대로다")
	void rejectsCommentEditAfterInFlightHide() throws Exception {
		Member author = loginAsNewMember();
		Member commenter = loginAsNewMember();
		Long postId = createPostUseCase.create(new CreatePostCommand(author.id(), "CARE", "제목", "본문"));
		Long commentId = createCommentUseCase.create(new CreateCommentCommand(commenter.id(), postId, "처음 댓글"));

		ResultActions response = overlapWhilePostIsLocked(transaction, jdbcTemplate,
			() -> jdbcTemplate.update("UPDATE posts SET hidden_at = CURRENT_TIMESTAMP, version = version + 1 WHERE id = ?",
				postId),
			() -> editComment(commenter.cookie(), postId, commentId, "고친 댓글"));

		response.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
		String body = transaction.execute(status ->
			jdbcTemplate.queryForObject("SELECT body FROM comments WHERE id = ?", String.class, commentId));
		assertThat(body).isEqualTo("처음 댓글");
	}

	// 다른 요청처럼 별도 스레드에서 실행하고 커밋이 끝날 때까지 기다린다
	private static void inOtherThread(Runnable request) {
		AtomicReference<Throwable> error = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			try {
				request.run();
			}
			catch (Throwable e) {
				error.set(e);
			}
		}, "other-request");
		thread.start();
		try {
			thread.join(10_000);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
		assertThat(thread.isAlive()).as("끼어든 요청이 10초 안에 끝나야 한다").isFalse();
		assertThat(error.get()).as("끼어든 요청은 성공해야 한다").isNull();
	}

	private Member loginAsNewMember() throws Exception {
		String email = "comment-concurrent-" + UUID.randomUUID() + "@example.com";
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"보호자","verificationToken":"%s"}
						""".formatted(email, PASSWORD, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s"}
						""".formatted(email, PASSWORD)))
			.andExpect(status().isOk()).andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		Number id = JsonPath.read(login.getResponse().getContentAsString(), "$.id");
		registrationPhotos.createReadyPet(id.longValue(), "콩이", "DOG", null);
		return new Member(id.longValue(), cookie);
	}

	private ResultActions editComment(Cookie cookie, Long postId, Long commentId, String body) throws Exception {
		return mockMvc.perform(put("/api/v1/posts/{postId}/comments/{commentId}", postId, commentId).cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"body":"%s"}
					""".formatted(body)));
	}

	private record Member(long id, Cookie cookie) {
	}

}
