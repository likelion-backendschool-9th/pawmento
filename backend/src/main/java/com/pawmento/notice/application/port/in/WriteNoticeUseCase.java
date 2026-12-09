package com.pawmento.notice.application.port.in;

public interface WriteNoticeUseCase {
	NoticeResult write(WriteNoticeCommand command);
}
