package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.UUID;

// 문의 철회와 운영자 메일 동의 철회의 요청 ID별 결과 기록. revocationId는 전체 철회 작업에 연결했을 때만 있다.
// processedBy·processedAt은 그 요청 ID를 처음 판정한 관리자와 시각이다.
// 탈퇴 대기 중이라 받아들이지 않은 판정도 MEMBER_NOT_FOUND로 남겨, 복구한 뒤 다시 불러도 같은 결과가 나오게 한다
public record LocationRevocationRequest(UUID requestId, Long memberId, Outcome outcome, Long revocationId,
		Long processedBy, Instant processedAt, Source source) {

	public enum Source {
		INQUIRY,
		OPERATOR_MAIL
	}

	public enum Outcome {
		ACCEPTED,
		MEMBER_NOT_FOUND
	}
}
