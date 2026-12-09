package com.pawmento.notice.application.port.in;

public record DeleteNoticeCommand(Long adminId, Long noticeId, long version) {
}
