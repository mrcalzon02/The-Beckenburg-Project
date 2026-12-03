package org.beckenburg;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Public assignment dossier. It contains no current entity identity or hidden mission state. */
public final class SiteCaseFiles {
    private SiteCaseFiles(){}
    public record File(String reference,String name,String address,List<String> history,List<String> conditions){}
    public static File forSite(String id){return canonicalFile(SiteStories.canonical(id));}
    private static File canonicalFile(String id){
        var identity=SiteStories.identity(id);
        return switch(id){
            case "house" -> new File("BB / RES-017",identity.title(),identity.address(),List.of(
                "1886: Built as a family home. The Vale family kept photographs, correspondence and repaired household goods across three generations.",
                "1983: Plumbing renewed. The cellar laundry and boiler served a house heated by water radiators, without underfloor heating.",
                "Late 2022 / Emergence Day: Neighbours joined the Vales in a cellar refuge. Their shelter card records a shared headcount and a departure, rather than a list of confirmed deaths.",
                "After evacuation: A Lantern Concord relief crew collected bedding. A later return volunteer left repair notes; those visits did not certify the whole house safe."),List.of(
                "OBJECTIVE: Remove the supernatural threat and prepare the house for a civilian return inspection. Establish findings in the field.",
                "ACCESS: Front approach, two domestic floors and cellar, linked by stairs. Preserve retreat through the hall and foyer.",
                "SERVICES: Existing electricity, boiler and radiator pipework. A working switch is not proof of safe wiring, hot water or a lit boiler.",
                "TRACES: Mending tin, household letters, interrupted chores, refuge bedding and dated return notes. Ordinary wear and old names do not identify the current entity."));
            case "farmhouse" -> new File("BB / AGR-004",identity.title(),identity.address(),List.of(
                "1798: Farmhouse established beside the orchard and farm lane. Repair receipts describe the hard winter of 1947.",
                "Before late 2022: The working farm added a landing washroom and a shed laundry. Tools, seed stores and family rooms shared the same yard.",
                "Emergence Day: Refugees reached Hollowmere as transport failed. Growers pooled food and recorded sleeping places rather than treating the farm as an empty ruin.",
                "The following years: Lantern wardens kept ration and wash rotas. A Meridian Survey correction withdrew an earlier lane clearance; the farm remains a reclamation assignment."),List.of(
                "OBJECTIVE: Clear the occupied buildings so food production and a dependable rural refuge can return.",
                "ACCESS: House, root cellar, barn, hayloft and tool shed. Keep gates, stairs and routes between buildings clear.",
                "SERVICES: Radiators in the house, electrical service and a separate laundry. Barn and loft have no domestic heating; there is no underfloor heat.",
                "TRACES: Saved seed, repaired boots, laundry, allocation lists and later shelter supplies. Recent tins date an occupation, not an entity."));
            case "school" -> new File("BB / CIV-008",identity.title(),identity.address(),List.of(
                "1894: Ravenshade opened as a neighbourhood school. The infant department followed in 1911 and a secondary extension in 1956.",
                "Before Emergence Day: Lessons, school meals, sport and caretaker repairs continued around successive heating installations.",
                "Late 2022: Classrooms became an emergency reception point. Staff and volunteers recorded arrivals, reunions and departures as parts of the building were lost.",
                "The following years: Relief workers used selected rooms. Meridian volunteers checked copied routes; blank names in the evacuation register remain unresolved, not presumed dead."),List.of(
                "OBJECTIVE: Remove the threat and recover a building large enough for public services, shelter and future teaching.",
                "ACCESS: Ground classrooms, cafeteria, nurse room and gym; upper library and assembly rooms; basement plant. Corridors are the main withdrawal routes.",
                "SERVICES: Old coal and oil plant retained out of service beside a modern boiler. Radiators heat occupied rooms; no underfloor heat. Toilets and washbasins show later repairs.",
                "TRACES: Coursework beneath relief registers, meal records, medical supplies and caretaker isolation notes. Children's belongings are human history, never automatic evidence of a child ghost."));
            case "college" -> {
                var thread=WorldLore.site(id);
                yield new File("BB / COLLEGE",identity.title(),identity.address(),
                    List.of(identity.history(),thread.emergence(),thread.survival(),thread.trace()),
                    List.of("OBJECTIVE: Identify the present threat, carry out the appropriate rite, and prepare the campus for a return inspection.",
                        "ACCESS: Use the loaded building's floor plan and keep a known route back to the van.",
                        "SERVICES: Check the electrical controls before relying on the building's lights.",
                        "HISTORY: Coursework and relief records describe former occupants, not the present entity."));
            }
            case "prison","asylum" -> {
                var thread=WorldLore.site(id);
                yield new File(id.equals("prison")?"BB / PRISON":"BB / ASYLUM",identity.title(),identity.address(),
                    List.of(identity.history(),thread.survival(),thread.trace()),
                    List.of("OBJECTIVE: Identify the present threat, perform the appropriate rite, and prepare the institution for a return inspection.",
                        "ACCESS: Follow the loaded site's marked approaches and floor plan. Do not infer an open route from a historical record.",
                        "SERVICES: Locate the fitted electrical controls before relying on lighting.",
                        "HISTORY: These accounts concern the people who used the building, not the identity of the present entity."));
            }
            case "wld-04" -> new File("BB / WLD-04",identity.title(),identity.address(),List.of(
                "The ranger station recorded wind and smoke bearings from the tower. A roadhead supply shelter serves the lower approach.",
                "Late 2022: The lookout relayed interrupted calls from the forest road. A radio keeper maintained the signal for travellers.",
                "During return surveys, Meridian volunteers copied bearings and kept the ranger-room transcript with the receiver."),List.of(
                "OBJECTIVE: Investigate the ranger station and clearing, identify the current threat, and carry out the appropriate rite.",
                "ACCESS: The hut and ranger store have walk-in refuges. The contour return reaches the roadhead. The tower is an optional branch with one stair approach.",
                "SERVICES: The roadhead shelter holds the diesel generator and breaker. Starting the engine leaves a tripped breaker open.",
                "RECORDS: Read the ranger transcript on the lower circuit. The optional cab log preserves later bearings. Gather instrument evidence for the current case."));
            case "wld-05" -> new File("BB / WLD-05",identity.title(),identity.address(),List.of(
                "The assay office recorded ore grades and crew wages. Surface stores and the wash house served the haul workings.",
                "Late 2022: A return party checked both stair approaches. The crew tally carries unresolved entries."),
                List.of("OBJECTIVE: Identify the current threat and carry out the appropriate rite before withdrawing to the van.",
                "ACCESS: The haul stairs and ventilation stairs connect the headhouse and workings. The collapsed hoist bay is sealed behind a fixed guard.",
                "SERVICES: The roadhead generator and breaker supply the working lights. The lower sump is guarded.",
                "RECORDS: The assay ledger and rescue tally describe past work and the return party. Collect instrument evidence for the current case."));
            case "wld-06" -> new File("BB / WLD-06",identity.title(),identity.address(),List.of(
                "The shore cottages served two fishing households. Catch passed through the fish house and both piers shared the cross-dock.",
                "Late 2022: Crews made repeated rescue crossings after the land routes broke. The departure tally and a reused catch sheet record the fuel allotments and landings."),
                List.of("OBJECTIVE: Investigate the current threat, perform the appropriate rite, and withdraw to the van.",
                "ACCESS: Follow shore street to the cottages and quay. The cross-dock joins the piers. Both guarded stairs lead to the dry undercroft. Stay on the decks at the water's edge.",
                "SERVICES: The shore-street generator and breaker supply six room circuits. Refuge cupboards stand in the cottages and net shed.",
                "RECORDS: Read the boathouse departure tally and fish house crossing sheet. Collect evidence of the current haunting using your instruments."));
            case "wld-07","wld-07-mortuary" -> cemeteryFile(id,identity);
            default -> {
                var story=WorldLore.SITES.stream().filter(s->s.id().equals(id)).findFirst().orElse(null);
                yield new File("BB / "+id.toUpperCase(java.util.Locale.ROOT),story==null?identity.title():story.title(),identity.address(),
                    story==null?List.of(identity.history()):List.of(story.emergence(),story.survival(),story.trace()),
                    List.of("OBJECTIVE: Remove the supernatural threat and make the place safe for ordinary people.","Survey access, services and retreat routes on arrival. Historical testimony is not proof of the current entity."));
            }
        };
    }
    private static File cemeteryFile(String id,SiteStories.Identity identity){
        boolean annex=id.equals("wld-07-mortuary");
        return new File(annex?"BB / WLD-07 / VALE":"BB / WLD-07",identity.title(),identity.address(),
            List.of(identity.history(),
                "Late 2022: Search parties separated last sightings from memorial entries while families waited for word."),
            List.of("OBJECTIVE: Investigate the current threat, carry out the appropriate rite, and return to the van.",
                annex?"ACCESS: Enter the mortuary through the visitor hall or receiving bay. The cemetery has two stairs into the ossuary."
                     :"ACCESS: The chapel links the forecourt and memorial garden. Both stair pavilions descend to the ossuary.",
                "SERVICES: The caretaker shelter houses the generator and breaker behind the cottage. Starting the generator leaves a tripped breaker open.",
                annex?"RECORDS: Read the memorial register in the lower archive and the visitor register at Vale reception."
                     :"RECORDS: Read the memorial register in the lower archive. Collect current evidence with your instruments."));
    }

    /** Public assignment adapted to the actual loaded architecture, never to a
     * review flag or a newer reconstruction that is not being played.
     */
    static File forMap(HouseMap map){
        var f=forSite(map.level().id());
        if(map.nativeInvestigation()==null)return f;
        var conditions=new ArrayList<String>();
        if(map.site()==HouseMap.Site.PRISON&&map.level().id().equals("prison")){
            conditions.add(f.conditions().get(0));
            conditions.add("ACCESS: From the forecourt, pass reception and intake to reach the west cellhouse. The rear cross-passage connects the ground-floor wings and the service/medical range.");
            conditions.add("CUSTODY: The vehicle sally and exercise-yard gates have independent manual release handles. Power loss does not make a manual gate inoperable. Hatched rooms on the plan are sealed, not a promised search route.");
            conditions.add("LEVELS: Upper galleries at +3.4 m; the plant is below the ground floor at -3 m. Keep a known return route through the staffed entrance.");
            conditions.add("HISTORY: The joint evacuation headcount remains unresolved. Do not infer the present entity from custody records.");
        }else if(map.site()==HouseMap.Site.ASYLUM&&map.level().id().equals("asylum")){
            conditions.add(f.conditions().get(0));
            conditions.add("ACCESS: The admission and interview rooms lead to records and the central ward corridor. The day room opens toward the patient court.");
            conditions.add("LEVELS: The main flight reaches the upper ward at +3.4 m. The service stair at the east end descends to the -3 m plant. Follow the service corridor rather than assuming every stair reaches the cellar.");
            conditions.add("HISTORY: A protected ward and later rescue annotations describe care during evacuation. They do not identify the current entity.");
        }else if(map.site()==HouseMap.Site.SCHOOL&&map.level().id().equals("school")){
            conditions.add(f.conditions().get(0));
            conditions.add("ACCESS: The foyer leads to the main school corridor. Classrooms and science rooms lie west; the dining, kitchen and health range lies east beside the gym.");
            conditions.add("LEVELS: The main stair reaches the upper corridor, library and assembly room at +3.6 m. The separate service stair descends to the -3 m plant.");
            conditions.add("SERVICES: Keep the plant access clear. The fitted main breaker is indexed below; lighting state must be checked in the field.");
            conditions.add("HISTORY: The evacuation register records arrivals and departures, not a confirmed list of deaths or the identity of the present entity.");
        }else if(map.site()==HouseMap.Site.COLLEGE&&map.level().id().equals("college")){
            conditions.add(f.conditions().get(0));
            conditions.add("ACCESS: Cross the campus green to the teaching lobby, library issue area or residence and union range. The open green is an alternative to indoor circulation.");
            conditions.add("LEVELS: Upper teaching and library circulation links toward the residence corridor via the bridge at +3.6 m. The west and east cellar stairs connect the -3 m service tunnels.");
            conditions.add("BOUNDARIES: Hatched rooms on the plan are sealed survey context, including restricted teaching, library and residence spaces. Do not assume a route through them.");
            conditions.add("HISTORY: Aid-station records and the volunteers' repaired receiver describe the evacuation and return work, not the present entity.");
        }else conditions.addAll(f.conditions());

        // Static authored fixtures are public planning information. This index
        // contains every rite, never a selected rite, ghost anchor, occupancy,
        // active hiding pocket, current evidence, or power/door state.
        var plan=map.sitePlan();
        conditions.add("SURVEYED FLOOR PAGES: "+java.util.stream.IntStream.range(0,plan.floors().size())
            .mapToObj(plan::floorLabel).collect(java.util.stream.Collectors.joining(" / ")));
        for(var s:map.level().sockets())if(s.type().equals("breaker")||s.type().equals("generator")){
            conditions.add((s.type().equals("breaker")?"MAIN BREAKER":"GENERATOR")+": "+
                installationLocation(map,s.room(),s.x(),s.y(),s.z()));
        }
        for(var rite:RitualSites.all(map))
            conditions.add(rite.name()+": "+installationLocation(map,rite.room(),rite.x(),rite.y(),rite.z()));
        conditions.add("The installations are survey references only. Determine the correct rite from live evidence and check actual access and power in the field.");
        return new File(f.reference(),f.name(),f.address(),f.history(),List.copyOf(conditions));
    }
    private static String installationLocation(HouseMap map,int owner,double x,double y,double z){
        var plan=map.sitePlan();
        int page=plan.positionPage(map,owner,x,y,z);
        // Use the same measured ownership rule as the handheld/van markers.
        // A legacy owner anchor can be on an entirely different floor.
        if(page<0)return "Survey location unresolved; confirm in the field";
        var space=map.nativeInvestigation().spaceAt(x,y,z);
        String name=space!=null&&space.owner()==owner?space.id():map.roomName(owner);
        return name.replace('-', ' ')+" / "+plan.floorLabel(page);
    }

    public static List<String> page(HouseMap map,int page,List<String> status){
        var f=forMap(map);
        return switch(Math.floorMod(page,3)){
            case 0 -> List.of(f.reference(),f.name(),f.address(),"ASSIGNMENT / RECLAMATION",f.conditions().get(0),"HISTORY: "+f.history().get(0),"Turn to the history and field-condition sheets. Observe, record, remove the threat, then return for inspection.");
            case 1 -> f.history();
            default -> {var lines=new ArrayList<>(f.conditions());lines.addAll(status);yield lines;}
        };
    }
    /** Texture is printed on the existing paper triangles, inside their original UV boundary. */
    public static BufferedImage paper(String id){
        var f=forSite(id);var image=new BufferedImage(512,768,BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();
        try{
            g.setColor(new Color(220,211,184));g.fillRect(0,0,512,768);
            g.setColor(new Color(207,198,172));for(int y=0;y<768;y+=3)g.drawLine(0,y,511,y);
            g.setColor(new Color(44,53,50));g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,21));g.drawString("BECKENBURG PROJECT",30,55);
            g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,16));g.drawString(f.reference(),30,83);
            g.drawLine(30,100,482,100);g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,28));int y=143;
            for(String line:wrap(g,f.name(),450)){g.drawString(line,30,y);y+=33;}
            g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,18));
            for(String paragraph:List.of(f.address(),"FIELD ASSIGNMENT",f.conditions().get(0),f.history().get(0),"E: OPEN COMPLETE CASE FILE")){
                y+=18;for(String line:wrap(g,paragraph,450)){if(y>714)break;g.drawString(line,30,y);y+=25;}
            }
        }finally{g.dispose();}return image;
    }
    public static int material(HouseMap map){return GlbProps.surfaceMaterial("Site case sheet v2 / "+map.level().id(),paper(map.level().id()));}
    static List<String> wrap(Graphics2D g,String paragraph,int width){
        var result=new ArrayList<String>();String row="";
        for(String word:paragraph.split(" ")){String next=row.isEmpty()?word:row+" "+word;if(!row.isEmpty()&&g.getFontMetrics().stringWidth(next)>width){result.add(row);row=word;}else row=next;}
        if(!row.isEmpty())result.add(row);return result;
    }
    public static final class Reader {
        int page,scroll;
        public void reset(){page=scroll=0;}
        public void key(int key){
            if(key==KeyEvent.VK_RIGHT||key==KeyEvent.VK_PAGE_DOWN){page=(page+1)%3;scroll=0;}
            if(key==KeyEvent.VK_LEFT||key==KeyEvent.VK_PAGE_UP){page=Math.floorMod(page-1,3);scroll=0;}
            if(key==KeyEvent.VK_UP)scroll=Math.max(0,scroll-1);
            if(key==KeyEvent.VK_DOWN)scroll++;
        }
        public void draw(Graphics2D g,int w,int h,HouseMap map,List<String> status){
            sheet(g,w,h,forSite(map.level().id()).name()+" / "+List.of("Assignment","History","Field conditions").get(page),page(map,page,status),this);
        }
    }
    static void sheet(Graphics2D source,int width,int height,String title,List<String> paragraphs,Reader reader){
        var g=(Graphics2D)source.create();try{
            int w=Math.min(720,width-28),h=Math.min(510,height-32),x=(width-w)/2,y=(height-h)/2;
            g.setColor(new Color(20,25,26,249));g.fillRoundRect(x,y,w,h,10,10);
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,16));g.setColor(new Color(230,212,171));
            int yy=y+26;for(String line:wrap(g,title,w-36)){g.drawString(line,x+18,yy);yy+=21;}
            g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,14));var lines=new ArrayList<String>();
            for(String p:paragraphs){lines.addAll(wrap(g,p,w-40));lines.add("");}
            int rows=Math.max(1,(y+h-53-yy)/21);reader.scroll=Math.min(reader.scroll,Math.max(0,lines.size()-rows));
            g.setColor(new Color(216,218,205));for(int i=0;i<rows&&i+reader.scroll<lines.size();i++)g.drawString(lines.get(i+reader.scroll),x+18,yy+11+i*21);
            g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,12));g.setColor(new Color(166,186,177));
            g.drawString("LEFT / RIGHT: PAGES   UP / DOWN: SCROLL   E / ESC: CLOSE",x+18,y+h-18);
        }finally{g.dispose();}
    }
}
