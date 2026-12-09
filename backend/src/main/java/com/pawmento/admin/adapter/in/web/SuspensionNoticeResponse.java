package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.SuspensionNoticeResult;
import java.time.Instant;

record SuspensionNoticeResponse(boolean mailSent, Instant noticeSentAt) {
  static SuspensionNoticeResponse from(SuspensionNoticeResult result) {
    return new SuspensionNoticeResponse(result.mailSent(), result.noticeSentAt());
  }
}
