package com.he.cheatclient.statistics;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * One account selection. All selections share the same ordered IO executor, so
 * A -> B -> A never reads account A ahead of its previous flush. The owner polls
 * an already-completed future; neither loading nor writing blocks a game tick.
 */
final class StatisticsFiles {
    private final StatisticsStore store;
    private final Executor io;
    private final Consumer<Exception> warning;
    private CompletableFuture<StatisticsLedger.Book> initial;
    private StatisticsLedger.Book pending;
    private boolean draining,conflict;
    private long submitted,saved;

    StatisticsFiles(Path directory,String account,Executor io,Consumer<Exception> warning) {
        this.io=io;
        this.warning=warning;
        store=new StatisticsStore(directory,account);
        initial=CompletableFuture.supplyAsync(()->{
            try { return store.load(); }
            catch(IOException e) { throw new IllegalStateException(e); }
        },io);
    }

    boolean loaded() { return initial!=null && initial.isDone(); }

    StatisticsLedger.Book take() {
        if(!loaded())throw new IllegalStateException("profile not ready");
        var book=initial.getNow(null);
        initial=null;
        saved=submitted=book==null?0:book.revision();
        return book;
    }

    synchronized boolean dirty(long revision) { return !conflict && revision>submitted; }
    synchronized boolean conflict() { return conflict; }

    void offer(StatisticsLedger.Book book) {
        synchronized(this) {
            if(!dirty(book.revision()))return;
            submitted=book.revision();
            pending=book; // Coalesce intermediate snapshots, never mutate an in-flight one.
            if(draining)return;
            draining=true;
        }
        io.execute(this::drain);
    }

    private void drain() {
        for(;;) {
            StatisticsLedger.Book next;
            synchronized(this) {
                next=pending;
                pending=null;
                if(next==null || conflict) {
                    draining=false;
                    return;
                }
            }
            try {
                store.save(next);
                synchronized(this) { saved=next.revision(); }
            } catch(Exception failure) {
                synchronized(this) {
                    if(failure instanceof StatisticsStore.Conflict)conflict=true;
                    if(pending==null)submitted=saved; // allow retry, even without a new event
                }
                warning.accept(failure);
            }
        }
    }
}
