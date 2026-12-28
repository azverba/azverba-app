"""Build a learner-free native reading snapshot from a LOCAL test DB only.
Run after migrations and content seeding with APP_ENV=test and a local *_test DB.
No production database, answer keys, learner progress or downloaded external media.
"""
import os,sys,json,uuid
from pathlib import Path
from urllib.parse import urlsplit
from datetime import datetime,timezone
ROOT=Path(__file__).resolve().parents[1]
url=os.environ.get('DATABASE_URL','')
p=urlsplit(url)
if os.environ.get('APP_ENV')!='test' or p.hostname not in {'localhost','127.0.0.1'} or not p.path.endswith('_test'):
    raise SystemExit('Offline export is restricted to an explicitly configured local test database.')
sys.path.insert(0,str(ROOT/'backend'))
import psycopg
from fastapi.testclient import TestClient
from app.main import app
from app.core.auth import current_user
uid=str(uuid.uuid4())
with psycopg.connect(url,autocommit=True) as c:
    c.execute('insert into auth.users(id,email) values(%s,%s)',(uid,'offline-export-'+uid+'@example.invalid'))
previous=dict(app.dependency_overrides)
app.dependency_overrides[current_user]=lambda:uid
try:
    with TestClient(app) as client:
        catalog=client.get('/lessons').json();paths=client.get('/learning-paths').json()
        if not isinstance(catalog,list) or len(catalog)!=224:raise ValueError('Expected the current 224 original catalogue entries before export.')
        lessons={}
        for row in catalog:
            row.update(completed=None,recommended=False,progress_unavailable=True,reason='Packaged reading content. Current learner progress is unavailable offline.')
            response=client.get('/lessons/'+row['id']);response.raise_for_status();lesson=response.json()
            lesson.update(completed=None,passed_exercise_ids=[],progress_unavailable=True)
            for key in ('created_at','updated_at'):lesson.pop(key,None)
            lessons[row['id']]=lesson
        paths['progress_unavailable']=True
        for path in paths['paths']:
            path.update(completed_modules=None,progress_unavailable=True)
            for module in path['modules']:
                module.update(completed=None,completed_lessons=None,progress_unavailable=True)
                for lesson in module['lessons']:lesson.update(completed=None,progress_unavailable=True)
        snapshot=dict(version='0.5.0',generated_at=datetime.now(timezone.utc).isoformat(),
            note='Original packaged reading content, not current learner progress. External linked resources and cloud grading/completion/reviews require internet.',
            count=len(lessons),catalog=catalog,paths=paths,lessons=lessons)
        encoded=json.dumps(snapshot,ensure_ascii=False,separators=(',',':'))
        for private in ('"user_id"','"owner_id"','"answer_key"','"access_token"','"refresh_token"'):
            if private in encoded:raise ValueError('Private or grading data is not allowed in the offline reading snapshot: '+private)
        target=ROOT/'backend/app/content/offline_course05.json';target.write_text(encoded+'\n')
        print(f'Exported {len(lessons)} learner-free reading entries, {len(encoded.encode())} bytes.')
finally:
    app.dependency_overrides.clear();app.dependency_overrides.update(previous)
    with psycopg.connect(url,autocommit=True) as c:c.execute('delete from auth.users where id=%s',(uid,))
