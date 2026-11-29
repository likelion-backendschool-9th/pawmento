package com.pawmento.member.application.port.in;

public record ResetPasswordCommand(String email, String verificationToken, String newPassword, String userAgent) {

    @Override
    public String toString() {
        return "ResetPasswordCommand[email=" + email + ", verificationToken=****, newPassword=****]";
    }

}
