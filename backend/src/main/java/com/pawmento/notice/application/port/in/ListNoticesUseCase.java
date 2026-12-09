package com.pawmento.notice.application.port.in;

public interface ListNoticesUseCase {
	// cursor가 null이면 첫 묶음이다
	NoticeSlice list(NoticeCursor cursor);
}
