package com.pawmento.member.domain;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import com.pawmento.member.domain.exception.InvalidMemberNicknameException;
import com.pawmento.member.domain.exception.MemberNicknameLimitException;

import lombok.Getter;

// 로그인에 필요한 최소 회원 정보. 소셜 로그인 방법은 SocialAccount에 따로 둔다 (#109)
@Getter
public class Member {

	// 탈퇴 뒤 보관 기간. 지나면 하드 삭제 전이라도 로그인·복구를 받지 않는다 (#155-S22, #155-S18)
	public static final Duration RETENTION = Duration.ofDays(30);

	private static final int NICKNAME_MAX_LENGTH = 20;
	private static final String DEFAULT_NICKNAME = "보호자";
	private static final String TAG_PATTERN = "\\d{4}";
	// 운영자로 오해할 수 있는 단어. 들어 있기만 해도 막는다. 비교는 nicknameProblem에서 모양을 맞춘 뒤 소문자로 한다 (#450)
	private static final List<String> RESERVED_NICKNAME_WORDS = List.of("관리자", "운영자", "운영팀", "포멘토", "pawmento", "admin");
	// 한글 채움 문자. 분류가 글자(Lo)라 Cc·Cf 검사에 걸리지 않지만 화면에는 아무것도 보이지 않는다 (#450 리뷰)
	private static final String HANGUL_FILLERS = "\u115F\u1160\u3164\uFFA0";

	private Long id;

	private String email;

	// 비밀번호 원문은 저장하지 않는다. 해시만 둔다. 소셜로만 가입한 회원은 null
	private String passwordHash;

	private String nickname;

	// 같은 닉네임을 구분하는 숫자 4자리. 앞자리 0을 지키려고 문자열로 둔다 (#137)
	private String tag;

	private MemberRole role;

	private Instant createdAt;

	// Asia/Seoul 달력월 한도 판정용. 한 번도 안 바꿨으면 null
	private Instant nicknameChangedAt;

	// 탈퇴하면 WITHDRAWN. 30일 보관 마감은 withdrawnAt으로 계산한다 (#155-R1)
	private MemberStatus status;

	// 탈퇴하지 않았으면 null
	private Instant withdrawnAt;

	// 토큰 세대. 토큰의 ver가 이 값과 다르면 거부한다. 탈퇴하면 1 올라가서 탈퇴 전 토큰을 다시 쓸 수 없다 (#155-S2)
	private int authVersion;

	// 동의한 약관 묶음 버전. null이면 동의 기록이 없는 회원(이 기능 전 가입, 동의 없이 이메일 가입),
	// 0이면 막기가 켜진 뒤 소셜로 막 가입해 동의 대기 (#506, #519 리뷰)
	private Integer consentVersion;

	// 동의한 위치정보 이용약관 버전. 선택 항목이라 묶음과 따로 둔다. null이면 동의하지 않음 (#506-R6)
	private Integer locationConsentVersion;

	// 위치 동의 세대. 동의할 때마다 1씩 오르고 철회해도 내려가지 않는다. 약관 버전과 다르다.
	// 위치를 쓰는 쪽이 저장 직전에 세대가 그대로인지 확인해, 중간에 철회·재동의가 끼면 이전 세대 저장을 막는다 (#597, #774)
	private long locationConsentRevision;

	// 실제 철회에만 기록한다. 같은 버전의 동의 재제출과 철회 후 재동의를 가족 조회에서 구분한다 (#1049).
	private Instant lastLocationRevokedAt;

	private Long lastLocationRevokedRevision;

	// 가입 완료 집계 (#815, #751-R1). 새 회원은 가입할 때 COMPLETED나 PENDING으로 정한다.
	// 기본값 UNKNOWN은 이 값이 생기기 전 회원이고, 집계에서 뺀다
	private SignupCompletion signupCompletion = SignupCompletion.UNKNOWN;

	// 가입을 마친 시각. COMPLETED일 때만 있다. 재로그인·재동의로 바뀌지 않는다
	private Instant signupCompletedAt;

	private Member(String email, String passwordHash, String nickname, String tag, MemberRole role, Instant createdAt) {
		this.email = email;
		this.passwordHash = passwordHash;
		this.nickname = nickname;
		this.tag = tag;
		this.role = role;
		this.createdAt = createdAt;
		this.status = MemberStatus.ACTIVE;
		this.authVersion = 1;
	}

	public static Member register(String email, String passwordHash, String nickname, String tag, Instant now) {
		if (passwordHash == null || passwordHash.isBlank()) {
			throw new IllegalArgumentException("이메일 가입에는 비밀번호 해시가 필요합니다.");
		}
		return new Member(normalizeEmail(email), passwordHash, requireNickname(nickname), requireTag(tag), MemberRole.USER, now);
	}

	// 소셜 회원 가입. 비밀번호 해시는 받지 않고, 제공자 계정은 저장할 때 SocialAccount로 함께 남긴다
	public static Member registerSocial(String email, String nickname, String tag, Instant now) {
		if (email == null || email.isBlank()) {
			throw new IllegalArgumentException("이메일이 없습니다.");
		}
		return new Member(normalizeEmail(email), null, socialNickname(nickname), requireTag(tag), MemberRole.USER, now);
	}

	public static Member restore(Long id, String email, String passwordHash, String nickname, String tag, MemberRole role,
			Instant createdAt, Instant nicknameChangedAt, MemberStatus status, Instant withdrawnAt, int authVersion,
			Integer consentVersion, Integer locationConsentVersion, long locationConsentRevision,
			SignupCompletion signupCompletion, Instant signupCompletedAt) {
		return restore(id, email, passwordHash, nickname, tag, role, createdAt, nicknameChangedAt, status,
				withdrawnAt, authVersion, consentVersion, locationConsentVersion, locationConsentRevision,
				signupCompletion, signupCompletedAt, null, null);
	}

	public static Member restore(Long id, String email, String passwordHash, String nickname, String tag, MemberRole role,
			Instant createdAt, Instant nicknameChangedAt, MemberStatus status, Instant withdrawnAt, int authVersion,
			Integer consentVersion, Integer locationConsentVersion, long locationConsentRevision,
			SignupCompletion signupCompletion, Instant signupCompletedAt, Instant lastLocationRevokedAt,
			Long lastLocationRevokedRevision) {
		Member member = new Member(email, passwordHash, nickname, tag, role, createdAt);
		member.id = id;
		member.nicknameChangedAt = nicknameChangedAt;
		member.status = status;
		member.withdrawnAt = withdrawnAt;
		member.authVersion = authVersion;
		member.consentVersion = consentVersion;
		member.locationConsentVersion = locationConsentVersion;
		member.locationConsentRevision = locationConsentRevision;
		member.lastLocationRevokedAt = lastLocationRevokedAt;
		member.lastLocationRevokedRevision = lastLocationRevokedRevision;
		member.signupCompletion = signupCompletion;
		member.signupCompletedAt = signupCompletedAt;
		return member;
	}

	// 비밀번호로 로그인할 수 있는 회원인가. 가입 방식이 아니라 비밀번호가 있는지로 정한다 (#109-R2)
	public boolean hasPassword() {
		return passwordHash != null;
	}

	public boolean isWithdrawn() {
		return status == MemberStatus.WITHDRAWN;
	}

	// 보관 마감(탈퇴 시각 + 30일). 탈퇴하지 않았으면 null
	public Instant restoreDeadline() {
		return withdrawnAt == null ? null : withdrawnAt.plus(RETENTION);
	}

	// 탈퇴 대기이고 아직 마감 전이면 복구할 수 있다. 마감은 스케줄러가 아니라 이 시점에 직접 본다 (#155-S22)
	public boolean isRestorableAt(Instant now) {
		return isWithdrawn() && withdrawnAt != null && now.isBefore(restoreDeadline());
	}

	// 탈퇴 대기로 바꾸고 토큰 세대를 올린다. 행은 지우지 않는다(30일 보관, #155-S1). 이미 탈퇴했으면 아무것도 바꾸지 않는다
	public void withdraw(Instant now) {
		if (isWithdrawn()) {
			return;
		}
		this.status = MemberStatus.WITHDRAWN;
		this.withdrawnAt = now;
		this.authVersion++;
	}

	// 막 가입해 동의 대기(0)인 회원이 동의하지 않았다. 동의하지 않은 사람의 정보를 30일 보관하지 않도록
	// 보관이 이미 끝난 시각으로 탈퇴시켜, 다음 하드 삭제가 작성물까지 지운다. 복구 안내도 하지 않는다 (#506-S10, #532 리뷰)
	public void withdrawWithoutRetention(Instant now) {
		if (isWithdrawn()) {
			return;
		}
		this.status = MemberStatus.WITHDRAWN;
		this.withdrawnAt = now.minus(RETENTION);
		this.authVersion++;
	}

	// 탈퇴 대기를 풀고 탈퇴 전 상태로 돌린다 (#155-S11).
	// 세대는 올리지 않는다. 탈퇴할 때 이미 올라서 탈퇴 전 토큰은 복구 뒤에도 계속 거부된다
	public void cancelWithdrawal() {
		if (!isWithdrawn()) {
			return;
		}
		this.status = MemberStatus.ACTIVE;
		this.withdrawnAt = null;
	}

	// 그 버전의 약관에 동의했다 (#506-S2·S9)
	public void agreeConsent(int version) {
		this.consentVersion = version;
	}

	// 그 버전의 위치정보 이용약관에 동의했다. 동의할 때마다 세대가 1 오른다 (#506-S2·S14, #774)
	public void agreeLocationConsent(int version) {
		this.locationConsentVersion = version;
		this.locationConsentRevision++;
	}

	// 지금 버전 위치정보 이용약관에 동의하지 않았으면(기록 없음 null, 옛 버전) 위치 기능 전에 동의해야 한다 (#506-S13·S15)
	public boolean needsLocationConsent() {
		return locationConsentVersion == null
				|| locationConsentVersion != ConsentPolicy.itemVersion(ConsentItem.LOCATION);
	}

	// 위치정보 이용약관 동의를 철회한다 (#506-S16)
	public void revokeLocationConsent(Instant now) {
		if (locationConsentVersion == null) {
			return;
		}
		this.lastLocationRevokedAt = now;
		this.lastLocationRevokedRevision = locationConsentRevision;
		this.locationConsentVersion = null;
	}

	// 가입을 마쳤다. 이미 마쳤으면 처음 시각을 지킨다 (#751-R1)
	public void completeSignup(Instant at) {
		if (signupCompletion != SignupCompletion.COMPLETED) {
			this.signupCompletion = SignupCompletion.COMPLETED;
			this.signupCompletedAt = at;
		}
	}

	// 동의가 가입 조건이라 첫 필수 동의를 마칠 때까지 가입 완료로 세지 않는다 (#751-R1)
	public void awaitSignupCompletion() {
		this.signupCompletion = SignupCompletion.PENDING;
		this.signupCompletedAt = null;
	}

	// 동의를 기다리던 회원이 처음 필수 동의를 마쳤다. 이미 마쳤거나 판별할 수 없는 회원(UNKNOWN)은 그대로 둔다 (#751-R1)
	public void completePendingSignup(Instant at) {
		if (signupCompletion == SignupCompletion.PENDING) {
			this.signupCompletion = SignupCompletion.COMPLETED;
			this.signupCompletedAt = at;
		}
	}

	// 막기가 켜진 뒤 소셜로 막 가입해, 앱을 쓰기 전에 동의 화면을 거쳐야 한다. 이메일 가입에는 쓰지 않는다 (#506-S5, #519 리뷰)
	public void awaitConsent() {
		this.consentVersion = 0;
	}

	// 지금 버전에 동의하지 않았으면(기록 없음 null, 동의 대기 0, 옛 버전) 동의 화면을 거쳐야 한다 (#506-S5·S7·S8)
	public boolean needsConsent() {
		return consentVersion == null || !ConsentPolicy.isCurrent(consentVersion);
	}

	// 막기가 켜진 뒤 소셜로 막 가입해 아직 동의하지 않았다. "동의하지 않음"이면 바로 지운다 (#506-S10, Q1)
	public boolean isAwaitingSignUpConsent() {
		return consentVersion != null && consentVersion == 0;
	}

	public void requireNicknameChangeAllowed(Instant now, java.time.ZoneId zone) {
		if (nicknameChangedAt != null) {
			java.time.YearMonth last = java.time.YearMonth.from(nicknameChangedAt.atZone(zone));
			java.time.YearMonth current = java.time.YearMonth.from(now.atZone(zone));
			if (last.equals(current)) {
				throw new MemberNicknameLimitException();
			}
		}
	}

	public void changeNickname(String nickname, String newTag, Instant now, java.time.ZoneId zone) {
		String trimmed = requireNickname(nickname);
		if (trimmed.equals(this.nickname)) {
			return;
		}
		requireNicknameChangeAllowed(now, zone);
		this.nickname = trimmed;
		this.tag = requireTag(newTag);
		this.nicknameChangedAt = now;
	}

	public static String requireNickname(String nickname) {
		if (nickname == null || nickname.isBlank()) {
			throw new InvalidMemberNicknameException();
		}
		String trimmed = nickname.strip();
		if (trimmed.isEmpty() || trimmed.length() > NICKNAME_MAX_LENGTH) {
			throw new InvalidMemberNicknameException();
		}
		String problem = nicknameProblem(trimmed);
		if (problem != null) {
			throw new InvalidMemberNicknameException(problem);
		}
		return trimmed;
	}

	// 닉네임#태그로 다른 회원이나 운영자를 사칭하지 못하게 막는다. 걸리면 이유 문구, 문제가 없으면 null (#450)
	private static String nicknameProblem(String nickname) {
		// 전각 글자(ＡＤＭＩＮ, ＃)를 보통 글자로 맞춘다. 전각 ＃(U+FF03)와 작은 ﹟(U+FE5F)도 #가 된다
		String normalized = Normalizer.normalize(nickname, Normalizer.Form.NFKC);
		if (normalized.indexOf('#') >= 0) {
			return "닉네임에는 #을 쓸 수 없습니다.";
		}
		// 제어 문자(Cc: 줄바꿈·탭)와 서식 문자(Cf: 폭 없는 공백, 글자 방향을 바꾸는 문자), 한글 채움 문자는 보이지 않거나 보이는 모양을 속인다
		boolean invisible = nickname.codePoints().anyMatch(codePoint -> {
			int type = Character.getType(codePoint);
			return type == Character.CONTROL || type == Character.FORMAT || HANGUL_FILLERS.indexOf(codePoint) >= 0;
		});
		if (invisible) {
			return "닉네임에 보이지 않는 문자는 쓸 수 없습니다.";
		}
		// 모든 띄어쓰기와 결합 문자(\p{M}: U+FE0F 같은 표시 선택자)를 지우고 소문자로 바꿔 비교한다.
		// 결합 문자는 비교할 때만 지우므로 ❤️ 같은 이모지는 닉네임에 그대로 쓸 수 있다
		String compact = normalized
			.replaceAll("[\\s\\p{Z}\\p{M}]", "")
			.toLowerCase(Locale.ROOT);
		for (String word : RESERVED_NICKNAME_WORDS) {
			if (compact.contains(word)) {
				return "운영자로 오해할 수 있는 닉네임은 쓸 수 없습니다.";
			}
		}
		return null;
	}

	// 같은 이메일이 대소문자·공백 차이로 두 번 가입되지 않게, 저장과 조회에 같은 형태를 쓴다
	public static String normalizeEmail(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

	public static String socialNickname(String nickname) {
		if (nickname == null || nickname.isBlank()) {
			return DEFAULT_NICKNAME;
		}
		String stripped = nickname.strip();
		if (stripped.length() > NICKNAME_MAX_LENGTH) {
			stripped = stripped.substring(0, NICKNAME_MAX_LENGTH);
		}
		// 제공자 이름은 사용자가 이 화면에서 고른 것이 아니라, 규칙에 걸리면 오류 대신 기본 닉네임으로 가입한다 (#450-S4)
		return nicknameProblem(stripped) == null ? stripped : DEFAULT_NICKNAME;
	}

	private static String requireTag(String tag) {
		if (tag == null || !tag.matches(TAG_PATTERN)) {
			throw new IllegalArgumentException("태그는 숫자 4자리입니다.");
		}
		return tag;
	}
}
