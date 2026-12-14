const assert = require('node:assert/strict');
const {streak} = require('../app/src/main/assets/engine.js');
const {monthly} = require('../app/src/main/assets/habit-metrics.js');
const h={id:'a',start:'2026-09-01',days:'0,1,2,3,4,5,6',target:1};
const logs=[{habit:'a',date:'2026-09-01',value:0},{habit:'a',date:'2026-09-01',value:1}];
assert.equal(streak(h,logs,'2026-09-01'),1);
assert.equal(monthly([h],logs,'2026-09','2026-09-01').total.hit,1);
assert.equal(streak(h,[...logs,{habit:'b',date:'2026-09-01',value:0}],'2026-09-01'),1);
assert.equal(streak(h,logs,'2026-09-02'),1); // Today is still in progress.
assert.equal(streak(h,logs,'2026-09-03'),0); // Yesterday has closed without a log.
const negative={...h,negative:true,target:0};
assert.equal(streak(negative,[{habit:'a',date:'2026-09-01',value:2},{habit:'a',date:'2026-09-01',value:0}],'2026-09-01'),1);
console.log('6 habit consistency assertions passed.');
