package com.pawmento.community.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.community.adapter.in.web.CreatePostRequest;
import com.pawmento.community.domain.exception.InvalidPostException;
import com.pawmento.community.domain.exception.NotPostAuthorException;
import com.pawmento.global.exception.PermissionDeniedException;
import com.pawmento.global.exception.RuleViolationException;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class PostTest {

	private static final Long AUTHOR = 1L;
	private static final Long OTHER = 2L;
	private static final PostCategory CARE = PostCategory.restore(2L, "CARE", "건강·돌봄", 2, true);
	private static final PostCategory MEMORIAL = PostCategory.restore(4L, "MEMORIAL", "추모 방식", 4, true);

	private Post post() {
		return Post.create(AUTHOR, CARE, "노견 관절 영양제 후기", "3개월 먹였어요");
	}

	@Test
	@DisplayName("#21-S1 앞뒤 공백을 지우고 글을 만든다")
	void createStripsText() {
		Post post = Post.create(AUTHOR, CARE, "  노견 관절 영양제 후기 ", "\n3개월 먹였어요\n");

		assertThat(post.getId()).isNull();
		assertThat(post.getAuthorId()).isEqualTo(AUTHOR);
		assertThat(post.getCategory()).isEqualTo(CARE);
		assertThat(post.getTitle()).isEqualTo("노견 관절 영양제 후기");
		assertThat(post.getBody()).isEqualTo("3개월 먹였어요");
		assertThat(post.isDeleted()).isFalse();
	}

	@Test
	@DisplayName("#21-S2 글 생성 입력을 검사하고 요청 검증과 제목의 공백 판단이 일치한다")
	void validatesCreateInputs() {
		String title100 = "가".repeat(100);
		String body5000 = "가".repeat(5000);

		assertThat(Post.create(AUTHOR, CARE, title100, body5000).getTitle()).hasSize(100);
		assertThatThrownBy(() -> Post.create(AUTHOR, CARE, "   ", "본문")).isInstanceOf(InvalidPostException.class)
			.isInstanceOf(RuleViolationException.class);
		assertThatThrownBy(() -> Post.create(AUTHOR, CARE, null, "본문")).isInstanceOf(InvalidPostException.class);
		assertThatThrownBy(() -> Post.create(AUTHOR, CARE, title100 + "가", "본문"))
			.isInstanceOf(InvalidPostException.class);
		assertThatThrownBy(() -> Post.create(AUTHOR, CARE, "제목", " ")).isInstanceOf(InvalidPostException.class);
		assertThatThrownBy(() -> Post.create(AUTHOR, CARE, "제목", body5000 + "가"))
			.isInstanceOf(InvalidPostException.class);

		assertThatThrownBy(() -> Post.create(AUTHOR, CARE, "\u00A0\u00A0", "본문"))
			.isInstanceOf(InvalidPostException.class);
		assertThatThrownBy(() -> Post.create(AUTHOR, CARE, "제목", "\uFEFF\u202F")).isInstanceOf(InvalidPostException.class);

		Post trimmedPost = Post.create(AUTHOR, CARE, "\u00A0제목\u3000", "본문");
		assertThat(trimmedPost.getTitle()).isEqualTo("제목");

		Post postWithSeparators = Post.create(AUTHOR, CARE, "\u001C제목\u001F", "\u001D");
		assertThat(postWithSeparators.getTitle()).isEqualTo("\u001C제목\u001F");
		assertThat(postWithSeparators.getBody()).isEqualTo("\u001D");

		assertThatThrownBy(() -> Post.create(null, CARE, "제목", "본문")).isInstanceOf(InvalidPostException.class);
		assertThatThrownBy(() -> Post.create(AUTHOR, null, "제목", "본문")).isInstanceOf(InvalidPostException.class);

		// 웹 어댑터가 도메인 클래스를 가져올 수 없어 공백 판단은 요청 검증(TextLength)과 도메인(Post)에 각각 있다.
		// U+0000~U+FFFF에서 한 글자 제목을 받는지 비교해 두 공백 판단이 어긋나는 문자를 찾는다.
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			Validator validator = factory.getValidator();
			List<String> mismatches = new ArrayList<>();
			for (int c = 0; c <= 0xFFFF; c++) {
				String title = String.valueOf((char) c);
				CreatePostRequest request = new CreatePostRequest("CARE", title, "본문", null);
				boolean requestAccepts = validator.validateProperty(request, "title").isEmpty();
				if (requestAccepts != domainAccepts(title)) {
					mismatches.add(String.format("U+%04X", c));
				}
			}
			assertThat(mismatches).isEmpty();
		}
	}

	private static boolean domainAccepts(String title) {
		try {
			Post.create(AUTHOR, CARE, title, "본문");
			return true;
		}
		catch (InvalidPostException e) {
			return false;
		}
	}

	@Test
	@DisplayName("#21-S8 거절된 수정은 글을 그대로 두고 유효한 수정은 카테고리·제목·본문을 바꾼다")
	void editsOnlyWithValidText() {
		Post post = post();

		assertThatThrownBy(() -> post.edit(AUTHOR, MEMORIAL, "고친 제목", " ")).isInstanceOf(InvalidPostException.class);

		assertThat(post.getCategory()).isEqualTo(CARE);
		assertThat(post.getTitle()).isEqualTo("노견 관절 영양제 후기");
		assertThat(post.getBody()).isEqualTo("3개월 먹였어요");

		post.edit(AUTHOR, MEMORIAL, " 고친 제목 ", "고친 본문");

		assertThat(post.getCategory()).isEqualTo(MEMORIAL);
		assertThat(post.getTitle()).isEqualTo("고친 제목");
		assertThat(post.getBody()).isEqualTo("고친 본문");
	}

	@Test
	@DisplayName("#21-S10 작성자가 아니면 고치거나 지울 수 없고 글은 그대로다")
	void otherMemberIsRejected() {
		Post post = post();

		assertThatThrownBy(() -> post.edit(OTHER, MEMORIAL, "고친 제목", "고친 본문"))
			.isInstanceOf(NotPostAuthorException.class)
			.isInstanceOf(PermissionDeniedException.class);
		assertThatThrownBy(() -> post.delete(OTHER)).isInstanceOf(NotPostAuthorException.class);
		assertThatThrownBy(() -> post.delete(null)).isInstanceOf(NotPostAuthorException.class);

		assertThat(post.getTitle()).isEqualTo("노견 관절 영양제 후기");
		assertThat(post.getCategory()).isEqualTo(CARE);
		assertThat(post.isDeleted()).isFalse();
	}

}
