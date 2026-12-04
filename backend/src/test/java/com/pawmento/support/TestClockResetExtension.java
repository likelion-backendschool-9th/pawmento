package com.pawmento.support;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** 다음 테스트에서 다시 실제 시각을 사용하도록 테스트 시계를 되돌린다. */
public class TestClockResetExtension implements AfterEachCallback {

	@Override
	public void afterEach(ExtensionContext context) {
		SpringExtension.getApplicationContext(context)
				.getBeanProvider(TestClock.class)
				.ifAvailable(TestClock::reset);
	}

}
