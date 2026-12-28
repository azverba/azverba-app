"""Original, deterministic presentation and daily-QE practice. No learner mutation."""
import json
from pathlib import Path
from .curriculum04 import PATHS
CONTENT = Path(__file__).with_name('content')
PRESENTATION_PATH = ('presentations', 'Advanced presentations · B2/C1 practice', 'العروض والتقرير اليومي', 'B2/C1')
NOTE = ('Editorial language-study targets, not assessed CEFR or presentation performance. '
        'Fictional records only; open-book checks are not professional certification.')

def source(name):
    return json.loads((CONTENT/name).read_text())

def question(text, options, answer, en, ar):
    return dict(question=text, options=options, answer=answer, explanation_en=en, explanation_ar=ar)

def units():
    result=[]
    for i,t in enumerate(source('presentations041.json')):
        codes=[]
        for n,stage in enumerate(('guided','independent')):
            d=t[stage]; code=f"qe041-presentation-{t['id']}-{stage}"; codes.append(code)
            q=question(d['question'],d['options'],d['answer'],d['why'],t['concept_ar'])
            lang=question(d['language_q'],d['language_options'],d['language_answer'],d['grammar'],d['grammar_ar'])
            u=dict(code=code,module=400+i,module_title=t['title']+' · Presentations',seq=n+1,
                title=t['title']+(' · Guided practice' if n==0 else ' · Independent practice'),
                title_ar=t['ar']+(' · تدريب موجه' if n==0 else ' · تطبيق مستقل'),
                topic='presentation-'+t['id'],path='presentations',cefr='B2' if n==0 else 'C1',skill='reading',minutes=15,
                original_content=True,level_note=NOTE,objective=d['goal'],objective_ar=d['goal_ar'],
                blocks=[dict(heading='Practical concept',en=t['concept'],ar=t['concept_ar'],examples=[]),
                        dict(heading='Fictional model and delivery cues',en=d['script'],ar='الأرقام والأسماء والحالات في النموذج خيالية للتدريب فقط. علامة pause معناها وقفة اختيارية وليست كلاما يقال.',examples=[]),
                        dict(heading='Language in context',en=d['grammar'],ar=d['grammar_ar'],examples=[]),
                        dict(heading='Rehearse, then self-check',en=d['task'],ar='تدريب ذاتي اختياري. راجع وضوح النطاق والحالة والطلب، وجرب سرعة مريحة لك. لا يتم تسجيل صوتك أو تقييم الوقفة أو النطق.',examples=[])],
                listening=dict(script=[dict(speaker='Engineer',text=d['script'].replace('[pause]',''))],tip='Optional playback is separate from your own rehearsal. Do not read bracketed delivery cues aloud.'),
                vocabulary=[],scenario=d['script'],transfer=d['task'],writing_task=d['task'],checks=[q,lang])
            if n:u['requires_code']=codes[0]
            result.append(u)
        # Open-book consolidation. All previous attempts/completions retain their own IDs.
        final=dict(result[-1]);final.update(code=codes[-1]+'-review',seq=3,title=t['title']+' · Open-book review',
            title_ar=t['ar']+' · مراجعة',minutes=8,module_final=True,requires_code=codes[-1],
            blocks=[dict(heading='Review and rehearse',en='Revisit both worked models, then complete the checks and deliver the transfer task in your own words. Do not invent approvals or claim an automatic performance score.',ar='المراجعة مفتوحة المصادر. التدريب الشفهي ذاتي، والأسئلة تختبر فهم اللغة والدليل فقط.',examples=[])],
            checks=[result[-2]['checks'][0],result[-1]['checks'][0],result[-1]['checks'][1]])
        result.append(final)
    for i,t in enumerate(source('daily_practice041.json')):
        for p,(pid,pt,pa,level) in enumerate(PATHS):
            code=f"qe041-daily-{t['topic']}-{pid}"; q=t['questions'][p]; l=t['language'][p]
            qa=question(q[0],q[1],q[2],t['concept'],t['concept_ar'])
            qb=question(l[0],l[1],l[2],l[3],l[4])
            qc=question(t['second_q'],t['second_options'],t['second_answer'],t['case2'],t['concept_ar'])
            first=t['short1'] if p==0 else t['case1'];second=t['short2'] if p==0 else t['case2']
            task=(['Write short status sentences for both cases, then ask one question. ',
                   'Compare both cases in one short update and request the missing evidence. ',
                   'Brief a manager on both cases, qualify your conclusions and handle an unsupported challenge. '][p]+t['task'])
            u=dict(code=code,module=500+p*5+i,module_title=t['title']+' · '+pt,seq=1,
                title=t['title']+' · Applied practice',title_ar=t['ar']+' · '+pa,topic=t['topic'],path=pid,
                cefr=level,skill='reading',minutes=18,original_content=True,level_note=NOTE,
                objective='Apply precise workplace language to two related daily-QE records.',objective_ar='طبق لغة واضحة على حالتين عمليتين مع الحفاظ على حدود الدليل',
                blocks=[dict(heading='Concept and boundaries',en=t['concept'],ar=t['concept_ar'],examples=[]),
                    dict(heading='Worked case A',en=first,ar='حالة خيالية. حدد الهوية والكمية المفحوصة والنتيجة والحالة وما بقي غير معروف.',examples=[t['models'][p]]),
                    dict(heading='Worked case B: compare carefully',en=second,ar='حالة تانية مختلفة. ما تنقلش حالة أو سبب أو موافقة من الحالة الأولى للتانية.',examples=[]),
                    dict(heading='Language pattern',en=l[3],ar=l[4],examples=[l[1][l[2]]])],
                listening=dict(script=[dict(speaker='Engineer',text=t['models'][p]),dict(speaker='Reviewer',text='What is verified, and what is still pending?')],tip='Listen for quantities, scope and the unresolved review.'),
                scenario=first+' '+second,vocabulary=[],transfer=task,writing_task=task,checks=[qa,qb,qc])
            result.append(u)
            f=dict(u);f.update(code=code+'-review',seq=2,title=t['title']+' · Applied review',title_ar=t['ar']+' · مراجعة',
                minutes=8,module_final=True,requires_code=code,
                blocks=[dict(heading='Compare and transfer',en=task,ar='راجع الحالتين ثم جاوب من الدليل. النجاح في المراجعة ليس قرار جودة أو شهادة مستوى.',examples=[first,second])],
                checks=[qc,question('Which reporting rule applies to both records?',
                    ['Preserve the recorded scope, status and unresolved evidence.','Infer an approval to make the report shorter.','Replace missing information with a confident guess.'],0,t['concept'],t['concept_ar'])])
            result.append(f)
    return result
