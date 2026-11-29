package com.pawmento.report.adapter.out.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.global.exception.StoredDataInvalidException;
import com.pawmento.report.domain.TargetType;
import com.pawmento.report.domain.exception.InvalidReportException;

class PostReportTargetAdapterTest {

	private static PostReportTargetAdapter returning(PostForReportResult post) {
		return new PostReportTargetAdapter(query -> Optional.of(post), postIds -> List.of());
	}

	private static PostForReportResult postWithout(String field) {
		return postReplacing(field, null);
	}

	// field의 값만 replacement로 바꾼 글
	private static PostForReportResult postReplacing(String field, String replacement) {
		return new PostForReportResult(
			7L,
			field.equals("authorId") ? null : 2L,
			field.equals("title") ? replacement : "산책 후기",
			field.equals("body") ? replacement : "공원 한 바퀴",
			field.equals("categoryCode") ? replacement : "LIFE",
			field.equals("version") ? null : 3L);
	}

	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = {"title", "body", "categoryCode", "authorId", "version"})
	@DisplayName("#112-S16 community가 돌려준 글의 필수값이 비어 있으면 400이 아니라 깨진 데이터(500)로 처리한다")
	void treatsMissingPostValueAsBrokenData(String field) {
		PostReportTargetAdapter adapter = returning(postWithout(field));

		assertThatThrownBy(() -> adapter.load(TargetType.POST, 7L))
			.isInstanceOf(StoredDataInvalidException.class)
			.hasCauseInstanceOf(InvalidReportException.class);
	}

	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = {"title", "body", "categoryCode"})
	@DisplayName("#112-S16 community가 돌려준 글의 제목·본문·카테고리가 빈 문자열이어도 깨진 데이터(500)로 처리한다")
	void treatsEmptyPostTextAsBrokenData(String field) {
		PostReportTargetAdapter adapter = returning(postReplacing(field, ""));

		assertThatThrownBy(() -> adapter.load(TargetType.POST, 7L))
			.isInstanceOf(StoredDataInvalidException.class)
			.hasCauseInstanceOf(InvalidReportException.class);
	}

	@Test
	@DisplayName("#112-S1 필수값이 모두 있으면 글을 신고 대상으로 옮긴다")
	void mapsCompletePost() {
		var target = returning(postWithout("none")).load(TargetType.POST, 7L).orElseThrow();

		assertThat(target.authorId()).isEqualTo(2L);
		assertThat(target.version()).isEqualTo(3L);
		assertThat(target.title()).isEqualTo("산책 후기");
		assertThat(target.body()).isEqualTo("공원 한 바퀴");
		assertThat(target.categoryCode()).isEqualTo("LIFE");
	}

}
