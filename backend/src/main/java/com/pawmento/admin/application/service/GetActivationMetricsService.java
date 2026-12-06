package com.pawmento.admin.application.service;

import com.pawmento.admin.application.exception.InvalidMetricsPeriodException;
import com.pawmento.admin.application.port.in.ActivationMetricsResult;
import com.pawmento.admin.application.port.in.GetActivationMetricsQuery;
import com.pawmento.admin.application.port.in.GetActivationMetricsUseCase;
import com.pawmento.admin.application.port.out.CheckAdminAccessPort;
import com.pawmento.admin.application.port.out.LoadRecordSourcePort;
import com.pawmento.admin.application.port.out.LoadSignupCompletionsPort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetActivationMetricsService implements GetActivationMetricsUseCase {
  static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
  static final long MAX_DAYS = 366;
  // 작성자 목록을 이 크기로 나눠 기록 도메인에 묻는다 (#802에서 합의)
  static final int CHUNK = 1_000;

  private final CheckAdminAccessPort access;
  private final List<LoadRecordSourcePort> recordSources;
  private final LoadSignupCompletionsPort signupCompletions;

  // 권한 확인부터 가입·후보·최초 시각 조회까지 한 스냅샷에서 읽는다. READ COMMITTED에서는 조회 사이에 커밋된
  // 하드 삭제가 일부 조회에만 보여, 삭제 전과 후 어느 쪽과도 다른 수가 나올 수 있다 (#751-R2).
  // 기록·회원 도메인의 조회 서비스는 기본 전파라 이 트랜잭션에 참여한다
  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public ActivationMetricsResult get(GetActivationMetricsQuery query) {
    access.requireAdmin(query.memberId());
    LocalDate from = query.from(), to = query.to();
    if (from == null || to == null || from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS)
      throw new InvalidMetricsPeriodException();
    // 시작일 자정부터 종료일 다음 날 자정 전까지 (#751-R3)
    Instant start = from.atStartOfDay(SEOUL).toInstant();
    Instant end = to.plusDays(1).atStartOfDay(SEOUL).toInstant();

    Map<LocalDate, Long> signups = byDate(signupCompletions.completedBetween(start, end));
    Map<LocalDate, Long> firstRecords = firstRecordsByDate(start, end);
    List<ActivationMetricsResult.Day> days = new ArrayList<>();
    for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1))
      days.add(new ActivationMetricsResult.Day(date, signups.getOrDefault(date, 0L), firstRecords.getOrDefault(date, 0L)));
    return new ActivationMetricsResult(days);
  }

  // 가입 완료 시각을 한국 시간 완료일로 묶는다. 완료 판정과 회원당 한 번은 member가 지킨다 (#751-R1)
  private static Map<LocalDate, Long> byDate(List<Instant> times) {
    var counts = new HashMap<LocalDate, Long>();
    for (Instant at : times) counts.merge(at.atZone(SEOUL).toLocalDate(), 1L, Long::sum);
    return counts;
  }

  // 기간에 기록을 저장한 작성자를 모으고, 두 도메인의 기간 이전 기록까지 포함한 최초 시각을 비교한다 (#751-R2)
  private Map<LocalDate, Long> firstRecordsByDate(Instant start, Instant end) {
    var candidates = new TreeSet<Long>();
    for (var source : recordSources) candidates.addAll(source.authorsSavedBetween(start, end));
    var ids = List.copyOf(candidates);
    var counts = new HashMap<LocalDate, Long>();
    for (int i = 0; i < ids.size(); i += CHUNK) {
      var chunk = ids.subList(i, Math.min(i + CHUNK, ids.size()));
      var earliest = new HashMap<Long, Instant>();
      for (var source : recordSources)
        source.firstSavedAt(chunk).forEach((id, at) -> earliest.merge(id, at, (a, b) -> a.isBefore(b) ? a : b));
      for (Instant first : earliest.values())
        if (!first.isBefore(start) && first.isBefore(end))
          counts.merge(first.atZone(SEOUL).toLocalDate(), 1L, Long::sum);
    }
    return counts;
  }
}
