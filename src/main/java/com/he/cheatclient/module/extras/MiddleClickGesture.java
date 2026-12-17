package com.he.cheatclient.module.extras;

/** One gesture belongs to one target instance. The double-click window is half-open. */
final class MiddleClickGesture<T> {
    enum Result { NONE, SINGLE, DOUBLE }
    private T pending;
    private long started, window;

    void clear() { pending = null; }

    Result update(T target, long now, boolean press, long nextWindow) {
        if (target != pending) clear();
        if (target == null) return Result.NONE;

        Result result = Result.NONE;
        if (pending != null) {
            if (now - started >= window) {
                clear();
                result = Result.SINGLE;
            } else if (press) {
                clear();
                return Result.DOUBLE;
            }
        }
        // A press on or past the deadline starts a new gesture AND resolves the old single.
        if (press) {
            pending = target;
            started = now;
            window = nextWindow;
        }
        return result;
    }
}
