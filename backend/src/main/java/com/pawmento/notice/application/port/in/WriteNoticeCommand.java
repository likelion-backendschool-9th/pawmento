package com.pawmento.notice.application.port.in;

public record WriteNoticeCommand(Long adminId, String title, String body) {
}
