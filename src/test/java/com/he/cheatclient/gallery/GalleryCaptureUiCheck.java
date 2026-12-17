package com.he.cheatclient.gallery;

import java.nio.file.Path;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Typed vanilla receipts and geometry in real scaled Minecraft coordinates. No file is touched. */
public final class GalleryCaptureUiCheck {
    private static int n;
    private static void check(boolean ok,String reason){n++;if(!ok)throw new AssertionError(reason);}
    private static Text styled(Path path, String name) {
        return Text.literal(name).formatted(Formatting.UNDERLINE)
            .styled(style -> style.withClickEvent(new ClickEvent.OpenFile(path.toString())));
    }
    private static boolean overlaps(GalleryCapture.Rect a,GalleryCapture.Rect b){
        return a.x()<b.x()+b.w() && b.x()<a.x()+a.w() && a.y()<b.y()+b.h() && b.y()<a.y()+a.h();
    }
    public static void main(String[] args) {
        Path root=Path.of("test-case","профиль #1","screenshots").toAbsolutePath().normalize();
        Path shot=root.resolve("2026-12-17_14.20.44_2.png");
        Text name=styled(shot,shot.getFileName().toString());
        check(shot.equals(GalleryCapture.savedPath(Text.translatable("screenshot.success",name),root)),"actual success shape rejected");
        for(Text bad:new Text[]{
            Text.translatable("screenshot.failure",name), Text.literal("Снимок сохранён"),
            Text.translatable("screenshot.success",name,"extra"),Text.translatable("screenshot.success",name.getString()),
            Text.translatable("screenshot.success",Text.literal(name.getString())),Text.translatable("screenshot.success",styled(shot,"wrong-name.png")),
            Text.translatable("screenshot.success",styled(root.resolve("..").resolve("screenshots").resolve(shot.getFileName()),name.getString())),
            Text.translatable("screenshot.success",styled(root.getParent().resolve("other").resolve(shot.getFileName()),name.getString())),
            Text.translatable("screenshot.success",styled(shot.getFileName(),name.getString())),
            Text.translatable("screenshot.success",styled(root.resolve("sub").resolve(shot.getFileName()),name.getString()))})
            check(GalleryCapture.savedPath(bad,root)==null,"not a typed save in exact root");
        int layouts=0;
        for(int w:new int[]{160,320,480,640,980,1264,1480,1920})
        for(int h:new int[]{120,240,480,600,681,930,1080})
        for(int scale:new int[]{1,2,3,4})
        for(float theme:new float[]{.65f,1f,1.5f})
        for(long age:new long[]{0,99_000_000L,200_000_000L,4_999_000_000L}){
            int sw=(w+scale-1)/scale,sh=(h+scale-1)/scale;
            var l=new GalleryCapture.Layout(sw,sh,scale,theme,age);layouts++;
            for(var a:GalleryCapture.Action.values()){
                var rect=l.hit(a);
                check(rect.x()>=0 && rect.y()>=0 && rect.x()+rect.w()<=sw && rect.y()+rect.h()<=sh,"region outside viewport");
                check(rect.contains(rect.x()+rect.w()*.5,rect.y()+rect.h()*.5),"paint/input disagreement");
                for(var b:GalleryCapture.Action.values())if(a!=b)check(!overlaps(rect,l.hit(b)),"overlapping actions "+a+"/"+b);
            }
        }
        System.out.println("GalleryCaptureUiCheck PASS: "+n+" checks, "+layouts+" layouts; typed success, altered/wrong/out-of-root failures; GUI 1–4, stable painted hit geometry.");
    }
}
