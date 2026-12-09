package com.pawmento.notice.application.port.out;

// 쿠키의 역할과 별개로 요청마다 DB의 지금 역할이 ADMIN인지 본다 (#1065-R5)
public interface CheckNoticeAdminAccessPort {
	void requireAdmin(Long memberId);
}
