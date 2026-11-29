package com.pawmento.member.adapter.out.mail;

final class DeviceNames {

    static final String UNKNOWN = "알 수 없는 기기";

    private DeviceNames() {
    }

    static String describe(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return UNKNOWN;
        }
        String device = device(userAgent);
        String browser = browser(userAgent);
        if (device != null && browser != null) {
            return device + "의 " + browser;
        }
        if (device != null) {
            return device;
        }
        if (browser != null) {
            return browser;
        }
        return UNKNOWN;
    }

    private static String device(String ua) {
        if (ua.contains("iPhone")) return "iPhone";
        if (ua.contains("iPad")) return "iPad";
		if (ua.contains("Android")) return "Android";
		if (ua.contains("Macintosh") || ua.contains("Mac OS X")) return "Mac";
		if (ua.contains("Windows")) return "Windows";
        return null;
    }
    
    private static String browser(String ua) {
        if (ua.contains("Edg/")) return "Edge";
		if (ua.contains("Firefox/") || ua.contains("FxiOS/")) return "Firefox";
		if (ua.contains("Chrome/") || ua.contains("CriOS/")) return "Chrome";
		if (ua.contains("Safari/")) return "Safari";
        return null;
    }

    
}
