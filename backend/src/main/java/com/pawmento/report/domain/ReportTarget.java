package com.pawmento.report.domain;

import java.util.List;

import com.pawmento.report.domain.exception.InvalidReportException;

// 접수 트랜잭션에서 대상 도메인이 한 번 읽어 준 신고 대상. 대상 도메인의 객체 대신 신고에 필요한 값만 담는다.
// categoryCode는 글에만 있고 다른 대상은 null이다
public record ReportTarget(
	TargetType type,
	Long id,
	Long authorId,
	Long version,
	String title,
	String body,
	String categoryCode,
	List<Long> attachmentIds
) {

	public ReportTarget {
		if (type == null || id == null || id <= 0 || authorId == null || version == null) {
			throw new InvalidReportException("신고할 대상이 필요합니다.");
		}
		// 글은 제목·본문·카테고리를 스냅샷으로 함께 보존한다(#112-S1). 글은 세 값을 비우지 못하므로(Post) 빈 문자열과
		// 공백뿐인 값도 거절한다(#112-S16). 제목이 없는 대상(댓글)은 종류를 더할 때 정한다
		if (type == TargetType.POST && (isEmpty(title) || isEmpty(body) || isEmpty(categoryCode))) {
			throw new InvalidReportException("신고할 글의 제목·본문·카테고리가 필요합니다.");
		}
		attachmentIds = List.copyOf(attachmentIds);
	}

	private static boolean isEmpty(String value) {
		return value == null || TextTrim.strip(value).isEmpty();
	}

	public boolean writtenBy(Long memberId) {
		return authorId.equals(memberId);
	}
}
