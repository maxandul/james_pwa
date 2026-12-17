package ch.james.runner;

final class RunnerPlanTest {
    private static RunnerPlan plan() { return new RunnerPlan(new int[]{2,1,3}); }
    private static void eq(int a, int b) { if (a != b) throw new AssertionError(a + " != " + b); }
    private static void yes(boolean value) { if (!value) throw new AssertionError("expected true"); }
    private static void rejects(Runnable r) {
        try { r.run(); throw new AssertionError("expected rejection"); }
        catch (IllegalStateException expected) { }
    }
    private static void baseline(RunnerPlan p,int a,int b,int c) {
        p.recordBaseline(0,a);p.recordBaseline(1,b);p.recordBaseline(2,c);
    }
    public static void main(String[] args) {
        RunnerPlan full=plan(); baseline(full,2,1,3);eq(full.nextIndex(),-1);eq(full.attempts(),0);
        full.startFinal();full.verifyFinal(0,2);full.verifyFinal(1,1);full.verifyFinal(2,3);yes(full.finished());

        RunnerPlan partial=plan();baseline(partial,1,1,2);eq(partial.nextIndex(),0);
        rejects(()->partial.claimClick(0,0));eq(partial.attempts(),0);
        partial.claimClick(0,1);eq(partial.attempts(),1);
        rejects(()->partial.claimClick(0,1));rejects(()->partial.verifyClick(0,1));
        partial.verifyClick(0,2);eq(partial.nextIndex(),2);
        partial.claimClick(2,2);partial.verifyClick(2,3);eq(partial.attempts(),2);eq(partial.nextIndex(),-1);
        partial.startFinal();partial.verifyFinal(0,2);rejects(()->partial.verifyFinal(1,0));
        partial.verifyFinal(1,1);partial.verifyFinal(2,3);yes(partial.finished());

        RunnerPlan over=plan();over.recordBaseline(0,0);rejects(()->over.recordBaseline(1,2));
        rejects(()->over.nextIndex());eq(over.attempts(),0);
        RunnerPlan empty=plan();baseline(empty,0,0,0);
        int i; while((i=empty.nextIndex())>=0){int q=empty.expected(i);empty.claimClick(i,q);empty.verifyClick(i,q+1);}
        eq(empty.attempts(),6);empty.startFinal();empty.verifyFinal(0,2);empty.verifyFinal(1,1);empty.verifyFinal(2,3);yes(empty.finished());
        System.out.println("RunnerPlan: full, partial, over-target, empty and failure scenarios passed");
    }
}
