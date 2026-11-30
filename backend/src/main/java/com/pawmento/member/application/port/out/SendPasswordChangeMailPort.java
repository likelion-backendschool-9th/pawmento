package com.pawmento.member.application.port.out;

public interface SendPasswordChangeMailPort {
    void send(String email, boolean firstTime, MailRequestOrigin origin);
}
