package com.pawmento.community.adapter.out.persistence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.out.LoadPostViewCountsPort;
import com.pawmento.community.application.port.out.WritePostViewsPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PostViewPersistenceAdapter implements LoadPostViewCountsPort, WritePostViewsPort {

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public void countIfEligible(Long postId, Long memberId, Instant viewedAt, Instant recountCutoff) {
		jdbc.update("""
				with counted_view as (
					insert into post_view_times (post_id, member_id, last_counted_at)
					values (:postId, :memberId, :viewedAt)
					on conflict (post_id, member_id) do update
					set last_counted_at = excluded.last_counted_at
					where post_view_times.last_counted_at <= :recountCutoff
					returning post_id
				)
				insert into post_view_counts (post_id, view_count)
				select post_id, 1 from counted_view
				on conflict (post_id) do update
				set view_count = post_view_counts.view_count + 1
				""", Map.of("postId", postId, "memberId", memberId, "viewedAt", viewedAt.atOffset(ZoneOffset.UTC),
					"recountCutoff", recountCutoff.atOffset(ZoneOffset.UTC)));
	}

	@Override
	public Map<Long, Long> loadByPostIds(Collection<Long> postIds) {
		if (postIds.isEmpty()) {
			return Map.of();
		}
		return jdbc.query("""
				select post_id, view_count from post_view_counts where post_id in (:postIds)
				""", Map.of("postIds", postIds), rows -> {
			Map<Long, Long> counts = new HashMap<>();
			while (rows.next()) {
				counts.put(rows.getLong("post_id"), rows.getLong("view_count"));
			}
			return counts;
		});
	}

}
