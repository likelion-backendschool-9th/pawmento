package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.member.application.port.in.AdminMemberPage;
import com.pawmento.member.application.port.in.AdminMemberResult;
import com.pawmento.member.application.port.in.ListMembersForAdminQuery;
import com.pawmento.member.application.port.in.ListMembersForAdminUseCase;
import com.pawmento.support.PawmentoSpringTest;

// 관리자 전체 회원 목록 포트 (#959). 보관 기한 경계는 RetainedMembersQueryTest(#959-S3)가 본다.
// HTTP 시나리오(#748-R4)는 관리자 쪽이 쓴다
@PawmentoSpringTest
class ListMembersForAdminTest {

	@Autowired
	private ListMembersForAdminUseCase listMembersForAdmin;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#959-S1 커서 없이 부르면 가장 최근 회원부터 size명을 관리자 기본 정보로 받고, 크기가 1~50 밖이거나 커서가 1보다 작으면 호출 실수로 거절한다")
	void firstPage() {
		Long newest = member();

		// 다른 테스트가 id를 직접 정해(9001 등) 넣은 회원이 있을 수 있어, 맨 앞이 방금 넣은 회원이라고 기대하지 않는다
		AdminMemberPage first = listMembersForAdmin.list(new ListMembersForAdminQuery(null, 1));
		assertThat(first.members()).singleElement()
			.satisfies(result -> assertThat(result.memberId()).isGreaterThanOrEqualTo(newest));

		AdminMemberPage page = listMembersForAdmin.list(new ListMembersForAdminQuery(newest + 1, 1));
		assertThat(page.members()).singleElement().satisfies(result -> {
			assertThat(result.memberId()).isEqualTo(newest);
			assertThat(result.tag()).isEqualTo("0001");
			assertThat(result.createdAt()).isNotNull();
			assertThat(result.status()).isEqualTo("ACTIVE");
		});

		assertThatThrownBy(() -> new ListMembersForAdminQuery(null, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ListMembersForAdminQuery(null, ListMembersForAdminQuery.MAX_SIZE + 1))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ListMembersForAdminQuery(0L, 10)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("#959-S2 받은 마지막 memberId를 커서로 다시 부르면 그보다 작은 ID부터 받고, 뒤에 더 있으면 hasMore가 true, 마지막 페이지면 false다")
	void nextPageWithCursor() {
		Long oldest = member();
		Long middle = member();
		Long newest = member();

		AdminMemberPage first = listMembersForAdmin.list(new ListMembersForAdminQuery(newest + 1, 2));
		assertThat(first.members()).extracting(AdminMemberResult::memberId).containsExactly(newest, middle);
		assertThat(first.hasMore()).isTrue();

		Long cursor = first.members().get(first.members().size() - 1).memberId();
		AdminMemberPage next = listMembersForAdmin.list(new ListMembersForAdminQuery(cursor, 1));
		assertThat(next.members()).extracting(AdminMemberResult::memberId).containsExactly(oldest);

		// 끝까지 넘겨 마지막 페이지의 시작 커서와 항목 수를 찾는다. 첫 호출은 oldest를 포함해 page는 항상 1명 이상이다
		Long pageCursor = cursor;
		AdminMemberPage page = listMembersForAdmin.list(new ListMembersForAdminQuery(pageCursor, ListMembersForAdminQuery.MAX_SIZE));
		while (page.hasMore()) {
			pageCursor = page.members().get(page.members().size() - 1).memberId();
			page = listMembersForAdmin.list(new ListMembersForAdminQuery(pageCursor, ListMembersForAdminQuery.MAX_SIZE));
		}
		// 마지막 페이지를 딱 그 수로 다시 부르면 남은 회원이 정확히 size명이다
		AdminMemberPage exact = listMembersForAdmin.list(new ListMembersForAdminQuery(pageCursor, page.members().size()));
		assertThat(exact.members()).hasSize(page.members().size());
		assertThat(exact.hasMore()).as("정확히 size명 남으면 마지막 페이지").isFalse();
	}

	private Long member() {
		return jdbcTemplate.queryForObject(
				"insert into member (email, nickname, tag, role, created_at) values (?, ?, '0001', 'USER', now()) returning id",
				Long.class, "admin-page-" + UUID.randomUUID() + "@example.com",
				"쪽" + UUID.randomUUID().toString().substring(0, 6));
	}
}
