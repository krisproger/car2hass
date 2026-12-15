package com.car2hass;

public final class LogLimitsTest {
    public static void main(String[] args) {
        if (LogLimits.truncate(null, 10) != null) throw new AssertionError("null");
        String shortMsg = "ok";
        if (!shortMsg.equals(LogLimits.truncate(shortMsg, 10))) throw new AssertionError("short");
        String huge = new String(new char[5000]).replace('\0', 'x');
        String t = LogLimits.truncate(huge, LogLimits.MAX_MESSAGE_CHARS);
        if (t.length() > LogLimits.MAX_MESSAGE_CHARS) throw new AssertionError("too long " + t.length());
        if (!t.endsWith("…[truncated]")) throw new AssertionError("suffix");
        String crash = LogLimits.truncate(new String(new char[20000]).replace('\0', 'y'),
                LogLimits.MAX_CRASH_CHARS);
        if (crash.length() > LogLimits.MAX_CRASH_CHARS) throw new AssertionError("crash");
        System.out.println("LogLimitsTest OK");
    }
}
