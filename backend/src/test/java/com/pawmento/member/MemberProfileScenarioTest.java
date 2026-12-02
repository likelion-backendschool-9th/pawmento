package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.Member;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/mypage/feed.md의 1. 공개 프로필(#361-R1)에 있다.
// 찾을 회원은 저장 포트로 바로 만들고, 조회하는 회원만 가입·로그인 API로 쿠키를 받는다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class MemberProfileScenarioTest {

	private static final String PASSWORD = "correct-password";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SaveMemberPort saveMemberPort;

	@Test
	@DisplayName("#361-S1 로그인한 회원은 닉네임(앞뒤 공백 무시)과 태그로 다른 회원의 id·닉네임·태그만 받고, 로그인하지 않으면 401이다")
	void profileByNicknameAndTag() throws Exception {
		String nickname = uniqueNickname("초코");
		Member a = saveMemberPort.save(Member.register(uniqueEmail(), "hash", nickname, "1234", Instant.now()));
		Cookie b = signUpAndLogin();

		mockMvc.perform(get("/api/v1/members/profile").param("nickname", nickname).param("tag", "1234").cookie(b))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.memberId").value(a.getId()))
			.andExpect(jsonPath("$.nickname").value(nickname))
			.andExpect(jsonPath("$.tag").value("1234"))
			.andExpect(jsonPath("$.email").doesNotExist())
			.andExpect(jsonPath("$.role").doesNotExist());

		// 저장할 때처럼 앞뒤 공백을 지우고 찾는다
		mockMvc.perform(get("/api/v1/members/profile").param("nickname", " " + nickname + " ").param("tag", "1234")
				.cookie(b))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.memberId").value(a.getId()));

		mockMvc.perform(get("/api/v1/members/profile").param("nickname", nickname).param("tag", "1234"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#361-S2 아무도 쓰지 않는 닉네임·태그와 탈퇴 대기 회원의 닉네임·태그는 404다")
	void unknownOrWithdrawnProfileIsNotFound() throws Exception {
		Cookie b = signUpAndLogin();

		mockMvc.perform(get("/api/v1/members/profile").param("nickname", uniqueNickname("없음")).param("tag", "1234")
				.cookie(b))
			.andExpect(status().isNotFound());

		String nickname = uniqueNickname("초코");
		Member a = saveMemberPort.save(Member.register(uniqueEmail(), "hash", nickname, "1234", Instant.now()));
		a.withdraw(Instant.now());
		saveMemberPort.save(a);

		mockMvc.perform(get("/api/v1/members/profile").param("nickname", nickname).param("tag", "1234").cookie(b))
			.andExpect(status().isNotFound());
	}

	private Cookie signUpAndLogin() throws Exception {
		String email = uniqueEmail();
		mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"%s","verificationToken":"%s"}
						""".formatted(email, PASSWORD, uniqueNickname("보리"), signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		MvcResult result = mockMvc
			.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s"}
						""".formatted(email, PASSWORD)))
			.andExpect(status().isOk())
			.andReturn();
		Cookie cookie = result.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	private String uniqueEmail() {
		return "profile-" + UUID.randomUUID() + "@example.com";
	}

	private String uniqueNickname(String base) {
		return base + UUID.randomUUID().toString().substring(0, 6);
	}
}
