package com.pawmento.community.application.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.GetPostForReportQuery;
import com.pawmento.community.application.port.in.GetPostForReportUseCase;
import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.community.application.port.out.LoadPostPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetPostForReportService implements GetPostForReportUseCase {

	private final LoadPostPort loadPostPort;

	// 신고 접수 트랜잭션 안에서만 부른다. 글을 공유 잠금으로 읽어, 접수가 끝날 때까지 하드 삭제가 그 글을 지우지 못하게 한다.
	// 그러면 하드 삭제가 신고 보관본을 비울 때 이 신고도 보인다 (#155-S29, #559 리뷰). PostgreSQL은 읽기 전용 트랜잭션의 for share를 거부한다.
	// 사용하지 않는 카테고리의 글도 공개 상세처럼 신고할 수 있다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<PostForReportResult> get(GetPostForReportQuery query) {
		return loadPostPort.findForShare(query.postId()).map(PostForReportResult::from);
	}

}
