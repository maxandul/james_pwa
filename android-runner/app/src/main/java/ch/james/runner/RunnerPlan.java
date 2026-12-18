package ch.james.runner;

import java.util.Arrays;

/** Bounded total-target plan. No item may be removed; no unknown click may be retried. */
final class RunnerPlan {
    static final int MAX_PRODUCTS = 12, MAX_PER_PRODUCT = 8, MAX_TOTAL = 30;
    private final int[] target, current;
    private int attempts, pending = -1, baselineCount, finalCount;
    private boolean finalStarted;

    RunnerPlan(int[] target) {
        this.target = target.clone();
        current = new int[target.length];
        Arrays.fill(current, -1);
        if (target.length < 1 || target.length > MAX_PRODUCTS || Arrays.stream(target).anyMatch(v -> v < 1 || v > MAX_PER_PRODUCT) ||
            Arrays.stream(target).sum() > MAX_TOTAL) throw new IllegalArgumentException("INVALID_TARGET");
    }

    void recordBaseline(int i, int quantity) {
        if (i != baselineCount || pending != -1 || finalStarted || quantity < 0)
            throw new IllegalStateException("BASELINE_INVALID");
        if (quantity > target[i]) throw new IllegalStateException("ABOVE_TARGET");
        current[i] = quantity;
        baselineCount++;
    }

    int nextIndex() {
        if (baselineCount != target.length || pending != -1 || finalStarted)
            throw new IllegalStateException("PLAN_NOT_READY");
        for (int i = 0; i < target.length; i++) if (current[i] < target[i]) return i;
        return -1;
    }

    int missing() {
        if (baselineCount != target.length || pending != -1 || finalStarted)
            throw new IllegalStateException("PLAN_NOT_READY");
        int result=0;
        for(int i=0;i<target.length;i++) result+=target[i]-current[i];
        return result;
    }

    int expected(int i) { return current[i]; }
    int attempts() { return attempts; }

    void claimClick(int i, int actual) {
        if (i < 0 || i != nextIndex() || actual != current[i] || attempts >= Arrays.stream(target).sum())
            throw new IllegalStateException("PRECONDITION_CHANGED");
        pending = i;
        attempts++;
    }

    /** Read-only evidence while a mutation is pending. Old readings can be stale,
     *  but no other quantity is accepted. Only verifyClick may clear pending. */
    boolean observePendingClick(int i, int actual) {
        if (pending != i) throw new IllegalStateException("NO_PENDING_CLICK");
        if (actual == current[i]) return false;
        if (actual == current[i] + 1 && actual <= target[i]) return true;
        throw new IllegalStateException("POST_CLICK_UNEXPECTED_QUANTITY");
    }

    /** Repeated consistent observations, not a single optimistic UI update. */
    static final class StableRead {
        private int value = -1;
        private long since;
        private int observations;
        void reset() { value = -1; observations = 0; since = 0; }
        boolean observe(int quantity, long now, long minStableMs) {
            if (quantity < 0) { reset(); return false; }
            if (value != quantity) {
                value = quantity; since = now; observations = 1;
                return false;
            }
            observations++;
            return observations >= 2 && now - since >= minStableMs;
        }
    }

    void verifyClick(int i, int actual) {
        if (pending != i || actual != current[i] + 1 || actual > target[i])
            throw new IllegalStateException("CLICK_NOT_VERIFIED");
        current[i] = actual;
        pending = -1;
    }

    void startFinal() {
        if (nextIndex() != -1) throw new IllegalStateException("TARGET_NOT_REACHED");
        finalStarted = true;
    }

    void verifyFinal(int i, int actual) {
        if (!finalStarted || i != finalCount || actual != target[i])
            throw new IllegalStateException("FINAL_MISMATCH");
        finalCount++;
    }

    boolean finished() { return finalStarted && finalCount == target.length && pending == -1; }
}
