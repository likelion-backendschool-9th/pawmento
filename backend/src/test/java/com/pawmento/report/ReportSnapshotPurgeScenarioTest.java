package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.report.application.port.in.ClearReportSnapshotsUseCase;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S35, #511)에 있다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다.
// 신고는 대상과 회원을 FK로 묶지 않아(db/report-schema.sql) 신고 행을 DB에 직접 넣는다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
class ReportSnapshotPurgeScenarioTest {

	@Autowired
	private ClearReportSnapshotsUseCase clear;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#155-S35 그 회원 글에 대한 신고는 처리 대기·처리 완료 모두 보관본(제목·본문)이 비고 snapshot_cleared_at이 적히며, 신고 행과 상태·대상 작성자는 남는다. 그 회원이 한 신고와 다른 회원 글의 신고는 그대로이고, 하드 삭제 트랜잭션 밖에서는 부를 수 없다(Q6·Q7)")
	void clearOfAuthor() {
		long author = newId();
		long reporter = newId();
		long otherAuthor = newId();
		long pending = report(author, reporter, "PENDING");
		long resolved = report(author, reporter, "RESOLVED");
		long madeByAuthor = report(otherAuthor, author, "PENDING");
		long otherTarget = report(otherAuthor, reporter, "PENDING");

		assertThatThrownBy(() -> clear.clearOfAuthor(author)).as("트랜잭션 밖")
			.isInstanceOf(IllegalTransactionStateException.class);

		transaction.executeWithoutResult(status -> clear.clearOfAuthor(author));

		for (long id : new long[] { pending, resolved }) {
			Map<String, Object> row = row(id);
			assertThat(row.get("snapshot_title")).as("보관본 제목 id=%d", id).isNull();
			assertThat(row.get("snapshot_body")).as("보관본 본문 id=%d", id).isNull();
			assertThat(row.get("snapshot_cleared_at")).as("비운 시각 id=%d", id).isNotNull();
			assertThat(row.get("target_author_id")).as("대상 작성자 id=%d", id).isEqualTo(author);
			// 관리자가 먼저 읽어 둔 신고를 저장하면 @Version으로 거절되게 버전을 올린다
			assertThat(row.get("version")).as("버전 id=%d", id).isEqualTo(1L);
		}
		assertThat(row(pending).get("status")).as("처리 대기 상태").isEqualTo("PENDING");
		assertThat(row(resolved).get("status")).as("처리 완료 상태").isEqualTo("RESOLVED");
		for (long id : new long[] { madeByAuthor, otherTarget }) {
			Map<String, Object> row = row(id);
			assertThat(row.get("snapshot_title")).as("그대로인 보관본 id=%d", id).isEqualTo("신고된 글");
			assertThat(row.get("snapshot_cleared_at")).as("비우지 않음 id=%d", id).isNull();
		}
	}

	// 대상 작성자의 글을 다른 회원이 신고한 행을 넣는다. 회원·글은 FK가 없어 임의의 id를 쓴다
	private long report(long targetAuthorId, long reporterId, String status) {
		return jdbcTemplate.queryForObject("""
				insert into reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
					snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version, created_at, version)
				values ('POST', ?, ?, ?, ?, 'SPAM', '신고된 글', '신고된 본문', 'CARE', 0, now(), 0)
				returning id
				""", Long.class, newId(), targetAuthorId, reporterId, status);
	}

	private Map<String, Object> row(long id) {
		return jdbcTemplate.queryForMap("select * from reports where id = ?", id);
	}

	// 테스트끼리 같은 DB를 쓰므로 겹치지 않는 큰 id를 쓴다
	private static long newId() {
		return ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE / 2);
	}

}
