import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Tracks short sign-in lockouts by normalized username. */
final class LoginLockout {
    private static final int MAX_FAILURES = 5;
    private static final long LOCK_MILLISECONDS = 30_000;
    private static final Map<String, Failure> FAILURES = new HashMap<>();

    private LoginLockout() {
    }

    /** Returns milliseconds remaining in a username lockout. */
    static long remaining(String username, long now) {
        Failure failure = FAILURES.get(key(username));
        if (failure == null) {
            return 0;
        }
        if (failure.lockUntil > now) {
            return failure.lockUntil - now;
        }
        if (failure.lockUntil > 0) {
            FAILURES.remove(key(username));
        }
        return 0;
    }

    /** Records a failed password and starts a lock after five attempts. */
    static long failed(String username, long now) {
        String key = key(username);
        Failure failure = FAILURES.computeIfAbsent(key, ignored -> new Failure());
        failure.count++;
        if (failure.count >= MAX_FAILURES) {
            failure.count = 0;
            failure.lockUntil = now + LOCK_MILLISECONDS;
            return LOCK_MILLISECONDS;
        }
        return 0;
    }

    /** Clears failed attempts after a successful login. */
    static void succeeded(String username) {
        FAILURES.remove(key(username));
    }

    private static String key(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private static final class Failure {
        int count;
        long lockUntil;
    }
}
