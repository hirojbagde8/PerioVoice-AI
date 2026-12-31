/* Writes app/src/main/assets/speech-grammar.json, the phrases the offline recogniser may hear.
   Vosk builds a two-word language model from this list, so whole phrases matter: with single words only, it drops digits.
   "mesial", "palatal" and "furcation" are not in the speech model's dictionary. Sound-alikes stand in for them
   ("me zeal", "for occasion") and Voice.kt turns those back. tools/voice-check.py measures the result.
   Run: node tools/make-grammar.js */
const fs=require("fs"),path=require("path"),p=[],put=(n,...a)=>{for(let i=0;i<n;i++)p.push(...a.flat())};
const D="zero one two three four five six seven eight nine".split(" "),d=(a,b)=>D.slice(a,b+1),BIG=["ten","eleven","twelve"],pairs=(a,b)=>a.flatMap(x=>b.map(y=>x+" "+y));
const MES=["me zeal","messy all"],DIS=["distal","distill"],MID=["middle"],SITE=[...MES,...DIS,...MID,"all"];
const BUC=["buccal","buckle","facial","cheek"],PAL=["palate all","palate"],LIN=["lingual","link will","link while","tongue"],FACE=[...BUC,...PAL,...LIN];
const TOOTH=["tooth","number"],FLAG=["bleeding","pus","separation","plaque"],FURC=["for occasion","fork"];
const ALONE=["pocket","recession","missing","implant","present","next","back","previous","skip","undo","wrong","repeat","correction","yes","no","clear","stop","minus","mobility","width","all"];
put(2,ALONE,FACE,FLAG,SITE,TOOTH,FURC);put(3,D,BIG);
put(4,pairs(D,D));put(1,pairs(BIG,d(1,7)),pairs(d(1,7),BIG));
put(1,TOOTH.flatMap(t=>d(1,4).flatMap(a=>d(1,8).map(b=>`${t} ${a} ${b}`))));put(1,pairs(FACE,d(1,7)),pairs(d(1,8),FACE));
put(2,pairs(MES,DIS));put(1,pairs(DIS,MES),pairs(MID,DIS),pairs(MES,MID));put(1,pairs(FLAG,SITE),FLAG.map(f=>"clear "+f),pairs(SITE,d(1,8)));
put(1,d(0,5).map(x=>"recession "+x),d(1,4).map(x=>"recession minus "+x),pairs(SITE,d(0,5)).map(x=>"recession "+x),d(1,5).map(x=>"minus "+x),d(0,5).map(x=>x+" minus"));
put(2,pairs(FURC,d(1,3)));put(1,FURC.flatMap(f=>pairs([...MES,...DIS,...BUC,...LIN],d(1,3)).map(x=>f+" "+x)));
put(1,pairs(["mobility"],d(0,3)),pairs(["width"],d(0,8)),pairs(SITE,d(1,8)).map(x=>"correction "+x),pairs(["correction"],d(1,8)),["[unk]"]);
fs.writeFileSync(path.join(__dirname,"../app/src/main/assets/speech-grammar.json"),JSON.stringify(p));console.log(p.length,"phrases,",new Set(p.join(" ").split(" ")).size,"words");
