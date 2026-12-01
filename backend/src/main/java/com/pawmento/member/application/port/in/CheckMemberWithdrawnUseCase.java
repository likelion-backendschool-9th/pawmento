package com.pawmento.member.application.port.in;

// 다른 도메인이 회원을 무언가에 더하기(가족 가입 등) 전에 부른다.
// 회원 행을 공유 잠금으로 읽어, 부른 트랜잭션이 끝날 때까지 탈퇴가 끼어들지 못하게 하고 이미 탈퇴했는지 알려 준다 (#155-S21)
public interface CheckMemberWithdrawnUseCase {
	boolean lockAndCheckWithdrawn(Long memberId);
}