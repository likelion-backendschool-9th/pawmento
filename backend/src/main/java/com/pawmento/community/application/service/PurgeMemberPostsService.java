package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.community.application.port.out.PostAttachmentsPort;
import com.pawmento.community.application.port.out.PostMediaPort;
import com.pawmento.community.application.port.out.PostPurgePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PurgeMemberPostsService implements PurgeMemberPostsUseCase {

	private final PostPurgePort postPurgePort;

	private final PostAttachmentsPort postAttachmentsPort;

	private final PostMediaPort postMediaPort;

	// 글 행을 먼저 잠가, 이미 인증을 통과한 작성자의 수정·삭제(글 행 저장 → 첨부 변경)가 끝난 뒤의 첨부를 읽는다.
	// 그다음 글 지우기와 같은 순서(첨부 연결 지우기 → 참조 풀기)로 정리하고 행을 지운다.
	// 이미 지운 글은 지울 때 첨부를 풀었으므로 남은 첨부가 없다. 글 첨부는 올린 사람만 붙일 수 있어 작성자 이름으로 푼다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void deleteWrittenBy(Long memberId) {
		for (Long postId : postPurgePort.idsWrittenBy(memberId)) {
			if (!postPurgePort.lock(postId)) {
				continue;
			}
			List<Long> previous = postAttachmentsPort.findIds(postId);
			if (!previous.isEmpty()) {
				postAttachmentsPort.replace(postId, List.of());
				postMediaPort.changeReferences(memberId, previous, List.of());
			}
			postPurgePort.delete(postId);
		}
	}

}
