package com.pawmento.member.adapter.out.async;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class VirtualBackgroundTaskAdapterTest {

	private VirtualBackgroundTaskAdapter adapter;

	@AfterEach
	void stop() {
		if (adapter != null) {
			adapter.stop();
		}
	}

	@Test
	@DisplayName("#280-S7 run은 맡긴 일이 끝나기를 기다리지 않고 돌아오고, 일은 다른 가상 스레드에서 실행된다")
	void runDoesNotWait() throws Exception {
		adapter = new VirtualBackgroundTaskAdapter();
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch finished = new CountDownLatch(1);
		AtomicInteger virtual = new AtomicInteger();

		adapter.run(() -> {
			if (Thread.currentThread().isVirtual()) {
				virtual.incrementAndGet();
			}
			try {
				release.await();
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			finished.countDown();
		});

		// 맡긴 일은 아직 release를 기다리는 중인데 run은 이미 돌아왔다
		assertThat(finished.getCount()).isEqualTo(1);
		release.countDown();
		assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(virtual.get()).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-S17 동시에 실행하는 일과 기다리는 일이 가득 차면 다음 일은 예외 없이 버린다")
	void dropsWhenFull() throws Exception {
		adapter = new VirtualBackgroundTaskAdapter(1, 1);
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch last = new CountDownLatch(1);
		CountDownLatch waited = new CountDownLatch(1);
		List<String> ran = new CopyOnWriteArrayList<>();

		adapter.run(() -> {
			started.countDown();
			try {
				release.await();
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			ran.add("running");
		});
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
		adapter.run(() -> {                      // 기다리는 자리 1개를 채운다
			ran.add("waiting");
			waited.countDown();
		});
		adapter.run(() -> ran.add("dropped"));   // 넘친다: 예외 없이 버려진다

		release.countDown();
		assertThat(waited.await(5, TimeUnit.SECONDS)).isTrue();
		// 실행자가 1명이라 맡긴 순서대로 돈다. 버려지지 않았다면 "dropped"가 이 일보다 먼저 돌았을 것이다
		adapter.run(() -> {
			ran.add("after");
			last.countDown();
		});
		assertThat(last.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(ran).containsExactly("running", "waiting", "after");
	}

	@Test
	@DisplayName("#280-R6 맡긴 일이 예외를 던져도 다음 일은 그대로 실행된다")
	void failureDoesNotStopNextTask() throws Exception {
		adapter = new VirtualBackgroundTaskAdapter(1, 10);
		CountDownLatch next = new CountDownLatch(1);

		adapter.run(() -> {
			throw new IllegalStateException("boom");
		});
		adapter.run(next::countDown);

		assertThat(next.await(5, TimeUnit.SECONDS)).isTrue();
	}

}
