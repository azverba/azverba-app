const fs=require('fs'),path=require('path'),assert=require('assert'),Module=require('module');
const root=path.resolve(__dirname,'..'),ts=require(root+'/web/node_modules/typescript');
const filename=root+'/web/lib/practice.ts',m=new Module(filename,module);m.filename=filename;m.paths=Module._nodeModulePaths(path.dirname(filename));
m._compile(ts.transpileModule(fs.readFileSync(filename,'utf8'),{compilerOptions:{target:ts.ScriptTarget.ES2021,module:ts.ModuleKind.CommonJS,esModuleInterop:true}}).outputText,filename);
const {practiceCatalog,checkPractice}=m.exports;
assert.equal(practiceCatalog.units.length,18);
const cases=JSON.parse(fs.readFileSync(root+'/backend/app/content/practice06_cases.json'));
for(const c of cases){const got=checkPractice(practiceCatalog.units.find(u=>u.id===c.unit_id),c.text,c.answers);assert.deepEqual(got,c.expected,c.unit_id);}
console.log(cases.length+' browser/backend specified-feature cases match. Not grammar or meaning validation.');
