package com.pawmento.member.application.port.in;

// 관리자 전체 회원 목록 (#748-R4, #959). beforeMemberId보다 작은 id부터 size명을 최근 가입 순으로 읽는다.
// beforeMemberId가 없으면 첫 페이지다. 형식 검증은 관리자 컨트롤러가 먼저 하므로, 범위를 벗어나면 부르는 쪽 실수로 본다
public record ListMembersForAdminQuery(Long beforeMemberId, int size) {

	public static final int MAX_SIZE = 50;

	public ListMembersForAdminQuery {
		if (size < 1 || size > MAX_SIZE || (beforeMemberId != null && beforeMemberId < 1)) {
			throw new IllegalArgumentException("목록 크기는 1~50, 커서는 양수 회원 ID여야 합니다.");
		}
	}
}
