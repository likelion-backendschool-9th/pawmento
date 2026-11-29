package com.pawmento.member.adapter.out.async;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.BackgroundTaskPort;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
class VirtualBackgroundTaskAdapter implements BackgroundTaskPort {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Override
    public void run(Runnable task) {
        executor.execute(() -> {
            try {
                task.run();
            }
            catch(RuntimeException e) {
                // 맡긴 일이 예외를 밖으로 던져도 조용히 사라지지 않게 남긴다
                log.error("Background tast failed", e);
            }
        });
    }

    // 서버가 꺼질 때 새 일을 받지 않는다. 이미 맡긴 메일은 끝까지 보내려고 shutdownNow가 아니라 shutdown을 쓴다
    @PreDestroy
    void stop() {
        executor.shutdown();
    }
    
}
