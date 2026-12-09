package com.pawmento.notice.application.port.in;

public interface ListAdminNoticesUseCase {
	NoticePage list(Long adminId, int page);
}
