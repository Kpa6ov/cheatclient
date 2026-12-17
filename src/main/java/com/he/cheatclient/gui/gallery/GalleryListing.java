package com.he.cheatclient.gui.gallery;

import com.he.cheatclient.gallery.GalleryLibrary.Entry;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.text.Collator;
import java.util.*;
import java.util.function.Function;

/** An immutable, virtualizable projection. Only a new snapshot/filter/sort rebuilds it. */
final class GalleryListing {
    static final Locale RU=Locale.forLanguageTag("ru");
    static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("d MMMM uuuu",RU);
    static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm",RU);
    record Group(String title,int start,int end) {}
    final List<Entry> items; final List<Group> groups; final Map<UUID,Integer> positions;
    final int[] counts; final long bytes;
    GalleryListing(List<Entry> all,int tab,int sort,String query,ZoneId zone,LocalDate today,Function<Entry,String> extra) {
        counts=new int[3];String q=query.strip().toLowerCase(RU);var rows=new ArrayList<Entry>();long total=0;
        for(var e:all) {
            counts[0]++;if(e.favorite())counts[1]++;if(e.fight()!=null)counts[2]++;
            if((tab==1&&!e.favorite())||(tab==2&&e.fight()==null))continue;
            if(!q.isEmpty()&&!e.name().toLowerCase(RU).contains(q)){
                String more=e.fight()==null?"":extra.apply(e);
                if(more==null||!more.toLowerCase(RU).contains(q))continue;
            }
            rows.add(e);total=Math.min(Long.MAX_VALUE-total,Math.max(0,e.bytes()))+total;
        }
        Comparator<Entry> order;
        if(sort==2){Collator c=Collator.getInstance(RU);c.setStrength(Collator.SECONDARY);order=Comparator.comparing(Entry::name,c);}
        else {order=Comparator.comparingLong(Entry::modified);if(sort==0)order=order.reversed();}
        rows.sort(order.thenComparing(Entry::id));items=List.copyOf(rows); bytes=total;
        var gr=new ArrayList<Group>();var map=new HashMap<UUID,Integer>();LocalDate last=null;String title="";int start=0;
        for(int i=0;i<rows.size();i++) {
            var e=rows.get(i);map.put(e.id(),i);LocalDate date=sort==2?today:date(e,zone).toLocalDate();
            if(!date.equals(last)){if(i>0)gr.add(new Group(title,start,i));start=i;last=date;
                title=sort==2?"По названию":date.equals(today)?"Сегодня":date.equals(today.minusDays(1))?"Вчера":DATE.format(date);}
        }
        if(!rows.isEmpty())gr.add(new Group(title,start,rows.size()));
        groups=List.copyOf(gr);positions=Map.copyOf(map);
    }
    static ZonedDateTime date(Entry e,ZoneId zone){return Instant.ofEpochMilli(e.modified()).atZone(zone);}
    static String stem(String n){int end=n.lastIndexOf('.');return end<=0?n:n.substring(0,end);}
    static String size(long n){if(n<1024)return n+" Б";if(n<1024*1024)return String.format(RU,"%.1f КБ",n/1024d);
        if(n<1024L*1024*1024)return String.format(RU,"%.1f МБ",n/1048576d);return String.format(RU,"%.1f ГБ",n/1073741824d);}
    List<Entry> freeze(Collection<UUID> selected){return items.stream().filter(e->selected.contains(e.id())).toList();}
    static final class Grid {
        final GalleryListing listing;final GalleryLayout layout;final int[] starts;final int height;
        Grid(GalleryListing l,GalleryLayout k){listing=l;layout=k;starts=new int[l.groups.size()+1];int at=0;
            for(int i=0;i<l.groups.size();i++){starts[i]=at;Group g=l.groups.get(i);int rows=(g.end-g.start+k.cols()-1)/k.cols();
                at+=54+rows*k.rowH()-12;}starts[l.groups.size()]=at;height=at+18;}
        int first(int scroll){int at=Arrays.binarySearch(starts,scroll);return Math.max(0,at>=0?at:-at-2);}
        int top(UUID id){Integer i=listing.positions.get(id);if(i==null)return 0;
            int lo=0,hi=listing.groups.size();while(lo<hi){int m=(lo+hi)>>>1;if(listing.groups.get(m).end<=i)lo=m+1;else hi=m;}
            return starts[lo]+54+(i-listing.groups.get(lo).start)/layout.cols()*layout.rowH();}
    }
}