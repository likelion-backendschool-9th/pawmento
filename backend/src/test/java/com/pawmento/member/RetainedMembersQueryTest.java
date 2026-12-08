package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.member.application.port.out.LoadRetainedMembersPort;
import com.pawmento.member.domain.Member;
import com.pawmento.support.PawmentoSpringTest;

// 관리자 전체 회원 목록의 조회 쿼리 (#959). 입력 포트와 서비스 연결은 다음 PR에서 시나리오로 확인한다
@PawmentoSpringTest
class RetainedMembersQueryTest {

	@Autowired
	private LoadRetainedMembersPort loadRetainedMembers;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#959-S1 보관 대상 회원을 memberId 내림차순으로 size만큼 읽고, 마지막 id를 커서로 넘기면 그보다 작은 id부터 읽는다")
	void readsNewestFirstFromCursor() {
		Instant cutoff = Instant.now().minus(Member.RETENTION);
		Long oldest = member();
		Long middle = member();
		Long newest = member();

		List<Long> first = ids(loadRetainedMembers.loadRetainedBefore(newest + 1, cutoff, 2));
		assertThat(first).containsExactly(newest, middle);

		List<Long> next = ids(loadRetainedMembers.loadRetainedBefore(middle, cutoff, 1));
		assertThat(next).containsExactly(oldest);
	}

	@Test
	@DisplayName("#959-S3 [경계] 보관 기한이 1분 남은 탈퇴 회원은 읽고, 기한이 막 끝난 동의 거절 탈퇴(정확히 30일 전)와 31일 전 탈퇴는 쿼리에서 빠진다")
	void filtersRetentionInQuery() {
		// 초 단위로 자른다. DB는 시각을 마이크로초로 저장해, 자르지 않으면 "정확히 30일 전"이 반올림으로 기한 안쪽이 될 수 있다
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		Instant cutoff = now.minus(Member.RETENTION);
		Long active = member();
		Long justBefore = member();
		Long declined = member();
		Long monthAgo = member();
		withdrawAt(justBefore, cutoff.plus(Duration.ofMinutes(1)));
		// 동의 거절 탈퇴는 탈퇴 시각을 지금−30일로 저장한다 (#506-S10)
		withdrawAt(declined, cutoff);
		withdrawAt(monthAgo, now.minus(Duration.ofDays(31)));

		List<Long> found = ids(loadRetainedMembers.loadRetainedBefore(monthAgo + 1, cutoff, 50));
		assertThat(found).contains(active, justBefore).doesNotContain(declined, monthAgo);
		assertThat(found.stream().filter(Set.of(active, justBefore, declined, monthAgo)::contains))
			.as("남은 회원도 id 내림차순").containsExactly(justBefore, active);
	}

	private static List<Long> ids(List<Member> members) {
		return members.stream().map(Member::getId).toList();
	}

	private Long member() {
		return jdbcTemplate.queryForObject(
				"insert into member (email, nickname, tag, role, created_at) values (?, ?, '0001', 'USER', now()) returning id",
				Long.class, "admin-list-" + UUID.randomUUID() + "@example.com",
				"목록" + UUID.randomUUID().toString().substring(0, 6));
	}

	// 탈퇴 API와 같은 상태로 만든다
	private void withdrawAt(Long memberId, Instant withdrawnAt) {
		jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(withdrawnAt), memberId);
	}
}
