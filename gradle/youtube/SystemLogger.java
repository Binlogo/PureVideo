package com.liskovsoft.sharedutils.mylogger;

// AuthService logs credentials on timeout. Keep the upstream logger silent in the protocol adapter.
final class SystemLogger extends MyLogger {
    @Override public String getLogType() { return Log.LOG_TYPE_SYSTEM; }
}
