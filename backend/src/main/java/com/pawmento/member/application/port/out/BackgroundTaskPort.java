package com.pawmento.member.application.port.out;

public interface BackgroundTaskPort {
    void run(Runnable task);
}
