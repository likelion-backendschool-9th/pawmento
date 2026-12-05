package com.pawmento.member;

import static org.mockito.AdditionalAnswers.answerVoid;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.domain.VerificationPurpose;

final class VerificationMailbox implements SendVerificationMailPort {

	private final List<String[]> sent = new CopyOnWriteArrayList<>();

	void capture(SendVerificationMailPort verificationMail) {
		doAnswer(answerVoid(this::send)).when(verificationMail).send(any(), any(), any(), any(), any());
	}

	@Override
	public void send(String email, VerificationPurpose purpose, String code, Instant expiresAt,
			MailRequestOrigin origin) {
		sent.add(new String[] { email, code });
	}

	String lastCodeTo(String email) {
		return sent.stream().filter(mail -> mail[0].equals(email)).reduce((first, second) -> second)
				.map(mail -> mail[1]).orElseThrow();
	}

}
