package com.pawmento.community.adapter.out.persistence;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.out.LoadPostBookmarksPort;
import com.pawmento.community.application.port.out.WritePostBookmarksPort;
import com.pawmento.community.domain.PostBookmarkState;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PostBookmarkPersistenceAdapter implements LoadPostBookmarksPort, WritePostBookmarksPort {

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public Map<Long, PostBookmarkState> loadByPostIds(Collection<Long> postIds, Long memberId) {
		if (postIds.isEmpty()) {
			return Map.of();
		}
		return jdbc.query("""
				select post_id, count(*) as bookmark_count, bool_or(member_id = :memberId) as bookmarked
				from post_bookmarks
				where post_id in (:postIds)
				group by post_id
				""", Map.of("postIds", postIds, "memberId", memberId), rows -> {
			Map<Long, PostBookmarkState> states = new HashMap<>();
			while (rows.next()) {
				states.put(rows.getLong("post_id"),
					new PostBookmarkState(rows.getLong("bookmark_count"), rows.getBoolean("bookmarked")));
			}
			return states;
		});
	}

	@Override
	public void add(Long postId, Long memberId) {
		jdbc.update("""
				insert into post_bookmarks (post_id, member_id) values (:postId, :memberId)
				on conflict (post_id, member_id) do nothing
				""", Map.of("postId", postId, "memberId", memberId));
	}

	@Override
	public void remove(Long postId, Long memberId) {
		jdbc.update("delete from post_bookmarks where post_id = :postId and member_id = :memberId",
			Map.of("postId", postId, "memberId", memberId));
	}

	@Override
	public void deleteByPost(Long postId) {
		jdbc.update("delete from post_bookmarks where post_id = :postId", Map.of("postId", postId));
	}

	@Override
	public void deleteByMember(Long memberId) {
		jdbc.update("delete from post_bookmarks where member_id = :memberId", Map.of("memberId", memberId));
	}

}
