"""Additive fictional briefing studies and one reusable presentation template."""
from .curriculum041 import source


def add_scenarios(scenarios):
    modules=source('presentations041.json')
    full=next(t for t in modules if t['id']=='capstone')['independent']['script']
    cases=[dict(id='daily-report-presentation',title='Present the daily quality report',title_ar='قدم التقرير اليومي قدام المدير',
        role='Operations manager',goal='Open with a headline, report scoped numbers and ask for an authorized review.',
        goal_ar='ابدأ بالخلاصة وقدم الأرقام بنطاقها واطلب المراجعة من صاحب الصلاحية',
        facts=full,opening='Give us the daily quality update in three minutes.',
        response=full,followup='Does the lower rate mean we can release D17?',
        suggested='No release decision is recorded. D17 remains on hold pending authorized review. The lower shift sample rate does not change that status.',
        mistake='The rate improved, so D17 is automatically released.',
        why='A rate comparison is not an authorized lot-disposition decision.',
        lesson='qe041-presentation-capstone-independent',vocabulary=['headline','sample rate','on hold','review owner'],
        grammar_en='Across the shift gives the total scope; within the total gives a subset. Use but to preserve a contrast between a lower rate and an active hold.',
        grammar_ar='Across the shift للنطاق الكلي، وwithin the total لجزء منه. but بتوضح إن تحسن النسبة ما يلغيّش التعليق.'),
        dict(id='daily-report-questions',title='Handle questions after the daily briefing',title_ar='رد على أسئلة المدير بعد التقرير',
        role='Quality manager',goal='Clarify a challenging question, separate verified facts from assumptions and return to the main point.',
        goal_ar='وضح السؤال وافصل المؤكد عن الافتراض وارجع لمسار التقرير',
        facts='Fictional Line 2 shift: 18 nonconforming units among 1,200 inspected. The previous shift recorded 24 among 1,200. Inspection comparability and cause have not been verified. D17 remains on hold.',
        opening='Why did your containment action fail?',
        response='We have not verified that conclusion. The current sample rate is 1.5%, but it does not by itself measure action effectiveness. I would need to check the agreed criteria and evidence.',
        followup='Can you guarantee the rate will be lower tomorrow?',
        suggested='I cannot guarantee a future result. We can review the agreed monitoring plan and confirm the next checkpoint. May I finish the current status first?',
        mistake='The operator definitely caused it, and I guarantee zero defects tomorrow.',
        why='A question is not proof of its premise. Do not invent a cause or promise a future result.',
        lesson='qe041-presentation-questions-independent',vocabulary=['clarify','effectiveness','unverified','checkpoint'],
        grammar_en='Have not verified marks an evidence gap. May I + base verb requests a return to the main point; it does not evade the question.',
        grammar_ar='have not verified بتبين نقص الدليل. May I وبعدها مصدر الفعل طلب مهذب للرجوع للنقطة مش هروب من السؤال.')]
    for c in cases:
        c.update(instructions='Fictional written rehearsal. You may speak the model aloud yourself. No automatic speaking or posture assessment. Starting an AI session remains optional and explicit.',
            description=c['facts'],learning_objectives=[c['goal'],'Keep counts, scope, status and uncertainty unchanged.'],
            expected_expressions=['The main issue is ...','Within the inspected scope, ...','Could you confirm the review owner?'],
            model_answer=c['response'],model_dialogue=[dict(speaker=c['role'],text=c['opening']),dict(speaker='Engineer',text=c['response']),dict(speaker=c['role'],text=c['followup']),dict(speaker='Engineer',text=c['suggested'])],
            suggested_responses=[c['response'],c['suggested']],common_mistakes=[dict(before=c['mistake'],explanation=c['why'])],
            grammar_explanations=[dict(en=c['grammar_en'],ar=c['grammar_ar'])],
            final_task=c['goal']+' Rehearse from cue points, then write a four-turn exchange using only the fictional facts. Self-check accuracy, pacing and a clear request, not accent or posture.')
        scenarios.append(c)


def add_writing(templates,models):
    full=next(t for t in source('presentations041.json') if t['id']=='capstone')['independent']['script']
    template=dict(id='daily-briefing',title='Daily quality briefing · speaker notes',doc_type='presentation',
        text='Opening: [audience and reporting scope]\nHeadline: [main issue and verified status]\nResults: [produced quantity, inspected quantity, nonconforming-unit count and denominator]\nComparison: [compatible basis or limitation]\nIssue: [finding, lot, scope, impact and unknowns]\nActions: [action, owner, status, date/time/timezone]\nRequest: [decision needed and authorized decision owner]\nClose: [summary and next checkpoint]\nQuestions: [known fact / evidence gap / next check]',
        task='Replace placeholders with fictional or approved, non-sensitive facts. Rehearse aloud from cue points. Keep unverified items explicit; this is not an automatic speaking assessment.',
        purpose='Prepare a short daily quality/production briefing with clear delivery cues.',
        structure=['Opening and scope','Headline','Numbers with denominators','Risk/status','Actions and request','Summary and questions'],
        professional_expressions=['The main issue is ...','Across the shift, we inspected ...','The cause has not yet been verified.','Could you confirm the review owner?','To sum up, ...'],
        grammar_mistakes=['Say one point five percent for 1.5%.','A 2.0% to 1.5% change is 0.5 percentage points, not a 0.5% relative reduction.','Use will + base verb; do not turn a proposed action into an approval.'],
        technical_vocabulary=['inspected quantity','nonconforming unit','denominator','percentage point','containment','authorized review'],
        fictional_example=full)
    templates.append(template)
    models.append(dict(template,id='example-daily-briefing',title='Daily quality briefing · complete fictional model',text=full,
        task='Study the model, then make your own cue card with headline, numbers, status and request. D17\'s six nonconforming units are included in the shift total of eighteen. All names and data are fictional.'))
