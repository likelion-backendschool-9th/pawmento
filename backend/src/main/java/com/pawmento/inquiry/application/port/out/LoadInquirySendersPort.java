package com.pawmento.inquiry.application.port.out;

import java.util.Collection;
import java.util.Map;

// 보낸 회원의 닉네임·태그. 탈퇴 처리 중이거나 없는 회원은 WITHDRAWN이다 (#956-R3)
public interface LoadInquirySendersPort {
	Map<Long, Sender> load(Collection<Long> memberIds);

	record Sender(String nickname, String tag, boolean withdrawn) {
		public static final Sender WITHDRAWN = new Sender(null, null, true);
	}
}
