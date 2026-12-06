package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.adapter.in.web.exception.InvalidMetricsRequestException;
import com.pawmento.admin.application.port.in.GetActivationMetricsQuery;
import com.pawmento.admin.application.port.in.GetActivationMetricsUseCase;
import com.pawmento.global.security.LoginMember;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/metrics")
@RequiredArgsConstructor
class AdminMetricsController {
  // 네 자리 연도만 받는다. LocalDate.parse만 쓰면 +999999999-12-31 같은 확장 연도도 받아 기간 계산에서 날짜 범위를 넘는다
  private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

  private final GetActivationMetricsUseCase activation;

  // 가입·첫 기록 일별 집계 (#751). 관리자 권한은 서비스가 요청마다 현재 역할로 확인한다
  @GetMapping("/activation")
  List<ActivationMetricsResponse> activation(@LoginMember Long member, HttpServletRequest request) {
    return ActivationMetricsResponse.from(
        activation.get(new GetActivationMetricsQuery(member, date(request, "from"), date(request, "to"))));
  }

  // 빠졌거나 두 번 왔거나 yyyy-MM-dd가 아니면 400이다. 일반 회원은 이보다 먼저 보안 설정의 /admin/** 역할 검사가 403으로 막는다
  private static LocalDate date(HttpServletRequest request, String name) {
    String[] values = request.getParameterValues(name);
    if (values == null || values.length != 1 || !DATE.matcher(values[0]).matches())
      throw new InvalidMetricsRequestException();
    try {
      return LocalDate.parse(values[0]);
    } catch (DateTimeParseException e) {
      throw new InvalidMetricsRequestException();
    }
  }
}
