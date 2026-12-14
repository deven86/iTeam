# Runs ON the relay server (read only). Prints counts only: no names, no message contents, ids cut to 7 characters.
import json, os, sys, time, datetime, collections
D = '/var/lib/iteam-relay'
def iso(s):
    try: return datetime.datetime.fromisoformat(s.replace('Z', '+00:00')[:19] + '+00:00').timestamp()
    except Exception: return 0
snap = json.load(open(os.path.join(D, 'snapshot.json')))
st = os.stat(os.path.join(D, 'snapshot.json')); now = time.time()
seq = snap.get('seq', 0); users = snap.get('users') or {}; devs = snap.get('devices') or {}; envs = snap.get('envs') or []
print('snapshot: age %d min, seq %d, users %d, devices %d, sessions %d, waiting messages %d, files %d' % ((now - st.st_mtime) / 60, seq, len(users), len(devs), len(snap.get('sessions') or {}), len(envs), len(snap.get('blobs') or {})))
# the journal written since that snapshot
ops = collections.Counter(); jseq = seq; jn = 0; bad = 0
jp = os.path.join(D, 'journal.log')
if os.path.exists(jp):
    for line in open(jp, errors='replace'):
        jn += 1
        try: o = json.loads(line)
        except Exception: bad += 1; continue
        ops[o.get('op', '?')] += 1
        d = o.get('d') or {}
        if isinstance(d, dict) and isinstance(d.get('seq'), int): jseq = max(jseq, d['seq'])
    print('journal: %d lines, %d KB, unreadable lines %d, highest seq %d, ops %s' % (jn, os.path.getsize(jp) // 1024, bad, jseq, dict(ops.most_common(12))))
top = max(seq, jseq)
ahead = [d for d in devs.values() if d.get('cursor', 0) > top]
print('PHONES AHEAD OF THE SERVER (their place in the queue is beyond the newest message; they would receive nothing): %d of %d' % (len(ahead), len(devs)))
for d in ahead[:12]: print('   user %s %s cursor %d (server newest %d) last active %s ver %s' % (str(d.get('user', d.get('userID', '')))[:7], d.get('platform', ''), d.get('cursor', 0), top, str(d.get('active', ''))[:16], d.get('ver', '')))
plat = collections.Counter(d.get('platform', '?') for d in devs.values()); print('devices by platform:', dict(plat))
act = collections.Counter()
for d in devs.values():
    age = (now - iso(str(d.get('active', '')))) / 86400
    act['today' if age < 1 else '7 days' if age < 7 else '30 days' if age < 30 else 'older'] += 1
print('devices last active:', dict(act))
nokey = sum(1 for u in users.values() if not u.get('pubkey')); noname = sum(1 for u in users.values() if not (u.get('name') or '').strip() or u.get('name') == 'Android user')
print('users without a public key: %d, with a blank / default name: %d' % (nokey, noname))
inbox = collections.Counter(e.get('rcpt', '') for e in envs)
big = [len(e.get('body') or '') * 3 // 4 for e in envs]
print('waiting messages: recipients %d, largest queues %s, biggest message %d KB, older than 7 days %d' % (len(inbox), [c for _, c in inbox.most_common(6)], (max(big) if big else 0) // 1024, sum(1 for e in envs if now - iso(str(e.get('created', ''))) > 7 * 86400)))
unknown = sum(c for r, c in inbox.items() if r not in users)
print('waiting messages addressed to ids that are not users on this server: %d' % unknown)
for uid, u in users.items():
    if uid.startswith(sys.argv[1] if len(sys.argv) > 1 else '~none~'):
        mine = [d for d in devs.values() if d.get('user', d.get('userID')) == uid]
        print('OWNER %s: key %s, queue %d, devices %s' % (uid[:7], 'yes' if u.get('pubkey') else 'NO', inbox.get(uid, 0), [(d.get('platform'), d.get('cursor'), str(d.get('active', ''))[:16], d.get('ver', '')) for d in mine]))
