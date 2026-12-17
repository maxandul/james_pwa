package ch.james.runner;

import java.util.Arrays;

/** Bounded total-target plan. No item may be removed; no unknown click may be retried. */
final class RunnerPlan {
    private final int[] target, current;
    private int attempts, pending = -1, baselineCount, finalCount;
    private boolean finalStarted;

    RunnerPlan(int[] target) {
        this.target = target.clone();
        current = new int[target.length];
        Arrays.fill(current, -1);
        if (target.length != 3 || Arrays.stream(target).anyMatch(v -> v < 1 || v > 6) ||
            Arrays.stream(target).sum() > 6) throw new IllegalArgumentException("INVALID_TARGET");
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

    int expected(int i) { return current[i]; }
    int attempts() { return attempts; }

    void claimClick(int i, int actual) {
        if (i < 0 || i != nextIndex() || actual != current[i] || attempts >= 6)
            throw new IllegalStateException("PRECONDITION_CHANGED");
        pending = i;
        attempts++;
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
