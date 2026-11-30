package org.beckenburg;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.SoftReference;
import javax.imageio.ImageIO;
import org.beckenburg.editor.EditorGlbReader.NormalTexture;

/** Linear tangent-space relief embedded in a signed native site finish. */
public final class SiteNormalMap {
    private final NormalTexture source;
    private final boolean topLeft;
    private final double xyWeight,zWeight;
    private volatile SoftReference<Pixels> decoded;

    SiteNormalMap(NormalTexture source,boolean topLeft){
        this.source=source;
        this.topLeft=topLeft;
        double divisor=Math.max(1,Math.abs(source.scale()));
        xyWeight=source.scale()/divisor;
        zWeight=1/divisor;
    }

    public static boolean enabled(){return !Boolean.getBoolean("beckenburg.siteFinishNormals.disabled");}
    public int width(){return source.width();}
    public int height(){return source.height();}
    public int wrapS(){return source.wrapS();}
    public int wrapT(){return source.wrapT();}
    public double xyWeight(){return xyWeight;}
    public double zWeight(){return zWeight;}

    public Pixels pixels(){
        var cache=decoded;
        var pixels=cache==null?null:cache.get();
        return pixels==null?decode():pixels;
    }

    private synchronized Pixels decode(){
        var cache=decoded;
        var pixels=cache==null?null:cache.get();
        if(pixels!=null)return pixels;
        try{
            var image=ImageIO.read(new ByteArrayInputStream(source.png()));
            // Read the RGB samples directly. Color profile conversion would skew the normal.
            var raster=image.getRaster();
            int bands=raster.getNumBands();
            int[] rgb=new int[width()*height()],row=new int[width()*bands];
            for(int y=0;y<height();y++){
                raster.getPixels(0,y,width(),1,row);
                for(int x=0;x<width();x++){
                    int index=x*bands;
                    rgb[y*width()+x]=(row[index]<<16)|(row[index+1]<<8)|row[index+2];
                }
            }
            pixels=new Pixels(rgb);
            decoded=new SoftReference<>(pixels);
            return pixels;
        }catch(IOException error){
            throw new UncheckedIOException("Validated site finish normal could not be read",error);
        }
    }

    public final class Pixels {
        private final int[] rgb;
        private Pixels(int[] rgb){this.rgb=rgb;}

        public int uploadRgb(int x,int row){
            return rgb[(topLeft?row:height()-1-row)*width()+x];
        }

        int sampleRgb(double u,double v){
            int row=GlbProps.imageRow(v,height(),topLeft,wrapT());
            return rgb[row*width()+GlbProps.imageColumn(u,width(),wrapS())];
        }
    }
}
