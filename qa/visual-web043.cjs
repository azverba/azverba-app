// Local-only visual and interaction harness. Every non-local request is intercepted.
const {chromium}=require(process.env.QE_PLAYWRIGHT_MODULE||'playwright');
const {spawn}=require('node:child_process');const fs=require('node:fs');const path=require('node:path');
const root=require('node:path').resolve(__dirname,'..'),fixtures=JSON.parse(fs.readFileSync(root+'/qa/fixtures042.json','utf8'));
const out=process.env.QE_VISUAL_OUT||require('node:path').join(root,'qa','output043');fs.mkdirSync(out,{recursive:true});
const base='http://127.0.0.1:3002';let failures=[],checks=[],screens=[],errors=[];
function assert(ok,name){checks.push({name,passed:!!ok});if(!ok)failures.push(name)}
async function main(){
 const server=spawn(process.execPath,[root+'/web/node_modules/next/dist/bin/next','start','--hostname','127.0.0.1','--port','3002'],{cwd:root+'/web',stdio:['ignore',fs.openSync('/tmp/qe042-local-web-server.log','a'),'pipe']});
 let browser;
 try{
  for(let i=0;i<80;i++){try{const r=await fetch(base+'/login');if(r.ok)break}catch{}await new Promise(r=>setTimeout(r,200))}
  browser=await chromium.launch({executablePath:process.env.QE_CHROME_EXECUTABLE||undefined,headless:true,args:['--no-sandbox']});
  async function context({lang='en',width=390,height=844,loggedIn=true,seen=true,dark=false,empty=false,fail=false,delay=0}={}){
   const ctx=await browser.newContext({viewport:{width,height},deviceScaleFactor:1,locale:lang==='ar'?'ar-EG':'en-GB',colorScheme:dark?'dark':'light',reducedMotion:'reduce'});
   await ctx.addInitScript(({lang,loggedIn,seen,dark})=>{
    localStorage.setItem('lang',lang);localStorage.setItem('theme',dark?'dark':'light');if(seen)localStorage.setItem('qenglish.welcome.v1','1');
    if(loggedIn)localStorage.setItem('sb-visual-fixture-auth-token',JSON.stringify({access_token:'synthetic-not-a-live-token',refresh_token:'synthetic-not-a-live-refresh',token_type:'bearer',expires_at:Math.floor(Date.now()/1000)+7200,user:{id:'11111111-1111-4111-8111-111111111111',aud:'authenticated',role:'authenticated',email:'visual@example.invalid',app_metadata:{},user_metadata:{},created_at:'2026-11-22T00:00:00Z'}}));
   },{lang,loggedIn,seen,dark});
   const calls=[];ctx.visualCalls=calls;
   await ctx.route('**/*',async route=>{
    const req=route.request(),url=new URL(req.url());if(url.origin===base){await route.continue();return}
    if(url.hostname==='visual-fixture.invalid'){
      if(req.method()==='OPTIONS'){await route.fulfill({status:204,headers:{'access-control-allow-origin':'*','access-control-allow-headers':'*','access-control-allow-methods':'*'}});return}
      calls.push(req.method()+' '+url.pathname);
      if(delay)await new Promise(r=>setTimeout(r,delay));
      let value=fail?{status:503,body:{detail:'Connection unavailable. Retry when you are online.'}}:(req.method()==='GET'?(empty&&fixtures.empty[url.pathname]?fixtures.empty:fixtures.get):fixtures.post)[url.pathname];
      if(!value&&url.pathname.startsWith('/lessons/')&&url.pathname.endsWith('/answer'))value={status:200,body:{correct:true,explanation_en:'Synthetic feedback for visual QA.',explanation_ar:'تعليق تجريبي لاختبار التصميم.'}};
      if(!value){errors.push('Unconfigured fixture '+req.method()+' '+url.pathname);value={status:503,body:{detail:'Synthetic visual route not configured'}}}
      await route.fulfill({status:value.status,contentType:'application/json',headers:{'access-control-allow-origin':'*'},body:JSON.stringify(value.body)});return;
    }
    errors.push('Blocked non-local request '+url.origin+url.pathname);await route.abort();
   });return ctx;
  }
  async function shot(page,name){await page.screenshot({path:path.join(out,name+'.png'),animations:'disabled'});screens.push(name);const overflow=await page.evaluate(()=>({width:innerWidth,scroll:document.documentElement.scrollWidth}));assert(overflow.scroll<=overflow.width+1,name+' has no horizontal page overflow')}
  for(const lang of ['en','ar']){
   const ctx=await context({lang});const page=await ctx.newPage();page.on('pageerror',e=>errors.push(String(e)));
   const routes=[['today','/'],['lessons','/lessons'],['lesson','/lessons/'+fixtures.lesson_id],['vocabulary','/vocabulary'],['writing','/writing'],['conversation','/conversation'],['speaking','/speaking'],['assessment','/assessment'],['report','/report'],['settings','/settings']];
   for(const [name,url]of routes){await page.goto(base+url);await page.waitForSelector('#main-content',{timeout:10000});await page.waitForTimeout(220);await shot(page,`web-${name}-${lang}`);
    if(['today','lesson','vocabulary','writing','conversation','report','settings'].includes(name)){await page.evaluate(()=>scrollTo(0,document.documentElement.scrollHeight));await page.waitForTimeout(50);await shot(page,`web-${name}-${lang}-bottom`);await page.evaluate(()=>scrollTo(0,0))}
    if(name==='assessment'){await page.getByRole('button',{name:lang==='ar'?'ابدأ التقييم':'Start diagnostic'}).click();await page.waitForTimeout(120);await shot(page,`web-assessment-question-${lang}`);assert(await page.evaluate(()=>scrollY)===0,'Question transition returns to top '+lang);await page.locator('.opt').first().click();assert(await page.getByRole('button',{name:lang==='ar'?'إرسال الإجابة':'Submit answer'}).isEnabled(),'Assessment choice enables submit '+lang);await shot(page,`web-assessment-choice-${lang}`)}
    if(name==='vocabulary'){await page.getByRole('button',{name:lang==='ar'?'اكشف المعنى':'Reveal meaning'}).click();await shot(page,`web-vocabulary-reveal-${lang}`);const before=ctx.visualCalls.filter(x=>x.startsWith('POST')).length;await page.getByRole('button',{name:lang==='ar'?'مثال خيالي':'Use fictional example',exact:true}).click();await page.getByRole('button',{name:lang==='ar'?'استخرج على الجهاز':'Find language locally',exact:true}).click();await page.locator('.report-choice').first().scrollIntoViewIfNeeded();await shot(page,`web-local-report-${lang}`);assert(ctx.visualCalls.filter(x=>x.startsWith('POST')).length===before,'Local report extraction makes no upload '+lang)}
    if(name==='conversation'){await page.getByText(lang==='ar'?'تدريب بدون AI: إرشادات ونموذج':'No-AI practice: guidance and model',{exact:true}).first().click();await page.getByRole('heading',{name:'Model dialogue',exact:true}).first().scrollIntoViewIfNeeded();await shot(page,`web-conversation-guidance-${lang}`);await page.locator('.session-item').first().click();await page.waitForTimeout(100);await page.getByRole('heading',{name:lang==='ar'?'ملاحظات على ردك':'Feedback on your reply',exact:false}).first().count().then(async n=>{if(n)await page.getByRole('heading',{name:lang==='ar'?'ملاحظات على ردك':'Feedback on your reply',exact:false}).first().scrollIntoViewIfNeeded()});await shot(page,`web-conversation-saved-${lang}`)}
    if(name==='writing'){await page.locator('textarea').first().fill(fixtures.post['/writing/evaluate'].body.submission.original_text);await page.getByRole('button',{name:lang==='ar'?'قيّم':'Evaluate',exact:true}).click();await page.getByRole('heading',{name:'Scores',exact:true}).scrollIntoViewIfNeeded();await shot(page,`web-writing-scores-${lang}`);await page.getByRole('heading',{name:'Corrected',exact:true}).scrollIntoViewIfNeeded();await shot(page,`web-writing-feedback-${lang}`)}
    if(name==='settings'){await page.getByRole('button',{name:lang==='ar'?'شوف المقدمة تاني':'Replay welcome tour'}).click();await page.waitForSelector('dialog[open]');await shot(page,`web-settings-tour-${lang}`);await page.keyboard.press('Escape');assert(await page.locator('dialog[open]').count()===0,'Replay tour closes with Escape '+lang)}
   }
   await page.getByRole('button',{name:lang==='ar'?'أقسام التدريب':'Practice sections'}).click();await shot(page,`web-practice-menu-${lang}`);assert(await page.locator('dialog[open] a').count()===3,'Practice menu exposes all three tools '+lang);await page.keyboard.press('Escape');
   await page.getByRole('button',{name:lang==='ar'?'كل الأقسام':'Open all sections'}).click();await shot(page,`web-all-menu-${lang}`);assert(await page.locator('dialog[open] a').count()===9,'All nine existing routes remain reachable '+lang);await page.keyboard.press('Escape');
   await ctx.close();
   const login=await context({lang,loggedIn:false,seen:false});const lp=await login.newPage();lp.on('pageerror',e=>errors.push(String(e)));await lp.goto(base+'/login');await lp.waitForSelector('dialog[open]');
   for(let i=0;i<3;i++){await shot(lp,`web-welcome${i}-${lang}`);await lp.getByRole('button',{name:lang==='ar'?(i===2?'يلا نبدأ':'التالي'):(i===2?'Get started':'Continue'),exact:true}).click()}
   assert(await lp.evaluate(()=>localStorage.getItem('qenglish.welcome.v1'))==='1','Tour completion persists on device '+lang);await shot(lp,`web-login-${lang}`);await lp.reload();await lp.waitForTimeout(150);assert(await lp.locator('dialog[open]').count()===0,'Completed tour does not reopen '+lang);await lp.getByRole('button',{name:lang==='ar'?'تسجيل الدخول':'Sign in',exact:true}).click();await shot(lp,`web-login-validation-${lang}`);await login.close();
  }
  for(const size of [320,1440]){const ctx=await context({lang:'ar',width:size,height:size===320?740:1000});const p=await ctx.newPage();for(const [name,url]of [['today','/'],['lessons','/lessons'],['report','/report'],['settings','/settings']]){await p.goto(base+url);await p.waitForSelector('#main-content');await p.waitForTimeout(150);await shot(p,`web-${name}-ar-${size}`)}await ctx.close()}
  const dark=await context({lang:'ar',dark:true});const dp=await dark.newPage();for(const [name,url]of [['today','/'],['report','/report'],['settings','/settings']]){await dp.goto(base+url);await dp.waitForSelector('#main-content');await dp.waitForTimeout(150);await shot(dp,`web-${name}-ar-dark`)}await dark.close();
  const empty=await context({lang:'ar',empty:true});const ep=await empty.newPage();await ep.goto(base+'/report');await ep.waitForSelector('#main-content');await ep.waitForTimeout(150);await shot(ep,'web-report-ar-empty');await empty.close();
  const narrow=await context({lang:'ar',width:320,height:740,loggedIn:false,seen:false});const np=await narrow.newPage();await np.goto(base+'/login');await np.waitForSelector('dialog[open]');for(let i=0;i<3;i++){await shot(np,`web-welcome${i}-ar-320`);await np.getByRole('button',{name:i===2?'يلا نبدأ':'التالي',exact:true}).click()}await narrow.close();
  const skip=await context({loggedIn:false,seen:false});const sp=await skip.newPage();await sp.goto(base+'/login');await sp.getByRole('button',{name:'Skip tour',exact:true}).click();assert(await sp.evaluate(()=>localStorage.getItem('qenglish.welcome.v1'))==='1','Skip persists the device flag');await sp.reload();await sp.waitForTimeout(100);assert(await sp.locator('dialog[open]').count()===0,'Skipped tour does not reopen');await skip.close();
  const waiting=await context({lang:'ar',delay:700});const wp=await waiting.newPage();await wp.goto(base+'/');await wp.waitForSelector('#main-content');await shot(wp,'web-today-ar-loading');await wp.waitForTimeout(1000);await waiting.close();
  const failed=await context({lang:'ar',fail:true});const fp=await failed.newPage();await fp.goto(base+'/');await fp.waitForSelector('#main-content');await fp.waitForTimeout(100);await shot(fp,'web-today-ar-error');assert(await fp.locator('[role=alert]').count()>0,'Network failure shows an alert');await failed.close();
  assert(errors.length===0,'No uncaught JavaScript errors or non-local network requests');
 }finally{if(browser)await browser.close();server.kill('SIGTERM');await new Promise(r=>server.once('exit',r))}
 fs.writeFileSync(path.join(out,'web-visual-results.json'),JSON.stringify({screens:screens.length,checks,failures,errors},null,2));console.log(JSON.stringify({screens:screens.length,checks:checks.length,failures,errors},null,2));if(failures.length||errors.length)process.exitCode=1;
}
main().catch(e=>{console.error(e);process.exitCode=1});
