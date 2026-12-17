package com.he.cheatclient.gui.gallery;

import com.he.cheatclient.gallery.GalleryLibrary;
import com.he.cheatclient.gui.statistics.CenterData;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class GalleryLinksCheck {
    public static void main(String[] args) {
        UUID account = UUID.fromString("12345678-1000-2000-8000-000000000001");
        UUID other = UUID.fromString("12345678-1000-2000-8000-000000000002");
        UUID fight = UUID.fromString("12345678-1000-2000-8000-000000000003");
        UUID absent = UUID.fromString("12345678-1000-2000-8000-000000000004");
        String server = "arena.invalid:25565", transfer = "backend.invalid:25565";
        var side = new CenterData.Side(0,0,0,0,0,0,false,false);
        var row = new CenterData.Fight(fight.toString(), Instant.EPOCH, 0, server, CenterData.Outcome.UNKNOWN,
                side, List.of(), List.of());
        var decoy = new CenterData.Fight(fight.toString(), Instant.EPOCH, 0, transfer, CenterData.Outcome.WIN,
                side, List.of(), List.of());
        int probes = 0;
        for (boolean open : new boolean[]{true,false})
            for (boolean history : new boolean[]{true,false})
                for (boolean exists : new boolean[]{true,false})
                    for (UUID owner : List.of(account,other))
                        for (UUID id : List.of(fight,absent))
                            for (String location : List.of(server,transfer,"other.invalid")) {
                                var snap = new CenterData.Snapshot(account.toString(),"Test",open,1,
                                        List.of(server,transfer),exists ? List.of(decoy,row):List.of(),
                                        List.of(),Map.of(),null);
                                var link = new GalleryLibrary.FightLink(owner,location,id);
                                var expected = open && history && exists && owner.equals(account) && id.equals(fight)
                                        ? location.equals(server) ? row : location.equals(transfer) ? decoy : null : null;
                                if (GalleryLinks.resolve(snap,link,history) != expected)
                                    throw new AssertionError("incorrect battle linkage: " + probes);
                                if (GalleryLinks.resolve(snap,null,history) != null)
                                    throw new AssertionError("old screenshot without link");
                                probes += 2;
                            }
        if (GalleryLinks.resolve(null,new GalleryLibrary.FightLink(account,server,fight),true) != null)
            throw new AssertionError("unavailable source");
        var snapshot = new CenterData.Snapshot(account.toString(),"Test",true,1,List.of(server),
                List.of(row),List.of(),Map.of(),null);
        var link = new GalleryLibrary.FightLink(account,server,fight);
        if (GalleryLinks.resolve(snapshot,link,true,Instant.EPOCH) != null)
            throw new AssertionError("clock rolled back before this fight's day");
        if (GalleryLinks.resolve(snapshot,link,true,Instant.EPOCH.plusNanos(1)) != row)
            throw new AssertionError("exact accessible historical row should resolve");
        System.out.println("GalleryLinksCheck PASS: " + (probes+3) + " assertions");
    }
}