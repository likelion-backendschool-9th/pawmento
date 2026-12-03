package com.pawmento.community.application.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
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

	// 신고 접수 트랜잭션 안에서 불리면 그 트랜잭션에 참여해 같은 시점에 읽는다.
	// 사용하지 않는 카테고리의 글도 공개 상세처럼 신고할 수 있다
	@Override
	@Transactional(readOnly = true)
	public Optional<PostForReportResult> get(GetPostForReportQuery query) {
		return loadPostForReportPort.findForReport(query.postId());
	}

}
