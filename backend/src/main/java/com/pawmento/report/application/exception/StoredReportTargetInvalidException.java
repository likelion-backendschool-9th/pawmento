package com.pawmento.report.application.exception;

import com.pawmento.global.exception.StoredDataInvalidException;
import com.pawmento.report.domain.TargetType;

// 대상 도메인이 돌려준 값으로 신고 대상을 만들 수 없다. 신고자의 입력 오류가 아니라 대상 데이터가 깨진 것이다(#112-S16)
public final class StoredReportTargetInvalidException extends StoredDataInvalidException {
	public StoredReportTargetInvalidException(TargetType type, Long targetId, Throwable cause) {
		super("신고 대상 데이터를 읽을 수 없습니다. targetType=" + type + ", targetId=" + targetId, cause);
	}
}
