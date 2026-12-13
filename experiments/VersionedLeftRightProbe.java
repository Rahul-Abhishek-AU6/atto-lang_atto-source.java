import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

// HOST_ONLY: fixed slots, immutable scalar copy-out, cooperative repair.
// Revisions are scoped to a store incarnation; not guest lowering.
public final class VersionedLeftRightProbe {
    record Snapshot(long revision, long value) {}
    enum Publish { PUBLISHED, STALE, EXHAUSTED, REPAIR_PENDING, BUSY }
    enum Step { IDLE, WAITING, REPAIRED, BUSY }
    static final class Store {
        private final AtomicLongArray tickets;
        private final AtomicInteger active = new AtomicInteger();
        private final AtomicBoolean gate = new AtomicBoolean();
        private final Snapshot[] replicas;
        private boolean pending, watching;
        private int old, cursor;
        private long observed;
        Store(int slots, long revision, long value) {
            if (slots <= 0) throw new IllegalArgumentException("slots");
            tickets = new AtomicLongArray(slots);
            Snapshot initial = new Snapshot(revision,value);
            replicas = new Snapshot[]{initial,initial};
        }
        Snapshot tryRead(int id) {
            if (id < 0 || id >= tickets.length()) return null;
            long t=tickets.get(id);
            if ((t&1)!=0 || Long.compareUnsigned(t,-2L)>=0 || !tickets.compareAndSet(id,t,t+1)) return null;
            try { return replicas[active.get()]; }
            finally { tickets.set(id,t+2); }
        }
        Publish tryPublishIf(long expected,long value) {
            if (!gate.compareAndSet(false,true)) return Publish.BUSY;
            try {
                int side=active.get();
                long revision=replicas[side].revision();
                if(expected!=revision) return Publish.STALE;
                if(revision==-1L) return Publish.EXHAUSTED;
                if(pending) return Publish.REPAIR_PENDING;
                old=side;
                replicas[1-old]=new Snapshot(revision+1,value);
                cursor=0; watching=false; pending=true;
                active.set(1-old);
                return Publish.PUBLISHED;
            } finally { gate.set(false); }
        }
        Step tryStep() {
            if(!gate.compareAndSet(false,true)) return Step.BUSY;
            try {
                if(!pending) return Step.IDLE;
                while(cursor<tickets.length()) {
                    if(!watching) {observed=tickets.get(cursor); watching=true;}
                    if((observed&1)!=0 && tickets.get(cursor)==observed) return Step.WAITING;
                    cursor++; watching=false;
                }
                replicas[old]=replicas[1-old]; pending=false;
                return Step.REPAIRED;
            } finally {gate.set(false);}
        }
    }
    static void check(boolean yes) { if(!yes) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        Store s=new Store(2,0,0);
        Snapshot old=s.tryRead(0); check(old.revision()==0 && old.value()==0);
        check(s.tryPublishIf(0,1)==Publish.PUBLISHED);
        check(s.tryPublishIf(1,2)==Publish.REPAIR_PENDING);
        check(s.tryPublishIf(0,99)==Publish.STALE);
        check(s.tryStep()==Step.REPAIRED);
        check(s.tryPublishIf(1,0)==Publish.PUBLISHED);
        check(s.tryStep()==Step.REPAIRED);
        check(s.tryPublishIf(old.revision(),99)==Publish.STALE);
        check(s.tryRead(0).equals(new Snapshot(2,0)) && s.tryRead(2)==null);
        Store e=new Store(1,-2L,7);
        check(e.tryPublishIf(-2L,8)==Publish.PUBLISHED && e.tryStep()==Step.REPAIRED);
        check(e.tryPublishIf(-1L,9)==Publish.EXHAUSTED && e.tryRead(0).equals(new Snapshot(-1L,8)));
        Store counter=new Store(2,0,0);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var futures=new java.util.ArrayList<Future<?>>();
            for(int id=0;id<2;id++) { final int slot=id; futures.add(pool.submit(()-> {
                for(int i=0;i<10000;i++) {
                    for(;;) {
                        Snapshot snap=counter.tryRead(slot); check(snap!=null && snap.value()==snap.revision());
                        Publish result=counter.tryPublishIf(snap.revision(),snap.value()+1);
                        if(result==Publish.PUBLISHED) break;
                        check(result!=Publish.EXHAUSTED); counter.tryStep(); Thread.yield();
                    }
                    counter.tryStep();
                }
            })); }
            for(var f:futures) f.get(20,TimeUnit.SECONDS);
            counter.tryStep(); check(counter.tryRead(0).equals(new Snapshot(20000,20000)));
        } finally {pool.shutdownNow();}
        System.out.println("PASS: stale/ABA rejection, repair barrier, u64 exhaustion, 20000 competing increments");
    }
}
