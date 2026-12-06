package com.pawmento.admin.application.port.in;

import java.time.LocalDate;

// 관리자 가입·첫 기록 일별 집계 조회. from·to는 한국 시간 날짜이고 두 날짜를 포함한다 (#751-R3)
public record GetActivationMetricsQuery(Long memberId, LocalDate from, LocalDate to) {}
