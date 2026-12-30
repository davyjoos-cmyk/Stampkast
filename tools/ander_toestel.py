"""Doet in de test alsof een tablet het gedeelde bestand aanpaste: een beat en een open beat met een sample erbij."""
import copy, json, math, struct, sys, time, zipfile

path = sys.argv[1]
with zipfile.ZipFile(path) as z:
    assert z.testzip() is None and z.namelist()[0] == 'stampkast.json', z.namelist()
    index = json.loads(z.read('stampkast.json'))
    rest = {n: z.read(n) for n in z.namelist()[1:]}
beats = [v for k, v in index['items'].items() if k.startswith('l:')]
assert any(b[1]['n'] == 'Van gsm' for b in beats), 'de beat van de gsm ontbreekt'
assert 'sk-ant' not in json.dumps(index), 'er staat een sleutel in het gedeelde bestand'
print('ok    zip is heel:', len(index['items']), 'dingen en', len(rest), 'samples')

now = int(time.time() * 1000)
beat = copy.deepcopy(next(b[1] for b in beats if b[1]['n'] == 'Van gsm'))
beat.update(id='stablet1', n='Van tablet', t=now)
index['items']['l:stablet1'] = [now, beat]
state = copy.deepcopy(beat['s'])
state['tr'][0].update(smp='stabletklap', name='Tabletklap')
index['nu']['stablet'] = {'n': 'tablet', 't': now, 'h': 'x', 's': state}
n, low, high, last = 4410, bytearray(), bytearray(), 0
for i in range(n):
    q = round(20000 * math.sin(i * .05) * math.exp(-i / 900))
    d = q - last & 65535
    last = q
    low.append(d & 255)
    high.append(d >> 8)
rest['s/stabletklap'] = struct.pack('<f', 1) + bytes(low) + bytes(high)
with zipfile.ZipFile(path, 'w', zipfile.ZIP_DEFLATED) as z:
    z.writestr('stampkast.json', json.dumps(index))
    for name, data in rest.items():
        z.writestr(name, data)
