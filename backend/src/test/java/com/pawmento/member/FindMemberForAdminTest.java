package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.member.application.port.in.AdminMemberResult;
import com.pawmento.member.application.port.in.FindMemberForAdminQuery;
import com.pawmento.member.application.port.in.FindMemberForAdminUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.TestClock;

// 관리자 회원 기본 조회용 member 포트 (#883). HTTP 시나리오(#665-S1·S2 기본)는 관리자 쪽이 쓴다
@PawmentoSpringTest
class FindMemberForAdminTest {

	@Autowired
	private FindMemberForAdminUseCase findMemberForAdmin;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TestClock clock;

	@Test
	@DisplayName("#665-S2 [경계] 관리자 조회는 탈퇴하지 않은 회원과 보관 기한이 1분 남은 탈퇴 회원을 ID와 닉네임·태그로 모두 찾고, 기한이 막 끝난 동의 거절 탈퇴(정확히 30일 전)와 31일 전 탈퇴(하드 삭제 전), 하드 삭제된 회원은 어느 방식으로도 비어 있다. 둘 다 주거나 둘 다 비운 조회는 호출 실수로 거절한다")
	void retentionBoundary() {
		// 서비스가 판정하는 시각을 고정해 기한 직전과 직후를 정확히 맞춘다.
		// 초 단위로 자른다. DB는 시각을 마이크로초로 저장해, 자르지 않으면 "정확히 30일 전"이 반올림으로 기한 안쪽이 될 수 있다
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		clock.setInstant(now);
		Long active = member();
		Long justBefore = member();
		Long monthAgo = member();
		Long declined = member();
		withdrawAt(justBefore, now.minus(Duration.ofDays(30)).plus(Duration.ofMinutes(1)));
		withdrawAt(monthAgo, now.minus(Duration.ofDays(31)));
		// 동의 거절 탈퇴는 탈퇴 시각을 지금−30일로 저장한다 (#506-S10). 보관 기한이 바로 끝난 회원과 같다
		withdrawAt(declined, now.minus(Duration.ofDays(30)));

		for (Long id : new Long[] { active, justBefore }) {
			String expected = id.equals(active) ? "ACTIVE" : "WITHDRAWN";
			Map<String, Object> row = row(id);
			for (Optional<AdminMemberResult> found : bothWays(id)) {
				assertThat(found).as("member=%s", id).hasValueSatisfying(result -> {
					assertThat(result.memberId()).isEqualTo(id);
					assertThat(result.nickname()).isEqualTo(row.get("nickname"));
					assertThat(result.tag()).isEqualTo(row.get("tag"));
					assertThat(result.createdAt()).isNotNull();
					assertThat(result.status()).isEqualTo(expected);
				});
			}
		}
		for (Long id : new Long[] { monthAgo, declined }) {
			for (Optional<AdminMemberResult> found : bothWays(id)) {
				assertThat(found).as("member=%s", id).isEmpty();
			}
		}
		assertThat(findMemberForAdmin.find(new FindMemberForAdminQuery(Long.MAX_VALUE, null, null)))
			.as("#665-S2 F 하드 삭제(행 없음)")
			.isEmpty();

		assertThatThrownBy(() -> new FindMemberForAdminQuery(active, "보호자", "0001"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new FindMemberForAdminQuery(null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new FindMemberForAdminQuery(null, "보호자", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@SuppressWarnings("unchecked")
	private Optional<AdminMemberResult>[] bothWays(Long id) {
		Map<String, Object> row = row(id);
		return new Optional[] { findMemberForAdmin.find(new FindMemberForAdminQuery(id, null, null)),
				findMemberForAdmin.find(new FindMemberForAdminQuery(null, (String) row.get("nickname"),
						(String) row.get("tag"))) };
	}

	private Map<String, Object> row(Long id) {
		return jdbcTemplate.queryForMap("select nickname, tag from member where id = ?", id);
	}

	private Long member() {
		return jdbcTemplate.queryForObject(
				"insert into member (email, nickname, tag, role, created_at) values (?, ?, '0001', 'USER', now()) returning id",
				Long.class, "admin-lookup-" + UUID.randomUUID() + "@example.com",
				"조회" + UUID.randomUUID().toString().substring(0, 6));
	}

	// 탈퇴 API와 같은 상태로 만든다
	private void withdrawAt(Long memberId, Instant withdrawnAt) {
		jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(withdrawnAt), memberId);
	}
}
