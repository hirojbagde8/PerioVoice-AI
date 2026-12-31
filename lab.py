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
cand="buccal buckle buckled buckler facial labial outer cheek vestibular palatal palate palatial palatable pallet palette lingual lingo bilingual single tongue inner mesial measles measly medial easel diesel weasel bezel muesli me knee zeal mezzo messy media distal distil distill pistol crystal rear front back middle mid center furcation fork bifurcation vocation vacation location location for caution fur suppuration separation supper pus puss pass boss plaque plague black bleeding blood bleed recession margin mobility mobile width missing absent implant present correction fix change undo tooth teeth pocket depth probing minus zero oh skip next previous clear stop repeat yes no nought".split()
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
print('\n== free decoding of dental words')
for w in 'mesial;bleeding mesial;mesial distal;buccal;palatal;lingual;furcation two;suppuration;distal;correction mesial four;plaque;tooth one six palatal;pus;mobility one;width four;missing'.split(';'):
    for m in M: print(f'{w:24}{m}',[rec(m,None,tts(w,v))[0] for v in VO])
D='zero one two three four five six seven eight nine'.split()
json.dump(1,open(W/'x','w'))
WORDS="tooth buccal buckle facial cheek outer palatal lingual palate tongue inner mesial front middle center distal rear all pocket depth probing recession margin minus width bleeding blood suppuration pus plaque furcation fork mobility mobile missing absent implant present next previous back skip undo wrong repeat correction correct change yes confirm no cancel clear stop pause grade degree class and".split()
G0=WORDS+D+'ten eleven twelve twenty thirty forty'.split()+['[unk]']
def phrases(mes,pal,fur,sup,buc):
    p=list(WORDS)+D*2+'ten eleven twelve twenty thirty forty'.split()+['[unk]']
    p+=[f'{a} {b}' for a in D for b in D]*2
    S=mes+['distal','middle','all']; asp=buc+pal+['lingual']
    p+=[f'tooth {a} {b}' for a in D[1:5] for b in D[1:9]]+[f'tooth {t} {b}' for t in('twenty','thirty','forty') for b in D[1:9]]+['tooth '+w for w in 'eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen'.split()]
    p+=[f'{x} {y}' for x in S for y in S if x!=y]
    for a in asp: p+=[a]*3+[f'{d} {a}' for d in D]+[f'{a} {d}' for d in D]
    for f in ['bleeding','pus','plaque']+sup: p+=[f]*4+[f'{f} {s}' for s in S]+[f'{f} {s} distal' for s in mes]+['clear '+f]
    for r in ['recession','margin']: p+=[r]*2+[f'{r} {d}' for d in D]+[f'{r} minus {d}' for d in D[:5]]+[f'{r} {s} {d}' for s in S for d in D[:6]]
    p+=[f'minus {d}' for d in D[:6]]+[f'{d} minus' for d in D[:6]]
    for f in fur: p+=[f'{f} {d}' for d in D[1:4]]*2+[f'{f} {s} {d}' for s in mes+['distal']+buc for d in D[1:4]]
    p+=[f'{w} {d}' for w in('mobility','width') for d in D[:7]]+[f'correction {s} {d}' for s in S for d in D[1:9]]+[f'{s} {d}' for s in S for d in D[1:9]]
    return p
SAY=[('three two four',)]+[(' '.join(random.choices(D[1:7],k=3)),) for _ in range(14)]
SAY=[s[0] for s in SAY]+['tooth one six','tooth two seven five three six','tooth four six','recession two one two','recession minus one zero one','bleeding','bleeding mesial','bleeding distal','bleeding mesial distal','bleeding middle','buccal','palatal','lingual','pus distal','suppuration mesial','plaque all','clear bleeding','furcation two','furcation mesial one','mobility one','width four','missing','implant','correction distal five','correction mesial four','next','back','skip','undo','repeat','yes','no','stop']
def score(name,g,mean,sets,ms=('in','us')):
    for m in ms:
        for label,items in sets.items():
            ok=0;silent=[];lost=0;good=[]
            for t,b in items:
                r,c=rec(m,g,b); 
                if mean(r)==mean(t): ok+=1; good.append(c)
                elif c>=.6 and r and '[unk]' not in r: silent.append(f'{t}->{r} {c:.2f}')
                else: lost+=1
            print(f'{name:10}{m} {label:8} ok {ok}/{len(items)} wrong {len(silent)} held {lost} | conf of right ones, 10th pct {np.percentile(good,10) if good else 0:.2f} |',collections.Counter(silent).most_common(14) if label!='digits' else silent[:10])
    sys.stdout.flush()
# real people: Speech Commands test set, three clips joined
f=get('http://download.tensorflow.org/data/speech_commands_test_set_v0.02.tar.gz',W/'sc.tgz'); people=[]
if f:
    if not (W/'sc').exists(): tarfile.open(f).extractall(W/'sc',filter='data')
    def clip(p):
        a=np.frombuffer(wave.open(str(p)).readframes(99999),dtype=np.int16).astype(float); e=np.convolve(np.abs(a),np.ones(400)/400,'same'); i=np.where(e>e.max()*.08)[0]; a=a[max(0,i[0]-800):i[-1]+800]; return a/max(1,np.abs(a).max())*12000
    files={d:sorted((W/'sc'/d).glob('*.wav')) for d in D}; q=np.random.RandomState(1)
    for _ in range(150):
        t=[D[i] for i in q.choice(range(1,8),3)]; a=np.concatenate([q.normal(0,25,6400)]+[x for d in t for x in(clip(files[d][q.randint(len(files[d]))]),q.normal(0,25,1600))]+[q.normal(0,25,9600)]); people.append((' '.join(t),a.astype(np.int16).tobytes()))
sets={'indian':[(t,tts(t,v)) for v in IND for t in SAY],'other':[(t,tts(t,v)) for v in VO if v not in IND for t in SAY],'digits':people}
base={'buckle':'buccal','facial':'buccal','cheek':'buccal','outer':'buccal','palate':'palatal','tongue':'lingual','front':'mesial','rear':'distal','fork':'furcation','blood':'bleeding','suppuration':'pus','center':'middle','confirm':'yes'}
def meaner(x):
    def f(t):
        for a,b in x.items(): t=re.sub(rf'\b{a}\b',b,t)
        return [w for w in t.split() if w not in('and','grade','degree','class')]
    return f
score('words',G0,meaner(base),sets)
A=[('phr-plain',['mesial'],['palatal'],['furcation'],['suppuration'],['buccal'],{})]
A+=[('phr-proxyA',['mesial','measles','medial'],['palatal','palate all','palatial'],['furcation','vocation','for caution'],['suppuration','separation'],['buccal','buckle'],{'measles':'mesial','medial':'mesial','palate all':'palatal','palatial':'palatal','vocation':'furcation','for caution':'furcation','separation':'pus'}),
    ('phr-proxyB',['mesial','me zeal','diesel','easel'],['palatal','pallet all','palatable'],['furcation','fur caution','location','vacation'],['suppuration','separation'],['buccal','buckle'],{'me zeal':'mesial','diesel':'mesial','easel':'mesial','pallet all':'palatal','palatable':'palatal','fur caution':'furcation','location':'furcation','vacation':'furcation','separation':'pus'}),
    ('phr-proxyC',['mesial','medial','me zeal','measly','muesli'],['palatal','palate all','pallet all'],['furcation','bifurcation','fur caution','vocation'],['suppuration','separation'],['buccal','buckle'],{'medial':'mesial','me zeal':'mesial','measly':'mesial','muesli':'mesial','palate all':'palatal','pallet all':'palatal','bifurcation':'furcation','fur caution':'furcation','vocation':'furcation','separation':'pus'})]
for n,me,pa,fu,su,bu,mp in A: score(n,phrases(me,pa,fu,su,bu),meaner({**mp,**base}),sets)
