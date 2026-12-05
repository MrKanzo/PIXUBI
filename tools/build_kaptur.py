"""Build the KAGE/MK1 visual candidate, retaining the original frontage and left view."""
from pathlib import Path
import math,json,hashlib,zipfile,io
from PIL import Image,ImageDraw,ImageChops,ImageEnhance
ROOT=Path(__file__).resolve().parents[1]
SOURCE=ROOT/'tools/kaptur-original'
OUTPUT=ROOT/'app/src/main/assets/kaptur'
QA=ROOT/'validation-kaptur'
SIZE=(580,640)
ACTIONS=('IDLE','WALK','RUN','JUMP','NINJA_DASH','CROUCH','ATTACK','WAVE')
def read(s):
 out=[]
 for line in s.strip().splitlines():
  n,parent,p,g=line.split('|')
  out.append((n,parent or None,tuple(map(int,p.split(','))),[tuple(map(int,q.split(','))) for q in g.split()]))
 return out
FRONT=read('''
katana|body|231,119|219,116 244,85 266,53 288,55 290,73 271,102 253,136 227,136
scarf|body|141,126|119,122 152,111 170,111 165,129 131,148 108,151 66,168 38,202 30,236 56,266 78,299 71,330 45,361 29,374 34,351 49,326 51,299 28,280 12,260 12,224 20,195 45,167 72,147
head|body|184,114|120,90 128,72 135,50 152,21 177,9 199,10 225,32 240,66 249,93 231,107 211,117 175,121 142,111
hand_R|fore_R|106,270|94,261 114,260 122,269 124,290 110,304 94,302 89,287
hand_L|fore_L|268,268|255,259 278,255 289,271 293,294 272,306 251,296 250,283
fore_R|arm_R|120,206|108,192 130,195 124,224 115,271 91,272 87,255 96,217
fore_L|arm_L|252,204|239,195 263,191 278,199 288,235 290,258 271,271 252,268 244,238
arm_R|body|143,144|116,136 132,119 152,114 163,139 159,164 137,203 117,211 105,197 111,166
arm_L|body|227,144|211,121 232,115 254,130 261,145 252,171 272,196 257,207 241,207 226,184 219,162
foot_R|shin_R|110,449|96,429 120,429 138,448 133,473 132,501 67,504 70,482 84,454
foot_L|shin_L|238,448|223,429 249,428 259,451 288,477 303,484 304,502 203,504 206,486 217,450
shin_R|thigh_R|140,334|119,326 155,321 161,343 143,384 126,433 118,453 98,443 98,414 102,365
shin_L|thigh_L|227,335|207,325 246,319 252,347 250,397 256,439 239,454 222,444 215,399 200,361
thigh_R|body|156,232|135,228 169,223 177,253 167,292 156,331 129,354 108,342 118,307 126,274
thigh_L|body|216,233|205,219 233,218 246,246 247,284 246,330 228,350 205,331 194,298 195,261
''')
LEFT=read('''
katana|body|143,151|136,145 143,119 150,92 154,70 173,65 178,75 168,113 163,145 150,161
scarf|body|95,123|91,113 109,112 126,121 130,145 149,168 163,197 181,223 187,257 174,292 165,326 158,321 161,285 154,252 140,220 120,188 101,163
head|body|67,111|0,61 23,36 53,10 94,12 123,22 136,45 141,73 127,92 110,108 72,117 29,114 9,95
hand_L|fore_L|58,273|49,262 72,261 85,272 83,297 71,307 45,301 42,284
fore_L|arm_L|79,204|65,192 91,193 104,209 98,241 79,276 50,279 48,261 55,225
arm_L|body|76,145|56,132 89,117 108,128 108,154 96,189 91,213 64,213 58,188 52,158
foot_L|shin_L|98,452|81,437 109,430 125,449 121,480 125,502 20,504 26,482 47,472 70,453
shin_L|thigh_L|82,332|59,316 88,314 108,332 120,356 110,400 111,445 93,462 73,450 76,412 68,369
thigh_L|body|67,231|48,219 80,218 108,236 103,282 99,327 82,350 58,348 49,312 43,281
''')
RIGHT=read('''
katana|body|131,138|101,58 124,59 135,74 148,110 147,142 133,157 121,137
scarf|body|166,119|157,110 180,113 185,127 164,147 144,155 119,178 99,198 84,229 92,254 113,281 118,304 106,337 93,340 99,309 91,285 73,262 61,249 62,210 74,183 101,157 120,141 145,127
head|body|190,110|132,39 141,11 174,6 219,21 257,52 257,65 243,90 230,110 212,125 175,122 146,109
hand_R|fore_R|188,269|170,259 199,257 211,273 207,296 190,305 171,298 165,284
fore_R|arm_R|180,208|158,196 191,194 203,212 202,244 197,271 173,275 157,257 154,222
arm_R|body|182,149|149,134 178,119 195,124 211,137 209,163 197,185 193,216 160,217 153,191 150,161
foot_R|shin_R|172,452|158,438 187,429 198,447 212,459 243,472 249,493 153,494 147,482 155,456
shin_R|thigh_R|182,334|153,320 192,313 209,326 213,350 200,386 194,439 192,457 168,463 154,449 153,404 152,360
thigh_R|body|186,234|155,225 205,221 231,243 226,300 211,327 198,345 161,344 153,318 153,277
''')
FILES={'FRONT':('kage-1.webp',FRONT,181),'LEFT':('kage-2.webp',LEFT,74),'RIGHT':('right-study.png',RIGHT,182)}
def affine(a,b):
 u,v,w,x,y,z=a;p,q,r,s,t,n=b
 return (u*p+v*s,u*q+v*t,u*r+v*n+w,x*p+y*s,x*q+y*t,x*r+y*n+z)
def xf(m,p):
 a,b,c,d,e,f=m;x,y=p;return a*x+b*y+c,d*x+e*y+f
def rot(degrees,p):
 x,y=p;r=math.radians(degrees);c=math.cos(r);s=math.sin(r)
 return(c,-s,x-c*x+s*y,s,c,y-s*x-c*y)
def rgba(path):
 return Image.open(path).convert('RGBA')
def layers(name):
 file, defs, root=FILES[name]
 im=rgba(SOURCE/file)
 dx=290-root;dy=68
 def shift(p):return (p[0]+dx,p[1]+dy)
 img=Image.new('RGBA',SIZE);img.paste(im,(dx,dy))
 alpha=img.getchannel('A');rem=Image.new('L',SIZE,255); masks={}
 for n,parent,p,polygon in defs:
  m=Image.new('L',SIZE);ImageDraw.Draw(m).polygon([shift(a) for a in polygon],fill=255)
  m=ImageChops.multiply(m,rem);rem=ImageChops.subtract(rem,m)
  masks[n]=(parent,shift(p),m)
 masks['body']=(None,shift((root,227)),rem)
 ordered=('scarf','katana','body','thigh_R','thigh_L','shin_R','shin_L','foot_R','foot_L','arm_R','arm_L','fore_R','fore_L','hand_R','hand_L','head')
 parts={}
 opaque=alpha.point(lambda a:255 if a==255 else 0)
 for n in ordered:
  if n not in masks:continue
  parent,p,m=masks[n]
  for c,(par,(x,y),mask) in masks.items():
   if par!=n or ordered.index(c)<ordered.index(n):continue
   under=Image.new('L',SIZE);ImageDraw.Draw(under).ellipse((x-14,y-14,x+14,y+14),255)
   m=ImageChops.lighter(m,ImageChops.multiply(under,ImageChops.multiply(mask,opaque)))
  layer=img.copy();layer.putalpha(ImageChops.multiply(alpha,m));assert layer.getbbox(),(name,n)
  parts[n]=(parent,p,layer)
 return img,parts,shift
def pose(action,t,view):
 s=math.sin(math.tau*t);w=math.sin(math.pi*t);direction=-1 if view=='LEFT' else 1
 if action in ('WALK','RUN'):
  amp=22 if action=='RUN' else 13
  return {'body':direction*(8 if action=='RUN' else 3),'scarf':direction*(9+3*s),
   'thigh_R':s*amp,'thigh_L':-s*amp,'shin_R':max(0,s)*amp*.8,'shin_L':max(0,-s)*amp*.8,
   'foot_R':-s*amp*.28,'foot_L':s*amp*.28,'arm_R':-s*amp*.75,'arm_L':s*amp*.75,
   'fore_R':-abs(s)*amp*.4,'fore_L':abs(s)*amp*.4},(0,-abs(s)*(10 if action=='RUN' else 4))
 if action=='JUMP':return {'body':direction*w*4,'thigh_R':-12*w,'thigh_L':16*w,'shin_R':20*w,'shin_L':-15*w,'arm_R':19*w,'arm_L':-19*w,'scarf':-direction*w*17},(0,-63*w)
 if action=='NINJA_DASH':return {'body':direction*w*13,'thigh_R':-17*w,'thigh_L':14*w,'shin_R':18*w,'shin_L':-11*w,'arm_R':-13*w,'arm_L':17*w,'scarf':-direction*w*17},(direction*w*31,12*w)
 if action=='CROUCH':
  if view=='FRONT':
   return {'body':w*2,'thigh_R':17*w,'thigh_L':-17*w,'shin_R':-25*w,'shin_L':25*w,'head':-4*w,'fore_R':-12*w,'fore_L':13*w},(0,10*w)
  a=-direction*w
  return {'body':direction*w*5,'thigh_R':29*a,'thigh_L':33*a,'shin_R':-57*a,'shin_L':-61*a,'foot_R':27*a,'foot_L':28*a,'head':-direction*4*w,'fore_R':-12*w,'fore_L':13*w},(0,23*w)
 if action=='ATTACK':return {'body':direction*7*w,'arm_R':-31*w,'arm_L':14*w,'fore_R':-24*w,'head':4*w,'scarf':-10*w},(direction*9*w,0)
 if action=='WAVE':return {'arm_L':-23*w,'fore_L':-38*w,'hand_L':s*8,'head':-2*w},(0,0)
 return {'head':1.1*s,'scarf':2.1*s,'arm_L':.5*s,'arm_R':-.5*s},(0,-2*(1-math.cos(math.tau*t)))
def render(parts,angles,delta,view,far=False):
 m={}
 def world(n):
  if n not in m:
   parent,p,_=parts[n]; local=rot(angles.get(n,0),p)
   m[n]=affine(world(parent) if parent else (1,0,delta[0],0,1,delta[1]),local)
  return m[n]
 def paint(out,img,M):
  a,b,c,d,e,f=M
  out.alpha_composite(img.transform(SIZE,Image.Transform.AFFINE,(e,-b,b*f-e*c,-d,a,d*c-a*f),Image.Resampling.BICUBIC))
 out=Image.new('RGBA',SIZE)
 if far and view!='FRONT':
  visible='L' if view=='LEFT' else 'R'; invisible='R' if visible=='L' else 'L'
  far_m={}
  def far_world(n):
   if n not in far_m:
    parent,p,_=parts[n]
    near=n.rsplit('_',1)[0]+'_'+invisible
    base=world(parent) if parent=='body' else far_world(parent)
    far_m[n]=affine(base,rot(angles.get(near,0),p))
   return far_m[n]
  for n in ('thigh','shin','foot','arm','fore','hand'):
   pid=n+'_'+visible
   _,_,img=parts[pid]
   near_m=world(pid);hidden_m=far_world(pid)
   if max(abs(a-b) for a,b in zip(near_m,hidden_m))<.1:continue
   tint=ImageEnhance.Brightness(img).enhance(.69)
   paint(out,tint,hidden_m)
 for n,(_,_,img) in parts.items():paint(out,img,world(n))
 return out,world
def toframe(im):
 p=Image.new('RGBA',(240,240));r=im.resize((214,236),Image.Resampling.LANCZOS);p.alpha_composite(r,(13,2));return p
def blob(im):
 fp=io.BytesIO();im.save(fp,format='PNG',optimize=True);return fp.getvalue()
def main():
 QA.mkdir(exist_ok=True);OUTPUT.mkdir(parents=True,exist_ok=True)
 stats={}
 with zipfile.ZipFile(QA/'KAGE-MK1-Kaptur-rig.zip','w',compression=zipfile.ZIP_DEFLATED) as z:
  for name in FILES:
   original,parts,shift=layers(name);rest,_=render(parts,{},(0,0),name)
   assert rest.getchannel('A').tobytes()==original.getchannel('A').tobytes()
   for col in ('#161f30','#eeeeee'):
    bg=Image.new('RGBA',SIZE,col);a=Image.alpha_composite(bg,rest);b=Image.alpha_composite(bg,original)
    assert max(hi for lo,hi in ImageChops.difference(a,b).getextrema())<=1
   toframe(original).save(QA/f'{name}-source240.png');toframe(rest).save(QA/f'{name}-assembled240.png')
   layers_info={}
   for n,(par,p,img) in parts.items():
    x,y,u,v=img.getbbox();raw=blob(img.crop((x,y,u,v)));path=f'{name}/parts/{n}.png'
    z.writestr(path,raw);layers_info[n]={'parent':par,'pivot':p,'offset':[x,y],'file':path,'sha256':hashlib.sha256(raw).hexdigest()}
   stats[name]={'parts':layers_info}
   sockets={'HEAD':('head',(181,92) if name=='FRONT' else (65,81) if name=='LEFT' else (190,86)),
    'CHEST':('body',(184,139) if name=='FRONT' else (52,141) if name=='LEFT' else (209,141)),
    'BACK':('body',(208,148) if name=='FRONT' else (106,147) if name=='LEFT' else (147,148)),
    'LEFT_HAND':('hand_L',(269,284) if name=='FRONT' else (65,286)),
    'RIGHT_HAND':('hand_R',(105,284) if name=='FRONT' else (186,286)),
    'FOOT_L':('foot_L',(240,455) if name=='FRONT' else (95,454)),
    'FOOT_R':('foot_R',(110,455) if name=='FRONT' else (177,453))}
   for action in ACTIONS:
    sheet=Image.new('RGBA',(240*8,240));meta=[]; hashes=set()
    for i in range(8):
     t=i/(8 if action in ('IDLE','WALK','RUN') else 7)
     angles,delta=pose(action,t,name);im,world=render(parts,angles,delta,name,action in ('WALK','RUN','JUMP','NINJA_DASH','CROUCH'))
     box=im.getbbox();assert min(*box[:2],SIZE[0]-box[2],SIZE[1]-box[3])>0,(name,action,i,box)
     frame=toframe(im);sheet.alpha_composite(frame,(240*i,0));hashes.add(hashlib.sha256(frame.tobytes()).hexdigest())
     record={}
     for slot,(p,xy) in sockets.items():
      if p not in parts:continue
      m=world(p);x,y=xf(m,shift(xy));record[slot]=[round(13+x*214/580,2),round(2+y*236/640,2),round(math.degrees(math.atan2(m[3],m[0])),2)]
     meta.append(record)
    assert len(hashes)>=4,(name,action,hashes)
    sheet.save(OUTPUT/f'{name}-{action}.webp',lossless=True,method=4)
    (OUTPUT/f'{name}-{action}.json').write_text(json.dumps(meta,separators=(',',':')))
    sheet.crop((240*3,0,240*4,240)).save(QA/f'{name}-{action}.png')
  z.writestr('manifest.json',json.dumps({'id':'KAGE/MK1','name':'Каптур','canvas':SIZE,'views':stats},indent=2,ensure_ascii=False))
 print('3 views, 24 clips, 192 sampled frames')
if __name__=='__main__':main()
