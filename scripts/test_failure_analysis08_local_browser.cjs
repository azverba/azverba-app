const fs=require('fs'),assert=require('assert'),crypto=require('crypto'),{spawn}=require('child_process');
const {chromium}=require('/usr/share/code/resources/app/node_modules/playwright-core');
const root=process.env.QE08_ROOT||require('path').resolve(__dirname,'..');
const authUrl=(fs.readFileSync(root+'/web/.env.local','utf8').match(/^NEXT_PUBLIC_SUPABASE_URL=(.+)$/m)||[])[1];assert(authUrl);const authStorageKey='sb-'+new URL(authUrl).hostname.split('.')[0]+'-auth-token';
const pack=JSON.parse(fs.readFileSync(root+'/web/lib/failure_analysis08.json'));
const uid='00000000-0000-4000-8000-000000000081',other='00000000-0000-4000-8000-000000000082',exp=Math.floor(Date.now()/1000)+3600;
const b64=v=>Buffer.from(JSON.stringify(v)).toString('base64url');
const tokenFor=id=>{const s=b64({alg:'HS256',typ:'JWT'})+'.'+b64({sub:id,aud:'authenticated',role:'authenticated',exp});return s+'.'+crypto.createHmac('sha256','isolated-test-key-not-used-by-a-service').update(s).digest('base64url')};
const log=fs.openSync('/tmp/qe08-web-test-server.log','w'),server=spawn(process.execPath,[root+'/web/node_modules/next/dist/bin/next','start','--port','3088','--hostname','127.0.0.1'],{cwd:root+'/web',stdio:['ignore',log,log]});
async function wait(){for(let i=0;i<120;i++){try{if((await fetch('http://127.0.0.1:3088/login')).status===200)return}catch{}await new Promise(r=>setTimeout(r,100))}throw Error('Local server not ready')}
(async()=>{let browser;const results=[],errors=[],outgoing=[];try{
 await wait();browser=await chromium.launch({executablePath:'/usr/bin/google-chrome-stable',headless:true,args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},reducedMotion:'reduce'});
 await context.addInitScript(({uid,token,exp,authStorageKey})=>{
  if(!localStorage.getItem('fa-init')){localStorage.setItem('fa-init','1');localStorage.setItem('lang','en');localStorage.setItem('theme','light');localStorage.setItem('qenglish.welcome.v1','1');localStorage.setItem(authStorageKey,JSON.stringify({access_token:token,refresh_token:'isolated-local-only',expires_at:exp,expires_in:3600,token_type:'bearer',user:{id:uid,email:'isolated-local@example.invalid',aud:'authenticated',role:'authenticated',app_metadata:{provider:'email'},user_metadata:{},created_at:'2026-01-01T00:00:00Z'}}))}
  window.__spoken=[];Object.defineProperty(window,'speechSynthesis',{configurable:true,value:{getVoices:()=>[{lang:'en-US',name:'Synthetic test voice',localService:true}],addEventListener(){},removeEventListener(){},cancel(){},speak(u){window.__spoken.push(u.text);queueMicrotask(()=>{u.onstart?.();u.onend?.()})}}});
  Object.defineProperty(window,'SpeechSynthesisUtterance',{configurable:true,value:function(text){this.text=text}});
 },{uid,token:tokenFor(uid),exp,authStorageKey});
 await context.route('**/*',async r=>{const url=r.request().url();if(url.startsWith('http://127.0.0.1:3088/')||url.startsWith('data:'))return r.continue();outgoing.push(url);if(url.startsWith(authUrl+'/'))return r.fulfill({status:200,contentType:'application/json',body:JSON.stringify({id:uid})});return r.abort()});
 const page=await context.newPage();page.on('pageerror',e=>errors.push(String(e)));const url='http://127.0.0.1:3088/practice/failure-analysis';const key=id=>`failure08:${id}:${pack.version}`;
 await page.goto(url);await page.locator('#failure-draft').waitFor();
 const button=name=>page.getByRole('button',{name,exact:true});
 assert.equal(await button('Compare the writing model after your first snapshot').isDisabled(),true);
 assert.equal(await button('2. FA-D28').isDisabled(),true);
 await button('🔊 Listen to the update').click();await page.waitForFunction(()=>window.__spoken.length>0);await page.waitForFunction(k=>JSON.parse(localStorage.getItem(k)).cases[0].audioRequested,key(uid));
 assert.equal(outgoing.filter(x=>/speech|synthesize|tts/i.test(x)).length,0);
 await page.evaluate(()=>{window.speechSynthesis.speak=u=>queueMicrotask(()=>u.onerror?.())});await button('🔊 Listen to the update').click();await page.getByText('Voice unavailable. Read the transcript.',{exact:true}).waitFor();
 await page.evaluate(()=>{window.speechSynthesis.getVoices=()=>[]});await button('🔊 Listen to the update').click();await page.getByText('Voice unavailable. Read the transcript.',{exact:true}).waitFor();
 await button('Open transcript / accessible text path').click();await page.locator('.practice-model').filter({hasText:pack.worked_case.audio[0].text}).waitFor();
 // Keep the first wrong answer even after correcting it with feedback.
 for(const q of pack.worked_case.questions){const choice=q.id==='count'?'0':q.correct_option;await page.locator(`input[name="FA-R17:${q.id}"][value="${choice}"]`).check()}
 await button('Check these supplied choices').click();await page.locator('input[name="FA-R17:count"][value="1"]').check();await button('Check these supplied choices').click();
 await page.locator('#failure-draft').fill(pack.worked_case.model);await button('Keep the first local snapshot').click();
 let stored=await page.evaluate(k=>JSON.parse(localStorage.getItem(k)),key(uid));assert.equal(stored.cases[0].snapshots.length,1);assert.equal(stored.cases[0].firstChoices.count,'0');assert.equal(stored.cases[0].snapshots[0].help.model,false);
 await button('Compare the writing model after your first snapshot').click();await page.getByRole('heading',{name:'One possible response, not a writing grade',exact:true}).waitFor();
 await page.locator('#failure-reflection').fill('I kept the different units and the limited retest scope.');assert.equal(await button('Keep a revised local snapshot').isDisabled(),true);
 await page.locator('#failure-draft').fill(pack.worked_case.model.replace('initially checked','first examined'));await button('Keep a revised local snapshot').click();
 stored=await page.evaluate(k=>JSON.parse(localStorage.getItem(k)),key(uid));assert.equal(stored.cases[0].snapshots.length,2);assert.equal(stored.cases[0].snapshots[0].text,pack.worked_case.model);assert.equal(stored.cases[0].snapshots[0].help.model,false);assert.equal(stored.cases[0].snapshots[1].help.model,true);assert.equal(stored.cases[0].firstChoices.count,'0');
 await button('Apply it to a different record').click();assert.equal(await page.locator('#failure-draft').inputValue(),'');assert.equal(await button('Compare the writing model after your first snapshot').count(),0);
 for(const q of pack.transfer_case.questions)await page.locator(`input[name="FA-D28:${q.id}"][value="${q.correct_option}"]`).check();
 const transferDraft='Lina initially checked 40 display modules from lot D28. All displayed an image in the stationary check. Five later image-loss events concerned three different modules. One module lost its image three times and the other two lost it once each. Only one affected module was checked again under vibration, and the image loss recurred. The other two have not been retested. A connector issue remains a hypothesis, not a verified mechanism. No release decision is recorded. Please identify the review owner and propose a time for the next update.';
 await page.locator('#failure-draft').fill(transferDraft);await button('Keep the first local snapshot').click();await button('Review the facts after your first snapshot').click();await page.locator('#failure-draft').fill(transferDraft.replace('initially checked','first examined'));await page.locator('#failure-reflection').fill('I preserved the event count and retest limits.');await button('Keep a revised local snapshot').click();await button('Open the later-session record').click();await page.getByRole('heading',{name:'A later revisit, not an automatic independence result'}).waitFor();await page.getByText(/Fewer than 48 hours/).waitFor();
 results.push('Distinct reading/audio sources, device-only playback requests, first-choice retention, first/revised snapshot immutability, model and transfer gates, different-case drafts and early-retry caveat passed. Voice output was simulated, not an audible or handset test.');
 await button('1. FA-R17').click();await context.setOffline(true);await page.locator('#failure-draft').fill(pack.worked_case.model+' Offline.');await context.setOffline(false);await page.reload();await page.locator('#failure-draft').waitFor();assert.equal(await page.locator('#failure-draft').inputValue(),pack.worked_case.model+' Offline.');
 const oldA=await page.evaluate(k=>localStorage.getItem(k),key(uid));
 async function switchOwner(id){await page.evaluate(({id,token,storageKey})=>{const k=storageKey,s=JSON.parse(localStorage.getItem(k));s.user.id=id;s.access_token=token;localStorage.setItem(k,JSON.stringify(s))},{id,token:tokenFor(id),storageKey:authStorageKey});await page.reload();await page.locator('#failure-draft').waitFor()}
 await switchOwner(other);assert.equal(await page.locator('#failure-draft').inputValue(),'');await page.locator('#failure-draft').fill('Account B isolated draft.');await switchOwner(uid);assert.equal(await page.locator('#failure-draft').inputValue(),pack.worked_case.model+' Offline.');assert.equal(await page.evaluate(k=>localStorage.getItem(k),key(uid)),oldA);
 await button('Clear this case only').click();await button('Cancel').click();assert.equal(await page.locator('#failure-draft').inputValue(),pack.worked_case.model+' Offline.');
 await page.evaluate(k=>localStorage.setItem(k,'invalid preserved original'),key(uid));await page.reload();await page.locator('#failure-draft').waitFor();await page.locator('#failure-draft').fill('Temporary text must not overwrite the unreadable saved copy.');assert.equal(await page.evaluate(k=>localStorage.getItem(k),key(uid)),'invalid preserved original');await button('Start a new local copy').click();await button('Cancel').click();assert.equal(await page.evaluate(k=>localStorage.getItem(k),key(uid)),'invalid preserved original');
 await button('Start a new local copy').click();await button('Confirm reset').click();assert.equal(await page.locator('#failure-draft').inputValue(),'');
 results.push('Account-isolated drafts, offline edit/reload, reset cancel, corrupt-state preservation and explicit replacement passed with synthetic owners only.');
 for(const lang of ['en','ar'])for(const width of [320,390,1280]){
  await page.setViewportSize({width,height:900});await page.evaluate(l=>localStorage.setItem('lang',l),lang);await page.reload();await page.locator('#failure-draft').waitFor();await page.getByRole('heading',{name:lang==='ar'?pack.title_ar:pack.title,exact:true}).waitFor();await page.evaluate(()=>document.fonts.ready);assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,lang+' '+width+' overflow');
  await page.evaluate(()=>scrollTo(0,0));await page.screenshot({path:`/downloads/qe08-web-top-${lang}-${width}.png`});
  await button(lang==='ar'?'افتح النص / مسار بديل للصوت':'Open transcript / accessible text path').click();await page.locator('.speak').scrollIntoViewIfNeeded();await page.screenshot({path:`/downloads/qe08-web-listening-${lang}-${width}.png`});
  await page.locator('#failure-draft').scrollIntoViewIfNeeded();await page.screenshot({path:`/downloads/qe08-web-writing-${lang}-${width}.png`});
  await page.screenshot({path:`/downloads/qe08-web-full-${lang}-${width}.png`,fullPage:true});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
 }
 assert.deepEqual(errors,[]);assert.equal(outgoing.filter(x=>!x.startsWith(authUrl+'/')).length,0);results.push('Six EN/AR320/390/1280 layouts have no horizontal overflow or browser errors. No real account/API/provider was requested.');
 fs.writeFileSync('/downloads/qe08-web-local-results.json',JSON.stringify({passed:results,errors,outgoing,scope:'Local compiled client and isolated synthetic auth only. Playback mocked, not audible acceptance.'},null,2));console.log(results.join('\n'));
 }finally{if(browser)await browser.close();server.kill('SIGTERM');await new Promise(r=>server.once('exit',r));fs.closeSync(log)}})().catch(e=>{console.error(e);process.exitCode=1});
