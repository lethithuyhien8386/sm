package com.hien.arrowsgoauto;
import java.util.*;

/** Pure Java, no Android dependencies. All coordinates are native screenshot pixels. */
public final class PixelSolver {
    public enum Dir { UP(0,-1), DOWN(0,1), LEFT(-1,0), RIGHT(1,0);
        public final int dx,dy; Dir(int x,int y){dx=x;dy=y;} }
    public static final class Rect {
        public final int x0,y0,x1,y1;
        public Rect(int a,int b,int c,int d){x0=a;y0=b;x1=c;y1=d;}
        boolean contains(int x,int y){return x>=x0&&x<x1&&y>=y0&&y<y1;}
    }
    public static final class Component {
        public int id,x0,y0,x1,y1,area,tapX,tapY,tipX,tipY;
        public double stroke,score; public Dir dir; public boolean dot;
        public int blocker=-1; public int[] pixels; public String reason="";
        public boolean free(){return !dot&&dir!=null&&blocker==-1;}
        @Override public String toString(){return "#"+id+" box="+x0+","+y0+"-"+x1+","+y1+" area="+area+" stroke="+String.format(Locale.US,"%.1f",stroke)+" dir="+dir+" score="+String.format(Locale.US,"%.2f",score)+" tip="+tipX+","+tipY+" tap="+tapX+","+tapY+" blocker="+blocker+" "+reason;}
    }
    public static final class Board {
        public final int w,h; public final Rect roi; public final int[] labels; public final List<Component> components=new ArrayList<>();
        public int dots,unknown; public boolean obscured;
        Board(int w,int h,Rect r){this.w=w;this.h=h;roi=r;labels=new int[w*h];}
        public List<Component> free(){List<Component> result=new ArrayList<>();for(Component c:components)if(c.free())result.add(c);result.sort((a,b)->Double.compare(b.score,a.score));return result;}
        public int arrows(){return components.size()-unknown;}
    }
    private static final int[] DX={0,1,1,1,0,-1,-1,-1},DY={-1,-1,0,1,1,1,0,-1};
    private static int max(int rgb){return Math.max((rgb>>16)&255,Math.max((rgb>>8)&255,rgb&255));}
    public static Board detect(int[] rgb,int w,int h,Rect roi,Rect exclude,int contrast){
        Board board=new Board(w,h,roi); int[] hist=new int[4096];
        for(int y=roi.y0;y<roi.y1;y+=3)for(int x=roi.x0;x<roi.x1;x+=3){int p=rgb[y*w+x];hist[((p>>20)&15)*256+((p>>12)&15)*16+((p>>4)&15)]++;}
        int mode=0;for(int i=1;i<hist.length;i++)if(hist[i]>hist[mode])mode=i;
        int br=(mode>>8)*16+8,bg=((mode>>4)&15)*16+8,bb=(mode&15)*16+8;
        boolean[] fg=new boolean[w*h];
        for(int y=roi.y0;y<roi.y1;y++)for(int x=roi.x0;x<roi.x1;x++){
            if(exclude!=null&&exclude.contains(x,y))continue;
            int p=rgb[y*w+x],r=(p>>16)&255,g=(p>>8)&255,b=p&255;
            fg[y*w+x]=Math.max(r-br,Math.max(g-bg,b-bb))>=contrast && max(p)>Math.max(br,Math.max(bg,bb))+contrast/2;
        }
        int[] q=new int[w*h]; int id=0;
        for(int y=roi.y0;y<roi.y1;y++)for(int x=roi.x0;x<roi.x1;x++){
            int start=y*w+x;if(!fg[start]||board.labels[start]!=0)continue;
            Component c=new Component();c.id=++id;c.x0=c.x1=x;c.y0=c.y1=y;
            int len=1;q[0]=start;board.labels[start]=id;
            for(int k=0;k<len;k++){int p=q[k],xx=p%w,yy=p/w;c.x0=Math.min(c.x0,xx);c.x1=Math.max(c.x1,xx);c.y0=Math.min(c.y0,yy);c.y1=Math.max(c.y1,yy);
                for(int j=0;j<8;j++){int nx=xx+DX[j],ny=yy+DY[j];if(!roi.contains(nx,ny))continue;int np=ny*w+nx;if(fg[np]&&board.labels[np]==0){board.labels[np]=id;q[len++]=np;}}
            }
            c.area=len;c.pixels=Arrays.copyOf(q,len);analyze(c,w);
            if(c.dot){board.dots++;for(int p:c.pixels)board.labels[p]=0;}else{board.components.add(c);if(c.dir==null)board.unknown++;}
        }
        for(Component c:board.components)if(c.dir!=null)checkRay(board,c,exclude);
        return board;
    }
    private static final class Local {
        final int w,h;final boolean[] m;final int[] dist;boolean[] sk;
        Local(Component c,int frameW){w=c.x1-c.x0+5;h=c.y1-c.y0+5;m=new boolean[w*h];dist=new int[w*h];
            for(int p:c.pixels)m[(p/frameW-c.y0+2)*w+(p%frameW-c.x0+2)]=true;
            Arrays.fill(dist,0);for(int i=0;i<m.length;i++)if(m[i])dist[i]=100000;
            for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){int i=y*w+x;if(m[i])dist[i]=Math.min(dist[i],Math.min(Math.min(dist[i-1]+3,dist[i-w]+3),Math.min(dist[i-w-1]+4,dist[i-w+1]+4)));}
            for(int y=h-2;y>0;y--)for(int x=w-2;x>0;x--){int i=y*w+x;if(m[i])dist[i]=Math.min(dist[i],Math.min(Math.min(dist[i+1]+3,dist[i+w]+3),Math.min(dist[i+w-1]+4,dist[i+w+1]+4)));}
        }
        boolean at(int x,int y){return x>=0&&x<w&&y>=0&&y<h&&m[y*w+x];}
        int degree(int p){int n=0;for(int i=0;i<8;i++)if(sk[p+DY[i]*w+DX[i]])n++;return n;}
        void thin(){sk=m.clone();int[] del=new int[sk.length];boolean change;
            do{change=false;for(int pass=0;pass<2;pass++){int n=0;for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){
                int p=y*w+x;if(!sk[p])continue;int bits=0,count=0,trans=0;
                for(int i=0;i<8;i++)if(sk[p+DY[i]*w+DX[i]]){bits|=1<<i;count++;}
                if(count<2||count>6)continue;for(int i=0;i<8;i++)if((bits&(1<<i))==0&&(bits&(1<<((i+1)%8)))!=0)trans++;if(trans!=1)continue;
                if(pass==0 ? (bits&21)==21||(bits&84)==84 : (bits&69)==69||(bits&81)==81)continue;
                del[n++]=p;
            }for(int i=0;i<n;i++)sk[del[i]]=false;if(n>0)change=true;}}while(change);
        }
    }
    private static void analyze(Component c,int fw){
        Local l=new Local(c,fw);int[] ds=new int[c.area];int n=0,best=0,center=0;
        for(int i=0;i<l.m.length;i++)if(l.m[i]){ds[n++]=l.dist[i];if(l.dist[i]>best){best=l.dist[i];center=i;}}
        Arrays.sort(ds);c.stroke=Math.max(1.0,2.0*ds[(int)((ds.length-1)*.80)]/3.0-0.7);
        int bw=c.x1-c.x0+1,bh=c.y1-c.y0+1; double span=Math.max(bw,bh),aspect=span/Math.max(1,Math.min(bw,bh));
        l.thin();List<Integer> ends=new ArrayList<>();int skCount=0;
        for(int i=0;i<l.sk.length;i++)if(l.sk[i]){skCount++;if(l.degree(i)==1)ends.add(i);}
        // Compact dot with no extended skeleton; independent of absolute area or color.
        if((skCount<=2 && aspect<=2.0 && span<=4.3*c.stroke) || (aspect<1.75 && span<=2.2*c.stroke && skCount<=c.stroke*1.4)) {c.dot=true;c.reason="dot";return;}
        c.tapX=center%l.w+c.x0-2;c.tapY=center/l.w+c.y0-2;
        if(ends.size()>28){c.reason="too many endpoints (merged/noisy component)";return;}
        double[] scores=new double[4];int[] tips=new int[4];Arrays.fill(scores,-1);
        // Head topology: tip and two wing endpoints near one another, symmetric about heading.
        for(Dir d:Dir.values())for(int p:ends)for(int a:ends)for(int b:ends){
            if(p==a||p==b||a==b)continue;
            int px=p%l.w,py=p/l.w,ax=a%l.w-px,ay=a/l.w-py,bx=b%l.w-px,by=b/l.w-py;
            double da=-(ax*d.dx+ay*d.dy),db=-(bx*d.dx+by*d.dy),va=ax*(-d.dy)+ay*d.dx,vb=bx*(-d.dy)+by*d.dx,s=c.stroke;
            if(va>-.22*s||vb<.22*s||da<.12*s||db<.12*s||da>2.3*s||db>2.3*s||-va>2*s||vb>2*s)continue;
            if(Math.abs(da-db)>Math.max(2,.65*s)||Math.abs(va+vb)>Math.max(2,.65*s))continue;
            double wing=(-va+vb)/2,depth=(da+db)/2;
            if(wing<.30*s||depth<.18*s)continue;
            double sym=1-(Math.abs(da-db)+Math.abs(va+vb))/(4*s+1);
            double score=.76+.20*sym-.035*Math.abs(wing/s-.8)-.025*Math.abs(depth/s-1.0);
            if(score>scores[d.ordinal()]){scores[d.ordinal()]=score;tips[d.ordinal()]=p;}
        }
        int first=-1,second=-1;for(int i=0;i<4;i++){if(first<0||scores[i]>scores[first]){second=first;first=i;}else if(second<0||scores[i]>scores[second])second=i;}
        if(first>=0&&scores[first]>.76&&(second<0||scores[first]-scores[second]>.055)){
            c.dir=Dir.values()[first];c.score=scores[first];int p=tips[first];int x=p%l.w,y=p/l.w;
            while(l.at(x+c.dir.dx,y+c.dir.dy)){x+=c.dir.dx;y+=c.dir.dy;}
            c.tipX=x+c.x0-2;c.tipY=y+c.y0-2;c.reason="skeleton 3-end fan";return;
        }
        // Fallback for heads where thinning erases wing ends. Measure silhouette along
        // the direction of a skeleton terminal, with a narrow tip and broad base.
        Arrays.fill(scores,-1);
        for(int p:ends)for(Dir d:Dir.values()){
            double alignment=terminalAlignment(l,p,d,c.stroke);
            if(alignment<.15)continue;
            int px=p%l.w,py=p/l.w;int x=px,y=py;while(l.at(x+d.dx,y+d.dy)){x+=d.dx;y+=d.dy;}
            for(double factor:new double[]{.65,.8,1,1.2,1.45}){
                double s=Math.max(1.5,c.stroke*factor);double[] widths=new double[12];boolean valid=true;
                for(int k=0;k<12;k++){int back=(int)Math.round(k*s/5.0);int xx=x-d.dx*back,yy=y-d.dy*back;
                    if(!l.at(xx,yy)){valid=false;break;}
                    int left=0,right=0,cap=(int)Math.ceil(2.2*s);while(left<cap&&l.at(xx+d.dy*(left+1),yy-d.dx*(left+1)))left++;while(right<cap&&l.at(xx-d.dy*(right+1),yy+d.dx*(right+1)))right++;
                    if(k>=2&&k<=6&&Math.abs(left-right)>Math.max(2,.55*s)){valid=false;break;}widths[k]=left+right+1;
                }
                if(!valid)continue;double peak=0;int peakK=0;for(int k=2;k<=7;k++)if(widths[k]>peak){peak=widths[k];peakK=k;}
                double stem=Math.min(widths[9],Math.min(widths[10],widths[11]));
                if(peak<1.45*stem||peak<1.25*s||widths[0]>.70*peak||stem<.42*s||stem>1.5*s)continue;
                double score=.59+.10*Math.min(1,(peak/stem-1.4))+.08*(1-widths[0]/peak)+.06*(1-Math.abs(peakK-5)/5.0)+.12*alignment;
                if(score>scores[d.ordinal()]){scores[d.ordinal()]=score;tips[d.ordinal()]=y*l.w+x;}
            }
        }
        first=-1;second=-1;for(int i=0;i<4;i++){if(first<0||scores[i]>scores[first]){second=first;first=i;}else if(second<0||scores[i]>scores[second])second=i;}
        if(first>=0&&scores[first]>=.75&&(second<0||scores[first]-scores[second]>.045)){c.dir=Dir.values()[first];c.score=scores[first];int p=tips[first];c.tipX=p%l.w+c.x0-2;c.tipY=p/l.w+c.y0-2;c.reason="endpoint width profile";}
        else {c.reason="ambiguous head: "+Arrays.toString(scores)+" endpoints="+ends.size();}
    }
    private static double terminalAlignment(Local l,int p,Dir d,double stroke){
        int target=Math.max(2,(int)Math.round(stroke*1.5));int[] q=new int[l.sk.length],depth=new int[l.sk.length];Arrays.fill(depth,-1);int n=1;q[0]=p;depth[p]=0;int far=0;double x=0,y=0;int count=0;
        for(int k=0;k<n;k++){int t=q[k],dep=depth[t];if(dep>far){far=dep;x=y=0;count=0;}if(dep==far){x+=t%l.w;y+=t/l.w;count++;}if(dep>=target)continue;
            for(int j=0;j<8;j++){int z=t+DY[j]*l.w+DX[j];if(l.sk[z]&&depth[z]<0){depth[z]=dep+1;q[n++]=z;}}
        }
        if(count==0)return 0;double vx=p%l.w-x/count,vy=p/l.w-y/count,norm=Math.hypot(vx,vy);return norm<.1?0:(vx*d.dx+vy*d.dy)/norm;
    }
    private static void checkRay(Board b,Component c,Rect excluded){
        // Sweep the centerline with tolerance proportional to stroke; dots already removed.
        // Retain unknown continuous components as potential obstacles, never tap them.
        int radius=Math.max(0,(int)Math.round(c.stroke*.22));int dx=c.dir.dx,dy=c.dir.dy;
        for(int x=c.tipX+dx,y=c.tipY+dy;b.roi.contains(x,y);x+=dx,y+=dy){
            for(int k=-radius;k<=radius;k++){int xx=x-dy*k,yy=y+dx*k;if(!b.roi.contains(xx,yy))continue;
                if(excluded!=null&&excluded.contains(xx,yy)){c.blocker=-2;b.obscured=true;return;}
                int hit=b.labels[yy*b.w+xx];if(hit!=0&&hit!=c.id){c.blocker=hit;return;}
            }
        }
    }
    public static boolean disappeared(Component previous,Board after){
        int same=0;HashMap<Integer,Integer> counts=new HashMap<>();for(int p:previous.pixels){if(p>=after.labels.length)continue;int label=after.labels[p];if(label!=0)counts.put(label,counts.getOrDefault(label,0)+1);}
        for(int count:counts.values())same=Math.max(same,count);return same<previous.area*.22;
    }
}
