package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.render.FightTracker;
import com.he.cheatclient.statistics.Statistics;
import net.minecraft.client.MinecraftClient;

/** Binds the screen to the existing ledger and the registered tracker's settings. */
public final class StatisticsCenterRuntime {
    private static long saveAt;

    private StatisticsCenterRuntime() {}
    public static void install() {
        CenterData.bind(new CenterData.Source() {
            @Override public CenterData.Snapshot snapshot() { return Statistics.snapshot(); }
            @Override public CenterData.Settings settings() {
                FightTracker tracker=tracker();
                return tracker==null?null:tracker.centerSettings();
            }
            @Override public boolean settings(CenterData.Settings value) {
                MinecraftClient client=MinecraftClient.getInstance();
                FightTracker tracker=tracker();
                if (client==null || !client.isOnThread() || value==null || tracker==null) return false;
                if (!value.equals(tracker.centerSettings())) {
                    tracker.centerSettings(value);
                    saveAt=System.nanoTime()+350_000_000L;
                }
                return true;
            }
            @Override public CenterData.Style style() {
                FightTracker tracker=tracker();
                return tracker==null?CenterData.Source.super.style():tracker.centerStyle();
            }
        });
    }
    private static FightTracker tracker() {
        return CheatClient.MODULES==null?null:CheatClient.MODULES.get(FightTracker.class);
    }
    public static void tick() {
        if (saveAt!=0 && System.nanoTime()-saveAt>=0 && CheatClient.CONFIG!=null) {
            saveAt=0;
            CheatClient.CONFIG.save();
        }
    }
}
