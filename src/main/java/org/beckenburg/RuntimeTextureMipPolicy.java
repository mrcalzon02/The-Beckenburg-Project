package org.beckenburg;

/**
 * GPU mipmapping for immutable architectural diffuse surfaces. Measured native
 * finishes supply their own texture and UVs. The legacy fallback is opt-in.
 * This class is pure policy: it never changes world geometry or gameplay clocks.
 */
public final class RuntimeTextureMipPolicy {
    public static final String OPT_IN_PROPERTY="beckenburg.experimental.staticWorldMipmaps";
    private RuntimeTextureMipPolicy(){}

    public static boolean eligible(int material,int width,int height,
                                   boolean dynamic,boolean readableLabel){
        return (bakedFloor(material)||authoredSiteFinish(material)||material>=LevelMaterials.BASE&&material<=LevelMaterials.ROOF)
            &&width>=32&&height>=32&&!dynamic&&!readableLabel;
    }

    public static boolean authoredSiteFinish(int material){
        var sampler=GlbProps.staticSampler(material);
        return sampler!=null&&sampler.authoredSiteFinish;
    }
    public static boolean bakedFloor(int material){
        return BakedLevelFloor.ownsMaterial(material);
    }
    public static boolean morrowFloor(int material){
        return BakedLevelFloor.ownsMorrowMaterial(material);
    }

    /** Count the complete 2D mip chain, including the full-resolution base level. */
    public static int levels(int width,int height){
        if(width<1||height<1)throw new IllegalArgumentException("invalid texture dimensions");
        int count=1;
        while(width>1||height>1){
            width=Math.max(1,width/2);height=Math.max(1,height/2);count++;
        }
        return count;
    }

    /** Estimated extra uncompressed RGBA8888 texels; not measured GPU residency. */
    public static long extraRgbaBytes(int width,int height){
        if(width<1||height<1)throw new IllegalArgumentException("invalid texture dimensions");
        long bytes=0;
        while(width>1||height>1){
            width=Math.max(1,width/2);height=Math.max(1,height/2);
            bytes+=4L*width*height;
        }
        return bytes;
    }
}
