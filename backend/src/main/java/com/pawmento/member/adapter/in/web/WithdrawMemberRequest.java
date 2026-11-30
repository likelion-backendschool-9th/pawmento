package com.pawmento.member.adapter.in.web;

// 탈퇴 전 본인 확인. 비밀번호가 있는 회원은 password, 소셜로만 가입한 회원은 email을 보낸다 (#155-S27)
record WithdrawMemberRequest(String password, String email) {
}