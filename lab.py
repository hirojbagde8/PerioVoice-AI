import json,os,random,subprocess,wave,zipfile,pathlib,re,sys,urllib.request,tarfile,io,collections
import vosk,numpy as np
vosk.SetLogLevel(-1); random.seed(3); W=pathlib.Path('/tmp/lab'); W.mkdir(exist_ok=True)
def get(u,f):
    if not f.exists():
        try: urllib.request.urlretrieve(u,f)
        except Exception as e: print('no',u,e); return None
    return f
MODELS={'in':'vosk-model-small-en-in-0.4','us':'vosk-model-small-en-us-0.15'}
M={}
for k,n in MODELS.items(): zipfile.ZipFile(get(f'https://alphacephei.com/vosk/models/{n}.zip',W/f'{n}.zip')).extractall(W); M[k]=vosk.Model(str(W/n))
cand="messy ill old missile mercy meh seal miss you occasion case kay shun occasions google bus link will ling lincoln english pal a tall talk later little still this does just class number go to easy see bleed pocket sulcus gum black plus buckle buckled buckler facial labial outer cheek vestibular palatal palate palatial palatable pallet palette lingual lingo bilingual single tongue inner mesial measles measly medial easel diesel weasel bezel muesli me knee zeal mezzo messy media distal distil distill pistol crystal rear front back middle mid center furcation fork bifurcation vocation vacation location location for caution fur suppuration separation supper pus puss pass boss plaque plague black bleeding blood bleed recession margin mobility mobile width missing absent implant present correction fix change undo tooth teeth pocket depth probing minus zero oh skip next previous clear stop repeat yes no nought".split()
for k,m in M.items(): print(k,'unknown:',[w for w in dict.fromkeys(cand) if m.vosk_model_find_word(w)<0])
VO=[]
for v in 'axb slp aup gka ksp rms slt awb'.split():
    for ver in('2.0','2.1'):
        f=get(f'http://www.festvox.org/flite/packed/flite-{ver}/voices/cmu_us_{v}.flitevox',W/f'{v}.flitevox')
        if f: VO.append(v); break
print('voices',VO)
def pcm(cmd):
    subprocess.run(cmd,check=True,capture_output=True)
    subprocess.run('ffmpeg -loglevel error -y -i /tmp/a.wav -af adelay=300,apad=pad_dur=0.6 -ar 16000 -ac 1 /tmp/b.wav'.split(),check=True)
    w=wave.open('/tmp/b.wav'); return w.readframes(w.getnframes())
cache={}
def tts(t,v):
    if (t,v) not in cache: cache[t,v]=pcm(['flite','-voice',str(W/f'{v}.flitevox'),'--setf','duration_stretch=1.05','-t',t,'-o','/tmp/a.wav'])
    return cache[t,v]
def rec(m,g,b):
    r=vosk.KaldiRecognizer(M[m],16000,json.dumps(g)) if g else vosk.KaldiRecognizer(M[m],16000); r.SetWords(True); out=[]
    for i in range(0,len(b),6400):
        if r.AcceptWaveform(b[i:i+6400]): out.append(json.loads(r.Result()))
    out.append(json.loads(r.FinalResult())); t=' '.join(o['text'] for o in out if o['text']); c=min([w['conf'] for o in out for w in o.get('result',[])] or [0]); return t,c
IND=[v for v in('axb','slp','aup','gka','ksp') if v in VO]
D='zero one two three four five six seven eight nine'.split()

SPELL={'mesial':['meezial','meesial','mezzial'],'buccal':['buckle'],'palatal':['palla tul','pallattle'],'lingual':['ling gwul'],'furcation':['fur cation','furkayshun'],'suppuration':['suppuration'],'distal':['distal','distull'],'plaque':['plack']}
def say(t,v,n):
    for k,x in SPELL.items(): t=re.sub(rf'\b{k}\b',x[n%len(x)],t)
    return tts(t,v)
print('\n== free decoding, respelled')
for w in 'mesial;bleeding mesial distal;buccal;palatal;tooth two six palatal;lingual;furcation two;furcation mesial one;distal;plaque mesial;correction mesial four;number one six;pus'.split(';'):
    for m in M: print(f'{w:24}{m}',[rec(m,None,say(w,v,i))[0] for i,v in enumerate(VO)])
DIG=['one two three','three two four']+[' '.join(random.choices(D[1:8],k=3)) for _ in range(16)]
CMD=['tooth one six','tooth two seven five three six','tooth four six','tooth three one','number one six','number two seven','number four six','recession two one two','recession minus one zero one','bleeding','bleeding mesial','bleeding distal','bleeding mesial distal','bleeding middle','mesial four','buccal','palatal','lingual','pus distal','pus mesial','suppuration mesial','plaque mesial','plaque all','clear bleeding','furcation two','furcation one','furcation mesial one','furcation distal two','mobility one','mobility two','width four','missing','implant','correction distal five','correction mesial four','correction middle two','next','back','skip','undo','repeat','yes','no','stop','eleven two three','ten four six']
# real people: Speech Commands, three clips joined
f=get('http://download.tensorflow.org/data/speech_commands_v0.02.tar.gz',W/'sc.tgz'); people=[]
if f:
    files={d:[] for d in D}; q=np.random.RandomState(1)
    with tarfile.open(f,'r|gz') as t:
        for e in t:
            p=e.name.split('/')
            if len(p)>1 and p[-2] in files and p[-1].endswith('_nohash_0.wav') and len(files[p[-2]])<700: files[p[-2]].append(t.extractfile(e).read())
    print({d:len(x) for d,x in files.items()})
    def clip(b):
        a=np.frombuffer(wave.open(io.BytesIO(b)).readframes(99999),dtype=np.int16).astype(float); e=np.convolve(np.abs(a),np.ones(400)/400,'same'); i=np.where(e>e.max()*.08)[0]; a=a[max(0,i[0]-800):i[-1]+800]; return a/max(1,np.abs(a).max())*12000
    for _ in range(250):
        t=[D[i] for i in q.choice(range(1,8),3)]; a=np.concatenate([q.normal(0,25,6400)]+[x for d in t for x in(clip(files[d][q.randint(len(files[d]))]),q.normal(0,25,1600))]+[q.normal(0,25,9600)]); people.append((' '.join(t),a.astype(np.int16).tobytes()))
sets={'ind-dig':[(t,say(t,v,i)) for v in IND for i,t in enumerate(DIG)],'ind-cmd':[(t,say(t,v,i)) for v in IND for i,t in enumerate(CMD)],'oth-dig':[(t,say(t,v,i)) for v in VO if v not in IND for i,t in enumerate(DIG)],'oth-cmd':[(t,say(t,v,i)) for v in VO if v not in IND for i,t in enumerate(CMD)],'people':people}
def score(name,g,mp):
    ph=sorted(mp,key=lambda x:-len(x))
    def mean(t):
        for a in ph: t=re.sub(rf'\b{a}\b',mp[a],t)
        return t.split()
    for m in M:
        for label,items in sets.items():
            ok=0;bad=[];held=0;good=[];lows=[]
            for t,b in items:
                r,c=rec(m,g,b)
                if mean(r)==mean(t): ok+=1; good.append(c)
                elif r and '[unk]' not in r: bad.append((t,r,c))
                else: held+=1
            hi=[x for x in bad if x[2]>=.6]
            print(f'{name:9}{m} {label:8} ok {ok*100//len(items):3}% of {len(items)} | wrong {len(bad)} ({len(hi)} at conf>=.6) unheard {held} | right-conf p5 {np.percentile(good,5) if good else 0:.2f}',collections.Counter(f'{t}->{r}' for t,r,c in bad).most_common(9 if 'cmd' in label else 5))
    sys.stdout.flush()
def build(al,extra,dw=2,unk=True):
    """al: meaning -> spoken forms"""
    A=lambda k: al[k]
    p=[]
    for k,v in al.items(): p+=v*2
    p+=D*3+'ten eleven twelve'.split()
    p+=[f'{a} {b}' for a in D for b in D]*dw+[f'{a} {b}' for a in('ten','eleven','twelve') for b in D[1:8]]+[f'{b} {a}' for a in('ten','eleven','twelve') for b in D[1:8]]
    S=A('MES')+A('DIS')+A('MID')+['all']; asp=A('BUC')+A('PAL')+A('LIN')
    for T in A('TOO'): p+=[f'{T} {a} {b}' for a in D[1:5] for b in D[1:9]]
    p+=[f'{x} {y}' for x in A('MES') for y in A('DIS')]*2+[f'{y} {x}' for x in A('MES') for y in A('DIS')]
    for a in asp: p+=[f'{d} {a}' for d in D[1:9]]+[f'{a} {d}' for d in D[1:8]]
    for f in A('BLE')+A('PUS')+A('PLA'): p+=[f'{f} {s}' for s in S]+[f'clear {f}']
    for r in A('REC'): p+=[f'{r} {d}' for d in D[:6]]+[f'{r} minus {d}' for d in D[1:5]]+[f'{r} {s} {d}' for s in S for d in D[:6]]
    p+=[f'minus {d}' for d in D[1:6]]+[f'{d} minus' for d in D[:6]]
    for f in A('FUR'): p+=[f'{f} {d}' for d in D[1:4]]*2+[f'{f} {s} {d}' for s in A('MES')+A('DIS')+A('BUC') for d in D[1:4]]
    p+=[f'{w} {d}' for w in A('MOB')+A('WID') for d in D[:7]]+[f'correction {s} {d}' for s in S for d in D[1:9]]+[f'{s} {d}' for s in S for d in D[1:9]]
    return p+extra+(['[unk]'] if unk else [])
base=dict(TOO=['tooth','number'],BUC=['buccal','buckle','facial'],PAL=['palatal','palate all','palate'],LIN=['lingual','link will','tongue'],MES=['mesial','me zeal','messy all'],DIS=['distal'],MID=['middle'],ALL=['all'],PD=['pocket'],REC=['recession'],MIN=['minus'],WID=['width'],BLE=['bleeding'],PUS=['pus','separation'],PLA=['plaque'],FUR=['furcation','for occasion','fork'],MOB=['mobility'],MIS=['missing'],IMP=['implant'],PRE=['present'],NXT=['next'],PRV=['previous','back'],SKP=['skip'],UND=['undo','wrong'],RPT=['repeat'],FIX=['correction'],YES=['yes'],NO=['no'],CLR=['clear'],STP=['stop'])
key=dict(TOO='tooth',BUC='buccal',PAL='palatal',LIN='lingual',MES='mesial',DIS='distal',PUS='pus',FUR='furcation',PLA='plaque',PRV='back',UND='undo')
def go(name,over,**k):
    al={**base,**over}; mp={f:key[x] for x in key for f in al[x]}; mp['suppuration']='pus'; score(name,build(al,[],**k),mp)
go('v1',{})
go('v2',dict(MES=['mesial','me zeal','messy all','messy ill','missile','measly'],DIS=['distal','distill','this still'],PAL=['palatal','palate all','pal a tall','palate'],FUR=['furcation','for occasion','for case in','fork'],PLA=['plaque','black'],PUS=['pus','bus','separation']))
go('v3',dict(MES=['mesial','me zeal','messy all','medial'],DIS=['distal','distill'],PUS=['pus','separation']),dw=5)
go('v4',dict(TOO=['tooth','number'],MES=['mesial','easy all','me see all','messy all'],LIN=['lingual','link will','ling well','tongue'],PAL=['palatal','pal a tall','palate will','palate all']),dw=3,unk=False)
