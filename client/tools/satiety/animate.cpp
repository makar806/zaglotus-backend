// Orthographic soft-body renderer. Axes in logical sprite pixels, +z toward viewer.
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>
#include <string>
extern "C" unsigned char* WebPDecodeRGBA(const unsigned char*, size_t,int*,int*);
using namespace std;
extern "C" size_t WebPEncodeRGBA(const unsigned char*,int,int,int,float,unsigned char**);
extern "C" void WebPFree(void*);
using F=float;
constexpr F pi=3.14159265f;
F sat(F x){return min(1.f,max(0.f,x));}
F sq(F x){return x*x;}
F ease(F x){x=sat(x);return x*x*(3-2*x);}
F step(F a,F b,F x){return ease((x-a)/(b-a));}
F pulse(F t,F a,F b,F c,F d){return step(a,b,t)*(1-step(c,d,t));}
F bell(F x){return expf(-x*x);}
F smoothmax(F a,F b,F k){return max(a,b)+.25f*k*sq(max(0.f,1-fabsf(a-b)/k));}
struct V{
 F r,g,b;
 V operator*(F x)const{return {r*x,g*x,b*x};}
 V operator+(V v)const{return {r+v.r,g+v.g,b+v.b};}
};
V mix(V a,V b,F k){return a*(1-k)+b*k;}
V white{255,255,255};
F lerp(F a,F b,F f){return a+(b-a)*f;}
F hashXY(int x,int y){unsigned n=unsigned(x)*5437877u+unsigned(y)*2391551u;n=(n^(n>>15))*2246822519u;return (n^(n>>13))*(1.f/4294967296.f);}
F noise(F x,F y){
 int a=floorf(x),b=floorf(y);F u=ease(x-a),v=ease(y-b);
 return lerp(lerp(hashXY(a,b),hashXY(a+1,b),u),lerp(hashXY(a,b+1),hashXY(a+1,b+1),u),v);
}
F fur(F x,F y){
 F a=noise(x*.127f,y*.127f),b=noise(x*.167f+181,y*.167f);
 F k=sin(x*1.14f+1.32f*y+9*a+3*b), l=cos(y*1.9f-.72f*x+8*b-2*a);
 return 6.7f*k+4*l+14*(noise(x*.42f+2*b,y*.54f+a)-.5f)+11*(a-.5f)+9*(noise(x*1.17f,y*1.17f)-.5f);
}
struct Pose {
 F irisX[2]{},irisY[2]{},registration=0;
 F spit=0,sick=0,gag=0,time=0;
 F puff,settle,breath,yaw,look,down,lid,blink,smile,open,bubble,sigh,swallow,wobble,tilt;
};
F nod(F t){
 const F ks[][2]={{0,0},{.18,.075},{.62,-1},{.79,-.93},{1.31,1},{1.48,.96},{1.97,-.78},{2.1,-.77},{2.52,.46},{2.94,-.07},{3.29,0}};
 F v=0;
 for(unsigned i=1;i<sizeof(ks)/sizeof(*ks);i++)v+=(ks[i][1]-ks[i-1][1])*step(ks[i-1][0],ks[i][0],t);
 return v;
}
Pose pose(int mode,F t){
 Pose p{};
 if(mode==4){
  F blow=pulse(t,.71,1.02,2.96,3.35);
  F beat=sin((t-1.02f)*3*pi)*blow;
  p.swallow=1.48f*pulse(t,.18,.66,.68,1.04)+.33f*beat;
  p.spit=blow*(.94f+.06f*beat);
  p.open=1-pulse(t,.04,.32,3.45,3.96);
  p.smile=.87f*pulse(t,3.17,3.53,3.57,4.03);
  p.puff=.39f*pulse(t,.19,.64,.76,1.14)+.13f*blow;
  p.blink=pulse(t,.35,.64,.71,.99)+pulse(t,2.91,3.13,3.22,3.54);
  p.wobble=.59f*beat+.66f*pulse(t,2.88,3.13,3.18,3.53);
  p.down=pulse(t,.57,1.13,3.37,3.97);
  return p;
 }
 if(mode==3){
  p.time=t;
  p.sick=pulse(t,.32,1.34,3.55,4.76);
  p.gag=pulse(t,1.52,1.83,2.38,2.74)+.86f*pulse(t,2.77,2.99,3.25,3.57);
  p.open=1-pulse(t,.06,.36,4.23,4.77);
  p.down=pulse(t,.18,.61,4.19,4.7);
  p.look=.57f*sin(7*t)*pulse(t,.3,.67,1.17,1.55);
  p.smile=-p.sick;
  p.swallow=pulse(t,.06,.24,.25,.5)+1.55f*pulse(t,.87,1.44,1.45,1.81)+.7f*pulse(t,2.31,2.63,2.7,2.98);
  p.blink=pulse(t,1.19,1.55,3.36,3.91)+pulse(t,4.12,4.28,4.36,4.54);
  p.lid=pulse(t,.39,.86,4.15,4.71);
  p.puff=.39f*pulse(t,.38,1.47,1.6,2.09)+.2f*pulse(t,2.3,2.68,2.8,3.15);
  p.settle=.5f*p.gag+.24f*pulse(t,3.1,3.64,4,4.68);
  p.yaw=.57f*pulse(t,1.26,1.84,3.32,4.15);
  p.tilt=p.yaw;
  p.wobble=.27f*p.gag*sin(t*16);
  return p;
 }
 if(mode==0){
  p.swallow=pulse(t,.19,.39,.45,.8);
  p.puff=step(.49,1.94,t);
  p.settle=step(1.76,2.52,t);
  F k=max(0.f,t-2.45f);
  p.wobble=sin(k*14)*expf(-4.2f*k)*step(2.45,2.53,t);
  p.open=1-step(.25,.65,t);
  p.smile=step(.28,.82,t);
  p.down=pulse(t,.33,1.05,2.66,3.55);
  p.lid=step(2.83,3.69,t);
  p.blink=pulse(t,4.14,4.67,5.04,5.69);
  p.bubble=sat((t-3.78f)/1.44f);
  p.sigh=pulse(t,3.26,4.13,4.21,5.12);
  p.breath=-pulse(t,4.4,5.05,5.12,6);
 } else {
  p.puff=p.settle=p.smile=p.lid=1;
  if(mode==1){
   p.breath=sin(2*pi*t/4.f);
   p.blink=pulse(t,1.52,1.95,2.08,2.74);
   p.look=.24*pulse(t,.18,.89,1.5,2.3)-.2*pulse(t,2.35,2.95,3.23,3.95);
  }else{
   p.yaw=nod(t);
   p.look=nod(t+.108f)*pulse(t,0,.18,2.95,3.3);
   p.tilt=nod(t-.07f);
   p.smile=1-.85f*pulse(t,.05,.45,2.59,3.39);
   p.blink=pulse(t,.21,.53,.73,1.06)+pulse(t,1.56,1.85,2.07,2.39);
   p.breath=.55f*sin(2*pi*t/3.5f);
   p.wobble=.27f*(nod(t-.135f)-p.yaw);
  }
 }
 return p;
}
struct Sprite {
 Pose p;
 F a,s,top,rx,hy,ey,ex,cy,cx,by,bx,br,bb,chg,headX;
 Sprite(Pose v):p(v){
  a=p.puff;s=p.settle;
  top=179-14*p.swallow-37*a+52*s+11*p.wobble-4*p.breath-4*p.sigh;
  hy=(top+402)*.5f;
  rx=136+8*a+9*s;
  ey=top+54-1*a+3*s+3*fabs(p.yaw);
  ex=54-4*s;
  cy=316-7*p.swallow-31*a+31*s+5*p.wobble-2*p.breath;
  cx=82+10*a+9*s;
  by=337-22*a+32*s+3*p.wobble-2*p.breath;
  bx=98+70*a+40*s-5*p.wobble+2*p.breath;
  br=65+31*a-30*s-3*p.wobble+2*p.breath;
  bb=89+79*a+9*s;
  chg=78+6*p.swallow+6*a+6*s-3*p.wobble;
  headX=59*p.yaw;
 }
 F height2(F x,F y)const{
  F hx=x-24*p.yaw,yy=y-hy;
  F head=(1-sq(hx/rx)-sq((yy-.035f*hx*p.tilt)/(hy-top)))*sq(105+16*a);
  F dx=x-14*p.yaw-12*p.wobble;
  F cheek=(1-sq((fabsf(dx)-cx)/chg)-sq((y-cy-.038f*dx*p.tilt)/(76+5*p.swallow+4*a-4*s)))*sq(140+5*a);
  F ny=(y-by)/br;
  F belly=(1-sq(x/bx)-sq(ny)*(1-.20f*a*sat(ny)*(1-sq(ny))))*sq(bb);
  F k=smoothmax(head,cheek,3700+1300*s);
  return smoothmax(k,belly,4200+1600*a);
 }
 V body(F x,F y,F z)const{
  F dx=(height2(x+.52f,y)-height2(x-.52f,y))/-2.08f;
  F dy=(height2(x,y+.52f)-height2(x,y-.52f))/-2.08f;
  F inv=1/sqrtf(dx*dx+dy*dy+z*z+.001f);
  F nx=dx*inv,ny=dy*inv,nz=z*inv;
  F light=-.33f*nx-.64f*ny+.72f*nz;
  F fres=sq(1-nz);
  // Share one face space for shading, fur and folds. The silhouette stays fixed.
  F plump=step(.51f,.98f,a)*step(.05f,.82f,s);
  F u=x-headX;
  F v=y-ey-.071f*u*p.tilt;
  // Compress the far cheek as the head turns. Keep the muzzle rigid.
  F stretch=1-.30f*p.yaw*(u<0?-1:1)*step(24,160,fabsf(u));
  F cheekU=u/stretch;
  F cheekV=v-66;
  // The old sphere normals and belly seam crossed the muzzle on turns.
  // Use one broad facial surface instead, fading into the rim at the sides.
  F mask=plump*step(1.0f,.65f,hypotf(x/211.f,(y-303)/113.f));
  F plane=bell(cheekU/174)*bell((cheekV+47)/91);
  light=lerp(light,.52f+.36f*plane-.09f*cheekU/165,mask);
  fres*=1-mask;
  F skin=step(.38f,.94f,a);
  F padX=14*p.yaw+12*p.wobble;
  F localX=lerp(x-padX,cheekU,plump);
  F localY=lerp(y-cy-.038f*localX*p.tilt,cheekV,plump);
  F forehead=step(ey+91,ey+8,y)*step(164,57,fabsf(localX));
  F pad=step(cy+68,cy+3,y)*step(211,153,fabsf(x-padX));
  F sideX=lerp(x*208/bx,localX*90/chg,pad);
  F sideY=lerp((y-by)*66/br+347,localY+316,pad);
  F faceX=(x-headX)/(1-.12f*sq(p.yaw));
  F faceY=y-ey+250-.071f*(x-headX)*p.tilt;
  F U=lerp(sideX,faceX,forehead);
  F Vv=lerp(sideY,faceY,forehead);
  F oldU=(x-27*p.yaw*step(360,215,y))*(168/bx*.19f+.74f)+.21f*z;
  F oldV=(y-top)*235/(414-top)+.16f*z;
  F t=skin>0 ? fur(U+.000003f*U*U*U,Vv) : 0;
  if(skin<1)t=lerp(fur(oldU,oldV),t,skin);
  F lum=36*light+12*fres+11*lerp(powf(sat(.9f*nz-.43f*ny),6),plane,mask)+t;
  V col=V{248,176,118}+V{.53f,1,1.15f}*lum;
  F blush=bell((fabs(lerp(x-headX*.55f,localX,skin))-104-4*s)/46)*bell((lerp(y-cy,localY,skin)+2)/26);
  col=mix(col,V{255,150,117}+V{.21f,.9f,.93f}*t,.57f*blush);
  F cheekDist=hypotf((fabsf(x-lerp(18*p.yaw,padX,skin))-cx)/chg,lerp(y-cy,localY,skin)/79);
  F arch=step(10,-41,lerp(y-cy,localY,skin));
  F ridge=bell((cheekDist-.80f)/.22f)*arch;
  F edge=bell((cheekDist-.99f)/.084f)*arch;
  F lo=step(by-18,by+br,y);
  F dome=bell(x/(93.f+24*s))*bell((y-by+br*.12f)/48);
  F seam=bell((hypotf(x/(bx*.94f),(y-by)/br)-1.f)/.095f)*step(by+4,by-32,y);
  F ae=step(ey+21,ey+43,y);
  F light2=(18*ridge-24*edge)*(1-.25f*a)*(1-plump)-8*lo
           +(16*a*dome-15*a*seam*ae)*(1-mask);
  // The cheek rests on the belly. A broad convex highlight and a soft
  // contact shadow describe its weight without changing the silhouette.
  F X=fabsf(localX), Y=localY;
  F arc=Y-29+.0049f*sq(X-98);
  F span=step(17,70,X)*step(194,145,X);
  F fold=span*(12*bell((arc+16)/14)-32*bell(arc/6)-12*bell((arc-4)/13)+13*bell((arc-16)/12));
  F roundness=bell((X-105)/64)*bell((Y+14)/34);
  F chinX=u;
  F chin=v-65+.0041f*sq(chinX);
  F jowl=bell(chinX/56)*(12*bell((chin+9)/8)-29*bell(chin/4.5f)-9*bell((chin-3)/10)+10*bell((chin-12)/9));
  F outer=step(132,172,X)*step(206,175,X);
  F roll=Y-51+.005f*sq(X-112);
  F tuck=outer*(9*bell((roll+6)/7)-19*bell(roll/4)+6*bell((roll-8)/8));
  F softPad=step(38,88,X)*bell((Y+30)/32)*bell((X-105)/75);
  F rim=step(210,172,fabsf(x));
  light2+=plump*(jowl+rim*(fold+tuck+11*roundness+12*softPad-10*bell((Y-55)/15)*step(110,181,X)));
  col=col+V{.6,1,1.1}*light2;
  return col;
 }
 V face(F x,F y,V col)const{
  F u=x-headX;
  F v=y-ey-.071f*u*p.tilt;
  F side=u<0?-1:1;
  F i=(u-side*ex*(1-.12f*sq(p.yaw)))/(1-.15f*side*p.yaw);
  // Lift the eye sockets off the cheek pads as the pet settles.
  F plump=step(.51f,.98f,a)*step(.05f,.82f,s);
  F j=v+7*plump;
  // Foreground cheek occludes the whole eye socket, including its shadow.
  F cover=15+3*(1-a)-side*i*.40f+2*sq(i/34)-2*s;
  // Use one curved boundary for the sclera, iris, eyelids and socket shadow.
  F arc=19.f-6.f*sq(i/34.f)-.085f*side*i;
  cover=lerp(cover,arc,plump);
  F margin=j-cover;
  F cheek=step(45,28,fabsf(i));
  if(margin>=0) {
   F highlight=cheek*bell((margin-4)/6.f)*step(0,3,margin);
   col=col+V{.44f,1,1.08f}*(highlight*12);
   col=col+V{.55f,1,1.1f}*(plump*cheek*(9*bell((margin-7)/7)-19*bell(margin/2.5f)));
  }
  F rr=sq(i/34.6f)+sq(j/32.f);
  if(rr<1.6f && margin<.45f){
   F r=sqrtf(rr);
   col=mix(col,{173,73,23},.22f*bell((r-.97f)/.14f)*step(0,-3,margin));
   if(rr<1){
    F z=sqrtf(1-rr);
    F gleam=bell((i+9)/24)*bell((j+14)/26);
    V c=V{255,239,210}+V{.22f,1,1.5f}*(11*gleam-39*sq(1-z)-.22f*j);
    F px=side*lerp(18,-7,p.down)+13*p.look-5*p.lid*side;
    px=lerp(px,side*10.f+9.f*p.look,plump);
    F py=-2+15*p.down+5.f*p.lid+2*plump;
    if(p.registration>0){
     int k=side>0;
     px=lerp(px,p.irisX[k]-side*ex,p.registration);
     py=lerp(py,p.irisY[k]-ey,p.registration);
    }
    F q=sqrtf(sq((i-px)/12.6f)+sq((j-py)/12.6f));
    if(q<1){
     c=mix({52,27,14},{109,64,30},sat(q*q*.6f+(j-py)*.023f));
     c=mix(c,{255,243,210},step(3.1,1.7,hypotf(i-px+4,j-py+5))*.89f);
     c=mix(c,{255,235,192},step(1.9,.45,hypotf(i-px-4,j-py-5))*.64f);
    }
    F opening=lerp(-38.f,-1.7f-1.6f*plump,p.lid);
    F crease=lerp(opening+4*sq(i/34),8-6*sq(i/34),p.blink);
    F bottom=lerp(36-11*p.lid-4*sq(i/34),crease,p.blink);
    F fold=fur(i+side*34,j+25);
    V lid=V{253,202,151}+V{.28f,1,1.1f}*(fold+8*gleam-24*sq(1-z)-.39f*j);
    if(j<crease||j>bottom)c=lid;
    F line=bell((j-crease)/1.65f)*step(1,.79f,r);
    c=mix(c,{114,52,21},line*.89f);
    col=plump>.99f ? (margin<0 ? c : col) : mix(col,c,step(.45f,-.45f,margin));
   }
  }
  F mx=u/(1-.15f*fabsf(p.yaw)),my=v-(39-4*a+1*s-3*p.swallow);
  if(p.spit<=.01f&&p.gag<.05f&&fabsf(mx)<31&&fabsf(my)<28){
   F w=18+7*p.open;
   F m=my+sq(mx/w)*(6.1f*p.smile+1.4f);
   F d=hypotf(max(0.f,fabsf(mx)-w),m);
   F groove=bell(d/4.f);
   col=mix(col,{172,67,24},.4f*groove);
   if(d<1.8f || (m>0 && m<13*p.open*(1-sq(mx/w))))col={116,46,16};
   if(p.open>.01f){
    F tongue=sq(mx/(11.6f*p.open))+sq((m-10*p.open)/(9*p.open));
    if(tongue<1)col=mix({255,144,106},{197,67,47},.6f*tongue);
   }
  }
  return col;
 }
 void sample(F x,F y,V&c,F&alpha)const{
  F z2=height2(x,y);
  alpha=0;c={0,0,0};
  F fx=fabsf(x)-68-25*a-36*s;
  F fy=y-(395+5*s);
  F foot=sq(fx/(25-2*s))+sq(fy/(17-4*s));
  if(foot<1){
   F l=18*sqrtf(1-foot)-.8f*fy+fur(fx,fy);
   c=V{248,182,124}+V{.52f,1,1.23f}*l;alpha=1;
  }
  if(z2>0){
   F z=sqrtf(z2);
   c=body(x,y,z);
   if(p.sick>0)c=mix(c,{166,198,100},.59f*p.sick*bell((y-ey+8)/84));
   if(y>ey-44&&y<ey+70)c=face(x,y,c);
   if(foot<1 && y>389 && z<65)c=mix(c,{190,94,44},.37f*step(65,0,z));
   alpha=1;
  }
  if(p.spit>.01f){
   F g=p.spit, u=x/(14+48*g), v=(y-ey-39-22*g+3*p.swallow*(1-g))/(1+46*g);
   F r=hypotf(u,v);
   if(r<1.09f){
    V mouth=mix({59,23,36},{151,52,48},sat(.37f+.53f*v+.16f*u*u));
    F lip=bell((r-.973f)/.077f);
    mouth=mix(mouth,{128,54,30},lip);
    F tongue=hypotf(u/.76f,(v-1.08f)/.58f);
    if(tongue<1 && r<.94f)mouth=mix({238,106,82},{255,161,121},sat(1-v+.22f*u));
    c=mix(c,mouth,step(1.09f,.95f,r));alpha=1;
   }
  }
  // Poison overlay
  if(p.time>1.45f && p.time<4.4f){
   F t=p.time, u=x-headX, v=y-ey-39;
   F g=p.gag;
   F R=sq(u/(2+32*g))+sq((v-12*g)/(1+24*g));
   if(R<1 && g>.02)c=mix({91,31,34},{175,64,59},sat(v/30));
   auto slime=[&](F d,F shine){
    if(d>1)return;
    c=mix({78,139,63},{187,230,83},sat(1.33f-d*.92f+shine*.16f));
    c=mix(c,{249,255,194},sat(shine)*.83f);alpha=1;
   };
   // Delayed emission along a ballistic arc, then a short second heave.
   if(u>=-30 && u<210){
    F q=max(0.f,u)/164, emission=t-q*.44f;
    F flow=pulse(emission,1.66,1.91,2.25,2.47)+.85f*pulse(emission,2.91,3.04,3.16,3.32);
    F root=step(0,40,u);
    F yy=v-10+17*q-116*q*q+3*root*sin(16*q-t*13);
    F w=(16+4*sin(13*q-17*t)+9*q)*flow;
    if(w>.2f){
     F edge=hypotf(min(u,0.f),yy)/w;
     F land=hypotf(max(0.f,y-400)/14.f,yy/(1.3f*w));
     slime(max(edge,land),bell((yy/w+.59f)/.14f)*(.6f+.35f*sin(19*q-t*11)));
    }
   }
   F pool=pulse(t,1.99,2.42,3.65,4.29);
   if(pool>.001){
    for(int k=0;k<4;k++){
     F X=(x-172-21*cos(k*2.f))/(pool*(48-5*k)),Y=(y-410-5*sin(k*2.f))/(pool*(10-k));
     slime(hypotf(X,Y),bell((Y+.48f)/.18f)*bell((X+.2f)/.4f));
    }
   }
   for(int k=0;k<18;k++){
    F j=t-(k<11?1.77f:2.99f)-.051f*(k%11);
    if(j<=0||j>.85f)continue;
    F dx=x-35-j*(163+11*(k%9)),dy=y-323+j*(90+31*(k%6))-446*j*j;
    F r=(4+k%6)*pulse(j,0,.1,.49,.79);
    r*=step(413,401,y-dy); if(r>.1)slime(hypotf(dx,dy)/r,bell((dx+2)/2)*bell((dy+2)/2));
   }
  }
  if(p.bubble>0&&p.bubble<1){
   F k=p.bubble,g=step(0,.69,k),rise=step(.53,1,k);
   F cx=17+32*g+50*rise,cy=ey+35+3*g-44*rise;
   F r=(3+24*g)*(1+.045f*sin(14*k));
   F u=(x-cx)/r,v=(y-cy)/r,dist=sqrtf(u*u+v*v);
   F f=step(1,.87,k);
   if(dist<1.025f){
    F rim=bell((dist-.946f)/.065f);
    F glint=bell((u+.32f)/.21f)*bell((v+.48f)/.16f);
    F band=bell((dist-.78f)/.095f)*sat((u+v)*.9f);
    F opacity=sat(.29f+.19f*dist+.68f*rim+glint+band)*f;
    V soap=mix({124,232,229},{246,217,255},sat(v+.39f));
    soap=mix(soap,white,sat(.78f*rim+2*glint+.83f*band));
    F ao=alpha*(1-opacity)+opacity;
    c=(c*(alpha*(1-opacity))+soap*opacity)*(1/max(ao,.0001f));alpha=ao;
   }
  }
 }
};
constexpr int W=530,H=448;
using Bytes=vector<unsigned char>;
// Use the idle breathing cycle as the material of the body for the entire shot.
// The feet stay planted. The cheeks expand on the intake and settle after the
// last ticket. Only the moving features of the procedural face replace the idle face.
unsigned char* restingFrame(int n){
 static const Bytes idle=[](){
  FILE *fp=fopen("../../src/pet/idle.webp","rb"); if(!fp)abort();
  fseek(fp,0,SEEK_END); Bytes b(ftell(fp)); rewind(fp);
  if(fread(b.data(),1,b.size(),fp)!=b.size())abort();
  fclose(fp);return b;
 }();
 int index=n<20?n:max(128,n-32);
 // Keep a steady registration while the animated eyes and mouth are in view.
 if(n>=20 && n<160)index=roundf(lerp(20,128,step(20,160,n)));
 auto tag=search(idle.begin(),idle.end(),"ANMF","ANMF"+4);
 unsigned int len;
 for(int k=0;k<=index;k++){
  if(tag+24>idle.end())abort();
  memcpy(&len,&tag[4],4);
  if(k!=index)tag+=8+len+(len%2);
 }
 Bytes frame(idle.begin(),idle.begin()+30);
 frame.insert(frame.end(),tag+24,tag+8+len);
 frame[20]=16; unsigned int riff=frame.size()-8;memcpy(frame.data()+4,&riff,4);
 int iw,ih;
 auto base=WebPDecodeRGBA(frame.data(),frame.size(),&iw,&ih);
 if(!base||iw!=W||ih!=H)abort();
 return base;
}
F releaseLift(F t){return 4.8f*pulse(t,3.26,3.67,3.7,4.47);}
void registerEyes(Sprite &sprite,unsigned char *base,F t){
 auto &p=sprite.p;
 p.registration=1-pulse(t,.27,.54,3.57,3.96);
 // Track each iris independently, including the asymmetric idle gaze.
 for(int k=0;k<2;k++){
  F sx=0,sy=0,w=0;
  for(int j=204;j<255;j++)for(int i=166+k*110;i<246+k*110;i++){
   auto pix=base+(j*W+i)*4;
   if(pix[0]>=135||pix[3]<240)continue;
   sx+=i-264.5f;sy+=j+.5f;w++;
  }
  if(w<100){p.registration=0;return;}
  p.irisX[k]=sx/w;
  int crown=120;
  while(crown<250 && base[(crown*W+265)*4+3]<128)++crown;
  F shift=(crown-179.f)*pulse(t,.025,.27,3.96,4.52);
  p.irisY[k]=sy/w-(233-sprite.ey+releaseLift(t))-shift*step(44,-19,sy/w-233);
 }
}
void seasonBody(Bytes &out,const Sprite &sprite,int n,unsigned char *base){
 const auto &p=sprite.p;
 F t=n/40.f;
 F eyes=pulse(t,.025,.27,3.96,4.52), lips=pulse(t,.02,.31,3.64,4.48);
 F bounce=releaseLift(t);
 F lift=233-sprite.ey+bounce;
 // Match the source crown to the animated brow, even at peak inhalation.
 int crown=120;
 while(crown<250 && base[(crown*W+265)*4+3]<128)++crown;
 F offset=(crown-179.f)*eyes;
 // The idle lids can travel above the animated brow by a full eyelid
 // during a breath. Replace the whole forehead, as far as the temples,
 // as one surface. Feather only over bare cheek fur below the sockets.
 F spread=14*p.puff+4*p.swallow-2*p.wobble+.68f*bounce;
 for(int y=110;y<420;y++)for(int x=46;x<484;x++){
  F u=x-265.f, v=y-sprite.ey;
  F anchor=step(395,274,y);
  F sx=x-u*spread/161.f*step(396,336,y)*step(211,315,y);
  F sy=y+anchor*(lift+offset*step(44,-19,v));
  int i=floor(sx),j=floor(sy); F a=sx-i,b=sy-j;
  V col{}; F alpha=0;
  for(int k=0;k<4;k++){
   auto pix=base+((j+k/2)*W+i+k%2)*4;
   F w=(k%2?a:1-a)*(k/2?b:1-b)*pix[3];
   col=col+V{F(pix[0]),F(pix[1]),F(pix[2])}*w;alpha+=w;
  }
  auto dst=&out[(y*W+x)*4];
  F forehead=step(68.f,39.f,v)*step(122.f,94.f,fabsf(u))*eyes;
  F mouth=step(1.38f,1.f,hypotf(u/(34+36*p.spit),(v-43-19*p.spit)/(25+29*p.spit)))*lips;
  F mask=max(forehead,mouth);
  // Keep the continuous breathing silhouette, never blend two alpha edges.
  V skin=col*(1.f/max(alpha,.001f));
  V feature={F(dst[0]),F(dst[1]),F(dst[2])};
  if(mask>0 && dst[3]<255){
   F grain=fur(u,v+230);
   V temple=V{253,202,153}+V{.4f,1.f,1.1f}*grain;
   feature=mix(temple,feature,dst[3]/255.f);
  }
  V c=mix(skin,feature,mask);
  dst[0]=roundf(clamp(c.r,0.f,255.f));dst[1]=roundf(clamp(c.g,0.f,255.f));dst[2]=roundf(clamp(c.b,0.f,255.f));dst[3]=roundf(alpha);
 }
 WebPFree(base);
}

Bytes render(int mode,int n,int aa){
 Sprite sprite(pose(mode,n/40.f)); Bytes out(W*H*4);
 auto rest=mode==4?restingFrame(n):nullptr;
 if(rest)registerEyes(sprite,rest,n/40.f);
 for(int y=110;y<(mode==3?440:420);y++)for(int x=46;x<(mode==3?530:484);x++){
  V sum{};F alpha=0;
  for(int j=0;j<aa;j++)for(int i=0;i<aa;i++){
   V c;F a;sprite.sample(x-265+(i+.5f)/aa,y+(j+.5f)/aa,c,a);
   sum=sum+c*a;alpha+=a;
  }
  if(alpha>0){
   auto p=&out[(y*W+x)*4];
   auto b=[alpha](F v){return (unsigned char)clamp(v/alpha+.5f,0.f,255.f);};
   p[0]=b(sum.r);p[1]=b(sum.g);p[2]=b(sum.b);p[3]=roundf(alpha*255/(aa*aa));
  }
 }
 // Ease out of the game's exact resting frame during the very first swallow.
 if(mode==4)seasonBody(out,sprite,n,rest);
 else if((mode==0 && n<10)||(mode==3 && (n<10||n>189))){
  const char* path="../../src/pet/idle.webp";
  FILE* f=fopen(path,"rb");unsigned char source[100000];int len=fread(source,1,sizeof source,f);fclose(f);
  auto tag=search(source,source+len,"ANMF","ANMF"+4);
  unsigned int bytes;memcpy(&bytes,tag+4,4);
  memmove(source+30,tag+24,bytes-16);source[20]=16;
  unsigned int total=bytes+14;unsigned int riff=total-8;memcpy(source+4,&riff,4);
  int iw,ih;
  auto base=WebPDecodeRGBA(source,total,&iw,&ih);
  if(!base||iw!=W||ih!=H)abort();
  F f1=ease(((n>189?199-n:n))/10.f);
  for(unsigned i=0;i<out.size();i+=4){
   F a=base[i+3]*(1-f1), b=out[i+3]*f1;
   if(a+b>0)for(int j=0;j<3;j++)out[i+j]=roundf((base[i+j]*a+out[i+j]*b)/(a+b));
   out[i+3]=roundf(a+b);
  }
  WebPFree(base);
 }
 unsigned char* compressed=nullptr;size_t len=WebPEncodeRGBA(out.data(),W,H,W*4,93,&compressed);
 Bytes enc(compressed,compressed+len);WebPFree(compressed);return enc;
}
int main(int argc,char**argv){
 int mode=atoi(argv[1]);int from=atoi(argv[2]),to=atoi(argv[3]),stride=atoi(argv[4]);
 #pragma omp parallel for schedule(dynamic)
 for(int i=from;i<=to;i+=stride){
  auto data=render(mode,i,2);
  char path[80];sprintf(path,"frames/%d-%03d.webp",mode,i);
  FILE *f=fopen(path,"wb");fwrite(data.data(),1,data.size(),f);fclose(f);
 }
}
