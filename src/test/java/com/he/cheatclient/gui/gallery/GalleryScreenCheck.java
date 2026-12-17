package com.he.cheatclient.gui.gallery;

import com.he.cheatclient.gallery.GalleryLibrary.Entry;
import com.he.cheatclient.gallery.GalleryLibrary.FightLink;
import java.time.*;
import java.util.*;
import static com.he.cheatclient.gui.gallery.GalleryLayout.R;

public final class GalleryScreenCheck {
    private static int assertions;
    private static void must(boolean yes,String reason){assertions++;if(!yes)throw new AssertionError(reason);}
    private static void close(int a,int b,String what){must(Math.abs(a-b)<=1,what+" "+a+" != "+b);}
    private static final UUID owner=new UUID(1,2),fight=new UUID(2,3);
    private static Entry entry(int i,long timestamp){
        return new Entry(new UUID(3,i),(i%11==0?"Портрет ":"кадр ")+i+".png",400+i,timestamp,720,510,"stamp-"+i,
                i%7==0,i%9==0?new FightLink(owner,"arena",fight):null);}
    public static void main(String[] args) {
        ZoneId zone=ZoneId.of("Europe/Amsterdam");LocalDate today=LocalDate.of(2026,10,26);
        var all=new ArrayList<Entry>();long end=today.atTime(22,0).atZone(zone).toInstant().toEpochMilli();
        for(int i=0;i<20003;i++)all.add(entry(i,end-(i/23)*3_600_000L));
        var empty=new GalleryListing(List.of(),0,0,"",zone,today,e->"");must(empty.items.isEmpty()&&empty.groups.isEmpty(),"empty");
        ArrayList<GalleryListing> versions=new ArrayList<>();
        for(int tab=0;tab<3;tab++)for(int sort=0;sort<3;sort++)for(String query:List.of("","  пОрТрЕт ","СОПЕРНИК","нет такого")){
            int kind=tab;GalleryListing l=new GalleryListing(all,tab,sort,query,zone,today,e->"Арена Соперник");
            versions.add(l);String q=query.strip().toLowerCase(GalleryListing.RU);
            long n=all.stream().filter(e->(kind!=1||e.favorite())&&(kind!=2||e.fight()!=null))
                    .filter(e->e.name().toLowerCase(GalleryListing.RU).contains(q)||e.fight()!=null&&"арена соперник".contains(q)).count();
            must(l.items.size()==n,"same visible population");must(l.bytes==l.items.stream().mapToLong(Entry::bytes).sum(),"exact footer sum");
            must(l.counts[0]==20003&&l.counts[1]==2858&&l.counts[2]==2223,"global tab counters");
            for(int i=1;i<l.items.size();i++)if(sort!=2)must(sort==0?l.items.get(i).modified()<=l.items.get(i-1).modified():
                    l.items.get(i).modified()>=l.items.get(i-1).modified(),"temporal monotonicity");
            int at=0;for(var g:l.groups){must(g.start()==at&&g.end()>at,"partition");at=g.end();}must(at==n,"last group");
            if(sort==2&&n>0)must(l.groups.size()==1&&l.groups.getFirst().title().equals("По названию"),"alphabetical group");
        }
        GalleryListing whole=versions.getFirst(),favs=versions.get(12);
        Set<UUID> marked=Set.of(all.get(0).id(),all.get(1).id(),all.get(7).id());
        var frozen=favs.freeze(marked);
        must(frozen.size()==2&&frozen.stream().allMatch(Entry::favorite),"hidden ID never included");
        try{frozen.clear();throw new AssertionError("mutable confirmation");}catch(UnsupportedOperationException ok){}
        all.set(0,new Entry(all.getFirst().id(),"replaced.png",11,12,100,100,"replacement",true,null));
        must(frozen.stream().anyMatch(e->e.stamp().equals("stamp-0"))&&frozen.stream().noneMatch(e->e.name().equals("replaced.png")),"confirmation snapshots revisions");
        var dst=LocalDate.of(2026,10,25);long a=dst.atTime(2,15).atZone(zone).withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
        long b=dst.atTime(2,15).atZone(zone).withLaterOffsetAtOverlap().toInstant().toEpochMilli();
        var dates=new GalleryListing(List.of(entry(1,a),entry(2,b),entry(3,end)),0,0,"",zone,today,e->"");
        must(dates.groups.size()==2&&dates.groups.get(1).title().equals("Вчера")&&dates.groups.get(1).end()-dates.groups.get(1).start()==2,"DST duplicate hour is one local day");
        must(GalleryListing.stem("кадр.2026.png").equals("кадр.2026")&&GalleryListing.stem(".hidden").equals(".hidden"),"names");
        int[][] css={{1480,930,41,170,1018,642},{980,600,17,186,637,500},{640,560,10,225,620,364}};
        for(int[] r:css){GalleryLayout l=GalleryLayout.fit(r[0],r[1],1,1,3);R v=l.feed(0);
            close(v.x(),r[2],"HTML feed X");close(v.y(),r[3],"HTML feed Y");close(v.w(),r[4],"HTML width");close(v.h(),r[5],"HTML height");
            must(l.foot(l.pageMax()).bottom()<=l.h(),"footer reachable");
        }
        must(GalleryLayout.onAccent(0xffb39aff)==0xff000000&&GalleryLayout.onAccent(0xff24173e)==0xffffffff,"opposing text colours on light/dark accents");
        int windows=0,probes=0;Random rnd=new Random(122617);
        for(int width:new int[]{320,480,640,649,650,651,800,959,960,961,980,1121,1210,1211,1264,1480,1600,1920})
            for(int height:new int[]{240,335,560,600,681,930,1080})for(int g=1;g<=4;g++)for(int cols=2;cols<=4;cols++){
                var l=GalleryLayout.fit((width+g-1)/g,(height+g-1)/g,g,1,cols);windows++;
                must(l.photoW()>0&&l.photoH()>0&&l.feedH()>0&&l.bar(0).bottom()==l.feed(0).y()&&l.foot(0).y()==l.feed(0).bottom(),"disjoint regions");
                GalleryListing.Grid grid=new GalleryListing.Grid(whole,l);
                for(int trial=0;trial<14;trial++){int p=rnd.nextInt(grid.height);
                    int i=grid.first(p);must(i<=whole.groups.size()&&(i==whole.groups.size()||grid.starts[i]<=p&&p<grid.starts[i+1]),"virtual group lookup");
                    Entry row=whole.items.get(rnd.nextInt(whole.items.size()));int yp=grid.top(row.id());int k=grid.first(yp),idx=whole.positions.get(row.id());
                    must(k<whole.groups.size()&&whole.groups.get(k).start()<=idx&&idx<whole.groups.get(k).end(),"direct reveal");
                    R m=GalleryLayout.clampMenu(rnd.nextInt(3000)-500,rnd.nextInt(2000)-300,222,252,l.w(),l.h());
                    must(m.x()>=0&&m.y()>=0&&m.right()<=l.w()&&m.bottom()<=l.h(),"context edges");
                    R clipped=new R(m.x()-20,m.y()-5,m.w()/2,m.h()).crop(m);must(m.has(clipped.cx(),clipped.cy()),"clip includes only inside");probes++;
                }
            }
        System.out.printf("GalleryScreenCheck PASS: %d assertions, %d responsive layouts, %d scroll/menu/reveal placements, 36 projections of 20003 indexed rows, 3 HTML samples, frozen visible membership, DST, immutability.%n",assertions,windows,probes);
    }
}
