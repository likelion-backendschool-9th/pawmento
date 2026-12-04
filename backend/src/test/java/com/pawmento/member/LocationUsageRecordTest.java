package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.in.DeleteExpiredLocationUsageRecordsUseCase;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Purpose;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Recipient;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Source;
import com.pawmento.member.application.port.in.RecordLocationUsageUseCase;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageUseCase;
import com.pawmento.member.application.port.out.HardDeleteMemberPort;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/location-usage-record.md의 #510-S7·S8에 있다(작업 순서 2: member 쪽 기록·정리·삭제).
// 산책·다이어리·주소 변환·가족 표시·내 위치에서 남기는 것(S1~S6)은 작업 순서 3·4에서 각 시나리오 테스트로 확인한다.
// LocationConsentScenarioTest와 같은 설정이라 스프링 컨텍스트를 함께 쓴다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class LocationUsageRecordTest {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private RecordLocationUsageUseCase recordLocationUsage;

	@Autowired
	private RecordProvidedLocationUsageUseCase recordProvided;

	@Autowired
	private DeleteExpiredLocationUsageRecordsUseCase deleteExpired;

	@Autowired
	private HardDeleteMemberPort hardDeleteMemberPort;

	@Test
	@DisplayName("#510-S7 정리 작업은 기록한 지 6개월이 지난 확인자료만 지우고 6개월이 안 된 것은 남긴다. 기록은 위치를 쓴 트랜잭션 안에서만 남길 수 있고, 좌표·장소 이름 칸 없이 용도·취득경로·제공받는 자·일시만 남는다")
	void deletesOnlyExpired() throws Exception {
		Long owner = memberId(signUp());
		// 트랜잭션 밖에서 부르면 막혀 위치 저장과 따로 커밋되는 기록이 생기지 않는다 (#510-R1)
		assertThatThrownBy(() -> recordLocationUsage.record(operator(owner)))
			.isInstanceOf(IllegalTransactionStateException.class);
		inTransaction(() -> recordLocationUsage.record(operator(owner)));
		assertThat(jdbcTemplate.queryForList("""
				select column_name from information_schema.columns where table_name = 'location_usage_records'
				order by column_name
				""", String.class)).as("확인자료 칸(좌표·장소 이름·위치 ID 없음)")
			.containsExactly("id", "member_id", "purpose", "recipient", "recipient_member_id", "source", "used_at",
					"used_on");
		Instant now = Instant.now();
		Instant sixMonthsAgo = ZonedDateTime.ofInstant(now, SEOUL).minusMonths(6).toInstant();
		Long expired = insert(owner, sixMonthsAgo.minusSeconds(86_400));
		Long kept = insert(owner, sixMonthsAgo.plusSeconds(86_400));

		int deleted = deleteExpired.deleteExpired();

		assertThat(deleted).as("지운 줄 수").isGreaterThanOrEqualTo(1);
		assertThat(ids(owner)).as("남은 기록").doesNotContain(expired).contains(kept).hasSize(2);
	}

	@Test
	@DisplayName("#510-S8 위치정보 동의를 철회하면 그 회원이 주인인 확인자료가 모두 지워지고 다른 회원의 기록은 남는다. 회원을 하드 삭제하면 그 회원이 주인인 기록은 지워지고, 그 회원에게 보여 준 기록은 줄이 남고 받은 회원만 비워진다. 본인에게 보여 준 기록은 만들어지지 않는다")
	void erasedOnRevokeAndHardDelete() throws Exception {
		String aEmail = signUp();
		Long a = memberId(aEmail);
		Long b = memberId(signUp());
		Long other = memberId(signUp());
		inTransaction(() -> {
			recordLocationUsage.record(operator(a));
			recordLocationUsage.record(familyView(a, b));
			recordLocationUsage.record(operator(b));
			recordLocationUsage.record(operator(other));
		});
		// 보여 주기 기록은 읽기 전용 조회 트랜잭션 안에서 불려도 따로 커밋된다(전파 속성이 REQUIRED면 쓰기가 거절된다).
		// 같은 날 같은 내용을 두 번 넘겨도 한 줄이다 (#510-R1, #667 리뷰)
		TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
		readOnly.setReadOnly(true);
		readOnly.executeWithoutResult(
				status -> recordProvided.recordProvided(
						new RecordProvidedLocationUsageCommand(List.of(familyView(other, b), familyView(other, b)))));

		// 본인이 자기 위치를 다시 보는 것은 기록하지 않는다. 부르는 쪽이 거르지 못해도 도메인이 막는다 (#510-R2, #667 리뷰)
		assertThatThrownBy(() -> inTransaction(() -> recordLocationUsage.record(familyView(a, a))))
			.isInstanceOf(IllegalArgumentException.class);

		mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(cookie(aEmail)))
			.andExpect(status().isNoContent());

		assertThat(ids(a)).as("철회한 A가 주인인 기록").isEmpty();
		assertThat(ids(b)).as("B가 주인인 기록").hasSize(1);

		inTransaction(() -> hardDeleteMemberPort.hardDelete(b, Instant.now()));

		assertThat(ids(b)).as("하드 삭제한 B가 주인인 기록").isEmpty();
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from location_usage_records where recipient_member_id = ?", Long.class, b))
			.as("B를 가리키는 기록")
			.isZero();
		assertThat(jdbcTemplate.queryForObject("""
				select count(*) from location_usage_records
				where member_id = ? and recipient = 'FAMILY' and recipient_member_id is null
				""", Long.class, other)).as("다른 회원의 위치를 B에게 보여 준 기록(받은 회원만 비움)").isEqualTo(1L);
		assertThat(ids(other)).as("다른 회원의 운영자 기록과 가족 표시 기록").hasSize(2);
	}

	private static RecordLocationUsageCommand operator(Long memberId) {
		return new RecordLocationUsageCommand(memberId, Purpose.WALK_RECORD, Source.DEVICE, Recipient.OPERATOR, null);
	}

	private static RecordLocationUsageCommand familyView(Long owner, Long viewer) {
		return new RecordLocationUsageCommand(owner, Purpose.FAMILY_VIEW, Source.PHOTO, Recipient.FAMILY, viewer);
	}

	private void inTransaction(Runnable work) {
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> work.run());
	}

	private Long insert(Long memberId, Instant usedAt) {
		return jdbcTemplate.queryForObject("""
				insert into location_usage_records (member_id, purpose, source, recipient, used_at, used_on)
				values (?, 'WALK_RECORD', 'DEVICE', 'OPERATOR', ?, ?) returning id
				""", Long.class, memberId, Timestamp.from(usedAt), LocalDate.ofInstant(usedAt, SEOUL));
	}

	private List<Long> ids(Long memberId) {
		return jdbcTemplate.queryForList("select id from location_usage_records where member_id = ? order by id",
				Long.class, memberId);
	}

	private String signUp() throws Exception {
		String email = "usage-" + UUID.randomUUID() + "@example.com";
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s",
				 "consent":{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14","LOCATION"]}}
				""".formatted(email, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		return email;
	}

	private Long memberId(String email) {
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private Cookie cookie(String email) throws Exception {
		MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"correct-password\"}".formatted(email)))
			.andExpect(status().isOk())
			.andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}
}
