package com.he.cheatclient.gallery;

import com.sun.jna.*;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Standalone child JVM only. Never read or modify the interactive clipboard. Create and verify a distinct,
 * nonvisible Win32 window station and desktop before the first clipboard API call. Never call SwitchDesktop.
 */
public final class GalleryClipboardWindowsCheck {
    public interface U extends StdCallLibrary {
        U API=Native.load("user32",U.class);
        Pointer CreateWindowStationW(WString name,int flags,int access,Pointer sa);Pointer GetProcessWindowStation();
        boolean SetProcessWindowStation(Pointer h);boolean CloseWindowStation(Pointer h);
        Pointer CreateDesktopW(WString name,Pointer device,Pointer devmode,int flags,int access,Pointer sa);
        Pointer GetThreadDesktop(int tid);boolean SetThreadDesktop(Pointer desk);boolean CloseDesktop(Pointer h);
        boolean GetUserObjectInformationW(Pointer h,int index,Pointer p,int bytes,IntByReference used);
        boolean OpenClipboard(Pointer hwnd);boolean CloseClipboard();Pointer GetClipboardData(int fmt);boolean IsClipboardFormatAvailable(int fmt);
    }
    public interface K extends StdCallLibrary {
        K API=Native.load("kernel32",K.class);
        Pointer GlobalLock(Pointer p);boolean GlobalUnlock(Pointer p);
    }
    static String name(Pointer h){
        if(h==null)throw new IllegalStateException("missing station/desktop handle");
        try(Memory m=new Memory(2048)){
            if(!U.API.GetUserObjectInformationW(h,2,m,2048,new IntByReference()))throw new IllegalStateException("name unavailable");
            return m.getWideString(0);
        }
    }
    static void privateStation(String station,String desktop){
        Pointer s=U.API.GetProcessWindowStation();
        if(!name(s).equals(station)||station.equalsIgnoreCase("WinSta0")||!name(U.API.GetThreadDesktop(Kernel32.INSTANCE.GetCurrentThreadId())).equals(desktop))
            throw new IllegalStateException("private station/desktop not verified; refusing clipboard access");
        try(Memory flags=new Memory(12)){
            if(!U.API.GetUserObjectInformationW(s,1,flags,12,new IntByReference()) || (flags.getInt(8)&1)!=0)
                throw new IllegalStateException("station is visible/unverified; refusing clipboard access");
        }
    }
    public static void main(String[] args)throws Exception{
        if(!GalleryFiles.WINDOWS){System.out.println("SKIP native Windows clipboard: not Windows");return;}
        if(!Boolean.getBoolean("gallery.isolated.clipboard.child")){System.out.println("SKIP: private station test runs only in dedicated JVM");return;}
        U u=U.API;Pointer original=u.GetProcessWindowStation(),originalDesktop=u.GetThreadDesktop(Kernel32.INSTANCE.GetCurrentThreadId());
        String station="GalleryQA-"+UUID.randomUUID(),desktop="GalleryTest-"+UUID.randomUUID();
        Pointer privateS=u.CreateWindowStationW(new WString(station),1,0x3f,null);
        if(privateS==null){System.out.println("SKIP private station unavailable: "+Native.getLastError());return;}
        Pointer desk=null;boolean changed=false,assigned=false;
        try{
            if(!u.SetProcessWindowStation(privateS)){System.out.println("SKIP private station assign denied: "+Native.getLastError());return;}changed=true;
            desk=u.CreateDesktopW(new WString(desktop),null,null,0,0xC3,null);
            if(desk==null||!u.SetThreadDesktop(desk)){System.out.println("SKIP private desktop denied: "+Native.getLastError());return;}assigned=true;
            privateStation(station,desktop);
            BufferedImage img=new BufferedImage(3,2,BufferedImage.TYPE_INT_ARGB);
            img.setRGB(1,0,0x7f184c86);img.setRGB(2,1,0xee123456);
            privateStation(station,desktop);GalleryActions.systemClipboard(img);verify(station,desktop);
            // Lock only the private clipboard from a second thread, then invoke its normal busy path.
            CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1);AtomicReference<Throwable> fail=new AtomicReference<>();final Pointer target=desk;
            Thread keeper=new Thread(()->{
                try{
                    if(!u.SetThreadDesktop(target))throw new AssertionError("keeper desktop");privateStation(station,desktop);
                    if(!u.OpenClipboard(null))throw new AssertionError("private clipboard lock");
                    try{locked.countDown();if(!release.await(10,TimeUnit.SECONDS))throw new AssertionError("release timeout");}finally{u.CloseClipboard();}
                }catch(Throwable e){fail.set(e);locked.countDown();}
            });keeper.setDaemon(true);keeper.start();
            try{
                if(!locked.await(8,TimeUnit.SECONDS)||fail.get()!=null)throw new AssertionError("keeper",fail.get());
                privateStation(station,desktop);try{GalleryActions.systemClipboard(img);throw new AssertionError("busy clipboard accepted");}
                catch(IOException expected){if(!expected.getMessage().contains("занят"))throw expected;}
            }finally{release.countDown();keeper.join(10000);}
            if(fail.get()!=null||keeper.isAlive())throw new AssertionError("keeper",fail.get());
            verify(station,desktop);
            System.out.println("PASS noninteractive private Win32 station: CF_DIBV5 3x2, top-down ARGB x2, no text payload, locked failure and preserved prior native bitmap. No desktop switch/no input/no interactive clipboard.");
        }finally{
            // No clipboard calls after restoring the inherited process station.
            if(changed)u.SetProcessWindowStation(original); if(assigned)u.SetThreadDesktop(originalDesktop);
            if(desk!=null)u.CloseDesktop(desk);u.CloseWindowStation(privateS);
        }
    }
    static void verify(String station,String desktop){
        U u=U.API; privateStation(station,desktop);if(!u.OpenClipboard(null))throw new AssertionError("private read open");
        try{
            if(!u.IsClipboardFormatAvailable(17)||u.IsClipboardFormatAvailable(13))throw new AssertionError("format");
            Pointer h=u.GetClipboardData(17),p=K.API.GlobalLock(h);if(p==null)throw new AssertionError("DIB memory");
            try{
                if(p.getInt(0)!=124||p.getInt(4)!=3||p.getInt(8)!=-2||p.getShort(14)!=32||p.getInt(52)!=0xff000000||
                        p.getInt(128)!=0x7f184c86||p.getInt(124+5*4)!=0xee123456)throw new AssertionError("bitmap contents");
            }finally{K.API.GlobalUnlock(h);}
        }finally{u.CloseClipboard();}
    }
}