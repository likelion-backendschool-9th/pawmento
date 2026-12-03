package com.pawmento.report.adapter.out.post;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.pawmento.community.application.port.in.GetPostForReportQuery;
import com.pawmento.community.application.port.in.GetPostForReportUseCase;
import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.global.exception.StoredDataInvalidException;
import com.pawmento.report.domain.TargetType;
import com.pawmento.report.domain.exception.InvalidReportException;

class PostReportTargetAdapterTest {

	private static PostReportTargetAdapter returning(PostForReportResult post) {
		var posts = mock(GetPostForReportUseCase.class);
		when(posts.get(new GetPostForReportQuery(7L))).thenReturn(Optional.of(post));
		return new PostReportTargetAdapter(posts, postIds -> List.of());
	}

	// field의 값만 replacement로 바꾼 글
	private static PostForReportResult postReplacing(String field, String replacement) {
		return new PostForReportResult(
			7L,
			field.equals("authorId") ? null : 2L,
			field.equals("title") ? replacement : "산책 후기",
			field.equals("body") ? replacement : "공원 한 바퀴",
			field.equals("categoryCode") ? replacement : "LIFE",
			field.equals("version") ? null : 3L,
			List.of());
	}

	private static Stream<Arguments> brokenPostValues() {
		return Stream.of(
			Arguments.of("제목이 null", "title", null),
			Arguments.of("본문이 null", "body", null),
			Arguments.of("카테고리가 null", "categoryCode", null),
			Arguments.of("작성자가 null", "authorId", null),
			Arguments.of("버전이 null", "version", null),
			Arguments.of("제목이 빈 문자열", "title", ""),
			Arguments.of("본문이 빈 문자열", "body", ""),
			Arguments.of("카테고리가 빈 문자열", "categoryCode", ""),
			Arguments.of("본문에 공백과 줄바꿈만 있음", "body", " \n"),
			Arguments.of("카테고리에 전각 공백만 있음", "categoryCode", "\u3000"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("brokenPostValues")
	@DisplayName("#112-S16 community가 돌려준 글의 필수값이 비어 있으면 400이 아니라 깨진 데이터(500)로 처리한다")
	void treatsMissingPostValueAsBrokenData(String description, String field, String replacement) {
		PostReportTargetAdapter adapter = returning(postReplacing(field, replacement));

		assertThatThrownBy(() -> adapter.load(TargetType.POST, 7L))
			.isInstanceOf(StoredDataInvalidException.class)
			.hasCauseInstanceOf(InvalidReportException.class);
	}

}
