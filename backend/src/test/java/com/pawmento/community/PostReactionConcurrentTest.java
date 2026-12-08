package com.pawmento.community;

import static com.pawmento.community.PostCommentScenarioTest.overlapWhilePostIsLocked;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.community.application.port.in.HidePostForReportUseCase;
import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.support.PawmentoSpringTest;

@PawmentoSpringTest
@AutoConfigureMockMvc
class PostReactionConcurrentTest extends PostReactionFixtures {

	@Autowired private TransactionTemplate transaction;
	@Autowired private PurgeMemberPostsUseCase purge;
	@Autowired private HidePostForReportUseCase hidePost;

	@Test
	@DisplayName("#364-S2 [동시성] 동시에 두 번 눌러도 한 행이고 두 번 취소해도 성공한다")
	void concurrentLikesAndRepeatedUnlikesAreIdempotent() throws Exception {
		Member member = loginWithPet();
		long postId = lifePost(member);

		ResultActions second = overlapWhilePostIsLocked(transaction, jdbc,
			() -> assertThatCode(() -> expectLiked(putLike(member, postId))).doesNotThrowAnyException(),
			() -> putLike(member, postId));
		expectLiked(second);
		assertThat(jdbc.queryForList("select member_id from post_likes where post_id = ?", Long.class, postId))
			.containsExactly(member.id());
		mvc.perform(get(DETAIL, postId).cookie(member.cookie())).andExpect(status().isOk())
			.andExpect(jsonPath("$.likeCount").value(1));

		for (int attempt = 0; attempt < 2; attempt++) {
			mvc.perform(delete(LIKE, postId).cookie(member.cookie())).andExpect(status().isOk())
				.andExpect(jsonPath("$.liked").value(false)).andExpect(jsonPath("$.likeCount").value(0));
		}
		assertThat(likeRows(postId)).isZero();
	}

	@Test
	@DisplayName("#364-S9 [동시성] 하드 삭제가 먼저 잠그면 기다리던 좋아요는 404이고 행이 남지 않는다")
	void rejectsLikeAfterInFlightPurge() throws Exception {
		Member author = loginWithPet();
		Member liker = loginWithPet();
		long postId = lifePost(author);

		overlapWhilePostIsLocked(transaction, jdbc, () -> purge.deleteWrittenBy(author.id()), () -> putLike(liker, postId))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(likeRows(postId)).isZero();
	}

	@Test
	@DisplayName("#364-S9 [동시성] 숨김이 먼저 잠그면 기다리던 좋아요는 404이고 행이 남지 않는다")
	void rejectsLikeAfterInFlightHide() throws Exception {
		Member author = loginWithPet();
		long postId = lifePost(author);
		long versionBefore = version(postId);

		overlapWhilePostIsLocked(transaction, jdbc, () -> hidePost.hide(postId, versionBefore), () -> putLike(author, postId))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(likeRows(postId)).isZero();
	}

	private ResultActions putLike(Member member, long postId) throws Exception {
		return mvc.perform(put(LIKE, postId).cookie(member.cookie()));
	}

	private static void expectLiked(ResultActions response) throws Exception {
		response.andExpect(status().isOk()).andExpect(jsonPath("$.liked").value(true))
			.andExpect(jsonPath("$.likeCount").value(1));
	}

}
