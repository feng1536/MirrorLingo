import sqlite3, re, math, os, collections, sys
sys.path.insert(0,'/root/build/str/tools')
from overrides import OVERRIDES

DB="/tmp/dl/cdict/package/db/cdict2w.db"
OUT="/root/build/str/assets/dict"
os.makedirs(OUT, exist_ok=True)

POS = r"(?:n|v|vt|vi|a|adj|ad|adv|prep|conj|pron|art|num|aux|int|abbr|pl|suf|pref)\."
BRACKET = r"\[[^\]]{1,6}\]"
TECH = re.compile(r"\[(计|网|电脑|电|通信|数)\]")

def candidates(t):
    """返回 [(item, is_tech, order)]"""
    out=[]; order=0
    for line in t.split("\n"):
        line=line.strip()
        if not line: continue
        tech = bool(TECH.search(line))
        line=re.sub(BRACKET," ",line)
        line=re.sub(r"^(\s*"+POS+r"\s*)+","",line)
        for it in re.split(r"[,，;；、|/]", line):
            it=it.strip(" .。:：()（）[]【】\"'")
            if not it or not re.search(r"[\u4e00-\u9fff]", it): continue
            if "…" in it or "..." in it: continue
            out.append((it, tech, order))
            order+=1
    return out

def pick(cands):
    seen=set(); tech=[]; common=[]
    for it,is_tech,o in cands:
        if it in seen: continue
        seen.add(it)
        (tech if is_tech else common).append(it)
    # 技术义项优先，但优先 2-6 字的具体词
    def rank(lst):
        return sorted(lst, key=lambda s: (0 if 2<=len(s)<=6 else 1, len(s)))
    chosen=(rank(tech)+rank(common))[:2]
    if not chosen: return ""
    return "；".join(chosen)

en={}
rows=list(sqlite3.connect(DB).execute("select word,translation,frq from stardict"))
for w,t,frq in rows:
    w=w.strip()
    if not w or ((" " in w) and len(w)>32): continue
    g=pick(candidates(t or ""))
    if not g: continue
    en[w]=g
en.update(OVERRIDES)

with open(os.path.join(OUT,"en.tsv"),"w",encoding="utf-8") as f:
    for w in sorted(en, key=lambda s: s.lower()):
        f.write(w+"\t"+en[w]+"\n")

CJK=re.compile(r"[\u4e00-\u9fff]{2,8}")
STOP={"一个","这个","那个","可以","没有","表示","用于","以及","等等","通常","某人","某事","某种"}
weighted=collections.defaultdict(collections.Counter)
for w,t,frq in rows:
    w=w.strip().lower()
    g=en.get(w)
    if not g: continue
    fnum = frq if isinstance(frq,int) and frq>0 else 20000
    if fnum>20000: continue
    if len(w)<2 or not re.fullmatch(r"[a-z' -]+", w): continue
    base = 1.0/(1.0+math.log(1.0+fnum))
    for term in CJK.findall(g):
        if term in STOP: continue
        weighted[term][w]+=base
zh={}
for term,c in weighted.items():
    top=[w for w,_ in c.most_common(2)]
    if top: zh[term]=";".join(top)
with open(os.path.join(OUT,"zh.tsv"),"w",encoding="utf-8") as f:
    for term in sorted(zh):
        f.write(term+"\t"+zh[term]+"\n")
print("en",len(en),"zh",len(zh))
for k in ("screen","settings","download","battery","notification","privacy","camera","charge","charging"):
    print(k, en.get(k))
for k in ("屏幕","设置","下载","电池","通知","隐私","相机","充电"):
    print(k, zh.get(k))
