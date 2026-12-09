package com.pawmento.member.adapter.in.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// #280-R8 비밀번호 규칙은 가입(SignUpMemberRequest)과 같다. 규칙을 어기면 서비스까지 가지 않아 토큰을 쓰지 않는다 (#280-S13)
public record ResetPasswordRequest(
		@NotBlank(message = "이메일 주소를 확인해 주세요.")
		@Email(regexp = EmailFormat.PATTERN, message = "이메일 주소를 확인해 주세요.")
		@Size(max = 254, message = "이메일 주소를 확인해 주세요.")
		String email,

		@NotBlank(message = "이메일 인증을 다시 해 주세요.")
		String verificationToken,

		// BCrypt는 72바이트까지만 해시에 쓴다. 한글은 한 글자가 3바이트라 글자 수 검증만으로는 넘을 수 있다
		@NotBlank(message = "비밀번호는 8~72자로 입력해 주세요.")
		@Size(min = 8, max = 72, message = "비밀번호는 8~72자로 입력해 주세요.")
		@MaxUtf8Bytes(value = 72, message = "비밀번호가 너무 깁니다. 한글은 24자까지 쓸 수 있습니다.")
		String newPassword) {

	// 로그나 오류 메시지에 비밀번호와 토큰이 남지 않게 한다
	@Override
	public String toString() {
		return "ResetPasswordRequest[email=" + email + ", verificationToken=****, newPassword=****]";
	}

}
