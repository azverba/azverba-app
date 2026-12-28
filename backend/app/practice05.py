"""Original work-English bridge lessons and transparent practice checks.
Editorial level targets, not validated CEFR teaching coverage or proficiency scores.
"""
from copy import deepcopy
import re

CASES = [
 dict(id='status-a1', level='A1', title='A clear inspection handover', title_ar='تسليم نتيجة الفحص بجمل واضحة',
  objective='Name an item, give a count and state its current status.',
  objective_ar='تسمّي القطعة وتذكر العدد والحالة الحالية بدون اختراع قرار.',
  record='Lot K14 contains 40 covers. Three covers have scratches. The lot is on hold. Sara is the inspector. No release decision is recorded.',
  record_ar='الدفعة K14 فيها 40 غطاء. توجد خدوش في 3 أغطية. الدفعة معلقة. سارة هي الفاحصة، ولا يوجد قرار مسجل بالسماح بالاستخدام.',
  grammar=[['One item is; more than one are','Use is with one lot and are with several covers. Use has with one cover and have with several covers. A count does not change the noun before the verb.','نستخدم is مع الدفعة المفردة وare مع الأغطية الجمع. العدد لا يجعل كلمة lot جمعا.'],['Separate identity from condition','Sara is the inspector identifies a person. The lot is on hold states a condition. Neither sentence says the lot can be released.','جملة تعريف الشخص مختلفة عن وصف الحالة. وصف الدفعة لا يعطي تصريحا باستخدامها.']],
  examples=['The lot is on hold.','Three covers have scratches.','Sara is the inspector.','The 40 covers are in lot K14.'],
  mistake=['The covers is scratched.','The covers are scratched.','Covers is plural, so use are. Do not say all covers are scratched when only three are recorded.'],
  questions=[['What is the lot code?',['K14'],'Use the identifier, not the count.','اكتب كود الدفعة، مش عدد القطع.'],['How many covers are in the lot?',['40','forty'],'The lot contains 40 covers.','عدد أغطية الدفعة 40.'],['How many have scratches?',['3','three'],'Only three are recorded as scratched.','المسجل هو وجود خدوش في ثلاثة فقط.'],['What is the current status?',['on hold','hold'],'On hold does not mean released.','التعليق ليس تصريحا بالاستخدام.']],
  task='Write a 20-55 word handover for the next inspector. Include K14, 40 covers, three scratched covers and the hold status. Name Sara. Ask the next inspector to check the release decision.',
  task_ar='اكتب تسليما للفاحص التالي من 20 إلى 55 كلمة. اذكر الكود والعدد والخدوش والتعليق واسم سارة، واطلب التأكد من قرار الاستخدام.',
  model='Lot K14 contains 40 covers. Three covers have scratches. The lot is on hold. Sara is the inspector. Please check the release decision before using the covers.',
  tokens=['K14','40','Sara'], alternatives=[['3','three'],['on hold']],
  annotate=['The first sentence identifies the lot and its size.','The second sentence limits the finding to three covers.','The last sentence asks for a check; it does not approve release.'], min_words=20,max_words=55),
 dict(id='receipt-a2',level='A2',title='Tell the receiving-inspection story',title_ar='احكي ما حدث في فحص الوارد',
  objective='Report completed observations in time order and ask for a missing update.',objective_ar='تصف ملاحظات حصلت بالفعل بالترتيب وتسأل عن التحديث الناقص.',
  record='At 08:15, Omar inspected 80 connectors from lot M26. He found four bent pins and placed the lot on hold. At 10:00 he emailed the supplier. No supplier reply is recorded.',
  record_ar='الساعة 08:15 فحص عمر 80 موصلا من الدفعة M26. وجد 4 أطراف مثنية وعلق الدفعة. الساعة 10:00 أرسل للمورد. لا يوجد رد مسجل.',
  grammar=[['Past simple for a finished observation','Use inspected, found, placed and emailed for completed actions. After did or did not, use the base verb: Did the supplier reply?','الأفعال المكتملة في الماضي. بعد did نرجع للفعل الأساسي، مش replied.'],['Time order is not proof of cause','First, then and later organize events. They do not show why the pins bent. Ask for an update without saying the supplier caused the defect.','كلمات الترتيب تنظم الأحداث ولا تثبت سبب العيب. نطلب تحديثا بدون اتهام غير مثبت.']],
  examples=['Omar inspected the connectors at 08:15.','He found four bent pins.','Later, he emailed the supplier.','Did the supplier reply?'],
  mistake=['Omar did not received a reply.','Omar did not receive a reply.','After did not, use receive. The record only says no reply is recorded, not that no reply exists anywhere.'],
  questions=[['Who inspected the sample?',['Omar'],'Omar performed the recorded inspection.','عمر هو الفاحص المسجل.'],['How many connectors were inspected?',['80','eighty'],'80 describes the sample, not every shipment.','العدد يخص العينة المفحوصة، وليس كل الشحنات.'],['How many bent pins were found?',['4','four'],'Four were recorded.','تم تسجيل أربعة.'],['Which lot is on hold?',['M26'],'Keep the exact lot code.','حافظ على كود الدفعة.']],
  task='Write a 40-90 word supplier follow-up. Mention M26, the sample of 80, the four bent pins, the inspection and email times, and the hold. Ask for a reply without assigning a cause.',
  task_ar='اكتب متابعة للمورد من 40 إلى 90 كلمة بالوقائع والأوقات المذكورة. اسأل عن الرد ولا تنسب سببا لم يتم إثباته.',
  model='Dear Supplier, Omar inspected 80 connectors from lot M26 at 08:15 and found four bent pins. He placed the lot on hold and emailed you at 10:00. No reply is recorded in our log. Could you please send an update and confirm the next step? We have not confirmed the cause. Regards, Omar',
  tokens=['M26','80','08:15','10:00'],alternatives=[['4','four'],['on hold'],['please','could you']],
  annotate=['The chronology uses the recorded times.','No reply is recorded is narrower than You never replied.','The request is polite and leaves the cause open.'],min_words=40,max_words=90),
 dict(id='containment-b1',level='B1',title='Separate a temporary action from a solution',title_ar='افصل الاحتواء المؤقت عن الحل النهائي',
  objective='Explain what an action covers and what is still unknown.',objective_ar='تشرح نطاق الإجراء وحدوده وما لم نعرفه بعد.',
  record='For lot S38, Lina checked 150 housings and found six cracked clips. Sorting started in Warehouse B on Monday. Customer stock has not been traced. Lina will send a scope update by 14:00 on Tuesday. The cause has not been confirmed.',
  record_ar='في الدفعة S38 فحصت لينا 150 هيكلا ووجدت 6 مشابك مكسورة. بدأ الفرز في مخزن B يوم الاثنين. لم يتم تتبع مخزون العميل. سترسل لينا تحديث النطاق الثلاثاء 14:00. السبب غير مؤكد.',
  grammar=[['Past simple and present perfect have different jobs','Use past simple for the recorded inspection: Lina checked. Use present perfect for an unresolved state: customer stock has not been traced. Started does not mean completed.','الماضي البسيط للواقعة، والمضارع التام لما لم يُستكمل أثره حتى الآن. بدأ لا تعني اكتمل.'],['Use because only for a supported reason','We placed the lot on hold because six clips were cracked connects an action to an observation. The clips cracked because of poor material invents a cause not in this record.','نربط تعليق الدفعة بالملاحظة المثبتة، وليس بسبب فني مخترع.']],
  examples=['Lina checked 150 housings.','Sorting started on Monday.','Customer stock has not been traced.','Lina will update the scope by 14:00 on Tuesday.'],
  mistake=['Sorting started, so all customer stock is protected.','Sorting started in Warehouse B; customer-stock coverage is unconfirmed.','A local action does not establish its coverage at the customer.'],
  questions=[['How many housings were checked?',['150'],'The finding concerns 150 inspected housings.','النتيجة تخص 150 هيكلا تم فحصها.'],['Where did sorting start?',['Warehouse B'],'The location limits the known scope.','المكان يحدد النطاق المعروف.'],['Who owns the update?',['Lina'],'Lina owns the scope update, not a release decision.','لينا مسؤولة عن تحديث النطاق، وليس قرار الاستخدام.'],['What is the update time?',['14:00'],'The day is Tuesday.','الموعد يوم الثلاثاء.']],
  task='Write a 65-120 word containment update. Include S38, the sample and defect counts, Warehouse B, the unresolved customer scope and cause, and Lina\'s Tuesday 14:00 update. Do not describe sorting as a permanent fix.',
  task_ar='اكتب تحديث احتواء من 65 إلى 120 كلمة. افصل الوقائع عن نطاق العميل والسبب غير المؤكد، واذكر المسؤول والموعد.',
  model='Subject: Containment update for S38\nLina checked 150 housings from lot S38 and found six cracked clips. Sorting started in Warehouse B on Monday. This is a temporary containment action, not a confirmed permanent fix. Customer stock has not been traced, and the cause has not been confirmed. Lina will send a scope update by 14:00 on Tuesday. Please confirm whether any stock has reached the customer and identify the records needed to trace it.',
  tokens=['S38','150','Warehouse B','Lina','14:00','Tuesday'],alternatives=[['6','six'],['not been traced','unconfirmed','unknown'],['cause']],
  annotate=['The sample size keeps the finding in scope.','The unresolved customer stock is made explicit.','The final request asks for evidence rather than assuming coverage.'],min_words=65,max_words=120),
 dict(id='verification-b2',level='B2',title='Write a balanced CAPA status note',title_ar='اكتب تحديث CAPA متزن',
  objective='Contrast implementation evidence with unverified effectiveness.',objective_ar='تقارن دليل التنفيذ مع الفاعلية التي لم يتم التحقق منها.',
  record='For CAPA C52, a fixture was replaced on 4 November. The next 120 units passed the dimensional check. The agreed monitoring period is four weeks and is still open. Maha owns the effectiveness review. No closure approval is recorded.',
  record_ar='في CAPA C52 تم استبدال مثبت يوم 4 نوفمبر. نجحت الـ120 وحدة التالية في الفحص البعدي. فترة المتابعة المتفق عليها 4 أسابيع ولم تنته. مها مسؤولة عن مراجعة الفاعلية. لا يوجد اعتماد إغلاق مسجل.',
  grammar=[['Passive voice emphasizes the action, not an invented actor','The fixture was replaced reports a completed action when the record does not name its installer. Use has been replaced to connect the action with its current relevance. Neither proves effectiveness.','المبني للمجهول يحافظ على الواقعة بدون اختراع منفذ. اكتمال الاستبدال لا يثبت الفاعلية.'],['Although introduces a limit on a positive result','Although the next 120 units passed, the monitoring period remains open. The contrast prevents one successful sample from being presented as long-term verification.','although توضح أن نجاح العينة لا يلغي انتظار التحقق خلال المدة المتفق عليها.']],
  examples=['The fixture was replaced on 4 November.','Although 120 units passed, monitoring remains open.','Effectiveness has not yet been confirmed.','Maha is responsible for the review; closure approval is not recorded.'],
  mistake=['The fixture was replaced; therefore CAPA effectiveness is proven.','The fixture was replaced, but effectiveness remains subject to the four-week review.','Implementation and sustained effectiveness require different evidence.'],
  questions=[['What is the CAPA code?',['C52'],'Use the exact record identifier.','استخدم كود السجل كما هو.'],['How many units passed after replacement?',['120'],'This result is not the entire monitoring period.','هذه النتيجة لا تغطي كامل فترة المتابعة.'],['How long is the monitoring period?',['four weeks','4 weeks','four-week','4-week'],'The agreed period is four weeks.','المدة المتفق عليها أربعة أسابيع.'],['Who owns the review?',['Maha'],'The review owner is not an automatic approver.','مسؤول المراجعة ليس معناه موافقة تلقائية.']],
  task='Write a 90-155 word CAPA note for a manager. Use a contrast to describe C52, the 4 November replacement, the 120-unit check and the open four-week period. Name Maha. Request the review evidence without claiming closure.',
  task_ar='اكتب تحديثا للمدير من 90 إلى 155 كلمة باستخدام المقارنة بين النتيجة الإيجابية وحدودها. اطلب دليل المراجعة ولا تدع الإغلاق.',
  model='Subject: CAPA C52 status and pending effectiveness review\nThe fixture for CAPA C52 was replaced on 4 November, and the next 120 units passed the dimensional check. Although this is positive initial evidence, it does not establish effectiveness over the agreed four-week monitoring period, which remains open. Maha owns the effectiveness review. No closure approval is recorded, so this note does not request that the case be treated as closed. Please confirm the remaining monitoring dates, the evidence required for the review and the person authorized to make the closure decision. The final status should follow that review rather than the initial sample result alone.',
  tokens=['C52','4 November','120','Maha'],alternatives=[['four-week','four weeks','4 weeks'],['although','however','but'],['not','pending','open']],
  annotate=['The passive sentence does not invent an installer.','The contrast acknowledges a positive result and its limit.','The request identifies further evidence instead of claiming technical approval.'],min_words=90,max_words=155),
 dict(id='comparison-c1',level='C1',title='Qualify a supplier-performance comparison',title_ar='قارن أداء الموردين مع توضيح حدود المقارنة',
  objective='Use denominators, concessions and a conditional recommendation.',objective_ar='تستخدم المقامات والتنازل اللغوي والتوصية المشروطة.',
  record='For period P61, Supplier A met 9 of 10 response deadlines; Supplier B met 45 of 50. Both rates are 90%. Request complexity and missing-request handling were not compared. Rami owns the definition review, due Friday. No sourcing decision is authorized by this record.',
  record_ar='في الفترة P61 التزم المورد A في 9 من 10 طلبات، والمورد B في 45 من 50. النسبتان 90%. لم نقارن تعقيد الطلبات أو معالجة الطلبات الناقصة. رامي مسؤول عن مراجعة التعريف يوم الجمعة. السجل لا يجيز قرار اختيار المورد.',
  grammar=[['Concede what is supported before stating its limit','Although both suppliers achieved 90%, their workloads differed. Use whereas to contrast the denominators; use therefore only when the conclusion follows from the evidence.','نعترف بتساوي النسب ثم نوضح اختلاف عبء العمل. لا نستخدم therefore لقفزة استنتاجية.'],['Conditional recommendations are not completed decisions','If request definitions can be aligned, a like-for-like comparison could be prepared. Could be prepared proposes a next step; has been approved would falsely report authorization.','الشرط يقدم خطوة مقترحة، وليس قرارا حدث بالفعل أو تصريحا تم منحه.']],
  examples=['A met 9 of 10 deadlines, whereas B met 45 of 50.','Although both rates are 90%, the workloads differ.','If the definitions are aligned, the rates could be compared more fairly.','A sourcing decision would require evidence beyond this record.'],
  mistake=['A is better because it missed fewer replies.','A missed fewer replies in a smaller workload; the two recorded rates are equal.','Raw counts without denominators cannot establish superior performance.'],
  questions=[['What is the shared percentage?',['90%','90 percent','ninety percent'],'Both rates equal 90%.','النسبتان تساويان 90%.'],['What is Supplier B\'s denominator?',['50','fifty'],'The denominator is 50 eligible deadlines.','المقام هو 50 موعدا مؤهلا.'],['Who owns the definition review?',['Rami'],'Rami owns the review, not a sourcing decision.','رامي مسؤول المراجعة، وليس معنى ذلك قرار اختيار.'],['When is the review due?',['Friday'],'Use the stated day without inventing a date.','استخدم اليوم المذكور بدون اختراع تاريخ.']],
  task='Write a 110-180 word briefing for P61. Preserve both fractions and 90%, distinguish workload from performance, explain the missing comparison factors and give a conditional next step. Name Rami and Friday. Do not rank the suppliers from these data alone.',
  task_ar='اكتب إحاطة من 110 إلى 180 كلمة تحافظ على البسط والمقام والنسبة، وتوضح نقص المقارنة وتقترح خطوة مشروطة بدون ترتيب غير مبرر للموردين.',
  model='Subject: P61 response performance and comparison limits\nSupplier A met 9 of 10 deadlines, whereas Supplier B met 45 of 50. Both recorded response rates are 90%. Although A missed fewer deadlines in absolute terms, that difference reflects a smaller workload and does not establish that A performed better. Request complexity and the treatment of missing requests were not compared, so the scope of a fair comparison remains uncertain. If the definitions and request categories can be aligned, a like-for-like analysis could be prepared for management. Rami owns the definition review, due Friday. Please confirm the evidence needed for that review and identify any excluded requests before drawing a comparative conclusion. This briefing does not authorize a sourcing decision.',
  tokens=['P61','9','10','45','50','90','Rami','Friday'],alternatives=[['although','whereas','however'],['if','provided that'],['complexity','definitions']],
  annotate=['The fractions keep the denominators visible.','The concession separates a true count difference from an unsupported ranking.','The proposed comparison is conditional, and the decision boundary is stated.'],min_words=110,max_words=180),
 dict(id='decision-c2',level='C2',title='Make a proportionate recommendation under uncertainty',title_ar='اكتب توصية متناسبة مع عدم اليقين',
  objective='Distinguish evidence, plausible explanation and decision authority precisely.',objective_ar='تميز بدقة بين الدليل والتفسير المحتمل وصلاحية اتخاذ القرار.',
  record='In trial T73, five of 100 sampled boards failed after vibration. A loose connector is one hypothesis. The fixture and material batch changed together, and no controlled comparison has isolated either factor. Dalia owns a proposed comparison protocol, due Wednesday. Untested stock is outside the trial scope. No shipment or closure decision has been approved.',
  record_ar='في التجربة T73 فشلت 5 لوحات من عينة 100 بعد الاهتزاز. الموصل المرتخي فرضية واحدة. تغير المثبت وخامة الدفعة معا، ولا توجد مقارنة مضبوطة تفصل أي عامل. داليا مسؤولة عن بروتوكول مقارنة مقترح يوم الأربعاء. المخزون غير المختبر خارج النطاق، ولا توجد موافقة شحن أو إغلاق.',
  grammar=[['Calibrate the strength of the claim','Is consistent with, may explain and cannot yet be attributed to express different relationships. A result being consistent with a hypothesis does not show that alternatives were excluded.','صياغات التوافق والاحتمال وعدم إمكان النسبة ليست مترادفات. التوافق مع فرضية لا يستبعد البدائل.'],['Use concessions without hiding the operative condition','Even if the connector hypothesis is plausible, attribution would require an appropriate controlled comparison. Keep the condition next to the recommendation, rather than burying it after an approval-like headline.','ضع شرط الدليل بجوار التوصية، ولا تخفه بعد عنوان يبدو كأنه موافقة.']],
  examples=['Five of 100 boards failed after vibration; causation remains unresolved.','The result may be consistent with a connector issue, but alternatives remain open.','Even if that explanation is plausible, the simultaneous changes prevent isolation.','A recommendation to compare factors is not authorization to ship untested stock.'],
  mistake=['The vibration test proves the supplier\'s material caused every failure.','The trial records failures after vibration but does not isolate the material as their cause.','Temporal order, a plausible explanation and causal attribution are distinct claims.'],
  questions=[['What is the trial identifier?',['T73'],'Keep the exact scope identifier.','حافظ على كود التجربة.'],['How many sampled boards failed?',['5','five'],'The count is five of the 100 sampled boards.','العدد خمسة من المائة في العينة.'],['Who owns the proposed protocol?',['Dalia'],'The protocol is proposed, not an approved shipment decision.','البروتوكول مقترح، وليس موافقة شحن.'],['Which day is the protocol due?',['Wednesday'],'The record supplies a day, not a calendar date.','السجل يحدد يوما، وليس تاريخا كاملا.']],
  task='Write a 130-210 word decision memo for T73. Preserve five of 100, identify the two simultaneous changes and the unisolated connector hypothesis, limit conclusions to the sample, and recommend a controlled comparison. Name Dalia and Wednesday. State that no shipment or closure approval follows from the memo.',
  task_ar='اكتب مذكرة من 130 إلى 210 كلمات تفصل الملاحظة عن الفرضية والقرار، وتحافظ على حدود العينة وتقترح مقارنة مضبوطة بدون إعطاء موافقة.',
  model='Subject: T73 evidence boundary and proposed verification\nFive of 100 sampled boards failed after vibration in trial T73. A loose connector is one plausible hypothesis, but the fixture and material batch changed together; consequently, neither factor has been isolated by a controlled comparison. Although the observed failures warrant investigation, the trial cannot establish that the material, the fixture or the connector alone caused them. Untested stock remains outside the evidential scope. I recommend developing a comparison protocol that separates the changed factors and records the acceptance criteria before further conclusions are drawn. Dalia owns the proposed protocol, due Wednesday. Please confirm the protocol\'s scope, the evidence required and who is authorized to review its results. Even if the connector explanation appears persuasive, a shipment or closure decision would require its own authorized review. No such approval is recorded or conferred by this memo.',
  tokens=['T73','100','fixture','material','Dalia','Wednesday'],alternatives=[['5','five'],['hypothesis','plausible'],['controlled comparison','comparison protocol'],['no','not']],
  annotate=['The observation is reported before the interpretation.','Simultaneous changes explain why attribution is unresolved.','The recommendation asks for verification without granting release authority.'],min_words=130,max_words=210),
]

NOTE = 'Editorial A1-C2 practice targets, not complete six-level instruction, external expert review, CEFR certification or technical approval. Checks detect specified text features only, not meaning, grammar quality or factual truth. Use fictional data.'

def catalog():
    units=[]
    for item in CASES:
        u=deepcopy(item)
        u['criteria']=[dict(id='length',label=f"Stay within {u['min_words']}-{u['max_words']} words",kind='word_range',minimum=u['min_words'],maximum=u['max_words']),dict(id='facts',label='Include the specified record identifiers and evidence tokens',kind='all_tokens',values=u.pop('tokens'))]
        for n,group in enumerate(u.pop('alternatives')):
            u['criteria'].append(dict(id=f'feature-{n}',label='Include one of: '+', '.join(group),kind='any_phrase',values=group))
        u['revision_prompt']='After your first draft, answer the retrieval questions, compare the annotated model and revise. Explain one change you made and one uncertainty that remains. A model is one possible answer, not the only correct wording.'
        u['revision_prompt_ar']='بعد المسودة الأولى جاوب أسئلة الاسترجاع وقارن النموذج المفسر وعدل إجابتك. اشرح تغييرا عملته ونقطة عدم يقين باقية. النموذج مثال وليس الصياغة الصحيحة الوحيدة.'
        units.append(u)
    return dict(version='0.5.0',note=NOTE,units=units)

CATALOG=catalog()
BY_ID={u['id']:u for u in CATALOG['units']}

def norm(text):
    return re.sub(r'\s+',' ',text.lower().replace('’',"'")).strip()

def contains(text,token):
    return bool(re.search(r'(?<![a-z0-9])'+re.escape(norm(token))+r'(?![a-z0-9])',norm(text)))

def check(unit_id,text,answers=None):
    return check_unit(BY_ID[unit_id],text,answers)

def check_unit(unit,text,answers=None):
    count=len(re.findall(r"[A-Za-z0-9]+(?:[':-][A-Za-z0-9]+)*",text))
    rows=[]
    for r in unit['criteria']:
        if r['kind']=='word_range':
            detected=r['minimum']<=count<=r['maximum'];detail=f"{count} words"
        else:
            found=[v for v in r['values'] if contains(text,v)]
            detected=len(found)==len(r['values']) if r['kind']=='all_tokens' else bool(found)
            detail='Detected: '+(', '.join(found) or 'none')
        rows.append(dict(id=r['id'],label=r['label'],detected=detected,detail=detail))
    retrieval=[]
    for i,q in enumerate(unit['questions']):
        answer=(answers or {}).get(str(i),'')
        retrieval.append(dict(index=i,answered=bool(answer.strip()),detected=any(norm(answer)==norm(v) for v in q[1]),explanation=q[2],explanation_ar=q[3]))
    return dict(word_count=count,checks=rows,retrieval=retrieval,note=NOTE)
