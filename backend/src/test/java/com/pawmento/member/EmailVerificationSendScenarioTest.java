package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.mockito.AdditionalAnswers.answerVoid;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMailMessage;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.application.service.VerificationCodes;
import com.pawmento.member.domain.VerificationPurpose;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

// 시나리오는 docs/member/email-verification.md #279-S1~S4. SMTP 어댑터가 만든 메일을 모의 발송기에서 읽는다.
// 서비스는 트랜잭션 없이 문장마다 저장하므로 테스트에도 트랜잭션을 두지 않고, 끝나면 테스트 이메일을 지운다
@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.mail.from=team@pawmento.dev")
@AutoConfigureMockMvc
class EmailVerificationSendScenarioTest {

	private static final Pattern MAIL_CODE = Pattern.compile("(?m)^인증번호: ([0-9]{6})$");
	private static final DateTimeFormatter SEOUL_TIME = DateTimeFormatter.ofPattern("HH:mm")
			.withZone(ZoneId.of("Asia/Seoul"));

	private final String email = "send-" + UUID.randomUUID() + "@test.com";

	private final Map<String, List<MimeMessage>> sentMail = new HashMap<>();
	private boolean mailFails;
	private MimeMessage failedMail;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SendVerificationMailPort verificationMail;

	@Autowired
	private VerificationCodes verificationCodes;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private JavaMailSender mailSender;

	@Autowired
	private BackgroundTaskPort backgroundTasks;

	@BeforeEach
	void captureMail() {
		// 응답을 받으면 백그라운드 작업까지 끝나 있어 DB와 메일함을 바로 볼 수 있다.
		// 실제 실행기의 비동기 동작은 VirtualBackgroundTaskAdapterTest에서 확인한다.
		doAnswer(answerVoid(Runnable::run)).when(backgroundTasks).run(any());

		Session session = Session.getInstance(new Properties());
		doAnswer(call -> {
			SimpleMailMessage mail = call.getArgument(0);
			MimeMessage mime = new MimeMessage(session);
			mail.copyTo(new MimeMailMessage(mime));
			if (mailFails) {
				failedMail = mime;
				IllegalStateException failure = new IllegalStateException("메일 서버 응답 없음");
				throw new MailSendException("메일 발송 실패", failure, Map.of(mail, failure));
			}
			for (String recipient : mail.getTo()) {
				sentMail.computeIfAbsent(recipient, ignored -> new ArrayList<>()).add(mime);
			}
			return null;
		}).when(mailSender).send(any(SimpleMailMessage.class));
	}

	private List<MimeMessage> mailTo(String recipient) {
		return sentMail.getOrDefault(recipient, List.of());
	}

	private static String codeFrom(String text) {
		var code = MAIL_CODE.matcher(text);
		assertThat(code.find()).as("메일 본문의 6자리 인증번호").isTrue();
		return code.group(1);
	}

	@AfterEach
	void cleanUp() {
		jdbcTemplate.update("delete from email_verification where email = ?", email);
		jdbcTemplate.update("delete from member where email = ?", email);
	}

	private ResultActions send(String email, String purpose) throws Exception {
		String jsonPurpose = purpose == null ? "null" : "\"" + purpose + "\"";
		String body = "{\"email\":\"" + email + "\",\"purpose\":" + jsonPurpose + "}";
		return mockMvc.perform(post("/api/v1/auth/email-verifications").contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private String storedHash() {
		return jdbcTemplate.queryForObject("select code_hash from email_verification where email = ?", String.class,
				email);
	}

	@Test
	@DisplayName("#279-S1 로그인 없이 보내면 202와 만료·다시 받기 시각을 받고, 6자리 번호는 메일로만 가며 DB에는 해시만 남는다")
	void sendsCode() throws Exception {
		String response = send(email.toUpperCase(), "SIGNUP")
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.expiresAt").exists())
			.andExpect(jsonPath("$.retryAfter").exists())
			.andExpect(jsonPath("$.expiresInSeconds").value(allOf(greaterThanOrEqualTo(290), lessThanOrEqualTo(300))))
			.andExpect(jsonPath("$.retryAfterSeconds").value(allOf(greaterThanOrEqualTo(50), lessThanOrEqualTo(60))))
			.andExpect(jsonPath("$.code").doesNotExist())
			.andReturn().getResponse().getContentAsString();

		String expiresAtValue = JsonPath.read(response, "$.expiresAt");
		Instant expiresAt = Instant.parse(expiresAtValue);
		List<MimeMessage> mails = mailTo(email);
		assertThat(mails).hasSize(1);
		MimeMessage signup = mails.getFirst();
		assertThat(signup.getFrom()).containsExactly(new InternetAddress("team@pawmento.dev"));
		assertThat(signup.getRecipients(Message.RecipientType.TO)).containsExactly(new InternetAddress(email));
		assertThat(signup.getSubject()).as("용도=%s", VerificationPurpose.SIGNUP).isEqualTo("[PawMento] 회원가입 인증번호");
		String text = (String) signup.getContent();
		String code = codeFrom(text);
		assertThat(code).matches("[0-9]{6}");
		assertThat(text).contains("인증번호: " + code).contains(SEOUL_TIME.format(expiresAt) + "까지");
		assertThat(storedHash()).hasSize(64).isNotEqualTo(code).isEqualTo(verificationCodes.hash(code));

		// 비밀번호 찾기 메일도 같은 어댑터에서 제목을 만든다.
		MailRequestOrigin origin = new MailRequestOrigin(expiresAt.minusSeconds(300), "");
		verificationMail.send(email, VerificationPurpose.PASSWORD_RESET, "111111", expiresAt, origin);
		assertThat(mails).hasSize(2);
		assertThat(mails.get(1).getSubject()).as("용도=%s", VerificationPurpose.PASSWORD_RESET)
				.isEqualTo("[PawMento] 비밀번호 재설정 인증번호");
	}

	@Test
	@DisplayName("#279-S2 이미 가입된 이메일이면 409이고 메일이 가지 않는다")
	void registeredEmailIsRejected() throws Exception {
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"nickname\":\"보호자\",\"verificationToken\":\""
					+ signUpTokens.issue(email) + "\"}"))
			.andExpect(status().isCreated());

		send(email, "SIGNUP")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value("이미 가입된 이메일입니다."));
		assertThat(mailTo(email)).isEmpty();
	}

	@Test
	@DisplayName("#279-S3 60초 안에 다시 요청하면 409이고, 60초가 지나면 새 번호가 가며 저장된 해시가 바뀐다")
	void resendAfterInterval() throws Exception {
		var codeNumbers = new ArrayDeque<>(List.of(123_456, 123_456, 654_321));
		doAnswer(call -> String.format(Locale.ROOT, "%06d", codeNumbers.remove())).when(verificationCodes).newCode();

		send(email, "SIGNUP").andExpect(status().isAccepted());
		String firstHash = storedHash();

		send(email, "SIGNUP")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value("잠시 후 다시 요청해 주세요."));
		assertThat(mailTo(email)).hasSize(1);
		assertThat(storedHash()).as("다시 받기 입력=%s", "60초 안").isEqualTo(firstHash);

		// 시계를 돌리는 대신 저장된 보낸 시각을 61초 앞으로 옮긴다
		jdbcTemplate.update("update email_verification set sent_at = sent_at - interval '61 seconds' where email = ?",
				email);
		send(email, "SIGNUP").andExpect(status().isAccepted());

		List<MimeMessage> mails = mailTo(email);
		assertThat(mails).hasSize(2);
		assertThat(codeFrom((String) mails.get(0).getContent())).isEqualTo("123456");
		String newCode = codeFrom((String) mails.get(1).getContent());
		assertThat(newCode).isEqualTo("654321");
		assertThat(storedHash()).as("다시 받기 입력=%s", "60초 경과")
				.isNotEqualTo(firstHash).isEqualTo(verificationCodes.hash(newCode));
		assertThat(codeNumbers.size()).isZero();
	}

	@Test
	@DisplayName("#279-S4 메일 서버가 응답하지 않으면 503이고, 번호를 쓸 수 없게 하고 바로 다시 요청할 수 있다 (고침 #280)")
	void mailFailureAllowsImmediateRetry() throws Exception {
		mailFails = true;
		send(email, "SIGNUP")
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("STORAGE_UNAVAILABLE"));
		// 줄은 남기고 번호만 쓸 수 없게 한다 (고침 #280: 지우면 하루 횟수도 사라짐)
		assertThat(jdbcTemplate.queryForObject("select failed_attempts from email_verification where email = ?",
				Integer.class, email)).isEqualTo(5);
		assertThat(sendCount()).isEqualTo(1);

		assertThat(failedMail).isNotNull();
		String failedCode = codeFrom((String) failedMail.getContent());
		assertThat(failedCode).matches("[0-9]{6}");
		mockMvc.perform(post("/api/v1/auth/email-verifications/confirm").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","purpose":"SIGNUP","code":"%s"}
						""".formatted(email, failedCode)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("인증번호가 맞지 않거나 만료됐어요."));

		mailFails = false;
		send(email, "SIGNUP").andExpect(status().isAccepted());
		assertThat(mailTo(email)).hasSize(1);
		assertThat(sendCount()).isEqualTo(2);
	}

	@Test
	@DisplayName("#280-R5 4번 보낸 뒤 5번째 메일이 실패해도 그날 횟수는 남아, 다음 요청은 하루 상한 409다")
	void mailFailureKeepsDailyCount() throws Exception {
		for (int i = 1; i <= 4; i++) {
			send(email, "SIGNUP").andExpect(status().isAccepted());
			jdbcTemplate.update("update email_verification set sent_at = sent_at - interval '61 seconds' where email = ?",
					email);
		}

		mailFails = true;
		send(email, "SIGNUP").andExpect(status().isServiceUnavailable());
		mailFails = false;

		send(email, "SIGNUP")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("인증번호는 하루 5번까지 받을 수 있어요. 내일 다시 요청해 주세요."));
		assertThat(mailTo(email)).hasSize(4);
	}

	@Test
	@DisplayName("#279-S1 이메일 형식이 틀리거나(도메인에 점이 없는 주소 포함) 화면이 보낼 수 없는 용도면 400이고 메일이 가지 않는다")
	void invalidRequestIsRejected() throws Exception {
		send("not-an-email", "SIGNUP")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		// 없어진 용도(SET_PASSWORD, #891)도 지원하지 않는 용도로 거절한다
		send(email, "SET_PASSWORD")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("지원하지 않는 인증 용도입니다."));
		for (String purpose : new String[] { "signup", "", null }) {
			assertThatCode(() -> send(email, purpose)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION")))
				.as("발송 용도=%s", purpose).doesNotThrowAnyException();
		}

		// 도메인에 점이 없는 주소는 메일을 받을 수 없어 가입·비밀번호 찾기·가입 요청 모두 400이다 (#1043, 12/9 QA)
		for (String malformed : new String[] { "ss@q", "qwie@qlkwjdo", "a@b.c" }) {
			for (String purpose : new String[] { "SIGNUP", "PASSWORD_RESET" }) {
				assertThatCode(() -> send(malformed, purpose)
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.message").value("이메일 주소를 확인해 주세요.")))
					.as("이메일=%s, 용도=%s", malformed, purpose).doesNotThrowAnyException();
			}
			mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
					.content("{\"email\":\"" + malformed + "\",\"password\":\"password123\",\"nickname\":\"보호자\",\"verificationToken\":\"token\"}"))
				.andExpect(status().isBadRequest())
				// 가짜 토큰도 400이라, 문구까지 봐야 이메일 형식 검사가 거절했는지 안다 (#1050 리뷰)
				.andExpect(jsonPath("$.message").value("이메일 주소를 확인해 주세요."));
			assertThat(rows(malformed)).as("이메일=%s", malformed).isZero();
			assertThat(mailTo(malformed)).as("이메일=%s", malformed).isEmpty();
		}
		// 국제화 최상위 도메인(.한국의 영문 표기와 그 대문자 표기)은 지금처럼 받는다 (#1050 리뷰).
		// 서버가 소문자로 맞춰 저장하므로 아이디를 달리해, 같은 주소의 다시 받기 제한에 걸리지 않게 한다
		for (String international : new String[] { "intl-1@example.xn--3e0b707e", "intl-2@example.XN--3E0B707E" }) {
			assertThatCode(() -> send(international, "SIGNUP").andExpect(status().isAccepted()))
				.as("이메일=%s", international).doesNotThrowAnyException();
		}
		// 결합 문자가 있는 유니코드 최상위 도메인(.भारत)도 받는다. 메일 서버에는 도메인만 영문 표기로 바꿔 넘긴다 (#1050 리뷰)
		send("intl-3@example.भारत", "SIGNUP").andExpect(status().isAccepted());
		List<MimeMessage> unicode = mailTo("intl-3@example.xn--h2brj9c");
		assertThat(unicode).hasSize(1);
		assertThat(unicode.getFirst().getRecipients(Message.RecipientType.TO))
			.containsExactly(new InternetAddress("intl-3@example.xn--h2brj9c"));
		// 안전한 영문 주소로 바꿀 수 없으면 메일 서버에 넘기지 않고 503이다. 원래 주소를 넘기면 메일 라이브러리가
		// 영문이 아닌 글자를 하위 8비트만 잘라 다른 주소로 보낼 수 있다(qa@視.example → qa@a.example) (#1050 리뷰).
		// ß는 자바 IDN이 ss로 바꿔 다른 도메인이 되고, 視(U+FA61)는 다른 글자로 바뀌며, 한글 아이디는 바꿀 방법이 없다
		for (String unsendable : new String[] { "intl-4@straße.example", "intl-5@\uFA61.example", "보호자@example.com" }) {
			assertThatCode(() -> send(unsendable, "SIGNUP").andExpect(status().isServiceUnavailable()))
				.as("이메일=%s", unsendable).doesNotThrowAnyException();
		}
		assertThat(sentMail.keySet()).noneMatch(recipient -> recipient.startsWith("intl-4@")
				|| recipient.startsWith("intl-5@") || recipient.endsWith("@example.com"));

		assertThat(rows(email)).isZero();
		assertThat(rows("not-an-email")).isZero();
		assertThat(mailTo(email)).isEmpty();
		assertThat(mailTo("not-an-email")).isEmpty();
	}


	@Test
	@DisplayName("#280-S1 같은 이메일로 하루 5번 보낸 뒤 6번째는 409 \"하루 5번\"이고 메일이 가지 않으며, 날짜가 바뀌면 다시 보낸다")
	void dailyLimit() throws Exception {
		for (int i = 1; i <= 5; i++) {
			send(email, "SIGNUP").andExpect(status().isAccepted());
			// 60초 간격 대신 저장된 보낸 시각을 61초 앞으로 옮긴다
			jdbcTemplate.update("update email_verification set sent_at = sent_at - interval '61 seconds' where email = ?",
					email);
		}
		assertThat(mailTo(email)).hasSize(5);
		String fifthHash = storedHash();

		send(email, "SIGNUP")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value("인증번호는 하루 5번까지 받을 수 있어요. 내일 다시 요청해 주세요."));
		assertThat(mailTo(email)).hasSize(5);
		assertThat(storedHash()).isEqualTo(fifthHash);
		assertThat(sendCount()).isEqualTo(5);

		// 날짜를 하루 앞으로 옮기면 그날 1번으로 다시 보낸다
		jdbcTemplate.update("update email_verification set send_date = send_date - 1 where email = ?", email);
		send(email, "SIGNUP").andExpect(status().isAccepted());
		assertThat(mailTo(email)).hasSize(6);
		assertThat(sendCount()).isEqualTo(1);
	}

	private Integer sendCount() {
		return jdbcTemplate.queryForObject("select send_count from email_verification where email = ?",
				Integer.class, email);
	}

	private static final String MAC_CHROME = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
			+ "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

	private ResultActions sendPasswordReset(String email) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/email-verifications").contentType(MediaType.APPLICATION_JSON)
				.header("User-Agent", MAC_CHROME)
				.content("{\"email\":\"" + email + "\",\"purpose\":\"PASSWORD_RESET\"}"));
	}

	private void expectSameResetResponse(ResultActions result) throws Exception {
		result.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.expiresInSeconds").value(300))
			.andExpect(jsonPath("$.retryAfterSeconds").value(60))
			.andExpect(jsonPath("$.code").doesNotExist());
	}

	private int rows(String email) {
		return jdbcTemplate.queryForObject("select count(*) from email_verification where email = ?", Integer.class,
				email);
	}

	@Test
	@DisplayName("#280-S3 가입한 회원이 비밀번호 찾기를 보내면 202이고, 뒤에서 PASSWORD_RESET 줄과 기기가 담긴 메일이 생기며 그 번호로 확인할 수 있다")
	void passwordResetForMember() throws Exception {
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"nickname\":\"보호자\",\"verificationToken\":\""
					+ signUpTokens.issue(email) + "\"}"))
			.andExpect(status().isCreated());

		expectSameResetResponse(sendPasswordReset(email.toUpperCase()));

		assertThat(mailTo(email)).hasSize(1);
		MimeMessage mail = mailTo(email).getFirst();
		assertThat(mail.getSubject()).isEqualTo("[PawMento] 비밀번호 재설정 인증번호");
		String text = (String) mail.getContent();
		assertThat(text).contains("요청한 기기: Mac의 Chrome");
		assertThat(jdbcTemplate.queryForObject("select purpose from email_verification where email = ?",
				String.class, email)).isEqualTo("PASSWORD_RESET");

		// #280-R7 화면은 PASSWORD_RESET으로 확인한다
		mockMvc.perform(post("/api/v1/auth/email-verifications/confirm").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"purpose\":\"PASSWORD_RESET\",\"code\":\"" + codeFrom(text) + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.verificationToken").isString());
	}

	@Test
	@DisplayName("#280-S5·S6 가입되지 않은 이메일과 60초 안 다시 요청은 가입된 첫 요청과 같은 202이고, 줄과 메일이 새로 생기지 않는다")
	void passwordResetLooksTheSame() throws Exception {
		String stranger = "stranger-" + UUID.randomUUID() + "@test.com";
		try {
			expectSameResetResponse(sendPasswordReset(stranger));

			mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
					.content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"nickname\":\"보호자\",\"verificationToken\":\""
						+ signUpTokens.issue(email) + "\"}"))
				.andExpect(status().isCreated());
			expectSameResetResponse(sendPasswordReset(email));
			assertThat(mailTo(email)).hasSize(1);

			// 60초 안 다시 요청도 409가 아니라 같은 202다
			expectSameResetResponse(sendPasswordReset(email));

			// 맡긴 일은 응답 전에 끝났다(그 자리에서 실행). 새로 생긴 것이 없는지 본다
			assertThat(rows(stranger)).isZero();
			assertThat(mailTo(stranger)).isEmpty();
			assertThat(mailTo(email)).hasSize(1);
		}
		finally {
			jdbcTemplate.update("delete from email_verification where email = ?", stranger);
		}
	}
}
