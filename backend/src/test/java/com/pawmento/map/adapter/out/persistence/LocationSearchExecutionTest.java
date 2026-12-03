package com.pawmento.map.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.map.application.exception.*;
import com.pawmento.map.application.port.in.*;
import com.pawmento.map.application.port.in.SearchLocationsQuery.Kind;
import com.pawmento.map.application.port.out.LoadLocationSearchSettingsPort.Settings;
import com.pawmento.map.application.service.*;
import com.pawmento.map.domain.LocationSearchBudgetPolicy;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LocationSearchExecutionTest {
  @Autowired LocationSearchBudgetJpaAdapter budgets;
  @Autowired LocationSearchBudgetJpaRepository repository;
  @Autowired ApplicationContext context;
  @Autowired org.springframework.transaction.PlatformTransactionManager manager;
  private final AtomicInteger requests = new AtomicInteger();
  private final AtomicInteger status = new AtomicInteger(200);
  private final AtomicReference<String> path = new AtomicReference<>();
  private HttpServer server;
  private final HttpClient client = HttpClient.newHttpClient();
  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC);

  @BeforeEach void start() throws Exception {
    repository.deleteAllInBatch();
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      requests.incrementAndGet(); path.set(exchange.getRequestURI().getPath());
      exchange.sendResponseHeaders(status.get(), -1); exchange.close();
    });
    server.start();
  }
  @AfterEach void stop() { server.stop(0); }

  @Test
  @DisplayName("#585-S1 [외부] 입력·접근·설정 거부와 예산 소진은 DB를 변경하거나 외부 요청을 보내지 않는다")
  void rejectsBeforeSending() {
    var policy = new LocationSearchBudgetPolicy(1,1,1);
    var setting = new AtomicReference<>(new Settings(false, true, true, policy));
    var service = service(setting);
    for (Settings unavailable : Arrays.asList(null, new Settings(false,true,true,policy),
        new Settings(true,false,true,policy), new Settings(true,true,true,null))) {
      setting.set(unavailable);
      assertThatThrownBy(() -> service.search(query(1, Kind.ADDRESS))).isInstanceOf(LocationSearchUnavailableException.class);
    }
    assertThatThrownBy(() -> service.search(query(2,Kind.PLACE))).isInstanceOf(MapPinAccessDeniedException.class);
    assertThatThrownBy(() -> service.search(null)).isInstanceOf(InvalidLocationSearchRequestException.class);
    assertThat(requests).hasValue(0);
    assertThat(repository.count()).isZero();
    var failedManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
    when(failedManager.getTransaction(any())).thenThrow(new org.springframework.transaction.CannotCreateTransactionException(
        "test storage unavailable", new java.sql.SQLTransientConnectionException("test failure")));
    setting.set(new Settings(true,true,true,policy));
    var unavailableStore = new LocationSearchBudgetJpaAdapter(repository, failedManager);
    assertThatThrownBy(() -> service(setting, unavailableStore).search(query(1,Kind.PLACE)))
        .isInstanceOf(LocationSearchBudgetUnavailableException.class);
    assertThat(requests).hasValue(0);
    assertThat(repository.count()).isZero();
    // 예약 내용을 만든 뒤 커밋 경계에서 타임아웃이 발생해도 롤백·503·외부 전송 차단을 유지한다.
    var timeout = new org.springframework.transaction.TransactionTimedOutException("test reservation timeout");
    var timeoutManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
    when(timeoutManager.getTransaction(any())).thenAnswer(call -> manager.getTransaction(call.getArgument(0)));
    doAnswer(call -> {
      manager.rollback(call.getArgument(0));
      throw timeout;
    }).when(timeoutManager).commit(any());
    assertThatThrownBy(() -> service(setting, new LocationSearchBudgetJpaAdapter(repository, timeoutManager))
        .search(query(1,Kind.PLACE))).isInstanceOf(LocationSearchBudgetUnavailableException.class).hasCause(timeout);
    assertThat(requests).hasValue(0);
    assertThat(repository.count()).isZero();
    setting.set(new Settings(true,true,true,policy));
    service.search(query(1,Kind.ADDRESS));
    assertThatThrownBy(() -> service.search(query(1,Kind.PLACE))).isInstanceOf(LocationSearchLimitExceededException.class);
    assertThat(requests).hasValue(1);
    assertThat(repository.findAll()).hasSize(3).allSatisfy(row -> assertThat(row.usedCount).isEqualTo(1));
    assertThat(context.getBeansOfType(SearchLocationsService.class)).isEmpty();
    assertThat(context.getBeansOfType(CleanupLocationSearchBudgetsService.class)).isEmpty();
  }

  @Test
  @DisplayName("#585-S2 [외부] 빈 결과·공급자 실패에도 예약을 유지하고 트랜잭션 밖에서 해당 종류만 한 번 호출한다")
  void commitsBeforeSendingAndKeepsFailedAttempt() {
    var setting = new AtomicReference<>(new Settings(true,true,true,new LocationSearchBudgetPolicy(10,10,10)));
    var service = service(setting);
    for (Kind kind : Kind.values()) {
      var invalidSource = kind == Kind.ADDRESS ? SearchLocationsResult.Source.NAVER_LOCAL : SearchLocationsResult.Source.NAVER_MAPS;
      assertThatThrownBy(() -> new SearchLocationsResult(kind, invalidSource, List.of()))
          .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid search result");
      var result = service.search(query(1,kind));
      assertThat(result.kind()).isEqualTo(kind);
      assertThat(result.items()).isEmpty();
      assertThat(path.get()).isEqualTo("/" + kind.name());
    }
    status.set(503);
    assertThatThrownBy(() -> service.search(query(1,Kind.PLACE))).isInstanceOf(LocationSearchUnavailableException.class);
    assertThat(requests).hasValue(3);
    assertThat(repository.findAll()).hasSize(3).allSatisfy(row -> assertThat(row.usedCount).isEqualTo(3));
  }

  private SearchLocationsService service(AtomicReference<Settings> settings) {
    return service(settings, budgets);
  }
  private SearchLocationsService service(AtomicReference<Settings> settings,
      com.pawmento.map.application.port.out.ReserveLocationSearchBudgetPort reservation) {
    return new SearchLocationsService(new PrepareLocationSearchService((member, pet) -> {
      if (member != 1) throw new MapPinAccessDeniedException();
    }), settings::get, reservation, text -> send(Kind.ADDRESS), text -> send(Kind.PLACE), CLOCK);
  }

  private SearchLocationsResult send(Kind kind) {
    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    // 별도 조회에서도 예약이 보여야 한다. 외부 전송 전에 커밋됐다는 관측이다.
    assertThat(repository.findAll()).hasSize(3).allSatisfy(row -> assertThat(row.usedCount).isPositive());
    try {
      URI uri = new URI("http", null, server.getAddress().getAddress().getHostAddress(),
          server.getAddress().getPort(), "/" + kind.name(), null, null);
      var response = client.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.discarding());
      if (response.statusCode() != 200) throw new LocationSearchUnavailableException();
      return new SearchLocationsResult(kind, kind == Kind.ADDRESS ? SearchLocationsResult.Source.NAVER_MAPS
          : SearchLocationsResult.Source.NAVER_LOCAL, List.of());
    } catch (java.io.IOException e) {
      throw new AssertionError(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); throw new AssertionError(e);
    } catch (URISyntaxException e) { throw new AssertionError(e); }
  }
  private SearchLocationsQuery query(long member, Kind kind) {
    return new SearchLocationsQuery(member, 1L, kind, "서울숲");
  }
}
