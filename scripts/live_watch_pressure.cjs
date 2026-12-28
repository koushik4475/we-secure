// Executable PRD examples only. No phone data or production code.
const assert = require('node:assert/strict');
const MiB = 1024 ** 2;
function classify(x) {
  if (!x.allowed || !x.complete || !x.sameIdentity || !x.unique ||
      !x.validWindow || !Number.isSafeInteger(x.bytes) || x.bytes < 0)
    return 'unknown';
  if (x.samples < 7 || x.bytes < 50 * MiB || x.bytes < 5 * x.median)
    return 'history';
  return 'review';
}
const base = {allowed:true, complete:true, sameIdentity:true, unique:true,
  validWindow:true, bytes:50*MiB, samples:7, median:10*MiB};
const cases = [[{},'review'], [{samples:6},'history'], [{median:10*MiB+1},'history'],
  [{bytes:50*MiB-1},'history'], [{median:0,bytes:0},'history'],
  [{bytes:-1},'unknown'], [{bytes:NaN},'unknown'], [{bytes:Infinity},'unknown'],
  [{bytes:1.5},'unknown'], [{bytes:Number.MAX_SAFE_INTEGER+1},'unknown']];
for (const key of ['allowed','complete','sameIdentity','unique','validWindow'])
  cases.push([{[key]:false},'unknown']);
let count=0;
for (const [patch,expected] of cases) for(let mask=0; mask<32; mask++) {
  const signals = Object.fromEntries(['cameraBusy','usbPresent','photosGranted',
    'serviceStarted','fileChanged'].map((k,i)=>[k,Boolean(mask & (1<<i))]));
  assert.equal(classify({...base,...patch,...signals}),expected);
  count++;
}
const start=performance.now();
let reviews=0;
for(let i=0;i<100000;i++) reviews+=Number(classify({...base,unique:i%2===0})==='review');
assert.equal(reviews,50000);
console.log({cases:count,iterations:100000,reviews,elapsedMs:Math.round(performance.now()-start)});
