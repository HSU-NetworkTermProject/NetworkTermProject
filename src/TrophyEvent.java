import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import javax.swing.*;

public final class TrophyEvent extends JPanel {
    private final BufferedImage cup, hero;
    private final String name;
    public enum Mascot {
        GREEN("상찌","green"), CAT("한성냥이","cat"), DUO("꼬꼬 & 꾸꾸","duo"), BOOGI("상상부기","boogi");
        public final String title, file;
        Mascot(String title,String file){this.title=title;this.file=file;}
    }
    private final Mascot mascot;
    private double time;
    private static final double END=3.65;
    private static BufferedImage asset(String file) {
        try(InputStream in=TrophyEvent.class.getResourceAsStream("/trophy/"+file)){
            return in==null ? ImageIO.read(new File("assets/trophy", file)) : ImageIO.read(in);
        } catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    private TrophyEvent(String player, BufferedImage avatar, Mascot mascot){
        this.mascot=mascot;
        setOpaque(false);
        name=player;
        cup=asset("trophy.png");
        hero=avatar==null?asset(mascot.file+".png"):avatar;
        addMouseListener(new java.awt.event.MouseAdapter(){});
    }
    // Call once after the server confirms the award. No game state is changed here.
    public static void play(JFrame frame,String player,BufferedImage avatar,Runnable done){
        startEvent(frame,player,avatar,Mascot.BOOGI,done);
    }
    public static void playMascot(JFrame frame,String player,Mascot mascot,Runnable done){
        startEvent(frame,player,null,mascot,done);
    }
    private static void startEvent(JFrame frame,String player,BufferedImage avatar,Mascot mascot,Runnable done){
        if(!SwingUtilities.isEventDispatchThread()){
            SwingUtilities.invokeLater(()->startEvent(frame,player,avatar,mascot,done));
            return;
        }
        Component old=frame.getGlassPane();
        boolean visible=old.isVisible();
        TrophyEvent page=new TrophyEvent(player,avatar,mascot);
        frame.setGlassPane(page);
        page.setVisible(true);
        long start=System.nanoTime();
        new Timer(16,e->{
            page.time=(System.nanoTime()-start)/1e9;
            if(page.time<END){page.repaint();return;}
            ((Timer)e.getSource()).stop();
            if(frame.getGlassPane()==page){
                frame.setGlassPane(old);
                old.setVisible(visible);
            }
            if(done!=null)done.run();
        }).start();
    }
    private static double unit(double x){return Math.max(0,Math.min(1,x));}
    private static double pop(double x){
        double z=unit(x)-1;
        return 1+3*z*z*z+2*z*z;
    }
    private static void sprite(Graphics2D g,BufferedImage img,double y,double size,double angle){
        double s=size/Math.max(img.getWidth(),img.getHeight());
        AffineTransform a=new AffineTransform();
        a.translate(0,y);a.rotate(angle);a.scale(s,s);
        a.translate(-img.getWidth()/2.,-img.getHeight()/2.);
        g.drawImage(img,a,null);
    }
    private static void label(Graphics2D g,String text,int base,int size,int width,Color fill){
        Font f=new Font("Malgun Gothic",Font.BOLD,size);
        if(f.canDisplayUpTo(text)>=0)f=new Font("SansSerif",Font.BOLD,size);
        Shape s=f.createGlyphVector(g.getFontRenderContext(),text).getOutline();
        Rectangle2D b=s.getBounds2D();
        Graphics2D q=(Graphics2D)g.create();
        q.translate(0,base);
        double k=Math.min(1,width/Math.max(1,b.getWidth()));
        q.scale(k,k);q.translate(-b.getCenterX(),0);
        q.setStroke(new BasicStroke(size*.17f,1,1));
        q.setColor(new Color(0x103056));q.translate(0,size*.075);q.draw(s);
        q.translate(0,-size*.075);q.draw(s);
        q.setColor(fill);q.fill(s);q.dispose();
    }
    @Override protected void paintComponent(Graphics raw){
        Graphics2D g=(Graphics2D)raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        double t=time,scale=Math.min(getWidth()/1440.,getHeight()/900.);
        if(scale<=0){g.dispose();return;}
        g.translate(getWidth()/2.,getHeight()/2.);g.scale(scale,scale);g.translate(0,-450);
        double w=getWidth()/scale/2,h=getHeight()/scale/2;
        double progress=unit(t/.43)-unit((t-3.28)/.37);
        double edge=(2*progress-1)*(w+h*.28+150);
        g.rotate(.245,0,450);
        g.clip(new Rectangle2D.Double(edge-5000,-3000,5000,7000));
        g.rotate(-.245,0,450);
        g.setPaint(new RadialGradientPaint(0,270,870,new float[]{0,.32f,1},
            new Color[]{new Color(0xfff9bc),new Color(0x21c9c3),new Color(0x12408b)}));
        g.fillRect(-4000,-4000,8000,8000);
        Graphics2D r=(Graphics2D)g.create();r.translate(0,256);r.rotate(t*.19);
        r.setColor(new Color(255,255,230,39));
        for(int i=0;i<24;i++){
            r.fillPolygon(new int[]{0,3200,3200},new int[]{0,-140,180},3);
            r.rotate(Math.PI/12);
        }
        r.dispose();
        Color[] colors={Color.WHITE,new Color(0xffce39),new Color(0xff7689),new Color(0x89ffe1)};
        for(int i=0;i<104;i++){
            double a=i*2.4,x=Math.sin(a)*(195+i*53%600);
            double y=((i*173+(t-.85)*(105+i%7*25)+2000)%1100)-100;
            Graphics2D p=(Graphics2D)g.create();p.translate(x,y);
            p.setColor(colors[i%4]);
            if(i%4==0){
                double z=.7+.55*Math.sin(t*6+i);
                p.scale(z,z);
                p.fillPolygon(new int[]{0,4,16,4,0,-4,-16,-4},new int[]{-23,-4,0,4,23,4,0,-4},8);
            }else{
                p.rotate(a+t*3);p.fillRoundRect(-5,-10,4+(int)(8*Math.abs(Math.cos(t*5+a))),21,4,4);
            }
            p.dispose();
        }
        double jump=pop((t-.18)/.55);
        g.setColor(new Color(0,39,83,80));g.fillOval(-144,690,288,27);
        Graphics2D actor=(Graphics2D)g.create();
        double u=Math.max(0,t-.18);
        switch(mascot){
            case GREEN -> {
                // Two diminishing hops, then a tiny idle bounce.
                double hop=Math.abs(Math.sin(8*u))*Math.exp(-1.4*u);
                actor.translate(-195*(1-unit(u/.5))+14*Math.sin(8*u),0);
                sprite(actor,hero,919-361*jump-59*hop,326*jump,.16*Math.cos(8*u));
            }
            case CAT -> {
                // A diagonal leap followed by a light rocking landing.
                double entry=unit(u/.63);
                actor.translate(355*(1-entry)*(1-entry),0);
                sprite(actor,hero,942-398*jump-19*Math.sin(Math.PI*entry)+5*Math.cos(6*u),
                    338*jump,-.52*(1-entry)+.095*Math.sin(6*u));
            }
            case DUO -> {
                // Keep the pair together on alternating beats.
                double beat=Math.sin(u*6);
                actor.translate(32*beat,0);
                sprite(actor,hero,960-403*jump-19*beat*beat,382*jump,.098*beat);
            }
            case BOOGI -> sprite(actor,hero,945-401*jump+7*Math.sin(5*t),352*jump,.04*Math.sin(5*t));
        }
        actor.dispose();
        double lift=pop((t-.49)/.52);
        sprite(g,cup,451-258*lift+40*Math.max(0,lift-1)*7+7*Math.cos(4*t),332*lift,-.65*(1-lift)+.063*Math.sin(t*4));
        if(t>.87){
            Graphics2D q=(Graphics2D)g.create();q.translate(0,825);
            double k=pop((t-.87)/.36);q.scale(k,k);q.rotate(-.035);
            label(q,"트로피 획득!",23,101,850,new Color(0xffed71));
            q.dispose();
            label(g,name,734,39,470,Color.WHITE);
        }
        g.rotate(.245,0,450);
        int e=(int)edge;
        g.setPaint(new GradientPaint(e-106,0,new Color(5,30,69,0),e-60,0,new Color(5,30,69,130)));
        g.fillRect(e-106,-3000,46,7000);
        g.setPaint(new GradientPaint(e-60,0,Color.WHITE,e,0,new Color(0xffcf64)));
        g.fillRect(e-60,-3000,61,7000);g.dispose();
    }
}
