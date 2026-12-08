package com.pawmento.community.adapter.out.persistence;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.out.LoadPostLikesPort;
import com.pawmento.community.application.port.out.WritePostLikesPort;
import com.pawmento.community.domain.PostLikeState;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PostLikePersistenceAdapter implements LoadPostLikesPort, WritePostLikesPort {

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public Map<Long, PostLikeState> loadByPostIds(Collection<Long> postIds, Long memberId) {
		if (postIds.isEmpty()) {
			return Map.of();
		}
		return jdbc.query("""
				select post_id, count(*) as like_count, bool_or(member_id = :memberId) as liked
				from post_likes
				where post_id in (:postIds)
				group by post_id
				""", Map.of("postIds", postIds, "memberId", memberId), rows -> {
			Map<Long, PostLikeState> states = new HashMap<>();
			while (rows.next()) {
				states.put(rows.getLong("post_id"), new PostLikeState(rows.getLong("like_count"), rows.getBoolean("liked")));
			}
			return states;
		});
	}

	@Override
	public void add(Long postId, Long memberId) {
		jdbc.update("""
				insert into post_likes (post_id, member_id) values (:postId, :memberId)
				on conflict (post_id, member_id) do nothing
				""", Map.of("postId", postId, "memberId", memberId));
	}

	@Override
	public void remove(Long postId, Long memberId) {
		jdbc.update("delete from post_likes where post_id = :postId and member_id = :memberId",
			Map.of("postId", postId, "memberId", memberId));
	}

	@Override
	public void deleteByPost(Long postId) {
		jdbc.update("delete from post_likes where post_id = :postId", Map.of("postId", postId));
	}

	@Override
	public void deleteByMember(Long memberId) {
		jdbc.update("delete from post_likes where member_id = :memberId", Map.of("memberId", memberId));
	}

}
