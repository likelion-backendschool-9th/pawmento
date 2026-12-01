package com.pawmento.member.application.service;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.random.RandomGenerator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class VerificationCodeRandomTestConfiguration {

	@Bean
	@Primary
	VerificationCodes verificationCodesWithTestRandom(@Value("${pawmento.auth.jwt-secret:}") String secret,
			VerificationCodeRandom random) {
		return new VerificationCodes(secret, random);
	}

	@Bean
	VerificationCodeRandom verificationCodeRandom() {
		return new VerificationCodeRandom();
	}

	public static final class VerificationCodeRandom implements RandomGenerator {

		private final SecureRandom random = new SecureRandom();
		private final ThreadLocal<Queue<Integer>> sequence = new ThreadLocal<>();

		public void useSequence(Integer... numbers) {
			sequence.set(new ArrayDeque<>(List.of(numbers)));
		}

		public int remaining() {
			return sequence.get().size();
		}

		public void clearSequence() {
			sequence.remove();
		}

		@Override
		public int nextInt(int bound) {
			Queue<Integer> numbers = sequence.get();
			return numbers == null ? random.nextInt(bound) : numbers.remove();
		}

		@Override
		public long nextLong() {
			return random.nextLong();
		}

		@Override
		public void nextBytes(byte[] bytes) {
			random.nextBytes(bytes);
		}
	}
}
