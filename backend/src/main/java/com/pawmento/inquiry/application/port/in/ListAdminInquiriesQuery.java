package com.pawmento.inquiry.application.port.in;

// status가 null이면 전체다 (#956-R3)
public record ListAdminInquiriesQuery(Long adminId, String status, int page) {
}
