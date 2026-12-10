import json, sys

path = sys.argv[1]
player = sys.argv[2]
limit = int(sys.argv[3]) if len(sys.argv) > 3 else 3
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
        if e.get('p') == player:
            evs.append(e)
evs.sort(key=lambda e: e['t'])
attacks = [i for i, e in enumerate(evs) if e['k'] == 'attack']
shown = 0
for i in attacks:
    if shown >= limit:
        break
    shown += 1
    print('-' * 80)
    for e in evs[max(0, i - 6):i + 4]:
        mark = '>>' if e['k'] == 'attack' else '  '
        print(f"{mark} t={e['t']} tick={e['tick']} k={e['k']:<7} "
              f"yaw={e.get('yaw')} pitch={e.get('pitch')} "
              f"x={e.get('x')} y={e.get('y')} z={e.get('z')} ground={e.get('ground')} "
              f"sinceMove={e.get('sinceMoveMs')}")
