package com.pawmento.report.adapter.out.post;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.in.GetPostForReportQuery;
import com.pawmento.community.application.port.in.GetPostForReportUseCase;
import com.pawmento.community.application.port.in.ListPostStatesUseCase;
import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.community.application.port.in.PostStateResult;
import com.pawmento.report.application.exception.StoredReportTargetInvalidException;
import com.pawmento.report.application.port.out.FindTargetStatesPort;
import com.pawmento.report.application.port.out.LoadReportTargetPort;
import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;
import com.pawmento.report.domain.exception.InvalidReportException;

import lombok.RequiredArgsConstructor;

// 글 신고 대상을 community의 입력 포트로 읽는다. 댓글 신고가 생기면 대상 종류별 어댑터로 나눈다
@Component
@RequiredArgsConstructor
class PostReportTargetAdapter implements LoadReportTargetPort, FindTargetStatesPort {

	private final GetPostForReportUseCase getPostForReportUseCase;
	private final ListPostStatesUseCase listPostStatesUseCase;

	@Override
	public Optional<List<Long>> loadAttachmentIds(TargetType type, Long targetId) {
		return switch (type) {
			case POST -> getPostForReportUseCase.getAttachmentIds(new GetPostForReportQuery(targetId));
		};
	}

	@Override
	public Optional<ReportTarget> load(TargetType type, Long targetId) {
		return switch (type) {
			case POST -> getPostForReportUseCase.get(new GetPostForReportQuery(targetId))
				.map(PostReportTargetAdapter::toTarget);
		};
	}

	@Override
	public Map<Long, TargetState> find(TargetType type, Set<Long> targetIds) {
		return switch (type) {
			case POST -> listPostStatesUseCase.list(targetIds)
				.stream()
				.collect(Collectors.toMap(PostStateResult::postId, post -> toTargetState(post.state())));
		};
	}

	private static TargetState toTargetState(PostStateResult.State state) {
		return switch (state) {
			case VISIBLE -> TargetState.VISIBLE;
			case DELETED -> TargetState.DELETED;
		};
	}

	// community가 돌려준 글은 작성자·버전·제목·본문·카테고리를 늘 가진다. 비어 있으면 신고자에게 400을 주지 않고
	// 글 데이터가 깨진 것으로 보고 서버 오류로 처리한다(#112-S16)
	private static ReportTarget toTarget(PostForReportResult post) {
		try {
			return new ReportTarget(TargetType.POST, post.postId(), post.authorId(), post.version(), post.title(),
					post.body(), post.categoryCode(), post.attachmentIds());
		} catch (InvalidReportException e) {
			throw new StoredReportTargetInvalidException(TargetType.POST, post.postId(), e);
		}
	}

}
