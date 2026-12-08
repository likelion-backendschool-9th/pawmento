package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.community.application.port.out.PostAttachmentsPort;
import com.pawmento.community.application.port.out.PostPurgePort;
import com.pawmento.community.application.port.out.WritePostBookmarksPort;
import com.pawmento.community.application.port.out.WritePostLikesPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PurgeMemberPostsService implements PurgeMemberPostsUseCase {

	private final PostPurgePort postPurgePort;

	private final PostAttachmentsPort postAttachmentsPort;

	private final PostAttachmentService attachments;
	private final WritePostLikesPort writePostLikesPort;
	private final WritePostBookmarksPort writePostBookmarksPort;

	// 글 행을 먼저 잠가, 이미 인증을 통과한 작성자의 수정·삭제(글 행 저장 → 첨부 변경)가 끝난 뒤의 첨부를 읽는다.
	// 첨부는 글 지우기와 같은 PostAttachmentService.replace로 푼다(연결 지우기 → 참조 풀기). 첨부가 없으면 아무것도 하지 않는다.
	// 글 첨부는 올린 사람만 붙일 수 있어 작성자 이름으로 푼다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void deleteWrittenBy(Long memberId) {
		for (Long postId : postPurgePort.idsWrittenBy(memberId)) {
			if (!postPurgePort.lock(postId)) {
				continue;
			}
			attachments.replace(memberId, postId, postAttachmentsPort.findIds(postId), List.of());
			postPurgePort.deleteCommentsByPost(postId);
			writePostLikesPort.deleteByPost(postId);
			writePostBookmarksPort.deleteByPost(postId);
			postPurgePort.delete(postId);
		}
		postPurgePort.deleteCommentsByAuthor(memberId);
		writePostLikesPort.deleteByMember(memberId);
		writePostBookmarksPort.deleteByMember(memberId);
	}

}
