package com.he.cheatclient.gallery;

import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

/** Untrusted local image decoding; never call on the render thread. */
public final class GalleryImage {
    public static final int MAX_BYTES=32*1024*1024, MAX_SIDE=8192, MAX_PIXELS=24*1024*1024;
    public record Info(int width,int height) {}
    private GalleryImage() {}
    public static String format(byte[] data) throws IOException {
        if(data==null||data.length<12||data.length>MAX_BYTES) throw invalid();
        ByteBuffer b=ByteBuffer.wrap(data);
        if(b.getLong(0)==0x89504e470d0a1a0aL) return "png";
        if((b.getShort(0)&0xffff)==0xffd8 && (data[2]&255)==255) return "jpeg";
        if(b.getInt(0)==0x52494646 && b.getInt(8)==0x57454250) return "webp";
        throw invalid();
    }
    private static IOException invalid(){return new IOException("Повреждённый или неподдерживаемый снимок");}
    private static void size(int w,int h)throws IOException {
        if(w<1||h<1||w>MAX_SIDE||h>MAX_SIDE||(long)w*h>MAX_PIXELS) throw new IOException("Недопустимый размер снимка");
    }
    private static String validate(byte[] d)throws IOException {
        String f=format(d); ByteBuffer b=ByteBuffer.wrap(d);
        switch(f) {
            case "png" -> {
                CRC32 crc=new CRC32(); boolean data=false; b.position(8);
                while(b.remaining()>=12){
                    int len=b.getInt(), from=b.position(), type=b.getInt();
                    if(len<0||len>b.remaining()-4) throw invalid();
                    crc.reset();crc.update(d,from,len+4);
                    if((int)crc.getValue()!=b.getInt(from+len+4))throw invalid();
                    if(from==12){if(type!=0x49484452||len!=13)throw invalid();size(b.getInt(from+4),b.getInt(from+8));}
                    else if(type==0x49484452)throw invalid();
                    if(type==0x49444154 && len>0)data=true;
                    if(type==0x49454e44){if(len!=0||!data||b.remaining()!=4)throw invalid();return f;}
                    b.position(from+len+8);
                }
                throw invalid();
            }
            case "jpeg" -> {if((b.getShort(d.length-2)&0xffff)!=0xffd9)throw invalid();}
            case "webp" -> {if(Integer.toUnsignedLong(Integer.reverseBytes(b.getInt(4)))!=d.length-8L)throw invalid();}
            default -> throw invalid();
        }return f;
    }
    private static ImageReader reader(String f)throws IOException{
        if(f.equals("webp"))return new WebPImageReaderSpi().createReaderInstance();
        var it=ImageIO.getImageReadersByFormatName(f);if(!it.hasNext())throw invalid();return it.next();
    }
    public static Info inspect(byte[] data)throws IOException {
        ImageReader r=reader(validate(data));
        try(var in=new MemoryCacheImageInputStream(new ByteArrayInputStream(data))){
            r.setInput(in,true,true);int w=r.getWidth(0),h=r.getHeight(0);size(w,h);return new Info(w,h);
        }catch(RuntimeException ex){throw new IOException("Повреждённый заголовок",ex);}finally{r.dispose();}
    }
    public static BufferedImage decode(byte[] data,int maxSide)throws IOException {
        if(maxSide<1||maxSide>MAX_SIDE)throw new IllegalArgumentException("maxSide");
        ImageReader r=reader(validate(data));
        try(var in=new MemoryCacheImageInputStream(new ByteArrayInputStream(data))){
            r.setInput(in,true,true);int w=r.getWidth(0),h=r.getHeight(0);size(w,h);
            int step=Math.ceilDiv(Math.max(w,h),maxSide);ImageReadParam p=r.getDefaultReadParam();
            p.setSourceSubsampling(step,step,0,0);
            BufferedImage image=r.read(0,p);
            if(image==null||image.getWidth()!=Math.ceilDiv(w,step)||image.getHeight()!=Math.ceilDiv(h,step))throw invalid();
            return image;
        }catch(RuntimeException ex){throw new IOException("Не удалось прочитать изображение",ex);}finally{r.dispose();}
    }
}