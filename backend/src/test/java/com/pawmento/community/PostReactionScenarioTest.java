package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.test.json.JsonCompareMode;

import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.in.HidePostForReportUseCase;
import com.pawmento.support.PawmentoSpringTest;

@PawmentoSpringTest
@AutoConfigureMockMvc
class PostReactionScenarioTest extends PostReactionFixtures {

	@Autowired private DeletePostUseCase deletePost;
	@Autowired private HidePostForReportUseCase hidePost;

	@Test
	@DisplayName("#364-S1 좋아요를 누르면 1, 취소하면 0이고 글 버전은 그대로다")
	void likesAndUnlikesWithoutChangingPostVersion() throws Exception {
		Member member = loginWithPet();
		long postId = lifePost(member);
		long versionBefore = version(postId);

		mvc.perform(put(LIKE, postId).cookie(member.cookie())).andExpect(status().isOk())
			.andExpect(jsonPath("$.liked").value(true)).andExpect(jsonPath("$.likeCount").value(1));
		assertThat(version(postId)).isEqualTo(versionBefore);

		mvc.perform(delete(LIKE, postId).cookie(member.cookie())).andExpect(status().isOk())
			.andExpect(jsonPath("$.liked").value(false)).andExpect(jsonPath("$.likeCount").value(0));
		assertThat(version(postId)).isEqualTo(versionBefore);
	}

	@Test
	@DisplayName("#364-S3 목록·상세·작성자별 목록은 좋아요 수와 조회한 회원의 상태를 돌려주고 숨긴 글은 둘 다 null이다")
	void readsViewerLikeStateAndMasksHiddenPosts() throws Exception {
		Member author = loginWithPet();
		Member liker = loginWithPet();
		Member reader = loginWithPet();
		long emptyPostId = lifePost(author);
		long postId = lifePost(author);
		for (Member member : List.of(author, liker)) {
			mvc.perform(put(LIKE, postId).cookie(member.cookie())).andExpect(status().isOk());
		}

		for (Member viewer : List.of(author, reader)) {
			boolean liked = viewer.equals(author);
			mvc.perform(get(DETAIL, postId).cookie(viewer.cookie())).andExpect(status().isOk())
				.andExpect(jsonPath("$.likeCount").value(2)).andExpect(jsonPath("$.liked").value(liked));
			for (String path : List.of(POSTS + "?category=LIFE", POSTS + "?authorId=" + author.id())) {
				mvc.perform(get(path).cookie(viewer.cookie())).andExpect(status().isOk())
					.andExpect(jsonPath("$.posts[0].postId").value(postId))
					.andExpect(jsonPath("$.posts[0].likeCount").value(2))
					.andExpect(jsonPath("$.posts[0].liked").value(liked))
					.andExpect(jsonPath("$.posts[1].postId").value(emptyPostId))
					.andExpect(jsonPath("$.posts[1].likeCount").value(0))
					.andExpect(jsonPath("$.posts[1].liked").value(false));
			}
		}

		hidePost.hide(postId, version(postId));
		mvc.perform(get(DETAIL, postId).cookie(author.cookie())).andExpect(status().isOk())
			.andExpect(jsonPath("$.hidden").value(true))
			.andExpect(jsonPath("$.likeCount").value(nullValue())).andExpect(jsonPath("$.liked").value(nullValue()));
		mvc.perform(get(POSTS).param("authorId", Long.toString(author.id())).cookie(author.cookie()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.posts[0].postId").value(postId))
			.andExpect(jsonPath("$.posts[0].hidden").value(true))
			.andExpect(jsonPath("$.posts[0].likeCount").value(nullValue()))
			.andExpect(jsonPath("$.posts[0].liked").value(nullValue()));
		assertThat(likeRows(postId)).isEqualTo(2);
	}

	@Test
	@DisplayName("#364-S4 북마크하면 1, 해제하면 0이고 목록과 상세는 조회한 회원의 상태를 돌려준다")
	void bookmarksAndUnbookmarksWithViewerState() throws Exception {
		Member bookmarker = loginWithPet();
		Member author = loginWithPet();
		long emptyPostId = lifePost(author);
		long postId = lifePost(author);
		long versionBefore = version(postId);

		for (int attempt = 0; attempt < 2; attempt++) {
			mvc.perform(put(BOOKMARK, postId).cookie(bookmarker.cookie())).andExpect(status().isOk())
				.andExpect(content().json("{\"bookmarked\":true,\"bookmarkCount\":1}", JsonCompareMode.STRICT));
		}
		assertThat(version(postId)).isEqualTo(versionBefore);

		for (Member viewer : List.of(bookmarker, author)) {
			boolean bookmarked = viewer.equals(bookmarker);
			mvc.perform(get(DETAIL, postId).cookie(viewer.cookie())).andExpect(status().isOk())
				.andExpect(jsonPath("$.bookmarkCount").value(1)).andExpect(jsonPath("$.bookmarked").value(bookmarked));
			for (String path : List.of(POSTS + "?category=LIFE", POSTS + "?authorId=" + author.id())) {
				mvc.perform(get(path).cookie(viewer.cookie())).andExpect(status().isOk())
					.andExpect(jsonPath("$.posts[0].postId").value(postId))
					.andExpect(jsonPath("$.posts[0].bookmarkCount").value(1))
					.andExpect(jsonPath("$.posts[0].bookmarked").value(bookmarked))
					.andExpect(jsonPath("$.posts[1].postId").value(emptyPostId))
					.andExpect(jsonPath("$.posts[1].bookmarkCount").value(0))
					.andExpect(jsonPath("$.posts[1].bookmarked").value(false));
			}
		}

		for (int attempt = 0; attempt < 2; attempt++) {
			mvc.perform(delete(BOOKMARK, postId).cookie(bookmarker.cookie())).andExpect(status().isOk())
				.andExpect(content().json("{\"bookmarked\":false,\"bookmarkCount\":0}", JsonCompareMode.STRICT));
		}
		assertThat(version(postId)).isEqualTo(versionBefore);
	}

	@Test
	@DisplayName("#364-S6 지운 글·숨긴 글·없는 글의 좋아요와 북마크 등록·해제는 404이고 반응 행을 바꾸지 않는다")
	void rejectsReactionsOnUnavailablePosts() throws Exception {
		Member author = loginWithPet();
		long deleted = lifePost(author);
		long hidden = lifePost(author);
		long hiddenWithoutReactions = lifePost(author);
		long missing = Long.MAX_VALUE;
		mvc.perform(put(LIKE, deleted).cookie(author.cookie())).andExpect(status().isOk());
		mvc.perform(put(BOOKMARK, deleted).cookie(author.cookie())).andExpect(status().isOk());
		mvc.perform(put(BOOKMARK, hidden).cookie(author.cookie())).andExpect(status().isOk());
		deletePost.delete(new DeletePostCommand(author.id(), deleted));
		hidePost.hide(hidden, version(hidden));
		hidePost.hide(hiddenWithoutReactions, version(hiddenWithoutReactions));

		for (long postId : List.of(deleted, hidden, hiddenWithoutReactions, missing)) {
			for (String path : List.of(LIKE, BOOKMARK)) {
				for (HttpMethod method : List.of(HttpMethod.PUT, HttpMethod.DELETE)) {
					mvc.perform(request(method, path, postId).cookie(author.cookie())).andExpect(result ->
						assertThat(result.getResponse().getStatus())
							.as("%s %s 글 %s", method, path, postId).isEqualTo(404))
						.andExpect(jsonPath("$.code").value("NOT_FOUND"));
				}
			}
		}
		assertThat(likeRows(deleted)).as("소프트 삭제 전에 남긴 좋아요").isEqualTo(1);
		assertThat(likeRows(hidden)).as("숨긴 글의 좋아요").isZero();
		assertThat(likeRows(missing)).as("없는 글의 좋아요").isZero();
		assertThat(bookmarkRows(deleted)).as("소프트 삭제 전에 남긴 북마크").isEqualTo(1);
		assertThat(bookmarkRows(hidden)).as("숨기기 전에 남긴 북마크").isEqualTo(1);
		assertThat(bookmarkRows(hiddenWithoutReactions)).as("북마크 없이 숨긴 글의 북마크").isZero();
		assertThat(bookmarkRows(missing)).as("없는 글의 북마크").isZero();

		mvc.perform(get(DETAIL, hidden).cookie(author.cookie())).andExpect(status().isOk())
			.andExpect(jsonPath("$.bookmarkCount").value(nullValue()))
			.andExpect(jsonPath("$.bookmarked").value(nullValue()));
		mvc.perform(get(POSTS).param("authorId", Long.toString(author.id())).cookie(author.cookie()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.posts[1].postId").value(hidden))
			.andExpect(jsonPath("$.posts[1].bookmarkCount").value(nullValue()))
			.andExpect(jsonPath("$.posts[1].bookmarked").value(nullValue()));
	}

}
