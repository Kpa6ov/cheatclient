import json, sys, collections

path = sys.argv[1]
evs = []
with open(path, encoding='utf-8') as fh:
    for line in fh:
        line = line.strip()
        if not line:
            continue
        try:
            e = json.loads(line)
        except Exception:
            continue
        evs.append(e)
attacks = [e for e in evs if e['k'] == 'attack']
gaps = [b['t'] - a['t'] for a, b in zip(attacks, attacks[1:])]
hist = collections.Counter()
for g in gaps:
    if g < 50:
        hist['<50'] += 1
    elif g < 150:
        hist['50-150'] += 1
    elif g < 300:
        hist['150-300'] += 1
    elif g < 450:
        hist['300-450'] += 1
    elif g < 550:
        hist['450-550'] += 1
    elif g < 650:
        hist['550-650'] += 1
    elif g < 900:
        hist['650-900'] += 1
    else:
        hist['>=900'] += 1
print('attacks', len(attacks), 'gaps', len(gaps))
for k in ['<50', '50-150', '150-300', '300-450', '450-550', '550-650', '650-900', '>=900']:
    print(f'  {k:>8}: {hist[k]}')
# sample of quick sequences
for i, g in enumerate(gaps):
    if g < 100:
        print('quick:', [(e['t'], e['tick'], e.get('target')) for e in attacks[max(0, i - 2):i + 3]])
        break
# duplicates same second with same target
same = collections.Counter((e['t'], e.get('target')) for e in attacks)
dups = sum(1 for c in same.values() if c > 1)
print('same-ms duplicate groups:', dups)
