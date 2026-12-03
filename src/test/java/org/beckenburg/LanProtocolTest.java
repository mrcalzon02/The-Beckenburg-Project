package org.beckenburg;

import java.io.*;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class LanProtocolTest {
    static void check(boolean value,String description){if(!value)throw new AssertionError(description);}
    static void rejects(Runnable action){try{action.run();throw new AssertionError("should reject");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args)throws Exception {
        check(LanProtocol.parts("JOIN|1|HUNTER|Test").equals(List.of("JOIN","1","HUNTER","Test")),"framing");
        check(LanProtocol.integer("14",0,14)==14,"bounded integer");
        rejects(()->LanProtocol.integer("15",0,14));
        rejects(()->LanProtocol.integer("10.5",0,14));
        rejects(()->LanProtocol.sequence("-1"));
        rejects(()->LanProtocol.parts("BAD|".repeat(50)));
        doorSnapshotFrames();
        String visibleCamera="CAMGHOST|0|a|VISIBLE|21000|0|19200|180|BASE|shade|86";
        check(LanProtocol.parts(visibleCamera).size()==11,
            "A real visible camera Ghost frame must be valid on the host and receiver");
        check(LanProtocol.parts(visibleCamera+"|4|0").size()==13,"witnessed camera projection");
        rejects(()->LanProtocol.parts(visibleCamera+"|EXTRA"));
        rejects(()->LanProtocol.cleanName("|JOIN|"));
        StringBuilder oversized=new StringBuilder("ABC");oversized.append("a".repeat(550));
        try{LanProtocol.read(new StringReader(oversized+"\n"));throw new AssertionError("oversized socket frame accepted");}
        catch(IOException expected){}
        check(LanProtocol.read(new StringReader("READY\n")).equals("READY"),"reader");
        try{LanProtocol.read(new StringReader("READY"));throw new AssertionError("truncated frame accepted");}
        catch(IOException expected){}
        // The production reader must preserve packet boundaries across buffered reads.
        String payload = "x".repeat(LanProtocol.MAX_FRAME);
        String stream = (payload + "\n").repeat(5) + "\nREADY\n";
        try (Reader input = LanProtocol.reader(new ByteArrayInputStream(
                stream.getBytes(java.nio.charset.StandardCharsets.US_ASCII)))) {
            for (int i = 0; i < 5; i++) check(payload.equals(LanProtocol.read(input)), "maximum-size frame");
            check("".equals(LanProtocol.read(input)), "empty frame");
            check("READY".equals(LanProtocol.read(input)), "short final frame");
            check(LanProtocol.read(input) == null, "clean EOF");
        }
        for (byte[] invalid : new byte[][] { { -1, 10 }, { 13, 10 }, { 65 },
                ("x".repeat(LanProtocol.MAX_FRAME + 1) + "\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII) }) {
            try (Reader input = LanProtocol.reader(new ByteArrayInputStream(invalid))) {
                try { LanProtocol.read(input); throw new AssertionError("Invalid wire frame accepted"); }
                catch (IOException expected) {}
            }
        }
        System.out.println("PASS: bounded LAN line protocol, input validation, error and EOF handling");
    }

    private static void doorSnapshotFrames() throws IOException {
        String roster = IntStream.rangeClosed(1406,1421).mapToObj(Integer::toString).collect(Collectors.joining(","));
        String managerEntry = "1401,1402,1403,1404," + roster;
        String managerBath = managerEntry + ",1422";
        check(managerEntry.length()==99 && managerBath.length()==104,"real manager door payload sizes");
        for(String snapshot:List.of(managerEntry,managerBath)) {
            String frame = "DOORS|" + snapshot;
            var wire = new StringWriter();
            LanProtocol.write(wire,frame);
            var received = LanProtocol.read(new StringReader(wire.toString()));
            check(LanProtocol.parts(received).equals(List.of("DOORS",snapshot)),"long door snapshot round trip");
        }
        check(LanProtocol.parts("DOORS|").equals(List.of("DOORS","")),"empty door snapshot");
        rejects(()->LanProtocol.parts("DOORS"));
        rejects(()->LanProtocol.parts("DOORS|1401|1402"));
        rejects(()->LanProtocol.parts("INFO|" + "x".repeat(97)));
        String maximum = "DOORS|100000," + IntStream.rangeClosed(1000,1099).mapToObj(Integer::toString)
                .collect(Collectors.joining(","));
        check(maximum.length()==LanProtocol.MAX_FRAME && LanProtocol.parts(maximum).size()==2,"maximum door frame");
        rejects(()->LanProtocol.parts(maximum+"0"));
    }
}
