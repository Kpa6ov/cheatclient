import json, sys, statistics, collections

path = sys.argv[1]
events = collections.defaultdict(list)
with open(path, encoding='utf-8') as fh:
    for line in fh:
        line = line.strip()
        if not line:
            continue
        try:
            e = json.loads(line)
        except Exception:
            continue
        events[e.get('p')].append(e)

for player, evs in sorted(events.items(), key=lambda kv: -len(kv[1])):
    evs.sort(key=lambda e: e['t'])
    moves = [e for e in evs if e['k'] == 'move']
    attacks = [e for e in evs if e['k'] == 'attack']
    if len(moves) < 10 or len(attacks) < 3:
        continue
    mi = 0
    rows = []
    for a in attacks:
        while mi + 1 < len(moves) and moves[mi + 1]['t'] <= a['t']:
            mi += 1
        prev = moves[mi]
        nxt = moves[mi + 1] if mi + 1 < len(moves) else None
        rows.append((a['t'] - prev['t'], (nxt['t'] - a['t']) if nxt else None,
                     a['tick'] - prev['tick'], a.get('yaw'), prev.get('yaw')))
    moving = [r for r in rows if r[0] < 90]
    print('=' * 70)
    print(f'{player}: attacks={len(attacks)} during-movement={len(moving)}')
    if moving:
        prevs = sorted(r[0] for r in moving)
        nexts = sorted(r[1] for r in moving if r[1] is not None)
        tickdiff = collections.Counter(r[2] for r in moving)
        print('  prev-move delta ms:', collections.Counter(prevs).most_common(6))
        print('  next-move delta ms median:', statistics.median(nexts), 'min', nexts[0], 'max', nexts[-1])
        print('  tick offset (attack tick - move tick):', tickdiff.most_common(6))
