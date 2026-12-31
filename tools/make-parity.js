/* Writes shared/parity.json: random charts and voice sessions with the web engine's answers.
   ParityTest.kt then checks that the Android engine gives exactly the same ones.
   Run: node tools/make-parity.js */
const fs=require("fs"),path=require("path"),root=path.join(__dirname,"..");
const html=fs.readFileSync(path.join(root,"web/index.html"),"utf8"),m={exports:{}};
new Function("module",html.match(/<script id="core">([\s\S]*?)<\/script>/)[1])(m);const PV=m.exports;
let seed=20260814;const rnd=()=>{seed=(seed*1103515245+12345)%2147483648;return seed/2147483648},int=(a,b)=>a+Math.floor(rnd()*(b-a+1)),pick=a=>a[int(0,a.length-1)],chance=p=>rnd()<p;
function chart(){const e=PV.newExam("e","p","2026-01-01"),mild=chance(.45),sev=mild?0:rnd()*1.2,wet=mild?rnd()*.5:0,partial=chance(.3),noRec=chance(.15),lone=chance(.2);
  for(const f of PV.ALL){const t=e.teeth[f],r=rnd();if(r<.1||chance(sev*.15)){t.s="M";continue}if(r<.14)t.s="I";
    if(partial&&chance(.4))continue;const off=lone&&![16,26,36,46,11,21,31,41].includes(f),s=off?0:mild?(chance(.06)?.5:0):sev;
    for(let i=0;i<6;i++){t.pd[i]=Math.max(0,Math.min(12,Math.round(1.6+rnd()*(s?1.6:1.3)+s*rnd()*4)));if(!noRec&&!chance(.03))t.rec[i]=Math.round((s?-2.2:-4)+rnd()*1.4+s*rnd()*4);
      if(chance(s*.35+.04+wet))t.bop|=1<<i;if(chance(s*.05))t.sup|=1<<i;if(chance(.2))t.plq|=1<<i}
    for(const x of PV.furcations(f))if(chance(s*.3))t.furc[x]=int(0,3);if(chance(s*.3))t.mob=int(0,3);if(chance(.05))t.x=true}
  const k=e.risk;if(chance(.7))k.age=int(18,85);if(chance(.5))k.rbl=int(0,80);k.vertical=chance(.15);k.ridge=chance(.2)?int(1,2):0;if(chance(.5))k.lost=int(0,8);
  if(chance(.4))k.cigs=pick([0,5,10,20]);k.diabetes=chance(.25);if(k.diabetes&&chance(.7))k.hba1c=int(55,95);k.progress=chance(.2)?int(1,3):0;k.rehab=chance(.15);k.treated=chance(.15);return e}
const words="zero one two three four five six two three three two four ten twelve fifteen sixteen tooth tooth tooth buccal palatal lingual mesial middle distal all pocket recession minus width bleeding bleeding pus plaque furcation mobility missing implant present next previous skip undo repeat correction yes no clear grade 324 16 3-2-3 435 10 26 [unk] to hello twenty".split(" ");
const phrases=[()=>`${int(1,5)} ${int(1,4)} ${int(1,6)}`,()=>`tooth ${pick(PV.ALL)}`,()=>`tooth ${pick(["one","two","three","four"])} ${pick(["one","three","six","seven"])} ${int(1,9)} ${int(1,5)} ${int(1,5)}`,()=>`recession ${int(0,3)} minus ${int(0,2)} ${int(0,3)}`,
  ()=>`bleeding ${pick(["","mesial","distal","all","mesial distal"])}`,()=>`furcation ${pick(["","mesial","distal","buccal"])} ${int(1,3)}`,()=>`mobility ${int(0,4)}`,()=>"missing",()=>"undo",()=>`correction ${pick(["mesial","distal"])} ${int(1,9)}`,()=>`${int(1,4)} ${int(1,4)} ${int(1,4)} ${int(1,4)} ${int(1,4)} ${int(1,4)}`,
  ()=>pick(["bleeding me zeal","for occasion two","link will 3 2 3","link one","palate all","one tooth three","number one six","tooth number two six","pus messy all"]),()=>pick(["yes","no","next","previous","recession","pocket","implant","stop"]),()=>Array.from({length:int(1,5)},()=>pick(words)).join(" "),()=>`tooth twenty ${int(1,8)} ${int(1,4)} ${int(1,4)} ${int(1,4)}`];
const charts=Array.from({length:160},()=>{const e=chart(),s=PV.stats(e),n=v=>v==null?null:v;return{exam:PV.pack(e),dx:PV.classify(e),stats:[n(s.bop),n(s.plaque),n(s.meanPd),n(s.meanCal),s.pd4,s.pd6,s.present,s.missing]}});
const voice=Array.from({length:120},()=>{const opt={universal:chance(.3),archSweep:chance(.7),mesialFirst:chance(.2)},e=PV.newExam("e","p","2026-01-01"),s=new PV.Session(e,opt);
  const steps=Array.from({length:25},()=>{const u=pick(phrases)(),c=chance(.05)?40:95,r=s.hear(u,c);return[u,c,r.kind,r.say,r.brief,s.tooth,s.aspect,s.slot]});return{opt,steps,exam:PV.pack(e)}});
fs.writeFileSync(path.join(root,"shared/parity.json"),JSON.stringify({charts,voice}));
const count=(a,f)=>a.reduce((o,x)=>(o[f(x)]=(o[f(x)]||0)+1,o),{});
console.log(count(charts,c=>c.dx.kind+" "+c.dx.stage+c.dx.grade),count(voice.flatMap(v=>v.steps),s=>s[2]));
