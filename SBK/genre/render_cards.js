const {chromium}=require('playwright');
const G='/home/user/vivek-path/SBK/genre/', A='/home/user/vivek-path/SBK/assets/';
const jobs=[
 ['file://'+G+'reel.html?mode=solo', A+'genre_map.jpg'],
 ['file://'+G+'reel.html?mode=reel', A+'card_genre.jpg'],
 ['file://'+G+'card.html?'+new URLSearchParams({img:'file://'+A+'ray.jpg',w:1000,top:330,ct:1050,t:'Satyajit Ray',s:'সত্যজিৎ রায়'}), A+'card_ray.jpg'],
 ['file://'+G+'card.html?'+new URLSearchParams({img:'file://'+A+'poster.jpg',w:620,top:290,ct:2000}), A+'card_poster.jpg'],
];
(async()=>{const b=await chromium.launch();const p=await b.newPage({viewport:{width:1080,height:1920}});
p.on('pageerror',e=>console.log('ERR',e.message));
for(const [u,o] of jobs){await p.goto(u);await p.waitForLoadState('networkidle');await p.waitForTimeout(800);
await p.screenshot({path:o,type:'jpeg',quality:92});console.log(o);}
await b.close();})();
