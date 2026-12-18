// One-time conversion. The prepared model is included for offline builds.
import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
function read(name, hash) {
  const file = readFileSync(join(process.argv[2], name));
  if (createHash('sha256').update(file).digest('hex') !== hash.toLowerCase())
    throw Error('Wrong revision: ' + name);
  return file;
}
const weights = read(
  'potion-model.safetensors',
  'F65D0F325FAADC1E121C319E2FAA41170D3FA07D8C89ABD48CA5358D9A223DE2',
);
const vocab = read(
  'potion-vocab.txt',
  '1394523A67DDD404A825428018C0582A6998BCFA044ECBCBF1F4D71ADB94C61C',
);
const n = vocab.toString().trim().split('\n').length;
const values = new Float32Array(
  weights.buffer,
  weights.byteOffset + 8 + weights.readUInt32LE(0),
  n * 256,
);
const header = Buffer.alloc(8 + Math.ceil(vocab.length / 4) * 4);
header.writeUInt32LE(n, 0);
header.writeUInt32LE(vocab.length, 4);
vocab.copy(header, 8);
const scales = new Float32Array(n),
  data = new Int8Array(values.length);
for (let i = 0; i < n; i++) {
  const row = values.subarray(i * 256, i * 256 + 256);
  scales[i] = Math.max(...row.map(Math.abs)) / 127 || 1;
  row.forEach((x, j) => (data[i * 256 + j] = Math.round(x / scales[i])));
}
writeFileSync(
  'catalog/vectors.bin',
  Buffer.concat([header, Buffer.from(scales.buffer), Buffer.from(data.buffer)]),
);
