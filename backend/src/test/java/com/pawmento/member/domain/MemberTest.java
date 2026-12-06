package com.pawmento.member.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.domain.exception.InvalidMemberNicknameException;
import com.pawmento.member.domain.exception.MemberNicknameLimitException;

class MemberTest {
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final Instant NOW = Instant.parse("2026-11-17T03:00:00Z");

	@Test
	@DisplayName("#52-S3 [경계] 같은 닉네임 저장은 한도를 소비하지 않고 실제 변경은 한 번만 허용한다")
	void unchangedNicknameDoesNotConsumeLimit() {
		Member member = Member.register(" A@EXAMPLE.COM ", "hash", "보호자","0427", NOW);
		member.changeNickname(" 보호자 ", "0581", NOW, SEOUL);
		assertThat(member.getNicknameChangedAt()).isNull();
		member.changeNickname("콩이 보호자", "0581", NOW, SEOUL);
		assertThat(member.getEmail()).isEqualTo("a@example.com");
		assertThat(member.getNicknameChangedAt()).isEqualTo(NOW);
		assertThatThrownBy(() -> member.changeNickname("보리 보호자", "0582", NOW, SEOUL))
				.isInstanceOf(MemberNicknameLimitException.class);
		assertThat(member.getNickname()).isEqualTo("콩이 보호자");
	}

	@Test
	@DisplayName("#52-S3 잘못된 닉네임은 전용 예외를 던지고 상태를 바꾸지 않는다")
	void invalidNicknameKeepsOriginalState() {
		Member member = Member.register("a@example.com", "hash", "보호자", "0427", NOW);
		for (String nickname : new String[] { null, " ", "가".repeat(21) }) {
			assertThatThrownBy(() -> member.changeNickname(nickname, "0581", NOW, SEOUL))
					.isInstanceOf(InvalidMemberNicknameException.class);
		}
		assertThat(member.getNickname()).isEqualTo("보호자");
		assertThat(member.getNicknameChangedAt()).isNull();
	}

	@Test
	@DisplayName("#52-S5 UTC 날짜가 같아도 서울 달력월이 바뀌면 변경을 허용한다")
	void seoulMonthBoundary() {
		Member member = Member.register("a@example.com", "hash", "보호자", "0427", NOW);
		member.changeNickname("11월 보호자", "0581", Instant.parse("2026-11-30T14:59:00Z"), SEOUL);
		member.changeNickname("12월 보호자", "0582", Instant.parse("2026-11-30T15:00:00Z"), SEOUL);
		assertThat(member.getNickname()).isEqualTo("12월 보호자");
	}

	@Test
	@DisplayName("#109-R2 비밀번호 로그인 가능 여부는 가입 방식이 아니라 비밀번호가 있는지로 정한다")
	void hasPasswordDependsOnPasswordHash() {
		Member emailMember = Member.register("a@example.com", "hash", "보호자", "0427", NOW);
		Member socialMember = Member.registerSocial("b@example.com", "보호자","0427", NOW);

		assertThat(emailMember.hasPassword()).isTrue();
		assertThat(socialMember.hasPassword()).isFalse();
		assertThatThrownBy(() -> Member.register("c@example.com", null, "보호자","0427", NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("#450-S1 닉네임에 #이 있으면 가입과 닉네임 변경을 막는다")
	void hashInNicknameIsRejected() {
		assertThatThrownBy(() -> Member.register("a@example.com", "hash", "다윗#0427", "0581", NOW))
				.isInstanceOf(InvalidMemberNicknameException.class)
				.hasMessage("닉네임에는 #을 쓸 수 없습니다.");
		Member member = Member.register("b@example.com", "hash", "보호자", "0427", NOW);
		assertThatThrownBy(() -> member.changeNickname("다윗#0427", "0581", NOW, SEOUL))
				.isInstanceOf(InvalidMemberNicknameException.class)
				.hasMessage("닉네임에는 #을 쓸 수 없습니다.");
		assertThat(member.getNickname()).isEqualTo("보호자");
	}

	@Test
	@DisplayName("#450-S2 폭 없는 공백, 글자 방향을 바꾸는 문자, 제어 문자가 있으면 막는다")
	void invisibleCharactersAreRejected() {
		// U+200B 폭 없는 공백, U+202E 오른쪽에서 왼쪽으로 쓰기, U+FEFF 폭 없는 줄바꿈 금지, 줄바꿈
		for (String nickname : new String[] { "다\u200B윗", "다윗\u202E7240", "\uFEFF다윗", "다\n윗" }) {
			assertThatThrownBy(() -> Member.register("a@example.com", "hash", nickname, "0427", NOW))
					.as("nickname=%s", nickname.codePoints().mapToObj(Integer::toHexString).toList())
					.isInstanceOf(InvalidMemberNicknameException.class)
					.hasMessage("닉네임에 보이지 않는 문자는 쓸 수 없습니다.");
		}
	}

	@Test
	@DisplayName("#450-S3 운영자로 오해할 단어는 띄어쓰기·대소문자·전각과 상관없이 들어 있기만 해도 막는다")
	void reservedWordsAreRejected() {
		// U+3000은 한글 전각 공백, ＡＤＭＩＮ은 전각 영문이다
		for (String nickname : new String[] { "관리자", "포멘토 운영팀", "관리자님", "운 영 자", "관\u3000리자", "PawMento", "ADMIN",
				"ＡＤＭＩＮ" }) {
			assertThatThrownBy(() -> Member.register("a@example.com", "hash", nickname, "0427", NOW))
					.as("nickname=%s", nickname)
					.isInstanceOf(InvalidMemberNicknameException.class)
					.hasMessage("운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다.");
		}
		// 규칙에 걸리지 않는 이름은 그대로 쓴다
		assertThat(Member.register("a@example.com", "hash", "보리 보호자 🐶", "0427", NOW).getNickname())
				.isEqualTo("보리 보호자 🐶");
	}

	@Test
	@DisplayName("#450-S4 소셜 가입은 제공자 이름이 규칙에 걸리면 오류 없이 기본 닉네임 보호자로 한다")
	void socialNicknameFallsBackToDefault() {
		assertThat(Member.socialNickname("관리자")).isEqualTo("보호자");
		assertThat(Member.socialNickname("다윗#0427")).isEqualTo("보호자");
		assertThat(Member.socialNickname("다\u200B윗")).isEqualTo("보호자");
		// 20자로 자른 뒤에도 검사한다
		assertThat(Member.socialNickname("가".repeat(15) + "admin" + "나".repeat(5))).isEqualTo("보호자");
		assertThat(Member.socialNickname(" 다윗 ")).isEqualTo("다윗");
	}

	@Test
	@DisplayName("#450-S1 [보안] 전각 ＃와 작은 ﹟도 #으로 보고 막는다")
	void fullWidthHashIsRejected() {
		for (String nickname : new String[] { "다윗\uFF030427", "다윗\uFE5F0427" }) {
			assertThatThrownBy(() -> Member.register("a@example.com", "hash", nickname, "0427", NOW))
					.as("nickname=%s", nickname)
					.isInstanceOf(InvalidMemberNicknameException.class)
					.hasMessage("닉네임에는 #을 쓸 수 없습니다.");
		}
	}

	@Test
	@DisplayName("#450-S2 [보안] 한글 채움 문자는 보이지 않는 문자로 막는다")
	void hangulFillersAreRejected() {
		// U+3164 한 글자만 있는 닉네임과, 금지 단어 사이에 끼운 경우
		for (String nickname : new String[] { "\u3164", "관\u3164리자", "다\u115F윗", "다\u1160윗", "다\uFFA0윗" }) {
			assertThatThrownBy(() -> Member.register("a@example.com", "hash", nickname, "0427", NOW))
					.as("nickname=%s", nickname.codePoints().mapToObj(Integer::toHexString).toList())
					.isInstanceOf(InvalidMemberNicknameException.class)
					.hasMessage("닉네임에 보이지 않는 문자는 쓸 수 없습니다.");
		}
	}

	@Test
	@DisplayName("#450-S3 [보안] 금지 단어 사이에 결합 문자를 끼워도 막고, 이모지의 결합 문자는 그대로 쓴다")
	void combiningMarksDoNotBypassReservedWords() {
		// U+FE0F 표시 선택자, U+0301 위에 붙는 점
		for (String nickname : new String[] { "관\uFE0F리자", "ad\u0301min" }) {
			assertThatThrownBy(() -> Member.register("a@example.com", "hash", nickname, "0427", NOW))
					.as("nickname=%s", nickname)
					.isInstanceOf(InvalidMemberNicknameException.class)
					.hasMessage("운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다.");
		}
		assertThat(Member.register("a@example.com", "hash", "보리\u2764\uFE0F", "0427", NOW).getNickname())
				.isEqualTo("보리\u2764\uFE0F");
	}

	@Test
	@DisplayName("#450-S6 DB에서 읽은 운영자 계정과 이미 저장된 닉네임은 다시 검사하지 않는다")
	void storedNicknameIsNotRechecked() {
		Member admin = Member.restore(1L, "admin@pawmento.test", null, "관리자", "1111", MemberRole.ADMIN, NOW, null,
				MemberStatus.ACTIVE, null, 1, null, null, 0L, SignupCompletion.UNKNOWN, null);

		assertThat(admin.getNickname()).isEqualTo("관리자");
		assertThat(admin.getTag()).isEqualTo("1111");
	}
}
