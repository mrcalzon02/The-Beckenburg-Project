package org.beckenburg;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.prefs.Preferences;

/** Short synthesized PS-era paranormal effects, no proprietary sound files required.
 * Runs off the Swing EDT; bounded queue, clean shutdown, silent hardware fallback.
 */
public final class LanAudio implements AutoCloseable {
    static final int SAMPLE_RATE=16000;
    private static final Preferences PREFS=Preferences.userNodeForPackage(LanAudio.class);
    public static int effectsVolume(){return Math.max(0,Math.min(100,PREFS.getInt("effects_volume",80)));}
    public static void effectsVolume(int value){
        if(value<0||value>100)throw new IllegalArgumentException("Effects volume 0-100");
        PREFS.putInt("effects_volume",value);
    }
    private static final AudioFormat FORMAT=new AudioFormat(SAMPLE_RATE,16,2,true,false);
    private record Playback(LanSound.CueEvent cue,byte[] pcm,int source,int generation) { Playback(LanSound.CueEvent cue,byte[] pcm){this(cue,pcm,-1,0);} }
    // Distinct from fixture IDs (positive). Only ghost-heard hunter audio is
    // envelope-controlled; ghost actions and ambient sound remain unaffected.
    private static final int HEARING_SOURCE=-2;
    private static final int BLOCK_FRAMES=512,MAX_VOICES=12;
    private final BlockingQueue<Playback> queue=new ArrayBlockingQueue<>(32);
    @FunctionalInterface interface OutputFactory {
        SourceDataLine create() throws LineUnavailableException;
    }
    private final OutputFactory outputFactory;
    private final Thread worker;
    private volatile SourceDataLine output;
    private volatile boolean closed;
    private volatile double hearingGain=1.0;
    // Begin a newly created spectral channel at silence. Otherwise its
    // first heard cue could jump briefly to full volume before fading down.
    private double hearingApplied=0.0;
    public void setHearingGain(double gain){
        if(!Double.isFinite(gain)||gain<0||gain>1)
            throw new IllegalArgumentException("Hearing gain must be 0..1");
        hearingGain=gain;
    }
    /** A generation change cancels a source even if off/on occurs between two mixer blocks. */
    public static final class FixtureGate {
        private final java.util.Map<Integer,Boolean> active=new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<Integer,Integer> generation=new java.util.concurrent.ConcurrentHashMap<>();
        public synchronized void state(int id,boolean on){if(id<1||id>100)throw new IllegalArgumentException("fixture id");if(active.getOrDefault(id,false)!=on){generation.merge(id,1,Integer::sum);active.put(id,on);}}
        public int generation(int id){return generation.getOrDefault(id,0);}
        public boolean valid(int id,int version){return id<0||active.getOrDefault(id,false)&&generation(id)==version;}
    }
    private final FixtureGate fixtureGate=new FixtureGate();
    private final java.util.Map<Integer,Long> fixturePhase=new java.util.HashMap<>();
    public synchronized void fixtureState(HauntedFixtures.State state){
        fixtureGate.state(state.id(),state.active());
        if(!state.active()){queue.removeIf(p->p.source()==state.id());fixturePhase.remove(state.id());}
    }
    public synchronized void clearFixtures(){for(int id=1;id<=100;id++)fixtureGate.state(id,false);queue.removeIf(p->p.source()>0);fixturePhase.clear();}
    public synchronized void playFixture(HauntedFixtures.State source,LanSound.CueEvent cue){
        if(source==null||cue==null||!source.active())return;fixtureState(source);
        long first=fixturePhase.getOrDefault(source.id(),0L);int count=9600;
        byte[] pcm=FixtureSoundscape.render(FixtureSoundscape.sound(source.kind()),first,count,cue.pan(),cue.volume()*effectsVolume()/100);
        fixturePhase.put(source.id(),first+count);enqueue(new Playback(cue,pcm,source.id(),fixtureGate.generation(source.id())));
    }


    private static final class Voice {
        final byte[] pcm;
        final int priority,source,generation;
        int position;
        Voice(byte[] pcm,int priority){this(pcm,priority,-1,0);}
        Voice(byte[] pcm,int priority,int source,int generation){this.pcm=pcm;this.priority=priority;this.source=source;this.generation=generation;}
    }
    public LanAudio(){
        this(()->(SourceDataLine)AudioSystem.getLine(
            new DataLine.Info(SourceDataLine.class,FORMAT)));
    }
    /** Test-only line provider exercises actual worker recovery without sound hardware. */
    LanAudio(OutputFactory provider){
        outputFactory=java.util.Objects.requireNonNull(provider);
        worker=new Thread(this::run,"beckenburg-positional-audio");
        worker.setDaemon(true);worker.start();
    }
    private static int priority(Playback sound){
        if(sound.cue()==null)return 2;
        return switch(sound.cue().cue().tier()){
            case SIGNATURE->5;
            case DANGEROUS->4;
            case MODERATE->3;
            case MINOR->2;
            case AMBIENT->sound.cue().cue()==LanSound.Cue.STEP
                    ||sound.cue().cue()==LanSound.Cue.STEP_STONE
                    ||sound.cue().cue()==LanSound.Cue.STEP_CARPET
                    ||sound.cue().cue()==LanSound.Cue.STEP_WOOD
                    ||sound.cue().cue()==LanSound.Cue.FOOTFALL?0:1;
        };
    }
    /** Bounded priority queue: a footstep never displaces a ghost attack. */
    private void enqueue(Playback sound){
        if(closed||Boolean.getBoolean("beckenburg.audio.mute"))return;
        if(queue.offer(sound))return;
        Playback weakest=null;
        for(Playback queued:queue)
            if(weakest==null||priority(queued)<priority(weakest))weakest=queued;
        if(weakest!=null&&priority(weakest)<priority(sound)&&queue.remove(weakest))
            queue.offer(sound);
    }
    public void play(LanSound.CueEvent cue){
        if(cue!=null)enqueue(new Playback(cue,null));
    }
    /** Hunter-only sound cues retain their identity through queued/mixed playback. */
    public void playHeard(LanSound.CueEvent cue){
        if(cue!=null)enqueue(new Playback(cue,null,HEARING_SOURCE,0));
    }
    /** Each authored beat joins the normal bounded, prioritized stereo mixer. */
    public void playHaunting(GhostHauntingChoreography.SoundFrame frame){
        if(frame==null)return;
        var beat=GhostHauntingChoreography.forEvent(frame.id()).beats().get(frame.beat());
        var cue=new LanSound.CueEvent(beat.cue(),frame.pan(),frame.volume(),frame.tick());
        enqueue(new Playback(cue,GhostHauntingChoreography.synthesize(frame,effectsVolume())));
    }
    public void playRecording(FieldSoundRecorder.Clip clip){
        if(clip==null||closed||Boolean.getBoolean("beckenburg.audio.mute"))return;
        byte[] pcm=RecorderAudio.pcm(clip);
        if(clip.tier()==EquipmentTiers.Tier.I){
            byte[] stereo=new byte[pcm.length*2];
            for(int i=0;i<pcm.length;i+=2){
                stereo[i*2]=pcm[i];stereo[i*2+1]=pcm[i+1];
                stereo[i*2+2]=pcm[i];stereo[i*2+3]=pcm[i+1];
            }
            pcm=stereo;
        }
        enqueue(new Playback(null,pcm));
    }
    private static Voice render(Playback pending){
        byte[] pcm=pending.pcm();
        if(pcm==null){
            pcm=RecordedSfx.render(pending.cue(),effectsVolume());
            if(pcm==null)pcm=synthesize(pending.cue());
        }
        return new Voice(pcm,priority(pending),pending.source(),pending.generation());
    }
    private static void admit(java.util.List<Voice> voices,Voice newcomer){
        if(newcomer.pcm.length<4)return;
        if(voices.size()<MAX_VOICES){voices.add(newcomer);return;}
        Voice weakest=null;
        for(Voice existing:voices)
            if(weakest==null||existing.priority<weakest.priority)weakest=existing;
        if(weakest!=null&&weakest.priority<newcomer.priority){
            voices.remove(weakest);voices.add(newcomer);
        }
    }
    /** Blend signed stereo PCM at a shared 16-kHz clock, clipping only after summation.
     * Does not depend on a hardware mixer; overlapping events remain audible.
     */
    private static byte[] mix(java.util.List<Voice> voices){
        return mix(voices,1,1);
    }
    /** Interpolate within each hardware block to avoid gain zipper/clicks. */
    private static byte[] mix(java.util.List<Voice> voices,double start,double end){
        byte[] output=new byte[BLOCK_FRAMES*4];
        for(int frame=0;frame<BLOCK_FRAMES;frame++){
            long left=0,right=0;
            double hearScale=start+(end-start)*(frame+1)/BLOCK_FRAMES;
            for(Voice v:voices){
                if(v.position+3>=v.pcm.length)continue;
                int p=v.position;
                double scale=v.source==HEARING_SOURCE?hearScale:1;
                left+=Math.round((short)((v.pcm[p]&255)|(v.pcm[p+1]<<8))*scale);
                right+=Math.round((short)((v.pcm[p+2]&255)|(v.pcm[p+3]<<8))*scale);
                v.position+=4;
            }
            int l=(int)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,left));
            int r=(int)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,right));
            int p=frame*4;
            output[p]=(byte)l;output[p+1]=(byte)(l>>8);
            output[p+2]=(byte)r;output[p+3]=(byte)(r>>8);
        }
        voices.removeIf(v->v.position+3>=v.pcm.length);
        return output;
    }
    /** Headless regression of the exact same overlap math used by the audio thread. */
    public static byte[] mixForTest(byte[] first,byte[] second){
        if(first==null||second==null||first.length%4!=0||second.length%4!=0
                ||first.length<4||second.length<4)
            throw new IllegalArgumentException("Stereo 16-bit PCM required");
        java.util.List<Voice> voices=new java.util.ArrayList<>();
        admit(voices,new Voice(first,1));admit(voices,new Voice(second,4));
        return mix(voices);
    }
    /** Headless proof that hunter sound fades, while unrelated sound stays audible. */
    public static byte[] mixHearingForTest(byte[] heard,byte[] ordinary,double start,double end){
        if(heard==null||ordinary==null||heard.length!=BLOCK_FRAMES*4
                ||ordinary.length!=BLOCK_FRAMES*4||!Double.isFinite(start)
                ||!Double.isFinite(end)||start<0||end<0||start>1||end>1)
            throw new IllegalArgumentException("Invalid hearing mixer test input");
        java.util.List<Voice> voices=new java.util.ArrayList<>();
        admit(voices,new Voice(heard,2,HEARING_SOURCE,0));
        admit(voices,new Voice(ordinary,2));
        return mix(voices,start,end);
    }
    /** Pure PCM fixture-cancellation check using the exact production voice filter and mixer. */
    public static byte[] mixFixtureBlock(byte[][] pcm,int[] ids,int[] generations,FixtureGate gate){
        java.util.List<Voice> voices=new java.util.ArrayList<>();
        for(int n=0;n<pcm.length;n++)admit(voices,new Voice(pcm[n],1,ids[n],generations[n]));
        pruneFixtures(voices,gate);return mix(voices);
    }
    private static void pruneFixtures(java.util.List<Voice> voices,FixtureGate gate){voices.removeIf(v->!gate.valid(v.source,v.generation));}
    /** Close even a partially opened device; an unavailable output must never kill the worker. */
    private static void release(SourceDataLine line){
        if(line==null)return;
        try{line.stop();}catch(RuntimeException ignored){}
        try{line.flush();}catch(RuntimeException ignored){}
        try{line.close();}catch(RuntimeException ignored){}
    }
    private void run(){
        java.util.List<Voice> voices=new java.util.ArrayList<>();
        SourceDataLine line=null;
        boolean outputMissing=false;
        try{
            while(!closed){
                try{
                    if(voices.isEmpty()){
                        Playback first=queue.take();
                        if(closed)break;
                        admit(voices,render(first));
                    }
                    Playback next;
                    while((next=queue.poll())!=null)
                        if(fixtureGate.valid(next.source(),next.generation()))
                            admit(voices,render(next));
                    pruneFixtures(voices,fixtureGate);
                    if(voices.isEmpty())continue;
                    if(line==null){
                        line=outputFactory.create();
                        output=line;
                        line.open(FORMAT,4096);
                        line.start();
                    }
                    if(outputMissing){
                        System.err.println("Beckenburg effects audio output restored");
                        outputMissing=false;
                    }
                    double target=hearingGain;
                    byte[] block=mix(voices,hearingApplied,target);
                    hearingApplied=target;
                    for(int offset=0;offset<block.length&&!closed;){
                        int written=line.write(block,offset,block.length-offset);
                        if(written<=0)throw new IllegalStateException("Effects device accepted no audio frames");
                        offset+=written;
                    }
                }catch(LineUnavailableException|IllegalArgumentException
                        |IllegalStateException|SecurityException unavailable){
                    // Drop now-stale audio, not gameplay events or captions; keep polling
                    // fresh cues after a missing USB/headset device becomes available.
                    if(!outputMissing)
                        System.err.println("Beckenburg effects audio temporarily unavailable: "
                            +unavailable.getMessage());
                    outputMissing=true;
                    voices.clear();
                    queue.clear(); // No delayed hunt or interaction sounds after device recovery.
                    release(line);output=null;line=null;
                    if(!closed)Thread.sleep(350);
                }
            }
        }catch(InterruptedException stop){
            Thread.currentThread().interrupt();
        }finally{output=null;release(line);}
    }
    /** Pure deterministic stereo 16-bit PCM. Useful for audio quality and pan regression tests. */
    private static double woodenToy(double t,double noise){
        double first=t-.025,second=t-.105;
        return (first<0?0:.75*Math.sin(2*Math.PI*920*first)*Math.exp(-first*95))
            +(second<0?0:.63*Math.sin(2*Math.PI*640*second)*Math.exp(-second*85))
            +.09*noise*Math.exp(-t*24);
    }
    public static byte[] synthesize(LanSound.CueEvent event){
        if(event==null)throw new IllegalArgumentException("event required");
        int samples=switch(event.cue()){
            case WHISPER->5600; case DISTURB->3200; case MANIFEST->7200;
            case STRIKE->3800; case FOOTFALL->2400;
            case DOOR->3400; case EQUIPMENT->3000; case RITUAL->7300;
            case SIGNATURE->18000;
            case STEP,STEP_STONE,STEP_CARPET,STEP_WOOD->2100; case SWITCH,SELECT,UI_CLICK,UI_BACK->1250;
            case UI_REJECT->3200;case PURCHASE->5500;
            case BREAKER,VAN_DOOR->6800; case PICKUP,BOOK,PINES_REGISTER_RUSTLE->3900;
            case DEVICE_ON,DEVICE_OFF,SCANNER->4500;
            case CAMERA->2600; case WARD->9500; case POTION->5100;
            case RITUAL_START,RITUAL_END->12000;case IMPACT->7500;
            case GHOST_DRIFT->9300;
            case TOY_WINDUP->4800;
            case TOWER_BELL->SAMPLE_RATE*4;
            case DOTS_MOTOR->6800;case DOTS_STOP->2400;
            case SPARK->1600;case INCENSE_BURN->5500;
            case FIRELIGHT_IGNITE->3400;case FIRELIGHT_OUT->2600;
            case TENSION_BUILD->24000;case LOCKED_DOOR_RATTLE->12400;
            case HORROR_STING_A,HORROR_STING_B,HORROR_STING_C->14800;
            case DROP->3300;case ELECTRIC_HUM->9600;case MONITOR_HUM->6200;
            case PHONE_RING,ALARM_BELL,FIRE_BELL,RADIO_PLAY,RUNNING_WATER->9600;
            case SPIRIT_BOX_STATIC->8800;
            case SPIRIT_BOX_LEAVE,SPIRIT_BOX_HELP,SPIRIT_BOX_HERE,SPIRIT_BOX_OUT->11200;
        };
        byte[] output=new byte[samples*4];
        double pan=event.pan()/100.0;
        double left=Math.sqrt((1-pan)/2.0),right=Math.sqrt((1+pan)/2.0);
        double gain=event.volume()/100.0*effectsVolume()/100.0;
        int hash=0x51b07 + 37*event.cue().ordinal();
        for(int i=0;i<samples;i++){
            double t=i/(double)SAMPLE_RATE;
            double env=Math.pow(Math.sin(Math.PI*(i+.5)/samples),.7);
            hash^=hash<<13;hash^=hash>>>17;hash^=hash<<5;
            double noise=((hash&65535)/32767.5)-1;
            double wave=switch(event.cue()){
                case WHISPER->.48*noise*Math.sin(2*Math.PI*48*t)+.28*Math.sin(2*Math.PI*(110+25*Math.sin(t*24))*t);
                case DISTURB->.70*Math.sin(2*Math.PI*(85-45*t)*t)+.30*noise*Math.exp(-t*22);
                case MANIFEST->.55*Math.sin(2*Math.PI*(90+140*t)*t)+.18*noise;
                case STRIKE->.58*Math.sin(2*Math.PI*(100+50*t)*t)+.25*noise;
                case FOOTFALL->.68*Math.sin(2*Math.PI*(70-110*t)*t)+.16*noise;
                case DOOR->.52*Math.sin(2*Math.PI*(88-30*t)*t)+.35*noise*Math.exp(-t*16);
                case EQUIPMENT->.50*Math.sin(2*Math.PI*840*t)+.22*Math.sin(2*Math.PI*420*t);
                case RITUAL->.40*Math.sin(2*Math.PI*(122+13*Math.sin(t*15))*t)+.27*noise*Math.sin(2*Math.PI*27*t);
                case SIGNATURE->.30*Math.sin(2*Math.PI*(67+160*t*t)*t)
                    +.29*Math.sin(2*Math.PI*(97+22*Math.sin(t*21))*t)
                    +.23*noise*Math.sin(2*Math.PI*31*t);
                // Intentionally different mechanical envelopes and spectra for every action.
                case STEP->.38*noise*Math.exp(-t*35)+.49*Math.sin(2*Math.PI*(73-36*t)*t)*Math.exp(-t*28);
                case STEP_STONE->.60*noise*Math.exp(-t*44)+.36*Math.sin(2*Math.PI*(132-90*t)*t)*Math.exp(-t*30);
                case STEP_CARPET->.18*noise*Math.exp(-t*28)+.20*Math.sin(2*Math.PI*(55-18*t)*t)*Math.exp(-t*29);
                case STEP_WOOD->.44*noise*Math.exp(-t*41)+.43*Math.sin(2*Math.PI*(185-120*t)*t)*Math.exp(-t*22);
                case SWITCH->.73*noise*Math.exp(-t*90)+.18*Math.sin(2*Math.PI*480*t)*Math.exp(-t*45);
                case BREAKER->.6*noise*Math.exp(-t*31)+.42*Math.sin(2*Math.PI*75*t)*Math.exp(-t*12);
                case VAN_DOOR->.38*Math.sin(2*Math.PI*(81+28*t)*t)+.23*noise*Math.sin(2*Math.PI*28*t);
                case UI_CLICK->.30*Math.sin(2*Math.PI*890*t)*Math.exp(-t*48)+.22*noise*Math.exp(-t*95);
                case UI_BACK->.25*Math.sin(2*Math.PI*(560-290*t)*t)*Math.exp(-t*34);
                case UI_REJECT->.27*Math.sin(2*Math.PI*(340-220*t)*t)*Math.exp(-t*22)
                    +.15*Math.sin(2*Math.PI*155*t)*Math.exp(-t*27);
                case PURCHASE->.34*Math.sin(2*Math.PI*(550+260*t)*t)*Math.exp(-t*8)
                    +.24*Math.sin(2*Math.PI*(825+180*t)*t)*Math.exp(-t*14)
                    +.08*noise*Math.exp(-t*38);
                case PICKUP->.3*Math.sin(2*Math.PI*(390+200*t)*t)*Math.exp(-t*20)+.2*noise*Math.exp(-t*35);
                case SELECT->.23*Math.sin(2*Math.PI*540*t)*Math.exp(-t*44)+.17*Math.sin(2*Math.PI*730*t)*Math.exp(-t*37);
                case DEVICE_ON->.42*Math.sin(2*Math.PI*(280+250*t)*t)*Math.exp(-t*10)+.2*noise*Math.exp(-t*22);
                case DEVICE_OFF->.35*Math.sin(2*Math.PI*(510-320*t)*t)*Math.exp(-t*14);
                case SCANNER->.35*Math.sin(2*Math.PI*(750+Math.sin(t*47)*145)*t)+.1*noise;
                case CAMERA->.72*noise*Math.exp(-t*105)+.25*Math.sin(2*Math.PI*140*t)*Math.exp(-t*37);
                case BOOK,PINES_REGISTER_RUSTLE->.52*noise*Math.exp(-t*12)*Math.sin(2*Math.PI*35*t);
                case WARD->.42*Math.sin(2*Math.PI*(170+580*t)*t)*Math.exp(-t*6)+.18*noise*Math.sin(2*Math.PI*29*t);
                case POTION->.25*Math.sin(2*Math.PI*160*t)*Math.exp(-t*12)+.34*noise*Math.exp(-t*22);
                case RITUAL_START->.36*Math.sin(2*Math.PI*(70+210*t)*t)+.19*Math.sin(2*Math.PI*111*t)+.15*noise;
                case RITUAL_END->.3*Math.sin(2*Math.PI*(240-180*t)*t)+.25*Math.sin(2*Math.PI*70*t)+.12*noise;
                case IMPACT->.62*noise*Math.exp(-t*30)+.49*Math.sin(2*Math.PI*(102-83*t)*t)*Math.exp(-t*8);
                case TOY_WINDUP->woodenToy(t,noise);
                case GHOST_DRIFT->.39*Math.sin(2*Math.PI*(67+160*t)*t)+.22*noise*Math.sin(2*Math.PI*23*t);
                case DOTS_MOTOR->.34*Math.sin(2*Math.PI*(155+25*Math.sin(t*26))*t)
                    +.19*Math.sin(2*Math.PI*320*t)+.12*noise;
                case DOTS_STOP->.44*Math.sin(2*Math.PI*(440-300*t)*t)*Math.exp(-t*15)
                    +.18*noise*Math.exp(-t*22);
                case SPARK->.68*noise*Math.exp(-t*34)
                    +.24*Math.sin(2*Math.PI*94*t)*Math.exp(-t*18);
                case INCENSE_BURN->.48*noise*Math.sin(2*Math.PI*42*t)
                    +.14*Math.sin(2*Math.PI*83*t);
                case FIRELIGHT_IGNITE->.43*noise*Math.exp(-t*14)
                    +.22*Math.sin(2*Math.PI*(89+24*t)*t);
                case FIRELIGHT_OUT->.42*noise*Math.exp(-t*19)
                    +.22*Math.sin(2*Math.PI*(135-62*t)*t);
                case TENSION_BUILD->.30*Math.sin(2*Math.PI*(67+34*t)*t)
                    +.27*Math.sin(2*Math.PI*(91+56*t)*t)
                    +.18*noise*(.3+Math.min(1,t*4));
                // A repeated mechanical handle strike, never played for ordinary openable doors.
                case LOCKED_DOOR_RATTLE->.72*noise*
                    (Math.exp(-25*Math.abs(t-.10))+Math.exp(-28*Math.abs(t-.27))
                    +Math.exp(-30*Math.abs(t-.44)))*.55
                    +.33*Math.sin(2*Math.PI*116*t)*Math.exp(-t*4);
                case HORROR_STING_A->.34*Math.sin(2*Math.PI*(120-45*t)*t)
                    +.30*noise*Math.exp(-t*4);
                case HORROR_STING_B->.32*Math.sin(2*Math.PI*(201+55*t)*t)
                    +.24*Math.sin(2*Math.PI*70*t)+.19*noise;
                case HORROR_STING_C->.40*Math.sin(2*Math.PI*(67+190*t*t)*t)
                    +.29*noise*Math.sin(2*Math.PI*19*t);
                case DROP->.43*noise*Math.exp(-t*22)+.33*Math.sin(2*Math.PI*(110-75*t)*t)*Math.exp(-t*16);
                case ELECTRIC_HUM->.24*Math.sin(2*Math.PI*60*t)+.19*Math.sin(2*Math.PI*120*t)+.12*noise;
                case MONITOR_HUM->.20*Math.sin(2*Math.PI*220*t)+.12*Math.sin(2*Math.PI*440*t)+.08*noise;
                case PHONE_RING->(.36*Math.sin(2*Math.PI*440*t)+.28*Math.sin(2*Math.PI*480*t))*(Math.sin(t*60)>-.3?1:.18);
                case ALARM_BELL->(.40*Math.sin(2*Math.PI*1700*t)+.22*Math.sin(2*Math.PI*2317*t))*Math.exp(-Math.floorMod(i,1800)/850.0);
                case TOWER_BELL->FixtureSoundscape.sample(FixtureSoundscape.Sound.TOWER_BELL,i)/32768.0;
                case FIRE_BELL->.55*Math.sin(2*Math.PI*1250*t)*Math.exp(-Math.floorMod(i,3000)/1400.0)+.20*Math.sin(2*Math.PI*1823*t);
                case RADIO_PLAY->.17*noise+.28*Math.sin(2*Math.PI*(switch((int)(t*8)%4){case 0->220;case 1->261.63;case 2->329.63;default->293.66;})*t)+.12*Math.sin(2*Math.PI*110*t);
                case RUNNING_WATER->.50*noise*(.65+.35*Math.sin(t*71))+.12*Math.sin(2*Math.PI*(820+260*Math.sin(t*19))*t);
                // This is only a hardware-safe fallback; packaged spoken WAVs
                // are mandatory for intelligible Spirit Box responses.
                case SPIRIT_BOX_STATIC -> .42*noise*(.7+.3*Math.sin(2*Math.PI*17*t))
                    +.07*Math.sin(2*Math.PI*890*t);
                case SPIRIT_BOX_LEAVE,SPIRIT_BOX_HELP,SPIRIT_BOX_HERE,SPIRIT_BOX_OUT ->
                    .23*noise*Math.sin(2*Math.PI*83*t)+.19*Math.sin(2*Math.PI*165*t);
            };
            double value=Math.max(-.85,Math.min(.85,wave*env*gain));
            short lv=(short)Math.round(value*left*22000),rv=(short)Math.round(value*right*22000);
            int at=i*4;
            output[at]=(byte)lv;output[at+1]=(byte)(lv>>8);
            output[at+2]=(byte)rv;output[at+3]=(byte)(rv>>8);
        }
        return output;
    }
    @Override public void close(){
        closed=true;
        queue.clear();
        worker.interrupt();
        release(output); // Unblock a blocked device write during view/application shutdown.
    }
}
