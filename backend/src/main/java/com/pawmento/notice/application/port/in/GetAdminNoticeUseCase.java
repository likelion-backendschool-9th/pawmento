package com.pawmento.notice.application.port.in;

// 409 뒤 최신 불러오기에서 공지 ID로 지금 상태를 읽는다 (#1065-R3)
public interface GetAdminNoticeUseCase {
	NoticeResult get(Long adminId, Long noticeId);
}
