package org.beckenburg;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Bounded version-3 XYZ LAN frames, intentionally not Java object deserialization.
 * Version3 adds authored location audio vocabulary; reject older clients before
 * sending cues they cannot decode. Existing XYZ/object frames retain their shape. */
public final class LanProtocol {
    public static final int VERSION=3, DEFAULT_PORT=27717, MAX_FRAME=512, MAX_FIELDS=13;
    private LanProtocol() { }
    public static List<String> parts(String frame) {
        if (frame==null || frame.length()>MAX_FRAME || frame.indexOf('\r')>=0 || frame.indexOf('\n')>=0)
            throw new IllegalArgumentException("invalid frame");
        String[] raw=frame.split("\\|",-1);
        // A door snapshot carries all open IDs in one field under the overall frame limit.
        if (raw[0].equals("DOORS")) {
            if (raw.length!=2) throw new IllegalArgumentException("invalid door snapshot frame");
            return List.of(raw[0],raw[1]);
        }
        // Extended optical frames include the witnessed room and its live occupancy.
        if(raw.length>11&&(raw.length!=MAX_FIELDS
                ||!(raw[0].equals("CAMGHOST")||raw[0].equals("LENSGHOST")||raw[0].equals("SHUTTERGHOST"))))
            throw new IllegalArgumentException("too many fields");
        List<String> out=new ArrayList<>(raw.length);
        for(String v:raw) { if(v.length()>96)throw new IllegalArgumentException("field too large"); out.add(v); }
        return List.copyOf(out);
    }
    public static int integer(String value,int min,int max) {
        if(value==null||!value.matches("-?[0-9]{1,8}"))throw new IllegalArgumentException("invalid integer");
        int number=Integer.parseInt(value);
        if(number<min||number>max)throw new IllegalArgumentException("integer outside bounds");
        return number;
    }
    static double worldX(HouseMap map,String value){
        return integer(value,map.networkMinX()*1000,map.width()*1000)/1000.0;
    }
    static double worldZ(HouseMap map,String value){
        return integer(value,map.networkMinZ()*1000,map.height()*1000)/1000.0;
    }
    public static long sequence(String value) {
        if(value==null||!value.matches("[0-9]{1,15}"))throw new IllegalArgumentException("invalid sequence");
        return Long.parseLong(value);
    }
    public static String cleanName(String name){
        if(name==null||!name.matches("[A-Za-z0-9 _-]{1,24}")||name.trim().isEmpty())
            throw new IllegalArgumentException("name must be 1-24 simple characters");
        return name.trim();
    }
    /** Does not allocate arbitrarily long lines from an untrusted remote peer. */
    public static String read(Reader source)throws IOException {
        StringBuilder out=new StringBuilder();
        while(true){int c=source.read();if(c<0)return out.length()==0?null:throwTruncation();
            if(c=='\n')return out.toString();
            if(c<' '||c>126||out.length()==MAX_FRAME)throw new IOException("invalid or oversized LAN frame");
            out.append((char)c);
        }
    }
    private static String throwTruncation() throws IOException {throw new IOException("truncated frame");}
    public static Reader reader(InputStream stream) {
        return new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII), 2048);
    }
    public static Writer writer(OutputStream stream){return new OutputStreamWriter(stream,StandardCharsets.US_ASCII);}
    public static void write(Writer out,String frame)throws IOException {
        parts(frame);
        out.write(frame);out.write('\n');out.flush();
    }
}
