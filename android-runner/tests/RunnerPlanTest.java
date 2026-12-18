package ch.james.runner;

final class RunnerPlanTest {
    private static RunnerPlan plan() { return new RunnerPlan(new int[]{2,1,3}); }
    private static void eq(int a, int b) { if (a != b) throw new AssertionError(a + " != " + b); }
    private static void yes(boolean value) { if (!value) throw new AssertionError("expected true"); }
    private static void rejects(Runnable r) {
        try { r.run(); throw new AssertionError("expected rejection"); }
        catch (IllegalStateException expected) { }
    }
    private static void invalid(int[] target) {
        try { new RunnerPlan(target); throw new AssertionError("expected invalid target"); }
        catch (IllegalArgumentException expected) { }
    }
    private static void baseline(RunnerPlan p,int a,int b,int c) {
        p.recordBaseline(0,a);p.recordBaseline(1,b);p.recordBaseline(2,c);
    }
    public static void main(String[] args) {
        RunnerPlan single=new RunnerPlan(new int[]{2});single.recordBaseline(0,1);
        single.claimClick(0,1);single.verifyClick(0,2);eq(single.nextIndex(),-1);
        single.startFinal();single.verifyFinal(0,2);yes(single.finished());
        RunnerPlan two=new RunnerPlan(new int[]{1,3});two.recordBaseline(0,1);two.recordBaseline(1,3);
        eq(two.nextIndex(),-1);two.startFinal();two.verifyFinal(0,1);two.verifyFinal(1,3);yes(two.finished());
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
        // A lagging server/widget can keep showing the old count. In particular, it cannot
        // advance the plan or authorize a second click before verification.
        RunnerPlan lag=plan(); baseline(lag,0,0,0);lag.claimClick(0,0);
        yes(!lag.observePendingClick(0,0));yes(lag.observePendingClick(0,1));
        yes(!lag.observePendingClick(0,0));rejects(()->lag.nextIndex());
        rejects(()->lag.claimClick(0,0));rejects(()->lag.observePendingClick(0,2));
        eq(lag.attempts(),1);yes(lag.observePendingClick(0,1));
        lag.verifyClick(0,1);eq(lag.nextIndex(),0);eq(lag.expected(0),1);

        RunnerPlan.StableRead read = new RunnerPlan.StableRead();
        yes(!read.observe(1,1000,8000));yes(!read.observe(1,2000,8000));
        read.reset();yes(!read.observe(1,7000,8000));yes(!read.observe(1,9000,8000));
        yes(!read.observe(0,10000,8000));yes(!read.observe(1,11000,8000));
        yes(!read.observe(1,18999,8000));yes(read.observe(1,19000,8000));
        read.reset();yes(!read.observe(1,20000,5000));yes(read.observe(1,25000,5000));
        int[] expanded={8,4,3,3,2,2,1,1,1,1,1,1};
        RunnerPlan large=new RunnerPlan(expanded);
        for(int j=0;j<expanded.length;j++) large.recordBaseline(j,0);
        eq(large.missing(),28);
        while((i=large.nextIndex())>=0){int q=large.expected(i);large.claimClick(i,q);large.verifyClick(i,q+1);}
        eq(large.attempts(),28);large.startFinal();
        for(int j=0;j<expanded.length;j++) large.verifyFinal(j,expanded[j]);
        yes(large.finished());
        invalid(new int[13]);invalid(new int[]{9});invalid(new int[]{8,8,8,8});
        RunnerPlan already=new RunnerPlan(new int[]{8});already.recordBaseline(0,8);eq(already.missing(),0);eq(already.attempts(),0);
        System.out.println("RunnerPlan: full, partial, over-target, empty, delayed UI and failure scenarios passed");
    }
}
