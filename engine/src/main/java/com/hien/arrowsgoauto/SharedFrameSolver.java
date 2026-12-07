package com.hien.arrowsgoauto;

/** A single consumer of existing screen frames. No Android or capture dependencies. */
public final class SharedFrameSolver {
    public static final class Move {
        public final int x,y; public final PixelSolver.Dir direction;
        final PixelSolver.Component component;
        Move(PixelSolver.Component c){x=c.tapX;y=c.tapY;direction=c.dir;component=c;}
    }
    private int width,height,confirmed,seen;
    private long lastTimestamp=Long.MIN_VALUE, deadline, earliest;
    private Move pending;
    private boolean halted;
    private String status="Waiting";
    public String status(){return status;}
    public int confirmed(){return confirmed;}
    public boolean halted(){return halted;}
    public void reset(){width=height=confirmed=seen=0;lastTimestamp=Long.MIN_VALUE;deadline=earliest=0;pending=null;halted=false;status="Waiting";}
    public void reject(String reason){halted=true;pending=null;status=reason;}
    public static PixelSolver.Rect roi(int w,int h){return new PixelSolver.Rect(0,h*21/100,w,h*79/100);}
    public static boolean boardVisible(int[] rgb,int w,int h){
        PixelSolver.Rect r=roi(w,h);int all=0,navy=0,heart=0;
        for(int y=r.y0;y<r.y1;y+=7)for(int x=0;x<w;x+=7){int p=rgb[y*w+x],rr=p>>16&255,g=p>>8&255,b=p&255;all++;if(rr<55&&g<60&&b<85&&b>rr+3)navy++;}
        for(int y=h*4/100;y<h*15/100;y+=2)for(int x=w/4;x<w*3/4;x+=2){int p=rgb[y*w+x],rr=p>>16&255,g=p>>8&255,b=p&255;if(rr>120&&rr>g+55&&b>g+12)heart++;}
        return all>0&&navy>=all*.63&&heart>=Math.max(5,w*h/100000);
    }
    private static PixelSolver.Component match(PixelSolver.Board b,PixelSolver.Component p){for(PixelSolver.Component q:b.free())if(p.dir==q.dir&&Math.hypot(p.tipX-q.tipX,p.tipY-q.tipY)<=Math.max(2,p.stroke*.9))return q;return null;}
    /** Timestamp is the actual capture timestamp, now is monotonic milliseconds. Null means no click. */
    public Move frame(int[] rgb,int w,int h,long timestamp,long now,boolean target,boolean allowNewMove){
        if(!target){if(pending!=null)reject("Target changed before confirmation");return null;}
        if(halted)return null;
        if(w<32||h<32||rgb.length!=(long)w*h)return null;
        if(width!=0&&(width!=w||height!=h)){reject("Display size changed; restart detection");return null;}
        width=w;height=h;
        if(timestamp<=lastTimestamp)return null;lastTimestamp=timestamp;
        if(pending!=null&&now>deadline){reject("Tap not confirmed; restart detection");return null;}
        if(!boardVisible(rgb,w,h)){seen=0;status="Waiting for game board";return null;}
        PixelSolver.Rect r=roi(w,h);
        PixelSolver.Board a=PixelSolver.detect(rgb,w,h,r,null,32);
        if(pending!=null){
            if(now<earliest)return null;
            if(PixelSolver.disappeared(pending.component,a)){if(++seen>=2){confirmed++;pending=null;seen=0;status="Confirmed "+confirmed;}}else seen=0;
            return null;
        }
        if(!allowNewMove)return null;
        if(a.unknown!=0){status="Unclassified region; move overlay out of board";return null;}
        PixelSolver.Board b=PixelSolver.detect(rgb,w,h,r,null,25),c=PixelSolver.detect(rgb,w,h,r,null,40);
        for(PixelSolver.Component p:a.free()){
            if((b.unknown==0&&match(b,p)!=null)||(c.unknown==0&&match(c,p)!=null)){
                pending=new Move(p);earliest=now+230;deadline=now+3500;seen=0;status="Pending "+p.dir;return pending;
            }
        }
        status="Arrows="+a.arrows()+", free="+a.free().size()+", unknown="+a.unknown;return null;
    }
}
