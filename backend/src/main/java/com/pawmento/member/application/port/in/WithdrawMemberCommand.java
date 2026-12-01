package com.pawmento.member.application.port.in;

// password는 비밀번호가 있는 회원, email은 소셜로만 가입한 회원의 본인 확인 값이다 (#155-S27)
public record WithdrawMemberCommand(Long memberId, String password, String email) {
}