package org.beckenburg;

import java.awt.*;
import java.awt.event.*;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import org.beckenburg.LevelDefinition.Vec;

/** Isolated native inspection using the real game renderer, native doors and
 * swept-body movement. This is intentionally not an editor persistence adapter.
 */
final class NativeMapInspector extends JPanel {
    private final HouseMap map;
    private final SceneRenderer renderer=new SceneRenderer();
    private final JLabel status=new JLabel(" ");
    private final JComboBox<NativeMapReview.Stop> stops;
    private final JComboBox<LevelDefinition.Portal> doors;
    private final JPanel viewport=new JPanel(){
        @Override protected void paintComponent(Graphics g){
            super.paintComponent(g);
            GraphicsOptions.current().draw((Graphics2D)g,renderer.image(),getWidth(),getHeight());
        }
    };
    private Vec feet;
    private int dragX,dragY;

    static void show(JFrame owner,HouseMap.Site site){
        var dialog=new JDialog(owner,"Native map inspection — "+site,true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.add(new JLabel("Loading packaged native geometry and collision…",SwingConstants.CENTER));
        dialog.setSize(1120,740);dialog.setMinimumSize(new Dimension(820,540));
        dialog.setLocationRelativeTo(owner);
        var loader=new SwingWorker<HouseMap,Void>(){
            @Override protected HouseMap doInBackground(){return NativeMapReview.open(site);}
            @Override protected void done(){
                if(!dialog.isDisplayable())return;
                try{
                    dialog.setContentPane(new NativeMapInspector(owner,get()));
                    dialog.revalidate();dialog.repaint();
                }catch(Exception failure){
                    JOptionPane.showMessageDialog(dialog,"Native inspection failed: "+failure,
                        "Map source could not load",JOptionPane.ERROR_MESSAGE);
                    dialog.dispose();
                }
            }
        };
        loader.execute();
        try{dialog.setVisible(true);}
        finally{loader.cancel(true);dialog.dispose();}
    }

    NativeMapInspector(JFrame owner,HouseMap map){
        super(new BorderLayout(6,6));
        this.map=map;
        setBorder(BorderFactory.createEmptyBorder(7,7,7,7));
        renderer.setRenderSize(640,400);renderer.lamp=false;renderer.pitch=-.10;
        var scene=map.nativeInvestigation();
        var identity=new JPanel(new GridLayout(0,1,2,2));
        identity.add(new JLabel(map.level().title()+" — READ-ONLY NATIVE SOURCE"));
        var revision=new JTextField(map.level().revision());revision.setEditable(false);
        revision.setToolTipText("Exact game level revision");identity.add(revision);
        var hash=new JTextField("Collision SHA-256: "+scene.physics().sha256());hash.setEditable(false);
        identity.add(hash);
        identity.add(new JLabel(scene.spaces().size()+" measured volumes / "+scene.doors().size()+
            " fitted doors. No saved edit or campaign state is modified."));
        add(identity,BorderLayout.NORTH);

        viewport.setBackground(Color.BLACK);viewport.setPreferredSize(new Dimension(900,530));
        add(viewport,BorderLayout.CENTER);
        var controls=new JPanel(new GridLayout(0,1,2,2));
        var selection=new JPanel(new FlowLayout(FlowLayout.LEFT,5,2));
        stops=new JComboBox<>(NativeMapReview.stops(map).toArray(NativeMapReview.Stop[]::new));
        stops.setPrototypeDisplayValue(new NativeMapReview.Stop("measured architectural space / owner 12 / -3.4 m / SEALED",null));
        selection.add(new JLabel("View:"));selection.add(stops);
        stops.addActionListener(e->jump((NativeMapReview.Stop)stops.getSelectedItem()));
        doors=new JComboBox<>(scene.doors().stream().map(d->d.spec().portal()).toArray(LevelDefinition.Portal[]::new));
        doors.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus){
                var label=(JLabel)super.getListCellRendererComponent(list,value,index,selected,focus);
                if(value instanceof LevelDefinition.Portal p)
                    label.setText("Door "+p.id()+" / "+p.a()+" ↔ "+p.b());
                return label;
            }
        });
        var toggle=new JButton("Toggle review door");
        toggle.setEnabled(doors.getItemCount()>0);
        toggle.addActionListener(e->{
            var p=(LevelDefinition.Portal)doors.getSelectedItem();
            if(p!=null){
                // The explicit isolated review command sets the final leaf pose;
                // it is not a claim that a live hunter was in reach.
                map.toggleDoor(p.id(),System.nanoTime()-2_000_000_000L);
                render("Review door "+p.id()+" "+(map.doorOpen(p.id())?"open":"closed"));
            }
        });
        selection.add(doors);selection.add(toggle);controls.add(selection);

        var actions=new JPanel(new FlowLayout(FlowLayout.LEFT,5,2));
        for(int i=0;i<4;i++){
            final int direction=i;
            var button=new JButton(new String[]{"+Z","+X","-Z","-X"}[i]);
            button.addActionListener(e->{renderer.yaw=direction*Math.PI/2;render("Facing world axis");});
            actions.add(button);
        }
        var lamp=new JCheckBox("Flashlight");
        lamp.addActionListener(e->{renderer.lamp=lamp.isSelected();render("Flashlight changed");});
        actions.add(lamp);
        var reset=new JButton("Reset review doors");
        reset.addActionListener(e->{map.applyDoorSnapshot("");render("Review doors reset");});actions.add(reset);
        var playtest=new JButton("Spectral playtest");
        playtest.setEnabled(owner!=null);
        playtest.addActionListener(e->{
            try{EditorPlaytest.run(owner,map,null);render("Returned from isolated playtest");}
            catch(java.io.IOException failure){status.setText("Playtest failed: "+failure.getMessage());}
        });actions.add(playtest);
        actions.add(new JLabel("WASD walk • arrow keys / drag look"));controls.add(actions);
        controls.add(status);add(controls,BorderLayout.SOUTH);

        bind(KeyEvent.VK_W,()->walk(.42,0));bind(KeyEvent.VK_S,()->walk(-.42,0));
        bind(KeyEvent.VK_A,()->walk(0,-.42));bind(KeyEvent.VK_D,()->walk(0,.42));
        bind(KeyEvent.VK_LEFT,()->look(.12,0));bind(KeyEvent.VK_RIGHT,()->look(-.12,0));
        bind(KeyEvent.VK_UP,()->look(0,.09));bind(KeyEvent.VK_DOWN,()->look(0,-.09));
        var drag=new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){dragX=e.getX();dragY=e.getY();}
            @Override public void mouseDragged(MouseEvent e){
                look((e.getX()-dragX)*.008,(dragY-e.getY())*.008);
                dragX=e.getX();dragY=e.getY();
            }
        };
        viewport.addMouseListener(drag);viewport.addMouseMotionListener(drag);
        jump((NativeMapReview.Stop)stops.getSelectedItem());
    }

    private void bind(int code,Runnable action){
        var key="native-inspect-"+code;
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(code,0),key);
        getActionMap().put(key,new AbstractAction(){
            @Override public void actionPerformed(ActionEvent e){action.run();}
        });
    }
    private void look(double yaw,double pitch){
        renderer.yaw+=yaw;renderer.pitch=Math.max(-1.35,Math.min(1.35,renderer.pitch+pitch));
        render("Look");
    }
    private void jump(NativeMapReview.Stop stop){
        if(stop==null)return;
        Vec next=NativeMapReview.standingPoint(map,stop);
        if(next==null){status.setText("No supported standing viewpoint: "+stop.label());return;}
        feet=next;render("Selected "+stop.label());
    }
    private void walk(double forward,double strafe){
        if(feet==null)return;
        double sin=Math.sin(renderer.yaw),cos=Math.cos(renderer.yaw);
        Vec next=map.resolveMove(feet,feet.x()+sin*forward+cos*strafe,feet.z()+cos*forward-sin*strafe);
        if(next==null){status.setText("Blocked by actual world collision");return;}
        feet=next;render("Walk");
    }
    private void render(String message){
        if(feet==null)return;
        renderer.x=feet.x();renderer.z=feet.z();
        renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;renderer.playerFeetElevation=feet.y();
        renderer.drawPractice(map,List.of(),0);
        status.setText(String.format(Locale.ROOT,"%s | x %.2f / y %.2f / z %.2f | owner %d",
            message,feet.x(),feet.y(),feet.z(),map.roomAt(feet.x(),feet.y(),feet.z())));
        viewport.repaint();
    }
}
