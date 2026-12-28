const assert=require('assert'),fs=require('fs'),vm=require('vm'),path=require('path');
const root=path.resolve(__dirname,'..'),ts=require(root+'/web/node_modules/typescript');
const js=ts.transpileModule(fs.readFileSync(root+'/web/lib/speech.ts','utf8'),{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2020}}).outputText;
let apiCalls=0,localCalls=0,failServer=false,failLocal=false,installed=true;
const sources=[];
const speech={getVoices:()=>installed?[{lang:'en-US',name:'Isolated local voice',localService:true}]:[],cancel(){},speak(u){localCalls++;queueMicrotask(()=>{u.onstart?.();failLocal?u.onerror?.():u.onend?.()})}};
class Audio {pause(){} play(){queueMicrotask(()=>this.onended?.());return Promise.resolve()}}
const ctx={exports:{},require:()=>({apiSpeech:async()=>{apiCalls++;if(failServer)throw Error('isolated server failure');return new Blob(['test']);}}),window:{speechSynthesis:speech},SpeechSynthesisUtterance:function(text){this.text=text},AbortController,Audio,Blob,URL:{createObjectURL:()=> 'blob:isolated-test',revokeObjectURL(){}},setTimeout,clearTimeout,queueMicrotask};
vm.runInNewContext(js,ctx);const speak=ctx.exports.speak;
(async()=>{
 await speak([{text:'Original default path.'}],{onSource:s=>sources.push(s)});assert.equal(apiCalls,1);assert.equal(localCalls,0);assert.equal(sources.at(-1),'Server voice');
 await speak([{text:'Device-only unit.'}],{deviceOnly:true});assert.equal(apiCalls,1);assert.equal(localCalls,1);
 installed=false;await assert.rejects(()=>speak([{text:'No installed voice.'}],{deviceOnly:true}));assert.equal(apiCalls,1);assert.equal(localCalls,1);
 installed=true;failLocal=true;await assert.rejects(()=>speak([{text:'Failed local voice.'}],{deviceOnly:true}));assert.equal(apiCalls,1);assert.equal(localCalls,2);
 failLocal=false;failServer=true;await speak([{text:'Existing fallback.'}],{onSource:s=>sources.push(s)});assert.equal(apiCalls,2);assert.equal(localCalls,3);assert.equal(sources.at(-1),'Device voice (server unavailable)');
 console.log(JSON.stringify({passed:5,scope:'Isolated shared-web-playback branches: existing server-first, opt-in local-only, missing voice rejection, failed voice rejection and original fallback. Mock audio only; no network or audible acceptance.'}));
})().catch(e=>{console.error(e);process.exitCode=1});
