package com.he.cheatclient.gallery;

import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Per-keypress, one-shot receipt. The shelf tracks presentation order, not file or callback timestamps. */
final class GalleryReceipt {
    static final class Order {
        private long issued, shown;
        synchronized long issue() { return ++issued; }
        synchronized <E> boolean present(long request,E entry,Predicate<E> show) {
            if(entry==null || request<=shown || !show.test(entry))return false;
            shown=request;return true;
        }
    }

    static <T,E> Consumer<T> wrap(Order order,boolean eligible,Consumer<T> vanilla,
            Function<T,Path> success,BiConsumer<Path,Consumer<E>> index,Executor client,Predicate<E> toast) {
        long request=order.issue();
        AtomicBoolean consumed=new AtomicBoolean(), decided=new AtomicBoolean();
        return message->{
            if(!consumed.compareAndSet(false,true))return;
            Path path;
            try { path=success.apply(message); }
            catch(RuntimeException unavailable) {vanilla.accept(message);return;}
            if(path==null){vanilla.accept(message);return;}
            if(!eligible)vanilla.accept(message);
            Runnable fallback=()->{
                if(eligible && decided.compareAndSet(false,true))vanilla.accept(message);
            };
            try {
                index.accept(path,entry->{
                    if(!eligible)return;
                    try {
                        client.execute(()->{
                            if(!decided.compareAndSet(false,true))return;
                            boolean shown=false;
                            try {shown=order.present(request,entry,toast);}
                            catch(RuntimeException unavailable){/* keep the original open-file message */}
                            if(!shown)vanilla.accept(message);
                        });
                    } catch(RuntimeException unavailable){fallback.run();}
                });
            } catch(RuntimeException unavailable){fallback.run();}
        };
    }
    private GalleryReceipt() {}
}
