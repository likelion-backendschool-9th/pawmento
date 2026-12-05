package com.pawmento.report.domain;

import java.util.List;

import com.pawmento.report.domain.exception.InvalidReportException;
import com.pawmento.report.domain.exception.OwnTargetReportException;

import lombok.Getter;

// 신고. Spring·JPA와 대상 도메인을 모른다. 신고 사유의 입력 규칙과 본인 글 확인을 여기서 지킨다.
// 접수할 때 읽은 대상의 작성자·제목·본문·카테고리·버전과 이미지 목록을 담는다. 대상이 바뀌어도 스냅샷은 그대로다
@Getter
public class Report {

	public static final int DETAIL_MAX_LENGTH = 200;

	private final TargetType targetType;
	private final Long targetId;
	private final Long targetAuthorId;
	private final Long reporterId;
	private final ReportReason reason;
	// 앞뒤 공백을 지운 설명이다. 기타(OTHER) 이외의 유형에서 설명이 비면 null이다
	private final String reasonDetail;
	private final String snapshotTitle;
	private final String snapshotBody;
	private final String snapshotCategoryCode;
	private final Long snapshotTargetVersion;
	private final List<Long> snapshotAttachmentIds;

	private Report(ReportTarget target, Long reporterId, ReportReason reason, String reasonDetail) {
		this.targetType = target.type();
		this.targetId = target.id();
		this.targetAuthorId = target.authorId();
		this.reporterId = reporterId;
		this.reason = reason;
		this.reasonDetail = reasonDetail;
		this.snapshotTitle = target.title();
		this.snapshotBody = target.body();
		this.snapshotCategoryCode = target.categoryCode();
		this.snapshotTargetVersion = target.version();
		this.snapshotAttachmentIds = target.attachmentIds();
	}

	// target은 접수 트랜잭션에서 한 번 읽은 공개 대상이다
	public static Report receive(ReportTarget target, Long reporterId, String reasonType, String reasonDetail) {
		if (target == null) {
			throw new InvalidReportException("신고할 대상이 필요합니다.");
		}
		if (reporterId == null) {
			throw new InvalidReportException("신고한 회원이 필요합니다.");
		}
		if (target.writtenBy(reporterId)) {
			throw new OwnTargetReportException();
		}
		ReportReason reason = ReportReason.from(reasonType);
		return new Report(target, reporterId, reason, normalizeDetail(reason, reasonDetail));
	}

	private static String normalizeDetail(ReportReason reason, String detail) {
		String stripped = detail == null ? "" : TextTrim.strip(detail);
		if (stripped.isEmpty() && !reason.requiresDetail()) {
			return null;
		}
		if (stripped.isEmpty() || stripped.length() > DETAIL_MAX_LENGTH) {
			throw new InvalidReportException(reason.requiresDetail()
				? "기타 사유는 1~" + DETAIL_MAX_LENGTH + "자로 입력해 주세요."
				: "신고 설명은 " + DETAIL_MAX_LENGTH + "자까지 입력해 주세요.");
		}
		// PostgreSQL 문자열은 NUL(U+0000)을 저장하지 못한다. 저장에서 500이 나기 전에 400으로 거절한다.
		// 짝이 없는 서로게이트는 PostgreSQL 드라이버가 '?'로 바꿔 저장하므로 설명이 바뀌기 전에 거절한다
		if (stripped.indexOf('\u0000') >= 0 || hasUnpairedSurrogate(stripped)) {
			throw new InvalidReportException("설명에 쓸 수 없는 문자가 있어요.");
		}
		return stripped;
	}

	// 앞쪽(high) 서로게이트 바로 뒤에 뒤쪽(low) 서로게이트가 와야 한 글자다. 이모지 같은 짝은 받는다
	private static boolean hasUnpairedSurrogate(String value) {
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (Character.isHighSurrogate(c) && i + 1 < value.length()
					&& Character.isLowSurrogate(value.charAt(i + 1))) {
				i++;
			}
			else if (Character.isSurrogate(c)) {
				return true;
			}
		}
		return false;
	}
}
