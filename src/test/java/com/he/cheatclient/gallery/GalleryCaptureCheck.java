package com.he.cheatclient.gallery;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Exercise the actual production notification decision logic without touching files, OS input or a game. */
public final class GalleryCaptureCheck {
    private static int checks, permutations;
    private static final Path SHOT=Path.of("fixture.png");
    private static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
    private static Consumer<String> wrap(GalleryReceipt.Order order,boolean eligible,Consumer<String> fallback,
            BiConsumer<Path,Consumer<String>> index,Executor client,Predicate<String> toast) {
        return GalleryReceipt.wrap(order,eligible,fallback,m->m.startsWith("ok")?SHOT:null,index,client,toast);
    }

    private static void order(List<Integer> indices,int at) {
        if(at<indices.size()){
            for(int i=at;i<indices.size();i++){
                Collections.swap(indices,i,at);order(indices,at+1);Collections.swap(indices,i,at);
            }
            return;
        }
        GalleryReceipt.Order o=new GalleryReceipt.Order();
        List<Consumer<String>> done=new ArrayList<>();
        List<String> vanilla=new ArrayList<>(), cards=new ArrayList<>();
        for(int i=0;i<indices.size();i++){
            int id=i;
            var receiver=wrap(o,true,vanilla::add,(path,next)->{
                check(path.equals(SHOT),"success evidence");done.add(next);
            },Runnable::run,e->{check(("entry"+id).equals(e),"different request's screenshot");cards.add(e);return true;});
            receiver.accept("ok"+i);receiver.accept("ok"+i);
        }
        int latest=-1;
        for(int i:indices){
            int n=cards.size(),v=vanilla.size();
            done.get(i).accept("entry"+i);
            done.get(i).accept("entry"+i);
            if(i>latest){
                latest=i; check(cards.size()==n+1 && vanilla.size()==v,"fresh rich once");
            } else {
                check(cards.size()==n && vanilla.size()==v+1 && vanilla.get(v).equals("ok"+i),"late receipt fallback once");
            }
            check(cards.getLast().equals("entry"+latest),"later keypress stays selected");
        }
        check(cards.size()+vanilla.size()==indices.size(),"one output per save");
        permutations++;
    }

    public static void main(String[] args) {
        order(new ArrayList<>(List.of(0,1,2,3,4)),0);
        List<String> vanilla=new ArrayList<>();
        var o=new GalleryReceipt.Order();
        wrap(o,true,vanilla::add,(p,next)->{throw new AssertionError("not a success");},Runnable::run,e->true).accept("write failed");
        check(vanilla.equals(List.of("write failed")),"error not replaced");
        for(boolean enabled:List.of(false,true)){
            for(int mode=0;mode<7;mode++){
                final int m=mode;vanilla.clear();int[] seen={0,0};
                var r=wrap(o,enabled,vanilla::add,(p,next)->{
                    seen[0]++;
                    if(m==1)throw new RejectedExecutionException();
                    next.accept(m==2?null:"entry");
                    if(m==6)throw new RejectedExecutionException();
                }, runnable->{if(m==3)throw new RejectedExecutionException();runnable.run();},e->{
                    if(m==4)return false;
                    if(m==5)throw new IllegalStateException();
                    seen[1]++;return true;
                });
                r.accept("ok");r.accept("failed late");
                check(seen[0]==1,"each saved callback linked once even with notifications off");
                check(vanilla.size()+seen[1]==1,"neither lost nor double for "+enabled+"/"+m);
            }
        }
        // Capture association belongs to the originating request, not the current world at completion.
        List<String> links=new ArrayList<>();
        String[] scope={"A/fight-1"};
        List<Runnable> pending=new ArrayList<>();
        for (String id:List.of("A/fight-1","B/fight-2")) {
            scope[0]=id;
            final String frozen=scope[0];
            var r=wrap(o,true,vanilla::add,(p,cb)->pending.add(()->{links.add(frozen);cb.accept(frozen);}),
                Runnable::run,e->true);
            r.accept("ok");
        }
        scope[0]="unrelated";pending.get(1).run();pending.get(0).run();
        check(links.equals(List.of("B/fight-2","A/fight-1")),"request association lost");
        System.out.println("GalleryCaptureCheck PASS: "+checks+" checks; "+permutations+" callback permutations, vanilla/disabled/rejected/changed-scope/late/duplicate routes.");
    }
}
