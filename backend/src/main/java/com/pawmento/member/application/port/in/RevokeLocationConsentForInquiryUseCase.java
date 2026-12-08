package com.pawmento.member.application.port.in;

// 문의하기로 받은 위치정보 동의 철회를 관리자가 처리한다 (#956-R6).
// 이메일이 아니라 회원 ID와 접수 때 세대로 철회하고, 같은 요청 ID의 재시도에는 최초 결과를 돌려준다.
// 전체 철회는 회원 위치 게이트를 잡으므로 트랜잭션 밖에서 부른다
public interface RevokeLocationConsentForInquiryUseCase {

	InquiryLocationRevocationResult revoke(RevokeLocationConsentForInquiryCommand command);
}
