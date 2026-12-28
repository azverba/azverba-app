const {chromium}=require(process.env.QE_PLAYWRIGHT_MODULE||'playwright');
const {spawn}=require('node:child_process');const fs=require('node:fs');
const root=require('node:path').resolve(__dirname,'..'),out=process.env.QE_VISUAL_OUT||require('node:path').join(root,'qa','output043'),base='http://127.0.0.1:3003';
const fixture=JSON.parse(fs.readFileSync(root+'/qa/fixtures042.json','utf8'));let checks=[],failures=[];
function check(value,name){checks.push({name,passed:!!value});if(!value)failures.push(name)}
async function main(){
 fs.mkdirSync(out,{recursive:true});
 const server=spawn(process.execPath,[root+'/web/node_modules/next/dist/bin/next','start','--hostname','127.0.0.1','--port','3003'],{cwd:root+'/web',stdio:['ignore',fs.openSync('/tmp/qe043-kpi-server.log','a'),'pipe']});let browser;
 try{
  for(let i=0;i<100;i++){try{if((await fetch(base+'/login')).ok)break}catch{}await new Promise(r=>setTimeout(r,100))}
  browser=await chromium.launch({executablePath:process.env.QE_CHROME_EXECUTABLE||undefined,headless:true,args:['--no-sandbox']});
  async function visit(name,changes={},failPath='',delay=0,width=390,dark=false){
   const payload=structuredClone(fixture.get);Object.assign(payload,changes);let calls=[];
   const ctx=await browser.newContext({viewport:{width,height:844},locale:'ar-EG',colorScheme:dark?'dark':'light',reducedMotion:'reduce'});
   await ctx.addInitScript(({dark})=>{localStorage.setItem('lang','ar');localStorage.setItem('theme',dark?'dark':'light');localStorage.setItem('qenglish.welcome.v1','1');localStorage.setItem('sb-visual-fixture-auth-token',JSON.stringify({access_token:'synthetic-not-a-live-token',refresh_token:'synthetic-not-a-live-refresh',token_type:'bearer',expires_at:Math.floor(Date.now()/1000)+7200,user:{id:'11111111-1111-4111-8111-111111111111',aud:'authenticated',role:'authenticated',email:'visual@example.invalid',app_metadata:{},user_metadata:{},created_at:'2026-11-22T00:00:00Z'}}))},{dark});
   await ctx.route('**/*',async route=>{const r=route.request(),u=new URL(r.url());if(u.origin===base)return route.continue();
    if(u.hostname!=='visual-fixture.invalid'){check(false,'Unexpected request blocked: '+u.hostname);return route.abort()}
    if(r.method()==='OPTIONS')return route.fulfill({status:204,headers:{'access-control-allow-origin':'*','access-control-allow-headers':'*','access-control-allow-methods':'*'}});
    calls.push(r.method()+' '+u.pathname);if(delay)await new Promise(r=>setTimeout(r,delay));
    const v=u.pathname===failPath?{status:503,body:{detail:'Synthetic unavailable endpoint'}}:r.method()==='PATCH'?{status:200,body:{status:'done'}}:payload[u.pathname];
    if(!v){check(false,'Unconfigured '+u.pathname);return route.abort()}
    return route.fulfill({status:v.status,body:JSON.stringify(v.body),contentType:'application/json',headers:{'access-control-allow-origin':'*'}});
   });
   const p=await ctx.newPage();p.on('pageerror',e=>check(false,'JS error '+String(e)));await p.goto(base+'/');await p.waitForSelector('#main-content');
   if(delay){await p.screenshot({path:out+'/'+name+'-pending.png'});check((await p.locator('.brief-stat strong').allTextContents()).every(x=>x.includes('—')),'Loading KPIs are unknown, not zero');}
   await p.waitForFunction(()=>document.querySelector('.work-lesson')||document.querySelector('[role=alert]'));if(delay)await p.waitForTimeout(delay+200);
   if(failPath)await p.locator('.home-error[role=alert]').waitFor();
   await p.screenshot({path:out+'/'+name+'.png',fullPage:true});check(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),name+' no overflow');
   return {ctx,p,calls};
  }
  let a=await visit('kpi-default');
  check((await a.p.locator('.brief-stat strong').allTextContents()).join('|')==='40|1|0 / 224','KPIs exactly match returned fixture values');
  check(await a.p.locator('.lesson-start').getAttribute('href')==='/lessons/'+fixture.get['/recommendations'].body.lessons[0].id,'Primary lesson uses actual returned recommendation ID');
  check(await a.p.locator('.activity-days>div').count()===7,'Weekly window contains exactly seven returned days');
  check(await a.p.locator('.activity-days .active').count()===1,'Only the recorded active day is marked');
  check(await a.p.locator('.home-week').innerText().then(t=>t.includes('Africa/Cairo')),'Weekly timezone comes from response');
  check((await a.p.locator('.priority-skill [role=meter]').evaluateAll(nodes=>nodes.map(n=>n.getAttribute('aria-valuenow')))).join('|')==='45.8|49.2','Skill meters use real scores on the same scale');
  check(await a.p.locator('.home-practice').innerText().then(t=>t.includes('غير متاحة')),'Null recall remains unavailable');
  check(a.calls.length===3&&a.calls.every(x=>x.startsWith('GET ')),'Initial homepage only makes three read requests, no AI');
  await a.p.locator('.home-plan summary').click();check(await a.p.locator('.activity-card').count()===5,'All plan actions retained');
  await a.p.locator('.activity-card').first().getByRole('button',{name:'تم',exact:true}).click();await a.p.waitForTimeout(150);check(a.calls.includes('PATCH /activities/'+fixture.get['/today'].body.activities[0].id),'Plan completion targets original activity ID');
  await a.p.locator('.home-history summary').first().click();check(await a.p.getByText('Supporting evidence',{exact:true}).count()===3,'All recommendation evidence retained');check(a.calls.filter(x=>x==='GET /analytics').length===2,'Expanded history reuses data, no duplicate analytics fetch');await a.ctx.close();
  const custom=structuredClone(fixture.get['/analytics']);custom.body.cards.due=7;custom.body.streak=4;custom.body.completed_lessons=13;custom.body.available_lessons=250;custom.body.recall_percent=81;
  const customRec=structuredClone(fixture.get['/recommendations']);customRec.body.lessons=[customRec.body.lessons[1]];
  a=await visit('kpi-changed',{'/analytics':custom,'/recommendations':customRec});check((await a.p.locator('.brief-stat strong').allTextContents()).join('|')==='7|4|13 / 250','Changed response changes all KPIs, no embedded concept values');check(await a.p.locator('.lesson-start').getAttribute('href')==='/lessons/'+customRec.body.lessons[0].id,'Changed recommendation changes destination');check(await a.p.locator('.work-copy h3').innerText()===customRec.body.lessons[0].title,'Changed recommendation displays its own title');await a.ctx.close();
  const empty=structuredClone(fixture.get['/analytics']);empty.body.weakest=[];empty.body.activity=[];empty.body.cards.due=0;empty.body.streak=0;empty.body.completed_lessons=0;
  a=await visit('kpi-empty',{'/analytics':empty,'/today':{status:404,body:{detail:'No plan'}},'/recommendations':{status:200,body:{has_assessment:false,lessons:[]}}});check(await a.p.locator('.brief-time strong').innerText().then(t=>t.includes('—')),'Missing plan does not invent daily minutes');check(await a.p.locator('.home-priorities a').getAttribute('href')==='/assessment','No assessment offers assessment action');check(await a.p.locator('.priority-skill').count()===0,'No assessment shows no invented skill scores');check(await a.p.locator('.lesson-start').getAttribute('href')==='/lessons','No recommendation offers library, no fabricated lesson');await a.ctx.close();
  a=await visit('kpi-partial-error',{},'/analytics');check(await a.p.locator('.home-error[role=alert]').count()===1,'Partial error has alert');check((await a.p.locator('.brief-stat strong').allTextContents()).every(x=>x.includes('—')),'Failed analytics stay unknown');check(await a.p.locator('.lesson-start').isVisible(),'Recommendation remains usable during analytics failure');await a.ctx.close();
  a=await visit('kpi-loading',{},'',700);await a.ctx.close();
  for(const width of [320,390,1440]){a=await visit('kpi-dark-'+width,{},'',0,width,true);await a.ctx.close();}
 }finally{if(browser)await browser.close();server.kill('SIGTERM');await new Promise(r=>server.once('exit',r))}
 fs.writeFileSync(out+'/kpi-results.json',JSON.stringify({checks,failures},null,2));console.log(JSON.stringify({checks:checks.length,failures},null,2));if(failures.length)process.exitCode=1;
}
main().catch(e=>{console.error(e);process.exitCode=1});
