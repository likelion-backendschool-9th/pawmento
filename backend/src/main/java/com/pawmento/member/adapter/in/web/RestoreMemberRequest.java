package com.pawmento.member.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 복구 요청 본문. 복구 안내(409)에서 받은 restoreKey를 그대로 보낸다 (#701-S7)
record RestoreMemberRequest(
		@NotBlank(message = "복구 안내를 다시 받아 주세요.") @Size(max = 64, message = "복구 안내를 다시 받아 주세요.") String restoreKey) {
}
