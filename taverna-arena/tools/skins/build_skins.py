# Build web/skins/<id>.js (generated images as base64 webp) + skins/thumbs.js
import sys,os,io,base64,json
from PIL import Image, ImageDraw, ImageStat, ImageFilter
SRC=sys.argv[1]; OUT=sys.argv[2]
os.makedirs(OUT,exist_ok=True)
SPEC={'bg':((540,960),62),'hero':((720,360),68),'mat':((540,810),64),'panel':((512,256),60),'btn':((512,170),66),'btn2':((512,170),60),'medal':((200,200),72),'crest':((200,200),72)}
def fit(im,size):
    w,h=size; r=max(w/im.width,h/im.height)
    im=im.resize((round(im.width*r+.5),round(im.height*r+.5)),Image.LANCZOS)
    l=(im.width-w)//2; t=(im.height-h)//2
    return im.crop((l,t,l+w,t+h))
def circle(im):
    m=Image.new('L',im.size,0); d=ImageDraw.Draw(m); d.ellipse((2,2,im.width-3,im.height-3),fill=255)
    im=im.convert('RGBA'); im.putalpha(m); return im
def lum(im):
    s=ImageStat.Stat(im.convert('L')); return s.mean[0]/255
def enc(im,q):
    b=io.BytesIO(); im.save(b,'WEBP',quality=q,method=6); return b.getvalue()
thumbs={}
for tid in sorted(os.listdir(SRC)):
    d=os.path.join(SRC,tid); out={}; L={}
    if not all(os.path.exists(os.path.join(d,k+'.jpg')) for k in SPEC): print('skip',tid); continue
    for k,(size,q) in SPEC.items():
        im=fit(Image.open(os.path.join(d,k+'.jpg')).convert('RGB'),size)
        if k=='mat': im=im.filter(ImageFilter.GaussianBlur(1.1))
        if k in('medal','crest'):
            # medal: centre zoom so the rim fills the circle
            c=im.crop((int(im.width*.06),int(im.height*.06),int(im.width*.94),int(im.height*.94))).resize(size,Image.LANCZOS)
            L[k]=round(lum(c.crop((60,60,140,140))),3); im=circle(c)
        else: L[k]=round(lum(im),3)
        out[k]=base64.b64encode(enc(im,q)).decode()
    js='window.TA_SKIN_LOAD&&TA_SKIN_LOAD(%s,%s,%s);\n'%(json.dumps(tid),json.dumps(out),json.dumps(L))
    open(os.path.join(OUT,tid+'.js'),'w').write(js)
    t=circle(fit(Image.open(os.path.join(d,'crest.jpg')).convert('RGB'),(220,220)).crop((14,14,206,206)).resize((84,84),Image.LANCZOS))
    h=fit(Image.open(os.path.join(d,'hero.jpg')).convert('RGB'),(240,120))
    thumbs[tid]={'c':base64.b64encode(enc(t,70)).decode(),'h':base64.b64encode(enc(h,55)).decode()}
    print(tid,len(js)//1024,'KB',L)
open(os.path.join(OUT,'thumbs.js'),'w').write('window.TA_SKIN_THUMBS=%s;\n'%json.dumps(thumbs))
