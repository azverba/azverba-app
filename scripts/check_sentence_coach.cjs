const fs=require('fs'),path=require('path'),assert=require('assert'),Module=require('module');
const root=path.resolve(__dirname,'..'),ts=require(root+'/web/node_modules/typescript');
const file=root+'/web/lib/sentenceCoach.ts',m=new Module(file,module);m.filename=file;m.paths=Module._nodeModulePaths(path.dirname(file));
m._compile(ts.transpileModule(fs.readFileSync(file,'utf8'),{compilerOptions:{target:ts.ScriptTarget.ES2021,module:ts.ModuleKind.CommonJS,esModuleInterop:true}}).outputText,file);
const {sentenceCoach,freshCoach,parseCoach,coachStorageKey,choiceFits,updateCoach}=m.exports;
assert.deepStrictEqual(sentenceCoach,JSON.parse(fs.readFileSync(root+'/backend/app/content/sentence_coach07.json')));
let checked=0;
for(const mod of sentenceCoach.modules){
 assert.equal(mod.cases.length,2);assert(mod.goal_ar&&mod.title_ar);
 let state=freshCoach(mod);assert.deepStrictEqual(parseCoach(JSON.stringify(state),mod),state);
 for(let i=0;i<mod.cases.length;i++){
  const c=mod.cases[i];assert.equal(c.options.filter(x=>x.correct).length,1);
  assert.notEqual(c.review,c.model);assert(c.focus_ar&&c.explanation_ar&&c.record&&c.rewrite_prompt);
  for(const o of c.options)assert(o.text&&o.text_ar&&o.feedback&&o.feedback_ar);
  const right=c.options.find(x=>x.correct),wrong=c.options.find(x=>!x.correct);
  state={...state,index:i};state=updateCoach(state,{choice:wrong.id,first:wrong.id,checked:true});
  assert.equal(choiceFits(c,state.cases[i]),false);
  state=updateCoach(state,{choice:right.id,checked:true});assert.equal(choiceFits(c,state.cases[i]),true);assert.equal(state.cases[i].first,wrong.id);
  state=updateCoach(state,{rewrite:'My own different but ungraded wording.',compared:true});assert.deepStrictEqual(parseCoach(JSON.stringify(state),mod),state);
  const bad=JSON.parse(JSON.stringify(state));bad.cases[i].choice='not-a-real-option';assert.equal(parseCoach(JSON.stringify(bad),mod),null);
  checked++;
 }
 for(const change of [s=>s.version='old',s=>s.index=-1,s=>s.index=9,s=>s.index='0',s=>s.cases=[],s=>s.cases[0].rewrite='x'.repeat(1001),s=>s.cases[0].checked='yes']){
  const bad=freshCoach(mod);change(bad);assert.equal(parseCoach(JSON.stringify(bad),mod),null);
 }
 const empty=freshCoach(mod);empty.cases[0].compared=true;assert.equal(parseCoach(JSON.stringify(empty),mod).cases[0].compared,false);
}
assert.equal(coachStorageKey('','observations'),'');assert.notEqual(coachStorageKey('local-A','observations'),coachStorageKey('local-B','observations'));
assert.notEqual(coachStorageKey('local-A','observations'),coachStorageKey('local-A','requests'));
console.log(`${checked} controlled sentence cases and local-state/parity/isolation contracts passed. No free-writing correctness or proficiency claim.`);
