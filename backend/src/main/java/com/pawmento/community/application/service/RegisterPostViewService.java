package com.pawmento.community.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.RegisterPostViewUseCase;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.WritePostViewsPort;
import com.pawmento.community.domain.Post;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RegisterPostViewService implements RegisterPostViewUseCase {

	private static final long RECOUNT_HOURS = 8L;

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final WritePostViewsPort writePostViewsPort;
	private final Clock clock;

	@Override
	@Transactional
	public void register(Long memberId, Long postId) {
		communityAccess.requireAccess(memberId);
		Post post = PostLookup.requireLockedPostForMember(loadPostPort, postId, memberId);
		if (post.isHidden()) {
			return;
		}

		// 글 행의 잠금을 얻은 뒤 집계 시각을 읽고 DB 정밀도에 맞춘다
		Instant viewedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
		writePostViewsPort.countIfEligible(postId, memberId, viewedAt, viewedAt.minus(RECOUNT_HOURS, ChronoUnit.HOURS));
	}

}
