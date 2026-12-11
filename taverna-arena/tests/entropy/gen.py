# Entropic card pools for Taverna Arena tests.
# Picks cards from many editions so that sets, card types, keywords and ability kinds are as evenly covered
# as possible (greedy: each pick maximises the gain in Shannon entropy of the covered features).
# usage: python3 gen.py SEED NDECKS OUTDIR
import os, re, sys, random, json, math, collections
RES = '/home/user/card-forge/forge/forge-gui/res'
seed, ndecks, out = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
rnd = random.Random(seed); os.makedirs(out, exist_ok=True)
SKIP_TYPES = {'Funny', 'Joke', 'Online', 'Promo', 'Other', 'Duel_Decks', 'Collector_Edition', 'Starter'}
card_sets = collections.defaultdict(set)
for f in os.listdir(RES + '/editions'):
    t = open(os.path.join(RES, 'editions', f), encoding='utf8', errors='ignore').read()
    m = re.search(r'^Type=(\S+)', t, re.M); code = re.search(r'^Code=(\S+)', t, re.M); dt = (re.search(r'^Date=(\S+)', t, re.M) or [None, '9999'])[1]
    if not code or (m and m.group(1) in SKIP_TYPES): continue
    sec = t.split('[cards]', 1)
    if len(sec) < 2: continue
    for line in sec[1].split('\n'):
        if line.startswith('['): break
        mm = re.match(r'^\S+\s+[CURMSLT]\s+(.+?)(?:\s+@.*)?$', line.strip())
        if mm: card_sets[mm.group(1).strip()].add((dt, code.group(1)))
cards = {}
for root, _, fs in os.walk(RES + '/cardsfolder'):
    for f in fs:
        t = open(os.path.join(root, f), encoding='utf8', errors='ignore').read()
        name = re.search(r'^Name:(.+)$', t, re.M)
        if not name: continue
        name = name.group(1).strip()
        if name not in card_sets or name.startswith('A-'): continue
        typ = (re.search(r'^Types:(.+)$', t, re.M) or [None, ''])[1].strip()
        if re.search(r'\b(Conspiracy|Scheme|Plane|Phenomenon|Vanguard|Dungeon|Attraction|Contraption|Sticker)\b', typ): continue
        if re.search(r'Sticker|Attraction|Contraption|Ante|ante\b|RemAIDeck', t): continue
        cost = (re.search(r'^ManaCost:(.+)$', t, re.M) or [None, ''])[1].strip()
        cols = set(re.findall(r'[WUBRG]', cost))
        feats = set()
        first = min(card_sets[name]); feats.add('set:' + first[1]); feats.add('era:' + first[0][:3])
        feats |= {'type:' + w for w in typ.split() if w[0].isupper()}
        feats |= {'kw:' + k.split(':')[0].strip() for k in re.findall(r'^K:(.+)$', t, re.M)}
        feats |= {'api:' + a for a in re.findall(r'(?:SP|AB|DB)\$\s*(\w+)', t)}
        feats |= {'trig:' + a for a in re.findall(r'Mode\$\s*(\w+)', t)}
        feats |= {'cost:' + a for a in re.findall(r'\b(Discard|Sac|Exile|PayLife|tapXType|Return|RemoveCounter|ExileFromGrave)<', t)}
        if '|' in t.split('\n', 1)[0]: pass
        if 'AlternateMode' in t: feats.add('alt:' + re.search(r'AlternateMode:(\w+)', t).group(1))
        cards[name] = dict(n=name, typ=typ, cols=cols, f=feats, legend=('Legendary' in typ and 'Creature' in typ and 'AlternateMode:Meld' not in t), land='Land' in typ, basic='Basic' in typ)
print('cards', len(cards), file=sys.stderr)
cover = collections.Counter()
# cards tested in earlier rounds (env SEEN=file): skip them and count their features as already covered
seen = set(l.strip() for l in open(os.environ['SEEN'], encoding='utf-8')) if os.environ.get('SEEN') else set()
for n in seen:
    if n in cards: cover.update(cards[n]['f'])
names = [n for n in cards if not cards[n]['basic'] and n not in seen]
def gain(c):
    # rarer features (in the coverage so far) count more: -log of (count+1)
    return sum(1.0 / (1 + cover[x]) for x in c['f'])
def pick(pool, k, sample=400):
    chosen = []
    for _ in range(k):
        cand = rnd.sample(pool, min(sample, len(pool)))
        best = max(cand, key=lambda n: gain(cards[n]) + rnd.random() * 0.5)
        chosen.append(best); pool.remove(best); cover.update(cards[best]['f'])
    return chosen
BASIC = {'W': 'Plains', 'U': 'Island', 'B': 'Swamp', 'R': 'Mountain', 'G': 'Forest'}
legends = [n for n in names if cards[n]['legend']]
summary = []
for i in range(ndecks):
    cmd = max(rnd.sample(legends, 60), key=lambda n: gain(cards[n]) + rnd.random())
    ci = cards[cmd]['cols']; cover.update(cards[cmd]['f'])
    pool = [n for n in names if n != cmd and cards[n]['cols'] <= ci]
    spells = pick([n for n in pool if not cards[n]['land']], 60)
    lands = pick([n for n in pool if cards[n]['land']], 8)
    nb = 99 - len(spells) - len(lands); cl = sorted(ci) or ['C']
    basics = collections.Counter(BASIC.get(cl[j % len(cl)], 'Wastes') for j in range(nb))
    txt = f"[metadata]\nName=Entropia {seed}-{i}\n[Commander]\n1 {cmd}\n[Main]\n" + ''.join(f"1 {n}\n" for n in spells + lands) + ''.join(f"{q} {n}\n" for n, q in basics.items())
    open(os.path.join(out, f'deck{i}.dck'), 'w').write(txt)
    summary.append({'deck': i, 'commander': cmd, 'colors': ''.join(cl), 'sets': len({min(card_sets[n])[1] for n in spells + lands})})
# one big list of diverse single cards for scripted cast tests
singles = pick([n for n in names if not cards[n]['land']], 300)
open(os.path.join(out, 'singles.txt'), 'w').write('\n'.join(singles) + '\n')
feat_kinds = collections.Counter(x.split(':')[0] for x in cover)
H = -sum((v / sum(cover.values())) * math.log2(v / sum(cover.values())) for v in cover.values())
json.dump({'seed': seed, 'decks': summary, 'distinct_features': len(cover), 'by_kind': feat_kinds, 'entropy_bits': round(H, 2)}, open(os.path.join(out, 'summary.json'), 'w'), indent=1)
print(json.dumps({'distinct_features': len(cover), 'entropy_bits': round(H, 2), 'by_kind': feat_kinds}), file=sys.stderr)
