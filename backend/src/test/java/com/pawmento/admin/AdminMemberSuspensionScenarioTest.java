package com.pawmento.admin;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.member.application.port.in.CheckMemberSuspensionUseCase;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MemberSuspensionPort;
import com.pawmento.member.domain.MemberSuspension;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 관리자 회원 기간 정지 API (docs/admin/member-sanction.md #1017 1단계). 정지 스위치를 켠 설정으로 돈다.
// 꺼진 설정은 AdminMemberSuspensionDisabledTest가 본다. 쓰기 제한(S2·S3)은 2단계에서 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "pawmento.member.suspension.enabled=true")
@MockitoSpyBean(types = {MemberSuspensionPort.class, LoadMemberPort.class})
class AdminMemberSuspensionScenarioTest {
  static final String SUSPEND = "/api/v1/admin/members/suspensions";
  static final String LIFT = SUSPEND + "/lift";
  static final String HISTORY = SUSPEND + "/history";
  static final String NOTICE = SUSPEND + "/notice";
  static final String ISO_UTC = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired JavaMailSender mailSender;
  @Autowired TestClock clock;
  @Autowired CheckMemberSuspensionUseCase check;
  @Autowired HardDeleteWithdrawnMembersUseCase hardDelete;
  @Autowired MemberSuspensionPort suspensionPort;
  @Autowired LoadMemberPort loadMemberPort;
  @Autowired PlatformTransactionManager transactionManager;

  // 보낸 정지 안내 메일. 메일 서버는 부르지 않는다
  final List<SimpleMailMessage> sent = new CopyOnWriteArrayList<>();

  @AfterEach
  void resetClock() {
    clock.reset();
  }

  @BeforeEach
  void captureMail() {
    doAnswer(invocation -> {
      sent.add(invocation.getArgument(0));
      return null;
    }).when(mailSender).send(any(SimpleMailMessage.class));
  }

  @Test
  @DisplayName("#1017-S1 관리자가 7일과 사유로 정지하면 201이고 사유는 앞뒤 공백을 빼 저장한다. 다시 정지하면 409, 관리자 계정은 409다")
  void suspend() throws Exception {
    long x = admin();
    long a = member();

    var created = call(SUSPEND, x, body(a, 7, "  광고 글 반복 게시  "), 201);
    assertThat(created).containsOnlyKeys("suspensionId", "startsAt", "endsAt", "reason", "suspendedBy",
            "noticeSentAt", "mailSent")
        .containsEntry("reason", "광고 글 반복 게시").containsEntry("suspendedBy", String.valueOf(x))
        .containsEntry("mailSent", true);
    assertThat((String) created.get("suspensionId")).matches("[1-9][0-9]*");
    Instant startsAt = Instant.parse((String) created.get("startsAt"));
    assertThat((String) created.get("startsAt")).matches(ISO_UTC);
    assertThat(Instant.parse((String) created.get("endsAt"))).isEqualTo(startsAt.plus(Duration.ofDays(7)));

    var again = call(SUSPEND, x, body(a, 3, "다른 탭"), 409);
    assertThat(again).containsEntry("code", "CONFLICT")
        .containsEntry("message", "이미 정지된 회원이에요. 해제한 뒤 다시 정지해 주세요.");
    assertThat(jdbc.queryForObject("select count(*) from member_suspension where member_id=?", Long.class, a))
        .isEqualTo(1);

    long y = admin();
    for (long target : new long[] {y, x})
      assertThat(call(SUSPEND, x, body(target, 7, "사유"), 409)).as("target=%d", target)
          .containsEntry("message", "관리자 계정은 정지할 수 없어요.");
  }

  @Test
  @DisplayName("#1017-S1 같은 회원에 두 정지 요청을 동시에 보내면 하나는 201, 하나는 409이고 정지는 하나다")
  void concurrentSuspend() throws Exception {
    long x = admin();
    long a = member();
    var barrier = new CyclicBarrier(2);
    List<CompletableFuture<Integer>> calls = new ArrayList<>();
    for (int i = 0; i < 2; i++)
      calls.add(CompletableFuture.supplyAsync(() -> {
        try {
          barrier.await(5, TimeUnit.SECONDS);
          return perform(SUSPEND, x, body(a, 7, "동시 정지")).getStatus();
        } catch (Exception e) {
          throw new IllegalStateException(e);
        }
      }));
    List<Integer> statuses = calls.stream().map(CompletableFuture::join).sorted().toList();

    assertThat(statuses).containsExactly(201, 409);
    assertThat(jdbc.queryForObject("select count(*) from member_suspension where member_id=?", Long.class, a))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("#1017-S4 끝나는 시각이 지난 정지는 행을 바꾸지 않고 지금 정지가 아니다")
  void expires() throws Exception {
    long x = admin();
    long a = member();
    var created = call(SUSPEND, x, body(a, 7, "기간 끝"), 201);
    assertThat(check.findActive(a)).isPresent();

    clock.setInstant(Instant.parse((String) created.get("endsAt")).plusSeconds(1));

    assertThat(check.findActive(a)).isEmpty();
    var history = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 200);
    assertThat(history.get("active")).isNull();
    assertThat(JsonPath.<List<Object>>read(history, "$.items")).hasSize(1);
    assertThat(JsonPath.<Object>read(history, "$.items[0].liftedAt")).isNull();
    // 기간이 끝났으니 새로 정지할 수 있다
    call(SUSPEND, x, body(a, 3, "다시"), 201);
  }

  @Test
  @DisplayName("#1017-S5 지금 정지를 사유와 함께 해제하면 200이고 바로 지금 정지가 아니다. 같은 정지를 이어 해제하면 409다")
  void lift() throws Exception {
    long x = admin();
    long z = admin();
    long a = member();
    String id = (String) call(SUSPEND, x, body(a, 7, "광고"), 201).get("suspensionId");
    int mails = sent.size();
    String liftBody = "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\" 오신고 확인 \"}".formatted(a, id);

    var lifted = call(LIFT, x, liftBody, 200);
    assertThat(lifted).containsEntry("suspensionId", id).containsEntry("liftedBy", String.valueOf(x))
        .containsEntry("liftReason", "오신고 확인").containsEntry("reason", "광고");
    assertThat((String) lifted.get("liftedAt")).matches(ISO_UTC);
    assertThat(check.findActive(a)).isEmpty();
    assertThat(sent).as("해제할 때는 메일을 보내지 않는다").hasSize(mails);

    assertThat(call(LIFT, z, liftBody, 409))
        .containsEntry("code", "CONFLICT").containsEntry("message", "이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.");

    // 다른 회원의 정지 ID로 해제할 수 없다
    long b = member();
    String other = (String) call(SUSPEND, x, body(b, 7, "다른 회원"), 201).get("suspensionId");
    call(LIFT, x, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"잘못\"}".formatted(a, other), 409);
    assertThat(check.findActive(b)).isPresent();
  }

  @Test
  @DisplayName("#1017-S6 이력은 지금 정지와 최근 정지부터 주고, 이력이 없으면 빈 목록이다. 하드 삭제 때 정지 행을 지우고 그 뒤 404다")
  void history() throws Exception {
    long x = admin();
    long a = member();
    long b = member();
    String two = (String) call(SUSPEND, x, body(a, 3, "욕설"), 201).get("suspensionId");
    call(LIFT, x, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"오신고\"}".formatted(a, two), 200);
    var three = call(SUSPEND, x, body(a, 1, "도배"), 201);
    clock.setInstant(Instant.parse((String) three.get("endsAt")).plusSeconds(60));
    String five = (String) call(SUSPEND, x, body(a, 7, "광고 글 반복 게시"), 201).get("suspensionId");

    var history = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 200);
    assertThat(JsonPath.<String>read(history, "$.active.suspensionId")).isEqualTo(five);
    assertThat(JsonPath.<List<String>>read(history, "$.items[*].suspensionId"))
        .containsExactly(five, (String) three.get("suspensionId"), two);
    assertThat(JsonPath.<List<String>>read(history, "$.items[*].liftReason")).containsExactly(null, null, "오신고");
    assertThat(JsonPath.<Map<String, Object>>read(history, "$.items[0]")).containsOnlyKeys("suspensionId",
        "startsAt", "endsAt", "reason", "suspendedBy", "liftedAt", "liftedBy", "liftReason", "noticeAttemptedAt",
        "noticeSentAt", "noticeFailedAt");
    assertThat(JsonPath.<String>read(history, "$.items[0].noticeSentAt")).matches(ISO_UTC);

    var empty = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(b), 200);
    assertThat(empty.get("active")).isNull();
    assertThat(JsonPath.<List<Object>>read(empty, "$.items")).isEmpty();

    clock.reset();
    jdbc.update("update member set status='WITHDRAWN', withdrawn_at=?, auth_version=auth_version+1 where id=?",
        Timestamp.from(Instant.now().minus(Duration.ofDays(31))), a);
    hardDelete.deleteExpired();
    assertThat(jdbc.queryForObject("select count(*) from member_suspension where member_id=?", Long.class, a))
        .isZero();
    assertThat(call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 404)).containsEntry("code", "NOT_FOUND");
  }

  @Test
  @DisplayName("#1017-S7 네 API는 비로그인 401, 일반 회원 403, 역할을 회수한 관리자 403이고 입력 오류는 400, JSON이 아니면 415, 없는 회원은 404다")
  void accessAndValidation() throws Exception {
    long admin = admin();
    long user = member();
    String id = (String) call(SUSPEND, admin, body(user, 7, "권한 확인"), 201).get("suspensionId");
    Map<String, String> requests = Map.of(
        SUSPEND, body(user, 7, "사유"),
        LIFT, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"해제\"}".formatted(user, id),
        HISTORY, "{\"memberId\":\"%d\"}".formatted(user),
        NOTICE, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(user, id));

    for (var request : requests.entrySet()) {
      assertThat(mvc.perform(post(request.getKey()).contentType(MediaType.APPLICATION_JSON).content(request.getValue()))
          .andReturn().getResponse().getStatus()).as(request.getKey()).isEqualTo(401);
      assertThat(mvc.perform(post(request.getKey()).with(as(user, "USER")).contentType(MediaType.APPLICATION_JSON)
          .content(request.getValue())).andReturn().getResponse().getStatus()).as(request.getKey()).isEqualTo(403);
      assertThat(mvc.perform(post(request.getKey()).with(as(admin, "ADMIN")).contentType(MediaType.TEXT_PLAIN)
          .content(request.getValue())).andReturn().getResponse().getStatus()).as(request.getKey()).isEqualTo(415);
    }
    long revoked = admin();
    jdbc.update("update member set role='USER' where id=?", revoked);
    for (var request : requests.entrySet())
      assertThat(perform(request.getKey(), revoked, request.getValue()).getStatus()).as(request.getKey())
          .isEqualTo(403);

    String longReason = "가".repeat(501);
    for (String bad : new String[] {
        "{\"memberId\":%d,\"days\":7,\"reason\":\"사유\"}".formatted(user),
        "{\"memberId\":\"0%d\",\"days\":7,\"reason\":\"사유\"}".formatted(user),
        "{\"memberId\":\"9223372036854775808\",\"days\":7,\"reason\":\"사유\"}",
        "{\"memberId\":\"%d\",\"days\":0,\"reason\":\"사유\"}".formatted(user),
        "{\"memberId\":\"%d\",\"days\":366,\"reason\":\"사유\"}".formatted(user),
        "{\"memberId\":\"%d\",\"days\":\"7\",\"reason\":\"사유\"}".formatted(user),
        "{\"memberId\":\"%d\",\"days\":7.5,\"reason\":\"사유\"}".formatted(user),
        "{\"memberId\":\"%d\",\"days\":7,\"reason\":\"\"}".formatted(user),
        "{\"memberId\":\"%d\",\"days\":7,\"reason\":\"   \"}".formatted(user),
        "{\"memberId\":\"%d\",\"days\":7,\"reason\":\"%s\"}".formatted(user, longReason),
        "{\"memberId\":\"%d\",\"days\":7}".formatted(user),
        "{\"memberId\":"})
      assertThat(call(SUSPEND, admin, bad, 400)).as("body=%s", bad).containsEntry("code", "VALIDATION");
    for (String bad : new String[] {
        "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(user, id),
        "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"  \"}".formatted(user, id),
        "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"%s\"}".formatted(user, id, longReason),
        "{\"memberId\":\"%d\",\"suspensionId\":%s,\"reason\":\"해제\"}".formatted(user, id)})
      assertThat(call(LIFT, admin, bad, 400)).as("body=%s", bad).containsEntry("code", "VALIDATION");
    assertThat(call(HISTORY, admin, "{}", 400)).containsEntry("code", "VALIDATION");
    assertThat(call(NOTICE, admin, "{\"memberId\":\"%d\"}".formatted(user), 400)).containsEntry("code", "VALIDATION");
    assertThat(call(NOTICE, admin,
        "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"resendInDoubt\":\"true\"}".formatted(user, id), 400))
        .containsEntry("code", "VALIDATION");

    // 사유는 앞뒤 공백을 뺀 길이로 센다
    long other = member();
    call(SUSPEND, admin, body(other, 365, " " + "가".repeat(500) + " "), 201);

    String missing = "9223372036854775807";
    for (String body : new String[] {
        "{\"memberId\":\"%s\",\"days\":7,\"reason\":\"사유\"}".formatted(missing)}) {
      assertThat(call(SUSPEND, admin, body, 404)).containsEntry("code", "NOT_FOUND");
    }
    call(LIFT, admin, "{\"memberId\":\"%s\",\"suspensionId\":\"%s\",\"reason\":\"해제\"}".formatted(missing, id), 404);
    call(HISTORY, admin, "{\"memberId\":\"%s\"}".formatted(missing), 404);
    call(NOTICE, admin, "{\"memberId\":\"%s\",\"suspensionId\":\"%s\"}".formatted(missing, id), 404);
  }

  @Test
  @DisplayName("#1017-S9 정지하면 가입 이메일로 사유·끝나는 시각·막히는 기능·문의 경로를 담은 메일이 한 통 가고, 회원 정보에 suspension이 생긴다")
  void noticeMailAndMemberInfo() throws Exception {
    long x = admin();
    String email = UUID.randomUUID() + "@suspension.test";
    long a = member(email);

    var created = call(SUSPEND, x, body(a, 7, "광고 글 반복 게시"), 201);
    assertThat(created).containsEntry("mailSent", true);
    assertThat((String) created.get("noticeSentAt")).matches(ISO_UTC);

    var mails = mailsTo(email);
    assertThat(mails).hasSize(1);
    String text = mails.get(0).getText();
    assertThat(text).contains("광고 글 반복 게시", "글·댓글 쓰기와 고치기, 좋아요, 신고", "문의하기", "pawmentoteam@gmail.com",
        "(한국 시간)");
    assertThat(created.toString()).doesNotContain(email);

    var me = me(a);
    assertThat(JsonPath.<String>read(me, "$.suspension.reason")).isEqualTo("광고 글 반복 게시");
    assertThat(JsonPath.<String>read(me, "$.suspension.endsAt")).isEqualTo(created.get("endsAt"));

    String id = (String) created.get("suspensionId");
    call(LIFT, x, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"해제\"}".formatted(a, id), 200);
    assertThat(JsonPath.<Object>read(me(a), "$.suspension")).isNull();
    assertThat(mailsTo(email)).as("해제 메일은 없다").hasSize(1);
  }

  @Test
  @DisplayName("#1017-S9 메일이 실패해도 정지는 201이고 mailSent는 false다. 다시 보내기는 한 통만 보내고 이어지는 다시 보내기와 해제한 정지는 409다")
  void resendAfterFailure() throws Exception {
    long x = admin();
    long z = admin();
    String email = UUID.randomUUID() + "@suspension.test";
    long a = member(email);
    failMail();

    var created = call(SUSPEND, x, body(a, 7, "광고"), 201);
    assertThat(created).containsEntry("mailSent", false);
    assertThat(created.get("noticeSentAt")).isNull();
    assertThat(check.findActive(a)).isPresent();
    String id = (String) created.get("suspensionId");
    var history = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 200);
    assertThat(JsonPath.<Object>read(history, "$.active.noticeSentAt")).isNull();
    assertThat(JsonPath.<String>read(history, "$.active.noticeFailedAt")).matches(ISO_UTC);
    assertThat(history.toString()).doesNotContain(email);

    // 메일 서버가 돌아왔다
    captureMail();
    String notice = "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(a, id);
    var resent = call(NOTICE, x, notice, 200);
    assertThat(resent).containsEntry("mailSent", true);
    assertThat((String) resent.get("noticeSentAt")).matches(ISO_UTC);
    assertThat(mailsTo(email)).hasSize(1);

    assertThat(call(NOTICE, z, notice, 409)).containsEntry("message", "이미 안내 메일을 보냈어요.");
    assertThat(mailsTo(email)).hasSize(1);

    call(LIFT, x, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"해제\"}".formatted(a, id), 200);
    assertThat(call(NOTICE, x, notice, 409)).containsEntry("message", "이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.");
  }

  @Test
  @DisplayName("#1017-S9 다시 보내기를 계속 실패하면 200 mailSent false이고, 두 관리자가 함께 눌러도 메일은 한 통이다")
  void resendFailureAndConcurrentResend() throws Exception {
    long x = admin();
    long z = admin();
    String email = UUID.randomUUID() + "@suspension.test";
    long a = member(email);
    failMail();
    String id = (String) call(SUSPEND, x, body(a, 7, "광고"), 201).get("suspensionId");
    String notice = "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(a, id);

    var again = call(NOTICE, x, notice, 200);
    assertThat(again).containsEntry("mailSent", false);
    assertThat(again.get("noticeSentAt")).isNull();

    captureMail();
    var barrier = new CyclicBarrier(2);
    List<CompletableFuture<Integer>> calls = new ArrayList<>();
    for (long admin : new long[] {x, z})
      calls.add(CompletableFuture.supplyAsync(() -> {
        try {
          barrier.await(5, TimeUnit.SECONDS);
          return perform(NOTICE, admin, notice).getStatus();
        } catch (Exception e) {
          throw new IllegalStateException(e);
        }
      }));
    assertThat(calls.stream().map(CompletableFuture::join).sorted().toList()).containsExactly(200, 409);
    assertThat(mailsTo(email)).hasSize(1);
  }

  @Test
  @DisplayName("#1017-S9 처음 메일이 메일 서버를 기다리는 동안 누른 다시 보내기는 기다렸다가, 처음 발송이 성공하면 409이고 실패하면 대신 보낸다")
  void resendWhileFirstNoticeInFlight() throws Exception {
    long x = admin();
    long z = admin();
    for (boolean firstSucceeds : new boolean[] {true, false}) {
      String email = UUID.randomUUID() + "@suspension.test";
      long c = member(email);
      var entered = new CountDownLatch(1);
      var release = new CountDownLatch(1);
      var calls = new AtomicInteger();
      doAnswer(invocation -> {
        if (calls.incrementAndGet() == 1) {
          entered.countDown();
          assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
          if (!firstSucceeds) throw new MailAuthenticationException("down");
        }
        sent.add(invocation.getArgument(0));
        return null;
      }).when(mailSender).send(any(SimpleMailMessage.class));

      var suspend = CompletableFuture.supplyAsync(() -> json(perform(SUSPEND, x, body(c, 7, "광고"))));
      assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
      // Z의 화면은 정지 이력을 읽어 '안내 메일 보내는 중'을 보인다. 정지는 메일보다 먼저 커밋됐다
      var history = call(HISTORY, z, "{\"memberId\":\"%d\"}".formatted(c), 200);
      String id = JsonPath.read(history, "$.active.suspensionId");
      assertThat(JsonPath.<Object>read(history, "$.active.noticeSentAt")).isNull();
      assertThat(JsonPath.<Object>read(history, "$.active.noticeFailedAt")).isNull();
      var resend = CompletableFuture.supplyAsync(
          () -> perform(NOTICE, z, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(c, id)));
      Thread.sleep(300);
      assertThat(resend).as("처음 발송이 끝날 때까지 기다린다").isNotDone();

      release.countDown();
      var first = suspend.get(10, TimeUnit.SECONDS);
      var second = resend.get(10, TimeUnit.SECONDS);
      if (firstSucceeds) {
        assertThat(first).containsEntry("mailSent", true);
        assertThat(second.getStatus()).isEqualTo(409);
        assertThat(JsonPath.<String>read(second.getContentAsString(UTF_8), "$.message"))
            .isEqualTo("이미 안내 메일을 보냈어요.");
      } else {
        assertThat(first).containsEntry("mailSent", false);
        assertThat(second.getStatus()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(second.getContentAsString(UTF_8), "$.mailSent")).isTrue();
      }
      assertThat(mailsTo(email)).as("firstSucceeds=%s", firstSucceeds).hasSize(1);
    }
  }

  @Test
  @DisplayName("#1017-S9 탈퇴 처리 중인 회원도 정지할 수 있고, 메일이 실패하면 다시 보내기로 가입 이메일에 보낸다")
  void withdrawingMember() throws Exception {
    long x = admin();
    String email = UUID.randomUUID() + "@suspension.test";
    long b = member(email);
    jdbc.update("update member set status='WITHDRAWN', withdrawn_at=?, auth_version=auth_version+1 where id=?",
        Timestamp.from(Instant.now().minus(Duration.ofDays(1))), b);
    failMail();
    String id = (String) call(SUSPEND, x, body(b, 7, "광고"), 201).get("suspensionId");

    captureMail();
    assertThat(call(NOTICE, x, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(b, id), 200))
        .containsEntry("mailSent", true);
    assertThat(mailsTo(email)).hasSize(1);
  }

  @Test
  @DisplayName("#1017-S5 정지 행 잠금을 기다리는 사이 정지가 끝나면 해제하지 않고 409다 (PR #1040 리뷰)")
  void liftWaitsPastEnd() throws Exception {
    long x = admin();
    long a = member();
    var created = call(SUSPEND, x, body(a, 1, "기간 끝"), 201);
    Instant endsAt = Instant.parse((String) created.get("endsAt"));
    // 잠금을 얻은 순간 시계가 끝나는 시각을 지난다
    inTransaction(() -> doAnswer(invocation -> {
      Object locked = invocation.callRealMethod();
      clock.setInstant(endsAt.plusSeconds(1));
      return locked;
    }).when(suspensionPort).lock(any()));

    assertThat(call(LIFT, x, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"reason\":\"해제\"}"
        .formatted(a, created.get("suspensionId")), 409))
        .containsEntry("message", "이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.");
    assertThat(jdbc.queryForObject("select lifted_at from member_suspension where id=?", Timestamp.class,
        Long.valueOf((String) created.get("suspensionId")))).isNull();
  }

  @Test
  @DisplayName("#1017-S1 회원 행 잠금을 기다리는 사이 앞 정지가 끝나면 새 정지는 잠금을 얻은 시각부터 시작한다 (PR #1040 리뷰)")
  void suspendWaitsPastPreviousEnd() throws Exception {
    long x = admin();
    long a = member();
    Instant previousEnd = Instant.parse((String) call(SUSPEND, x, body(a, 1, "앞 정지"), 201).get("endsAt"));
    Instant afterLock = previousEnd.plusSeconds(30);
    doAnswer(invocation -> {
      Object locked = invocation.callRealMethod();
      clock.setInstant(afterLock);
      return locked;
    }).when(loadMemberPort).loadForSuspension(any());

    var next = call(SUSPEND, x, body(a, 7, "새 정지"), 201);
    assertThat(Instant.parse((String) next.get("startsAt"))).isEqualTo(afterLock);
    assertThat(Instant.parse((String) next.get("endsAt"))).isEqualTo(afterLock.plus(Duration.ofDays(7)));
  }

  @Test
  @DisplayName("#1017-S9 메일을 보낸 뒤 결과 저장이 실패하면 결과를 모르는 상태로 남고, 다시 보내기는 409 SUSPENSION_NOTICE_IN_DOUBT다. resendInDoubt로 확인하면 보낸다 (PR #1040 리뷰)")
  void noticeResultLost() throws Exception {
    long x = admin();
    String email = UUID.randomUUID() + "@suspension.test";
    long a = member(email);
    // 메일 전송은 성공하고 그 뒤 발송 시각 저장만 한 번 실패한다
    var failOnce = new AtomicBoolean(true);
    inTransaction(() -> doAnswer(invocation -> {
      MemberSuspension update = invocation.getArgument(0);
      if (update.noticeSentAt() != null && failOnce.getAndSet(false))
        throw new IllegalStateException("저장 실패");
      return invocation.callRealMethod();
    }).when(suspensionPort).update(any()));

    var created = call(SUSPEND, x, body(a, 7, "광고"), 201);
    assertThat(created).containsEntry("mailSent", false);
    assertThat(check.findActive(a)).as("정지는 그대로다").isPresent();
    assertThat(mailsTo(email)).hasSize(1);
    var history = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 200);
    assertThat(JsonPath.<String>read(history, "$.active.noticeAttemptedAt")).matches(ISO_UTC);
    assertThat(JsonPath.<Object>read(history, "$.active.noticeSentAt")).isNull();
    assertThat(JsonPath.<Object>read(history, "$.active.noticeFailedAt")).isNull();

    String id = (String) created.get("suspensionId");
    String notice = "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(a, id);
    assertThat(call(NOTICE, x, notice, 409)).containsEntry("code", "SUSPENSION_NOTICE_IN_DOUBT")
        .containsEntry("message", "안내 메일이 갔는지 확인하지 못했어요. 회원이 이미 받았을 수 있어요. 그래도 보내려면 한 번 더 확인해 주세요.");
    assertThat(mailsTo(email)).as("확인 없이는 다시 보내지 않는다").hasSize(1);

    var resent = call(NOTICE, x,
        "{\"memberId\":\"%d\",\"suspensionId\":\"%s\",\"resendInDoubt\":true}".formatted(a, id), 200);
    assertThat(resent).containsEntry("mailSent", true);
    assertThat(mailsTo(email)).as("관리자가 확인한 뒤의 두 번째 메일").hasSize(2);
    assertThat(call(NOTICE, x, notice, 409)).containsEntry("message", "이미 안내 메일을 보냈어요.");
  }

  @Test
  @DisplayName("#1017-S9 정지를 커밋한 뒤 발송 시도 기록이 실패하면 메일을 보내지 않고 정지는 201 mailSent false다. 다시 보내기는 확인 없이 보낸다 (PR #1040 리뷰)")
  void noticeClaimLost() throws Exception {
    long x = admin();
    String email = UUID.randomUUID() + "@suspension.test";
    long a = member(email);
    // 정지 저장은 되고, 그 뒤 시도 시각 저장만 한 번 실패한다
    var failOnce = new AtomicBoolean(true);
    inTransaction(() -> doAnswer(invocation -> {
      MemberSuspension update = invocation.getArgument(0);
      if (update.noticeAttemptedAt() != null && update.noticeSentAt() == null && update.noticeFailedAt() == null
          && failOnce.getAndSet(false))
        throw new IllegalStateException("저장 실패");
      return invocation.callRealMethod();
    }).when(suspensionPort).update(any()));

    var created = call(SUSPEND, x, body(a, 7, "광고"), 201);
    assertThat(created).containsEntry("mailSent", false);
    assertThat(check.findActive(a)).as("정지는 그대로다").isPresent();
    assertThat(mailsTo(email)).as("시도를 남기지 못했으면 보내지 않는다").isEmpty();
    var history = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 200);
    assertThat(JsonPath.<Object>read(history, "$.active.noticeAttemptedAt")).isNull();
    assertThat(JsonPath.<Object>read(history, "$.active.noticeSentAt")).isNull();

    String id = (String) created.get("suspensionId");
    var resent = call(NOTICE, x, "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(a, id), 200);
    assertThat(resent).containsEntry("mailSent", true);
    assertThat(mailsTo(email)).hasSize(1);
  }

  @Test
  @DisplayName("#1017-S9 서버 시계가 어긋나 새 시도 시각이 이전 실패 시각보다 앞서도, 새 시도의 결과를 남기지 못했으면 결과를 모르는 상태다 (PR #1040 리뷰)")
  void previousFailureDoesNotDecideNewAttempt() throws Exception {
    long x = admin();
    String email = UUID.randomUUID() + "@suspension.test";
    long a = member(email);
    Instant failedAt = Instant.parse("2026-12-09T08:00:06Z");
    clock.setInstant(failedAt);
    failMail();
    var created = call(SUSPEND, x, body(a, 7, "광고"), 201);
    assertThat(created).containsEntry("mailSent", false);

    // 다시 보내기는 시계가 1초 늦은 서버가 받는다. 메일은 가고 발송 시각 저장만 실패한다
    clock.setInstant(failedAt.minusSeconds(1));
    captureMail();
    var failOnce = new AtomicBoolean(true);
    inTransaction(() -> doAnswer(invocation -> {
      MemberSuspension update = invocation.getArgument(0);
      if (update.noticeSentAt() != null && failOnce.getAndSet(false))
        throw new IllegalStateException("저장 실패");
      return invocation.callRealMethod();
    }).when(suspensionPort).update(any()));
    String notice = "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(a, created.get("suspensionId"));
    assertThat(call(NOTICE, x, notice, 409)).containsEntry("code", "SUSPENSION_NOTICE_IN_DOUBT");
    assertThat(mailsTo(email)).hasSize(1);

    var history = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 200);
    assertThat(Instant.parse(JsonPath.read(history, "$.active.noticeAttemptedAt"))).isEqualTo(failedAt.minusSeconds(1));
    assertThat(JsonPath.<Object>read(history, "$.active.noticeFailedAt")).as("이전 실패는 새 시도의 결과가 아니다").isNull();
    assertThat(call(NOTICE, x, notice, 409)).containsEntry("code", "SUSPENSION_NOTICE_IN_DOUBT");
    assertThat(mailsTo(email)).as("확인 없이는 다시 보내지 않는다").hasSize(1);
  }

  @Test
  @DisplayName("#1017-S9 메일 서버가 받았는지 모르는 오류면 결과를 모르는 상태이고, 연결하지 못했거나 거절 응답을 받았으면 보내지 못한 것이다 (PR #1040 리뷰)")
  void smtpOutcomeDecidesNoticeState() throws Exception {
    long x = admin();
    record Case(String name, MailSendException error, boolean confirmedFailure) {}
    var cases = List.of(
        new Case("응답을 읽다 끊김", new MailSendException(Map.of("mail",
            new MessagingException("Exception reading response", new SocketTimeoutException()))), false),
        new Case("거절 응답", new MailSendException(Map.of("mail",
            new SendFailedException("554 rejected"))), true),
        new Case("연결하지 못함", new MailSendException("Mail server connection failed", null, Map.of("mail",
            new MessagingException("Couldn't connect to host", new ConnectException("refused")))), true));
    for (var c : cases) {
      String email = UUID.randomUUID() + "@suspension.test";
      long a = member(email);
      doAnswer(invocation -> {
        throw c.error();
      }).when(mailSender).send(any(SimpleMailMessage.class));
      var created = call(SUSPEND, x, body(a, 7, "광고"), 201);
      assertThat(created).as(c.name()).containsEntry("mailSent", false);
      var history = call(HISTORY, x, "{\"memberId\":\"%d\"}".formatted(a), 200);
      assertThat(JsonPath.<String>read(history, "$.active.noticeAttemptedAt")).as(c.name()).matches(ISO_UTC);

      captureMail();
      String notice = "{\"memberId\":\"%d\",\"suspensionId\":\"%s\"}".formatted(a, created.get("suspensionId"));
      if (c.confirmedFailure()) {
        assertThat(JsonPath.<String>read(history, "$.active.noticeFailedAt")).as(c.name()).matches(ISO_UTC);
        assertThat(call(NOTICE, x, notice, 200)).as(c.name()).containsEntry("mailSent", true);
        assertThat(mailsTo(email)).as(c.name()).hasSize(1);
      } else {
        assertThat(JsonPath.<Object>read(history, "$.active.noticeFailedAt")).as(c.name()).isNull();
        assertThat(call(NOTICE, x, notice, 409)).as(c.name()).containsEntry("code", "SUSPENSION_NOTICE_IN_DOUBT");
        assertThat(mailsTo(email)).as(c.name()).isEmpty();
      }
    }
  }

  // 저장 어댑터는 트랜잭션 안에서만 불린다(MANDATORY). 스텁을 거는 호출도 그 검사를 지나도록 트랜잭션 안에서 건다
  void inTransaction(Runnable stub) {
    new TransactionTemplate(transactionManager).executeWithoutResult(status -> stub.run());
  }

  void failMail() {
    doAnswer(invocation -> {
      throw new MailAuthenticationException("down");
    }).when(mailSender).send(any(SimpleMailMessage.class));
  }

  List<SimpleMailMessage> mailsTo(String email) {
    return sent.stream().filter(mail -> List.of(mail.getTo()).contains(email)).toList();
  }

  Map<String, Object> me(long member) throws Exception {
    return JsonPath.read(mvc.perform(get("/api/v1/members/me").with(as(member, "USER"))).andReturn().getResponse()
        .getContentAsString(UTF_8), "$");
  }

  // 반복문에서 쓴다. 실패 메시지에 어떤 본문이었는지 남긴다
  Map<String, Object> call(String url, long admin, String body, int expectedStatus) throws Exception {
    var response = perform(url, admin, body);
    assertThat(response.getStatus()).as("url=%s body=%s response=%s", url, body, response.getContentAsString(UTF_8))
        .isEqualTo(expectedStatus);
    return json(response);
  }

  org.springframework.mock.web.MockHttpServletResponse perform(String url, long admin, String body) {
    try {
      return mvc.perform(post(url).with(as(admin, "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body))
          .andReturn().getResponse();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  static Map<String, Object> json(org.springframework.mock.web.MockHttpServletResponse response) {
    try {
      return JsonPath.read(response.getContentAsString(UTF_8), "$");
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  static String body(long member, int days, String reason) {
    return "{\"memberId\":\"%d\",\"days\":%d,\"reason\":\"%s\"}".formatted(member, days, reason);
  }

  static RequestPostProcessor as(long member, String role) {
    return jwt().jwt(j -> j.subject("" + member).claim("role", role))
        .authorities(new SimpleGrantedAuthority("ROLE_" + role));
  }

  long admin() {
    long id = member();
    jdbc.update("update member set role='ADMIN' where id=?", id);
    return id;
  }

  long member() {
    return member(UUID.randomUUID() + "@suspension.test");
  }

  long member(String email) {
    return members.signUp(tokens.command(email, "Password123!", "정지" + UUID.randomUUID().toString().substring(0, 6)))
        .id();
  }
}
