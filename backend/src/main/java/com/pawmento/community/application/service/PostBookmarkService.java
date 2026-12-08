package com.pawmento.community.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.PostNotFoundException;
import com.pawmento.community.application.port.in.PostBookmarkUseCase;
import com.pawmento.community.application.port.out.LoadPostBookmarksPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.WritePostBookmarksPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class PostBookmarkService implements PostBookmarkUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final LoadPostBookmarksPort loadPostBookmarksPort;
	private final WritePostBookmarksPort writePostBookmarksPort;

	@Override
	public Result bookmark(Long memberId, Long postId) {
		lockVisiblePost(memberId, postId);
		writePostBookmarksPort.add(postId, memberId);
		return new Result(true, loadPostBookmarksPort.load(postId, memberId).bookmarkCount());
	}

	@Override
	public Result unbookmark(Long memberId, Long postId) {
		lockVisiblePost(memberId, postId);
		writePostBookmarksPort.remove(postId, memberId);
		return new Result(false, loadPostBookmarksPort.load(postId, memberId).bookmarkCount());
	}

	private void lockVisiblePost(Long memberId, Long postId) {
		communityAccess.requireAccess(memberId);
		loadPostPort.findVisibleByIdForInteraction(postId).orElseThrow(PostNotFoundException::new);
	}

}
