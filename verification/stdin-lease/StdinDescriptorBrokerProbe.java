import dev.oreslang.runtime.StdinDescriptorBroker;
import dev.oreslang.runtime.StdinLeaseHost;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import static dev.oreslang.runtime.StdinDescriptorBroker.Action.*;
import static dev.oreslang.runtime.StdinDescriptorBroker.Completion.*;
import static dev.oreslang.runtime.StdinLeaseHost.Kind.*;
import static dev.oreslang.runtime.StdinLeaseHost.Status.*;

public class StdinDescriptorBrokerProbe {
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    private static void actualPipe() throws java.io.IOException {
        var broker=new StdinDescriptorBroker(8,2);var old=broker.claim(READ).token();
        check(broker.request(old).status()==PENDING);var first=broker.drive();check(first.action()==READ_CHUNK);
        check(broker.cancel(old));var active=broker.claim(STREAM).token();
        check(broker.request(active).status()==PENDING&&broker.drive().action()==IDLE);
        byte[] buf=new byte[2];int n=System.in.read(buf);check(n>0);
        check(broker.completeChunk(first.ticket(),Arrays.copyOf(buf,n),false)==ACCEPTED);
        String[] expected={"😀","","x\r"};int seen=0;
        for(int i=0;i<32;i++){
            var d=broker.drive();
            if(d.action()==READ_CHUNK){
                n=System.in.read(buf);check(broker.completeChunk(d.ticket(),n<0?null:Arrays.copyOf(buf,n),false)==ACCEPTED);continue;
            }
            check(d.action()==PUBLISHED);var r=broker.poll(active);
            if(r.status()==EOF){check(seen==3);broker.revoke();check(broker.quiescent());System.out.println("PASS actual broker OS pipe with cancelled first read");return;}
            check(r.status()==RECORD&&seen<3&&r.record().equals(expected[seen++]));check(broker.request(active).status()==PENDING);
        }
        throw new AssertionError("pipe did not finish");
    }
    public static void main(String[] args) throws java.io.IOException {
        if(args.length>0){actualPipe();return;}
        byte[] input="😀\r\n\nlast".getBytes(StandardCharsets.UTF_8);
        for(int cut=1;cut<6;cut++) {
            var b=new StdinDescriptorBroker(8,16); var a=b.claim(STREAM).token();
            check(b.request(a).status()==PENDING); var t=b.drive(); check(t.action()==READ_CHUNK);
            check(b.drive().action()==IDLE && b.cancel(a));
            byte[] prefix=Arrays.copyOf(input,cut);
            check(b.completeChunk(t.ticket(),prefix,false)==ACCEPTED); Arrays.fill(prefix,(byte)99);
            check(b.drive().action()==IDLE && b.retainedBytes()==cut);
            var s=b.claim(STREAM).token(); check(b.request(s).status()==PENDING);
            var u=b.drive(); check(u.action()==READ_CHUNK && u.ticket()!=t.ticket());
            check(b.completeChunk(t.ticket(),new byte[]{10},false)==STALE);
            check(b.completeChunk(u.ticket(),Arrays.copyOfRange(input,cut,input.length),false)==ACCEPTED);
            check(b.drive().action()==PUBLISHED && b.poll(a).status()==STALE_LEASE);
            var r=b.poll(s); check(r.status()==RECORD && r.record().equals("😀"));
            check(b.request(s).status()==PENDING && b.drive().action()==PUBLISHED);
            r=b.poll(s); check(r.status()==RECORD && r.record().isEmpty());
            check(b.request(s).status()==PENDING); var v=b.drive(); check(v.action()==READ_CHUNK);
            check(b.completeChunk(v.ticket(),null,false)==ACCEPTED && b.drive().action()==PUBLISHED);
            r=b.poll(s); check(r.status()==RECORD && r.record().equals("last"));
            check(b.request(s).status()==PENDING && b.drive().action()==PUBLISHED && b.poll(s).status()==EOF);
            b.revoke();check(b.quiescent() && b.retainedBytes()==0);
        }
        var x=new StdinDescriptorBroker(8,4);var y=new StdinDescriptorBroker(8,4);
        var a=x.claim(READ).token();var b=y.claim(READ).token();x.request(a);y.request(b);
        var p=x.drive();var q=y.drive();check(p.ticket()!=q.ticket());
        check(x.completeChunk(q.ticket(),new byte[]{10},false)==STALE);
        x.revoke();check(!x.quiescent());check(x.completeChunk(p.ticket(),input,false)==ACCEPTED && x.quiescent());
        check(y.completeChunk(q.ticket(),input,false)==ACCEPTED && y.poll(b).status()==SOURCE_FAILURE);
        y.revoke();check(y.quiescent());
        var z=new StdinDescriptorBroker(8,8);var l=z.claim(READ).token();z.request(l);var c=z.drive();
        check(z.completeChunk(c.ticket(),new byte[]{65},false)==ACCEPTED);z.revoke();check(z.quiescent() && z.retainedBytes()==0);
        var bad=new StdinDescriptorBroker(8,8);var k=bad.claim(READ).token();bad.request(k);var w=bad.drive();
        check(bad.completeChunk(w.ticket(),new byte[]{(byte)255,10,115,101,99,114,101,116},false)==ACCEPTED);
        check(bad.drive().action()==PUBLISHED && bad.retainedBytes()==0 && bad.poll(k).status()==INVALID_RECORD);
        check(bad.request(bad.claim(READ).token()).status()==INVALID_RECORD&&bad.drive().action()==IDLE);
        System.out.println("PASS 5 split/cancel histories, defensive copy, cross/stale tickets, EOF, revoke, quota, UTF-8");
    }
}
