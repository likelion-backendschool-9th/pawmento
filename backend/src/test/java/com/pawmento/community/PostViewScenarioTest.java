package com.pawmento.community;

import static com.pawmento.community.PostCommentScenarioTest.overlapWhilePostIsLocked;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.in.HidePostForReportUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.TestClock;

@PawmentoSpringTest
@AutoConfigureMockMvc
class PostViewScenarioTest extends PostReactionFixtures {

	private static final String VIEWS = DETAIL + "/views";
	private static final Instant FIRST_VIEW = Instant.parse("2026-11-18T00:00:00Z");

	@Autowired private TestClock clock;
	@Autowired private TransactionTemplate transaction;
	@Autowired private HidePostForReportUseCase hidePost;
	@Autowired private DeletePostUseCase deletePost;

	@Test
	@DisplayName("#1032-S5 두 회원의 첫 열람은 각각 집계되고 상세 조회와 열람 등록 모두 글 버전을 바꾸지 않는다")
	void countsEachMemberOnce() throws Exception {
		Member author = loginWithPet();
		Member reader = loginWithPet();
		long postId = lifePost(author);
		long originalVersion = version(postId);
		clock.setInstant(FIRST_VIEW);

		mvc.perform(get(DETAIL, postId).cookie(reader.cookie())).andExpect(status().isOk())
			.andExpect(jsonPath("$.viewCount").value(0));
		assertViews(postId, 0, Map.of());

		register(author, postId).andExpect(status().isNoContent()).andExpect(content().string(""));
		assertViews(postId, 1, Map.of(author.id(), FIRST_VIEW));
		register(reader, postId).andExpect(status().isNoContent());
		assertViews(postId, 2, Map.of(author.id(), FIRST_VIEW, reader.id(), FIRST_VIEW));
		assertThat(version(postId)).isEqualTo(originalVersion);
	}

	@Test
	@DisplayName("#1091-S5 글 상세는 카테고리 목록과 같은 조회수 집계를 돌려준다")
	void returnsSameViewCountInDetailAndList() throws Exception {
		Member reader = loginWithPet();
		long postId = lifePost(reader);
		jdbc.update("insert into post_view_counts (post_id, view_count) values (?, ?)", postId, 12L);

		mvc.perform(get(DETAIL, postId).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.viewCount").value(12));
		mvc.perform(get(POSTS).cookie(reader.cookie()).param("category", "LIFE")
				.param("cursor", Long.toString(postId + 1)).param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.posts[0].postId").value(postId))
			.andExpect(jsonPath("$.posts[0].viewCount").value(12));
	}

	@Test
	@DisplayName("#1032-S5 [경계] 7시간 59분 59초에 다시 열어도 기준은 그대로이고 정확히 8시간이면 다시 집계한다")
	void recountsAtEightHours() throws Exception {
		Member author = loginWithPet();
		long postId = lifePost(author);
		clock.setInstant(FIRST_VIEW);
		register(author, postId).andExpect(status().isNoContent());

		Instant boundary = FIRST_VIEW.plus(8, ChronoUnit.HOURS);
		clock.setInstant(boundary.minusSeconds(1));
		register(author, postId).andExpect(status().isNoContent());
		assertViews(postId, 1, Map.of(author.id(), FIRST_VIEW));

		clock.setInstant(boundary);
		register(author, postId).andExpect(status().isNoContent());
		assertViews(postId, 2, Map.of(author.id(), boundary));
	}

	@Test
	@DisplayName("#1032-S6 [동시성] 같은 회원의 두 요청은 1회, 다른 두 회원의 요청은 2회 집계한다")
	void countsConcurrentViewsByMember() throws Exception {
		Member author = loginWithPet();
		Member reader = loginWithPet();
		long sameMemberPost = lifePost(author);
		long differentMembersPost = lifePost(author);
		clock.setInstant(FIRST_VIEW);

		registerConcurrently(author, author, sameMemberPost);
		assertViews(sameMemberPost, 1, Map.of(author.id(), FIRST_VIEW));

		registerConcurrently(author, reader, differentMembersPost);
		assertViews(differentMembersPost, 2, Map.of(author.id(), FIRST_VIEW, reader.id(), FIRST_VIEW));
	}

	@Test
	@DisplayName("#1032-S6 미로그인 회원은 401, 커뮤니티 접근 권한이 없는 회원은 403이고 집계 기록이 생기지 않는다")
	void rejectsRequestsWithoutCommunityAccess() throws Exception {
		long postId = lifePost(loginWithPet());
		Member withoutPet = loginWithoutPet();

		mvc.perform(post(VIEWS, postId)).andExpect(status().isUnauthorized());
		register(withoutPet, postId).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("PET_REQUIRED"));
		assertViews(postId, 0, Map.of());
	}

	@Test
	@DisplayName("#1032-S6 [동시성] 숨김이 먼저 끝나면 열람은 404이고 숨긴 글을 볼 수 있는 작성자도 집계에서 제외한다")
	void preservesViewsWhenHideCommitsFirst() throws Exception {
		Member author = loginWithPet();
		Member reader = loginWithPet();
		long postId = lifePost(author);
		clock.setInstant(FIRST_VIEW);
		register(author, postId).andExpect(status().isNoContent());
		clock.setInstant(FIRST_VIEW.plus(8, ChronoUnit.HOURS));
		long version = version(postId);

		overlapWhilePostIsLocked(transaction, jdbc, () -> hidePost.hide(postId, version),
			() -> register(reader, postId)).andExpect(status().isNotFound());
		assertViews(postId, 1, Map.of(author.id(), FIRST_VIEW));

		register(author, postId).andExpect(status().isNoContent());
		assertViews(postId, 1, Map.of(author.id(), FIRST_VIEW));
	}

	@Test
	@DisplayName("#1032-S6 [동시성] 삭제가 먼저 끝나면 기다리던 열람은 404이고 누적값과 마지막 집계 시각이 남는다")
	void preservesViewsWhenDeleteCommitsFirst() throws Exception {
		Member author = loginWithPet();
		long postId = lifePost(author);
		clock.setInstant(FIRST_VIEW);
		register(author, postId).andExpect(status().isNoContent());
		clock.setInstant(FIRST_VIEW.plus(8, ChronoUnit.HOURS));

		overlapWhilePostIsLocked(transaction, jdbc, () -> deletePost.delete(new DeletePostCommand(author.id(), postId)),
			() -> register(author, postId)).andExpect(status().isNotFound());
		assertViews(postId, 1, Map.of(author.id(), FIRST_VIEW));
	}

	private void registerConcurrently(Member first, Member second, long postId) throws Exception {
		overlapWhilePostIsLocked(transaction, jdbc,
			() -> assertThatCode(() -> register(first, postId).andExpect(status().isNoContent())).doesNotThrowAnyException(),
			() -> register(second, postId)).andExpect(status().isNoContent());
	}

	private ResultActions register(Member member, long postId) throws Exception {
		return mvc.perform(post(VIEWS, postId).cookie(member.cookie()));
	}

	private void assertViews(long postId, long count, Map<Long, Instant> lastCountedTimes) {
		assertThat(jdbc.queryForList("select view_count from post_view_counts where post_id = ?", Long.class, postId))
			.containsExactlyElementsOf(count == 0 ? List.of() : List.of(count));
		Map<Long, Instant> times = jdbc.query("select member_id, last_counted_at from post_view_times where post_id = ?",
			rows -> {
				Map<Long, Instant> recorded = new HashMap<>();
				while (rows.next()) {
					Instant time = rows.getObject("last_counted_at", OffsetDateTime.class).toInstant();
					recorded.put(rows.getLong("member_id"), time);
				}
				return recorded;
			}, postId);
		assertThat(times).isEqualTo(lastCountedTimes);
	}

}
