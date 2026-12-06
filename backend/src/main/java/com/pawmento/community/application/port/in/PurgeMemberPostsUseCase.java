package com.pawmento.community.application.port.in;

// 회원 하드 삭제(#155-R6, #511)가 부른다. 권한을 확인하지 않으므로 하드 삭제 트랜잭션 안에서만 부를 수 있다.
// 글은 반려동물에 딸리지 않아 작성자 기준만 있다
public interface PurgeMemberPostsUseCase {

	// 그 회원의 글과 첨부 연결, 그 회원이 쓴 댓글과 그 회원의 글에 달린 댓글을 지운다 (#155-S34)
	void deleteWrittenBy(Long memberId);

}
