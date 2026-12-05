"""Offline preflight: exact neutral art, distinct frames, and side attachments."""
import hashlib, json, zipfile
from pathlib import Path
from PIL import Image, ImageChops
from build_kaptur import ACTIONS, FILES, OUTPUT, QA, SOURCE, layers, render
EXPECTED = {
 "kage-1.webp":"1dba009b3955365cff8f284766c5fa705d3f01088adbcad0f2390c1878397510",
 "kage-2.webp":"37cf3dc910c1e607ca0f483ebd76a230472a54d9528d1ad7e44f8b0a3a21b4ac",
 "kage-3.webp":"f0771cc9d399792af54117981dbe1a5c4652845ef7990cbd6f54592f09622819",
}
def main():
 for file,h in EXPECTED.items():assert hashlib.sha256((SOURCE/file).read_bytes()).hexdigest()==h
 with zipfile.ZipFile(QA/'KAGE-MK1-Kaptur-rig.zip') as z:
  assert z.testzip() is None
  manifest=json.loads(z.read('manifest.json'))
  assert manifest['id']=='KAGE/MK1' and set(manifest['views'])==set(FILES)
  for view,node in manifest['views'].items():
   for part in node['parts'].values():
    assert hashlib.sha256(z.read(part['file'])).hexdigest()==part['sha256']
    parent=part['parent'];assert parent is None or parent in node['parts']
 for view in FILES:
  independent,parts,_=layers(view)
  neutral,_=render(parts,{},(0,0),view)
  assert neutral.getchannel('A').tobytes()==independent.getchannel('A').tobytes()
  for c in ('#182940','#ebedf1'):
   bg=Image.new('RGBA',independent.size,c)
   d=ImageChops.difference(Image.alpha_composite(bg,independent),Image.alpha_composite(bg,neutral))
   assert max(v for _,v in d.getextrema())<=1
  source=Image.open(QA/f'{view}-source240.png').convert('RGBA')
  for action in ACTIONS:
   atlas=Image.open(OUTPUT/f'{view}-{action}.webp').convert('RGBA')
   assert atlas.size==(1920,240)
   meta=json.loads((OUTPUT/f'{view}-{action}.json').read_text())
   assert len(meta)==8
   frames=[]
   for i,d in enumerate(meta):
    f=atlas.crop((240*i,0,240*i+240,240))
    box=f.getchannel('A').getbbox()
    assert box and min(box[0],box[1],240-box[2],240-box[3])>=2
    for slot,(x,y,a) in d.items():assert 0<x<240 and 0<y<240 and abs(a)<180
    assert 'HEAD' in d and 'BACK' in d and 'CHEST' in d
    frames.append(hashlib.sha256(f.tobytes()).hexdigest())
    if action=='IDLE' and i==0:
     for c in ('#182940','#ebedf1'):
      bg=Image.new('RGBA',(240,240),c)
      assert ImageChops.difference(Image.alpha_composite(bg,source),Image.alpha_composite(bg,f)).getextrema()[3]==(0,0)
      assert max(v for _,v in ImageChops.difference(Image.alpha_composite(bg,source),Image.alpha_composite(bg,f)).getextrema()) <= (2 if view=='RIGHT' else 0)
   assert len(set(frames))>=4
 print('Original FRONT/LEFT and separate RIGHT; verified 24 atlas clips, all 192 frames and sockets.')
if __name__=='__main__':main()
