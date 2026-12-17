package com.he.cheatclient.gallery;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.IOException;

/** Physical local no-clobber check; synthetic encoded payloads, owned temporary directory only. */
public final class GalleryShotFileCheck {
    private static int n;
    private static void check(boolean ok,String m) {n++;if(!ok)throw new AssertionError(m);}
    private static byte[] encode(int i) {
        byte[] bytes=new byte[60000+i*131]; new Random(i).nextBytes(bytes);return bytes;
    }
    public static void main(String[] args)throws Exception {
        Path root=Files.createTempDirectory("gallery-receipt-").toAbsolutePath().normalize();
        String base="2026-12-17_14.53.55";
        Path protectedFile=root.resolve(base+".png");
        var names=new GalleryShotFile.Names();
        check(names.reserve(base).ordinal()==1 && names.reserve(base).ordinal()==2,"names reserved before scheduling");
        check(names.reserve("2026-12-17_14.53.56").ordinal()==1,"new second");
        Files.writeString(protectedFile,"foreign original",StandardOpenOption.CREATE_NEW);
        var rejected=new GalleryShotFile.Reservation(base,1);
        Set<Path> generated=new HashSet<>();
        ExecutorService pool=Executors.newFixedThreadPool(8);
        try {
            List<Future<GalleryShotFile.Output>> futures=new ArrayList<>();
            for(int i=0;i<32;i++){
                final byte[] bytes=encode(i);
                // Simulate 32 independent workers or clients that all selected the same basename.
                futures.add(pool.submit(()->GalleryShotFile.write(root,rejected,ch->{
                    ByteBuffer b=ByteBuffer.wrap(bytes);while(b.hasRemaining())ch.write(b);return true;
                })));
            }
            for(int i=0;i<futures.size();i++){
                GalleryShotFile.Output result=futures.get(i).get(25,TimeUnit.SECONDS);
                check(generated.add(result.path()),"duplicate publication");
                check(Arrays.equals(encode(i),Files.readAllBytes(result.path())),"bytes not associated with source");
                check(result.sha().equals(GalleryFiles.digest(encode(i))),"receipt SHA");
                check(result.fileId().equals(GalleryFiles.readImage(result.path()).identity()),"published file identity");
            }
            check(Files.readString(protectedFile).equals("foreign original"),"overwrote prior file");
            for(int i=0;i<2;i++) {
                boolean throwing=i==1;
                try {
                    GalleryShotFile.write(root,rejected,ch->{ch.write(ByteBuffer.wrap(new byte[64]));if(throwing)throw new IOException("fixture");return false;});
                    throw new AssertionError("failed encode published");
                }catch(IOException expected){}
            }
            try(var list=Files.list(root)){
                List<Path> all=list.toList();check(all.size()==33,"leaked partial file: "+all.size());
                check(all.stream().noneMatch(p->p.getFileName().toString().endsWith(".part")),"temporary leftovers");
            }
            if(GalleryFiles.WINDOWS){
                var untagged=GalleryShotFile.write(root,rejected,ch->{ch.write(ByteBuffer.wrap(new byte[]{1,2,3,4}));return true;},
                    ignored->{throw new IOException("fixture: volume does not support FileIdInfo");});
                generated.add(untagged.path());check(untagged.fileId()==null&&Arrays.equals(Files.readAllBytes(untagged.path()),new byte[]{1,2,3,4}),
                    "unsupported FileIdInfo blocked original screenshot or falsely identified it");
            }
            System.out.println("GalleryShotFileCheck PASS: "+n+" checks, 32 concurrent conflicting saves, 32 distinct paths, preserved foreign original, 32 exact byte/identity/SHA receipts, partial and thrown encoding failures, no temp leaks; OS "+System.getProperty("os.name"));
        } finally {
            pool.shutdownNow();pool.awaitTermination(25,TimeUnit.SECONDS);
            // Remove only the test's independently recorded results, never a project or user directory.
            for(Path path:generated)Files.deleteIfExists(path);
            Files.deleteIfExists(protectedFile);try{Files.delete(root);}catch(DirectoryNotEmptyException failed){/* evidence remains */}
        }
    }
}
