package com.pawmento.member.adapter.out.async;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.BackgroundTaskPort;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

// 맡긴 일을 가상 스레드에서 실행한다. 공개 API(비밀번호 찾기)라 요청이 몰려도 DB 연결을 다 쓰지 않게
// 동시에 실행하는 일과 기다리는 일의 수를 제한하고, 넘치면 그 일은 버리고 로그만 남긴다.
// 응답은 맡기기 전에 이미 정해져 있어 넘쳐도 가입 여부와 상관없이 같다 (#280 리뷰)
@Component
@Slf4j
class VirtualBackgroundTaskAdapter implements BackgroundTaskPort {

	static final int MAX_RUNNING = 4;
	static final int MAX_WAITING = 100;

	private final ThreadPoolExecutor executor;

	VirtualBackgroundTaskAdapter() {
		this(MAX_RUNNING, MAX_WAITING);
	}

	// 테스트에서 작은 상한으로 넘침을 확인하려고 둔다
	VirtualBackgroundTaskAdapter(int maxRunning, int maxWaiting) {
		this.executor = new ThreadPoolExecutor(maxRunning, maxRunning, 0L, TimeUnit.MILLISECONDS,
				new ArrayBlockingQueue<>(maxWaiting), Thread.ofVirtual().name("background-task-", 0).factory(),
				(rejected, pool) -> log.warn("Background task dropped: {} running, {} waiting",
						pool.getActiveCount(), pool.getQueue().size()));
	}

	@Override
	public void run(Runnable task) {
		executor.execute(() -> {
			try {
				task.run();
			}
			catch (RuntimeException e) {
				// 맡긴 일이 예외를 밖으로 던져도 조용히 사라지지 않게 남긴다
				log.error("Background task failed", e);
			}
		});
	}

	// 서버가 꺼질 때 새 일을 받지 않는다. 이미 맡긴 메일은 끝까지 보내려고 shutdownNow가 아니라 shutdown을 쓴다
	@PreDestroy
	void stop() {
		executor.shutdown();
	}

}