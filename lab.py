import json,os,random,subprocess,wave,zipfile,pathlib,re,sys,urllib.request,tarfile,io,collections
import vosk,numpy as np
vosk.SetLogLevel(-1); random.seed(3); W=pathlib.Path('/tmp/lab'); W.mkdir(exist_ok=True)
def get(u,f):
    if not f.exists():
        try: urllib.request.urlretrieve(u,f)
        except Exception as e: print('no',u,e); return None
    return f
MODELS={'us':'vosk-model-small-en-us-0.15','lg':'vosk-model-en-us-0.22-lgraph'}
M={}
for k,n in MODELS.items(): zipfile.ZipFile(get(f'https://alphacephei.com/vosk/models/{n}.zip',W/f'{n}.zip')).extractall(W); M[k]=vosk.Model(str(W/n))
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
DIG=['one two three','three two four']+[' '.join(random.choices(D[1:8],k=3)) for _ in range(16)]
CMD=['tooth one six','tooth two seven five three six','tooth four six','tooth three one','number one six','number two seven','number four six','recession two one two','recession minus one zero one','bleeding','bleeding mesial','bleeding distal','bleeding mesial distal','bleeding middle','mesial four','tooth two six palatal five three six','lingual three two three','buccal four three four','buccal','palatal','lingual','pus distal','pus mesial','suppuration mesial','plaque mesial','plaque all','clear bleeding','furcation two','furcation one','furcation mesial one','furcation distal two','mobility one','mobility two','width four','missing','implant','correction distal five','correction mesial four','correction middle two','next','back','skip','undo','repeat','yes','no','stop','eleven two three','ten four six']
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

G=json.load(open('speech-grammar.json')); import time
JS="""const m={exports:{}};new Function('module',require('fs').readFileSync('index.html','utf8').match(/<script id="core">([\\s\\S]*?)<\\/script>/)[1])(m);const P=m.exports,s=new P.Session(P.newExam('a','b','c'),{});const t=x=>{try{return s.tokens(x).join(' ')}catch(e){return'!'+e.message}};console.log(JSON.stringify(JSON.parse(require('fs').readFileSync(0,'utf8')).map(([a,b])=>[t(a),t(b)])))"""
for m in M:
    for g in G:
        for w in g.split():
            if w!='[unk]' and M[m].vosk_model_find_word(w)<0: print(m,'unknown',w)
    for label,items in sets.items():
        t0=time.time(); R=[(t,)+rec(m,G,b) for t,b in items]; dt=time.time()-t0
        K=json.loads(subprocess.run(['node','-e',JS],input=json.dumps([[t,r] for t,r,c in R]),capture_output=True,text=True,check=True).stdout)
        ok=sum(a==b for a,b in K); rej=[x for x,k in zip(R,K) if k[0]!=k[1] and (k[1][:1]=='!' or not k[1])]; bad=[x for x,k in zip(R,K) if k[0]!=k[1] and not(k[1][:1]=='!' or not k[1])]
        part=[x for x in bad if x[0].replace(' ','').isalpha() and all(w in D for w in x[0].split()) and len(x[1].split())%3]
        print(f'RES {m} {label:8} ok {ok*100/len(items):5.1f}% of {len(items)} | refused {len(rej)} wrong {len(bad)} (of which announced as incomplete {len(part)}; conf<.6 {sum(x[2]<.6 for x in bad)}) | {dt/len(items)*1000:.0f} ms each',[f'{t}->{r} {c:.2f}' for t,r,c in bad][:16],'REFUSED',[f'{t}->{r}' for t,r,c in rej][:8]); sys.stdout.flush()
