package com.pawmento.member.adapter.in.web;

import java.time.Instant;

// withdrawnAt·restoreDeadline은 복구 창이 보여 줄 탈퇴 시각과 복구 마감이다 (#904)
record WithdrawalPendingResponse(String code, String message, String restoreKey, Instant withdrawnAt,
		Instant restoreDeadline) { }
