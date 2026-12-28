package com.ctxsss.ultimate_factory_terminal.client.editor;

/** Pure Java guard enforcing SFM's maximum program length without truncation. */
public final class EditorSaveGuard {
    private EditorSaveGuard() {}

    public enum Status { OK, TOO_LONG }

    public record Result(Status status, int length, int maxLength) {
        public boolean allowed() { return status == Status.OK; }
        public int overflow() { return Math.max(0, length - maxLength); }
    }

    public static Result check(String text, int maxLength) {
        int len = text == null ? 0 : text.length();
        return new Result(len <= maxLength ? Status.OK : Status.TOO_LONG, len, maxLength);
    }
}
