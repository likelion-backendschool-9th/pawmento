package com.pawmento.member.adapter.in.web;

// 탈퇴 대기 회원의 로그인 응답(409) 본문. 공통 오류 본문(code, message)에 복구 요청에 실을 공개 키를 더한다 (#155-S8·S9, #701-S7)
record WithdrawalPendingResponse(String code, String message, String restoreKey) {
}
