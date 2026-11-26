package com.pawmento.report.adapter.out.post;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.in.GetPostForReportQuery;
import com.pawmento.community.application.port.in.GetPostForReportUseCase;
import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.report.application.port.out.LoadReportTargetPort;
import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

// 글 신고 대상을 community의 입력 포트로 읽는다. 댓글 신고가 생기면 대상 종류별 어댑터로 나눈다
@Component
@RequiredArgsConstructor
class PostReportTargetAdapter implements LoadReportTargetPort {

	private final GetPostForReportUseCase getPostForReportUseCase;

	@Override
	public Optional<ReportTarget> load(TargetType type, Long targetId) {
		return switch (type) {
			case POST -> getPostForReportUseCase.get(new GetPostForReportQuery(targetId))
				.map(PostReportTargetAdapter::toTarget);
		};
	}

	private static ReportTarget toTarget(PostForReportResult post) {
		return new ReportTarget(TargetType.POST, post.postId(), post.authorId(), post.version(), post.title(),
				post.body(), post.categoryCode());
	}

}
