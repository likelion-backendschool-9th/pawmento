package com.pawmento.community.application.service;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.GetPostForReportQuery;
import com.pawmento.community.application.port.in.GetPostForReportUseCase;
import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.community.application.port.out.LoadPostForReportPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetPostForReportService implements GetPostForReportUseCase {

	private final LoadPostForReportPort loadPostForReportPort;

	// 신고 접수 트랜잭션 안에서만 부른다. 글 행을 공유 잠금으로 잡으므로 읽기 전용 트랜잭션에서는 부를 수 없다
	// (PostgreSQL은 읽기 전용 트랜잭션의 for share를 거부한다) (#155-S29)
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<List<Long>> getAttachmentIds(GetPostForReportQuery query) {
		return loadPostForReportPort.findAttachmentIdsForReport(query.postId());
	}

	// 사용하지 않는 카테고리의 글도 공개 상세처럼 신고할 수 있다
	@Override
	@Transactional(readOnly = true)
	public Optional<PostForReportResult> get(GetPostForReportQuery query) {
		return loadPostForReportPort.findForReport(query.postId());
	}

}
