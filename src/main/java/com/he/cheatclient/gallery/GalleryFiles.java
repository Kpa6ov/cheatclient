package com.he.cheatclient.gallery;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinNT;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

/** Local image operations. Never truncate an existing destination; confirm identity under a Windows file lease. */
final class GalleryFiles {
    private GalleryFiles() {}
    static final boolean WINDOWS = File.separatorChar == '\\';
    private static final ThreadLocal<Path> VERIFYING_MOVE = new ThreadLocal<>();
    private static int readSharing(Path p){return p.equals(VERIFYING_MOVE.get()) ? 1|4 : 1;}
    private static final Pattern DEVICE = Pattern.compile("(?i)(?:CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|CLOCK\\$|(?:COM|LPT)[0-9¹²³])(?:[ .].*)?");
    static IOException deny(String reason) { return new IOException(reason); }
    static String name(String raw) throws IOException {
        if (raw == null || raw.isBlank() || raw.length() > 235 || raw.startsWith(".") || raw.endsWith(" ") ||
                raw.endsWith(".") || DEVICE.matcher(raw).matches() || raw.chars().anyMatch(c -> c < 32 || c == 127 ||
                Character.getType(c)==Character.FORMAT || "<>:\"/\\|?*".indexOf(c)>=0))
            throw deny("Недопустимое имя файла");
        return raw;
    }
    static String ext(String name) throws IOException {
        int i = name.lastIndexOf('.');
        if (i <= 0) throw deny("Неизвестный формат снимка");
        String ext = name.substring(i).toLowerCase(Locale.ROOT);
        if (!Set.of(".png",".jpeg",".jpg",".webp").contains(ext)) throw deny("Неизвестный формат снимка");
        return ext;
    }
    static String renameTo(String current, String input) throws IOException {
        String e=ext(current); String value=name(input);
        // A filename entered with a different supported suffix is an error, not a format conversion.
        if (value.toLowerCase(Locale.ROOT).endsWith(e)) return value;
        if (value.matches("(?i).*\\.(?:png|jpe?g|webp)$")) throw deny("Расширение снимка менять нельзя");
        return name(value+current.substring(current.lastIndexOf('.')));
    }
    static String alternate(String proposed,int retry) throws IOException {
        if(retry==0) return name(proposed);
        int dot=proposed.lastIndexOf('.');
        String suffix=" ("+(retry+1)+")"+proposed.substring(dot);
        int cut=Math.min(dot,235-suffix.length());
        if(cut>0 && Character.isHighSurrogate(proposed.charAt(cut-1))) cut--;
        return name(proposed.substring(0,cut)+suffix);
    }

    /** Reject network/device paths before any probes. Reject reparse points (including cloud recall points). */
    static Path local(Path p) throws IOException {
        if (p==null || p.getFileSystem()!=FileSystems.getDefault() || !p.isAbsolute() || !p.equals(p.normalize()) ||
                p.toString().startsWith("\\\\") || p.toString().startsWith("//")) throw deny("Нужен обычный локальный путь");
        if(WINDOWS) {
            String root=p.getRoot().toString();
            if(!root.matches("[A-Za-z]:\\\\")) throw deny("Недопустимый диск");
            int type=Kernel32.INSTANCE.GetDriveType(root);
            if(type!=2 && type!=3 && type!=6) throw deny("Только локальные диски");
        }
        for (Path c:p) {
            String n=c.toString();
            if(n.equals("..") || n.equals(".") || n.contains(":") || n.endsWith(".") || n.endsWith(" ") || DEVICE.matcher(n).matches()) throw deny("Недопустимый путь");
        }
        return p;
    }
    static BasicFileAttributes attr(Path p, boolean directory) throws IOException {
        BasicFileAttributes a=Files.readAttributes(p,BasicFileAttributes.class,NOFOLLOW_LINKS);
        if(a.isSymbolicLink() || a.isOther() || !(directory?a.isDirectory():a.isRegularFile())) throw deny("Ссылки и специальные файлы не поддерживаются");
        if(WINDOWS) {
            int flags=Kernel32.INSTANCE.GetFileAttributes(p.toString());
            if(flags==-1 || (flags & (0x400|0x1000|0x40000|0x400000))!=0) throw deny("Файл недоступен локально");
        }
        return a;
    }
    /** Pin traversed directories on Windows: no write/delete sharing, symlinks/junctions opened as such. */
    static final class Guards implements AutoCloseable {
        final List<WinNT.HANDLE> open=new ArrayList<>();
        Guards(Path... directories) throws IOException {
            try {
                Set<Path> seen=new HashSet<>();
                for(Path dir:directories){
                    local(dir); Path path=dir.getRoot();
                    for(Path part:dir){
                        path=path.resolve(part); if(!seen.add(path)) continue;
                        if(WINDOWS) open.add(handle(path,0x80,1,0x02000000|0x00200000));
                        attr(path,true);
                    }
                }
            } catch(IOException|RuntimeException|Error e) { close();throw e; }
        }
        public void close(){ for(int n=open.size()-1;n>=0;n--) Kernel32.INSTANCE.CloseHandle(open.get(n)); open.clear(); }
    }
    private static WinNT.HANDLE handle(Path p,int access,int share,int flags) throws IOException {
        WinNT.HANDLE h=Kernel32.INSTANCE.CreateFile(p.toString(),access,share,null,WinNT.OPEN_EXISTING,flags,null);
        if(h==null || WinBase.INVALID_HANDLE_VALUE.equals(h)) throw deny("Нет доступа к файлу (Windows "+Native.getLastError()+")");
        return h;
    }
    private static void singleLink(Path p, WinNT.HANDLE h) throws IOException {
        if (WINDOWS) {
            var info=new WinBase.FILE_STANDARD_INFO();
            if(!Kernel32.INSTANCE.GetFileInformationByHandleEx(h,1,info.getPointer(),new DWORD(info.size()))) throw deny("Не удалось проверить файл");
            info.read(); if(info.NumberOfLinks!=1) throw deny("Файл имеет дополнительные жёсткие ссылки");
        } else if(p.getFileSystem().supportedFileAttributeViews().contains("unix") &&
                !Integer.valueOf(1).equals(Files.getAttribute(p,"unix:nlink",NOFOLLOW_LINKS))) throw deny("Файл имеет дополнительные жёсткие ссылки");
    }

    @FunctionalInterface interface Verify { void check() throws IOException; }
    /** FileIdInfo binds a compound action to the same volume/inode, not only to equal bytes. */
    record FileIdentity(String key) {}
    static FileIdentity identity(WinNT.HANDLE handle) throws IOException {
        try(Memory id=new Memory(24)){
            if(!Kernel32.INSTANCE.GetFileInformationByHandleEx(handle,18,id,new DWORD(24)))
                throw deny("Не удалось подтвердить идентификатор файла");
            return new FileIdentity(HexFormat.of().formatHex(id.getByteArray(0,24)));
        }
    }
    static void move(Path src,Path dst,Verify verify) throws IOException {moveExact(src,dst,null,verify);}
    /** FILE_RENAME_INFO names the held source by handle, not by a second resolution of its old path. */
    static FileIdentity moveExact(Path src,Path dst,FileIdentity expected,Verify verify) throws IOException {
        try(MoveLease sent=beginMove(src,dst,expected,verify)){return sent.identity();}
    }
    @FunctionalInterface interface BeforeMove {void record(FileIdentity id)throws IOException;}
    @FunctionalInterface interface TransactionMove {MoveLease move(BeforeMove before)throws IOException;}
    interface MoveLease extends AutoCloseable {
        void rollback()throws IOException;
        default FileIdentity identity(){throw new UnsupportedOperationException();}
        default void recoveryHint(Verify hint){}
        void close();
    }
    private static final class NativeMoveLease implements MoveLease {
        private final WinNT.HANDLE handle;private final Guards guards;private final Path original;
        private final FileIdentity identity;
        private boolean closed;
        private Verify recoveryHint;
        private NativeMoveLease(WinNT.HANDLE handle,Guards guards,Path original,FileIdentity identity){
            this.handle=handle;this.guards=guards;this.original=original;this.identity=identity;
        }
        @Override public FileIdentity identity(){return identity;}
        @Override public void recoveryHint(Verify hint){recoveryHint=hint;}
        @Override public void rollback()throws IOException {
            if(closed)throw deny("Операция завершена");
            try{renameHandle(handle,original);}
            catch(IOException ex){if(recoveryHint!=null)try{recoveryHint.check();}catch(IOException suppressed){ex.addSuppressed(suppressed);}throw ex;}
        }
        @Override public void close(){
            if(!closed){closed=true;VERIFYING_MOVE.remove();Kernel32.INSTANCE.CloseHandle(handle);guards.close();}
        }
    }
    /** Keep file, source/target directories and stable identity pinned until metadata commits or rolls back. */
    static MoveLease beginMove(Path src,Path dst,FileIdentity expected,Verify verify)throws IOException{
        return beginMove(src,dst,expected,verify,id->{});
    }
    static MoveLease beginMove(Path src,Path dst,FileIdentity expected,Verify verify,BeforeMove before)throws IOException{
        local(src);local(dst);
        if(!WINDOWS)throw deny("Безопасное перемещение доступно в Windows; оригинал сохранён");
        if(VERIFYING_MOVE.get()!=null)throw deny("Операция уже выполняется");
        Guards guards=new Guards(src.getParent(),dst.getParent());WinNT.HANDLE h=null;
        try{
            h=handle(src,0x10000|0x80,1,0x00200000);
            attr(src,false);singleLink(src,h);
            FileIdentity current=identity(h);
            if(expected!=null&&!expected.equals(current))throw deny("Выбранный файл подменён");
            VERIFYING_MOVE.set(src);verify.check();before.record(current);
            MoveLease lease=new NativeMoveLease(h,guards,src,current);
            VERIFYING_MOVE.set(dst);renameHandle(h,dst);
            return lease;
        }catch(IOException|RuntimeException|Error ex){
            VERIFYING_MOVE.remove();if(h!=null)Kernel32.INSTANCE.CloseHandle(h);guards.close();throw ex;
        }
    }

    /** Hold the exact original native file identity without permitting writes/deletion while a crash intent is checked. */
    static void withIdentity(Path p,FileIdentity expected,Verify whilePinned)throws IOException{
        local(p);
        if(!WINDOWS)throw deny("Идентификатор файла доступен в Windows");
        try(Guards guard=new Guards(p.getParent())){
            WinNT.HANDLE h=handle(p,0x80,1,0x00200000);
            try{
                attr(p,false);singleLink(p,h);
                if(!Objects.requireNonNull(expected).equals(identity(h)))throw deny("Выбранный файл подменён");
                whilePinned.check();
            }finally{Kernel32.INSTANCE.CloseHandle(h);}
        }
    }

    static void ensureSingle(Path p)throws IOException{ensureSingle(p,false);}
    static void ensureSingle(Path p,boolean sharingWrite)throws IOException{
        local(p);try(Guards guard=new Guards(p.getParent())){
            WinNT.HANDLE h=WINDOWS?handle(p,0x80,readSharing(p)|(sharingWrite?2:0),0x00200000):null;
            try{attr(p,false);singleLink(p,h);}finally{if(h!=null)Kernel32.INSTANCE.CloseHandle(h);}
        }
    }
    static void renameHandle(WinNT.HANDLE h,Path dst)throws IOException{
        byte[] dest=dst.toString().getBytes(StandardCharsets.UTF_16LE);
        int lengthOffset=2*Native.POINTER_SIZE,nameOffset=lengthOffset+4;
        int size=Math.max(nameOffset+dest.length+2,32);
        try(Memory info=new Memory(size)){
            info.clear();info.setInt(lengthOffset,dest.length);info.write(nameOffset,dest,0,dest.length);
            if(!Kernel32.INSTANCE.SetFileInformationByHandle(h,3,info,new DWORD(size))){
                int err=Native.getLastError();
                if(err==80||err==183||Files.exists(dst,NOFOLLOW_LINKS))throw new FileAlreadyExistsException(dst.toString());
                throw deny("Не удалось переместить файл (Windows "+err+")");
            }
        }
    }

    static boolean discardHandle(WinNT.HANDLE h){
        try(Memory disposition=new Memory(4)){
            disposition.clear();disposition.setByte(0,(byte)1);
            return Kernel32.INSTANCE.SetFileInformationByHandle(h,4,disposition,new DWORD(4));
        }
    }

    /** Read no more than the verified size even if another application keeps appending. */
    record ReadImage(byte[] data,BasicFileAttributes attrs,FileIdentity identity) {}
    static byte[] read(Path p) throws IOException {return readImage(p).data();}
    static ReadImage readImage(Path p) throws IOException {
        local(p);
        try(Guards guard=new Guards(p.getParent())){
            WinNT.HANDLE h=WINDOWS?handle(p,0x80,readSharing(p),0x00200000):null;
            try {
                singleLink(p,h);
                BasicFileAttributes before=attr(p,false); long n=before.size();
                FileIdentity exact=WINDOWS?identity(h):new FileIdentity(String.valueOf(before.fileKey())+"|"+before.creationTime());
                if(n<=0 || n>GalleryImage.MAX_BYTES) throw deny("Недопустимый размер файла");
                byte[] bytes=new byte[(int)n];
                try(FileChannel f=FileChannel.open(p,READ,NOFOLLOW_LINKS)){
                    ByteBuffer buf=ByteBuffer.wrap(bytes);while(buf.hasRemaining()) if(f.read(buf)<0) throw deny("Файл изменился");
                    if(f.size()!=n) throw deny("Файл изменился");
                }
                BasicFileAttributes after=attr(p,false);
                if(!Objects.equals(before.fileKey(),after.fileKey())||!before.creationTime().equals(after.creationTime())||
                        !before.lastModifiedTime().equals(after.lastModifiedTime())||after.size()!=n) throw deny("Файл изменился");
                return new ReadImage(bytes,after,exact);
            } finally {if(h!=null) Kernel32.INSTANCE.CloseHandle(h);}
        }
    }
    static String digest(byte[] bytes) {try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    static Path child(Path parent,String filename) throws IOException { return local(parent.resolve(name(filename))); }
    static Path getDir(Path parent,String trustedName) throws IOException {
        Path p=local(parent.resolve(trustedName)); try(Guards g=new Guards(parent)) {
            try {Files.createDirectory(p);} catch(FileAlreadyExistsException ok) {}
            attr(p,true); return p;
        }
    }
    /** Stage and force data; only publish a complete file under the chosen name. */
    static void writeNew(Path target, byte[] bytes) throws IOException {
        local(target);
        try(Guards g=new Guards(target.getParent())){
            if(WINDOWS){
                Path stage=target.resolveSibling(".gallery-"+UUID.randomUUID()+".part");
                var k=Kernel32.INSTANCE;WinNT.HANDLE h=k.CreateFile(stage.toString(),WinNT.GENERIC_WRITE|0x10000|0x80,
                        1,null,WinNT.CREATE_NEW,0x80|0x00200000,null);
                if(h==null||WinBase.INVALID_HANDLE_VALUE.equals(h))throw deny("Не удалось создать временную копию");
                boolean published=false;
                try{
                    var written=new com.sun.jna.ptr.IntByReference();
                    if(!k.WriteFile(h,bytes,bytes.length,written,null)||written.getValue()!=bytes.length||!k.FlushFileBuffers(h))
                        throw deny("Не удалось сохранить копию");
                    renameHandle(h,target);published=true;
                }finally{
                    if(!published)discardHandle(h);
                    k.CloseHandle(h);
                }
            }else{
                // Only our owner-only staging directory is unlinked; never unlink a user-supplied source.
                var perms=java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
                Path staging=Files.createTempDirectory(target.getParent(),".gallery-",perms),stage=staging.resolve("data");
                try{
                    try(FileChannel ch=FileChannel.open(stage,CREATE_NEW,WRITE,NOFOLLOW_LINKS)){
                        ByteBuffer b=ByteBuffer.wrap(bytes);while(b.hasRemaining())ch.write(b);ch.force(true);
                    }
                    Files.createLink(target,stage);
                }finally{Files.deleteIfExists(stage);Files.delete(staging);}
            }
        }
    }
}
