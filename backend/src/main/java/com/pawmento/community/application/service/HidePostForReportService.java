package com.pawmento.community.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.PostConcurrentModificationException;
import com.pawmento.community.application.port.in.HidePostForReportUseCase;
import com.pawmento.community.application.port.out.HidePostPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.domain.Post;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class HidePostForReportService implements HidePostForReportUseCase {

	private final LoadPostPort loadPostPort;
	private final HidePostPort hidePostPort;

	@Override
	@Transactional
	public void hide(Long postId, Long expectedVersion) {
		Post post = loadPostPort.findById(postId).orElse(null);
		if (post == null || post.isHidden()) {
			return;
		}
		if (expectedVersion == null || !expectedVersion.equals(post.getVersion())) {
			throw new PostConcurrentModificationException(null);
		}
		hidePostPort.hide(post);
	}

}
