package dev.oreslang.runtime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.HexFormat;
import static dev.oreslang.runtime.StdinByteFramer.Status.*;

public final class StdinByteFramerProbe {
    private record Result(List<String> records, StdinByteFramer.Status terminal) {}
    private static int cases;
    private static void require(boolean ok) { if (!ok) throw new AssertionError("framing invariant"); }
    private static String hex(byte[] data) { return HexFormat.of().formatHex(data); }
    private static Result oracle(byte[] b, int limit) {
        List<String> out = new ArrayList<>(); int start = 0;
        for (int i = 0; i <= b.length; i++) {
            boolean lf = i < b.length && b[i] == 10;
            if (!lf && i != b.length) continue;
            if (!lf && i == start) break;
            int end = i - (lf && i > start && b[i-1] == 13 ? 1 : 0);
            if (end-start > limit) return new Result(out, QUOTA);
            out.add(hex(Arrays.copyOfRange(b,start,end))); start = i+1;
        }
        return new Result(out, EOF);
    }
    private static void accept(StdinByteFramer f, List<String> out) {
        require(f.hasRecord()); byte[] data = f.record(); out.add(hex(data));
        Arrays.fill(data, (byte)99); require(out.get(out.size()-1).equals(hex(f.record())));
        require(f.feed(new byte[]{1},0,1).equals(new StdinByteFramer.Step(BUSY,0)));
        require(f.finish() == BUSY && f.acknowledge() && !f.acknowledge() && f.record() == null);
    }
    private static StdinByteFramer.Status chunk(StdinByteFramer f, List<String> out, byte[] b, int start, int end) {
        while (start < end) {
            var step = f.feed(b,start,end-start);
            require(step.consumed() > 0 && step.consumed() <= end-start); start += step.consumed();
            if (step.status() == QUOTA) return QUOTA;
            if (step.status() == RECORD) accept(f,out);
            else require(step.status() == NEED_INPUT && start == end);
        }
        return NEED_INPUT;
    }
    private static Result run(byte[] b, int limit, int mask) {
        var f = new StdinByteFramer(limit); List<String> out = new ArrayList<>(); int start=0;
        require(f.feed(b,0,0).status()==NEED_INPUT);
        for (int i=1;i<=b.length;i++) {
            if (i!=b.length && (mask & (1<<(i-1)))==0) continue;
            if (chunk(f,out,b,start,i)==QUOTA) {
                require(f.finish()==QUOTA && f.feed(b,0,b.length).consumed()==0);
                return new Result(out,QUOTA);
            }
            start=i;
        }
        var end=f.finish(); if(end==RECORD){accept(f,out);end=f.finish();}
        require((end==EOF||end==QUOTA)&&f.finish()==end);
        require(f.feed(b,0,b.length).equals(new StdinByteFramer.Step(end,0)));
        return new Result(out,end);
    }
    private static void walk(byte[] b,int remaining) {
        for(int limit=1;limit<=3;limit++) for(int mask=0;mask<(1<<Math.max(0,b.length-1));mask++) {
            require(run(b,limit,mask).equals(oracle(b,limit))); cases++;
        }
        if(remaining>0) for(int v:new int[]{0,10,13,65,194,162,255}) {
            byte[] next=Arrays.copyOf(b,b.length+1);next[b.length]=(byte)v;walk(next,remaining-1);
        }
    }
    public static void main(String[] args) throws java.io.IOException {
        if(args.length>0) {
            var f=new StdinByteFramer(8); List<String> out=new ArrayList<>();byte[] b=new byte[2];int n;
            while((n=System.in.read(b))!=-1) require(chunk(f,out,b,0,n)==NEED_INPUT);
            var end=f.finish();if(end==RECORD){accept(f,out);end=f.finish();}
            require(end==EOF&&out.equals(List.of("f09f9880","","780d")));
            System.out.println("PASS actual OS pipe byte framing"); return;
        }
        walk(new byte[0],4);require(cases==62058);
        byte[] large=new byte[65538];Arrays.fill(large,(byte)65);large[65536]=13;large[65537]=10;
        var f=new StdinByteFramer(65536);require(f.feed(large,0,large.length).status()==RECORD);
        require(f.record().length==65536&&f.acknowledge()&&f.finish()==EOF);
        System.out.println("PASS "+cases+" Java byte framing comparisons");
    }
}
