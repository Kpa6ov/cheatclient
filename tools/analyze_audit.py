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
    if not attacks:
        continue
    print('=' * 70)
    print(f'{player}: events={len(evs)} moves={len(moves)} attacks={len(attacks)}')
    if len(moves) < 2:
        continue
    # interval between move packets while fighting
    move_gaps = [(b['t'] - a['t']) for a, b in zip(moves, moves[1:]) if 0 < b['t'] - a['t'] < 500]
    if move_gaps:
        print(f'  move interval median={statistics.median(move_gaps):.0f} ms '
              f'p10={sorted(move_gaps)[len(move_gaps)//10]} p90={sorted(move_gaps)[len(move_gaps)*9//10]}')
    since_prev, since_next = [], []
    mi = 0
    for a in attacks:
        while mi + 1 < len(moves) and moves[mi + 1]['t'] <= a['t']:
            mi += 1
        prev = moves[mi]
        nxt = moves[mi + 1] if mi + 1 < len(moves) else None
        if prev['t'] <= a['t']:
            since_prev.append(a['t'] - prev['t'])
        if nxt is not None:
            since_next.append(nxt['t'] - a['t'])
    for name, vals in (('attack - prev move', since_prev), ('next move - attack', since_next)):
        if vals:
            vals = sorted(vals)
            print(f'  {name}: n={len(vals)} median={statistics.median(vals):.0f} '
                  f'min={vals[0]} p90={vals[int(len(vals)*0.9)-1]} max={vals[-1]}')
    # attack cadence
    atk_gaps = [b['t'] - a['t'] for a, b in zip(attacks, attacks[1:]) if b['t'] - a['t'] < 3000]
    if atk_gaps:
        atk_gaps.sort()
        print(f'  attack cadence: n={len(atk_gaps)} median={statistics.median(atk_gaps):.0f} '
              f'p10={atk_gaps[len(atk_gaps)//10]} p90={atk_gaps[len(atk_gaps)*9//10]}')
    # how many attacks share the tick with a move packet (same tick value)
    ticks = {(e['tick'], e['p']) for e in moves}
    same = sum(1 for a in attacks if (a['tick'], a['p']) in ticks)
    print(f'  attacks on a movement tick: {same}/{len(attacks)}')
