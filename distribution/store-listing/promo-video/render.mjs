import {chromium} from '/Users/shubhamy/.npm/_npx/9b9809298fe40d2c/node_modules/playwright-core/index.mjs';
import fs from 'fs';
const dir=process.argv[2];
const b=await chromium.launch({executablePath:'/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',args:['--allow-file-access-from-files','--autoplay-policy=no-user-gesture-required']});
const p=await b.newPage({viewport:{width:1920,height:1080}});await p.goto('file://'+dir+'/promo.html');
const r=await p.evaluate(()=>window.start());const ext=r.mime.includes('mp4')?'mp4':'webm';
fs.writeFileSync(dir+'/promo.'+ext,Buffer.from(r.b64,'base64'));console.log(r.mime,r.total,ext);await b.close();
