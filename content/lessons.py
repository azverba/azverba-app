"""Original QEnglish micro-lessons. All workplace facts and companies are fictional.
External resources are linked, never copied or claimed to be openly licensed.
"""
from uuid import UUID, uuid5
NS = UUID('cc5947f8-fb52-4d7f-98eb-e0a43a8c5518')
def content_id(key): return str(uuid5(NS, key))

RESOURCES = [
    {'key':'passive','title':'The Passive: When, why, and how to use it','provider':'engVid / Adam','url':'https://www.engvid.com/the-passive-when-why-and-how-to-use-it/','skill':'grammar','topic':'Passive voice','watch_task':'Watch the explanation of focus. Write one passive NCR sentence and one active sentence naming the action owner.'},
    {'key':'email','title':'How to Write Emails in English - Video','provider':'Oxford Online English','url':'https://www.oxfordonlineenglish.com/write-emails-in-english','skill':'writing','topic':'Professional emails','watch_task':'Watch the purpose and call-to-action sections. Write a three-sentence supplier follow-up with an owner and deadline.'},
    {'key':'meeting','title':'Attending a Business Meeting - Video','provider':'Oxford Online English','url':'https://www.oxfordonlineenglish.com/attending-business-meeting','skill':'business_communication','topic':'Meetings and clarification','watch_task':'Listen for clarification and disagreement phrases. Adapt two to a quality review meeting.'},
    {'key':'negotiation','title':'How to Negotiate in Business - Video','provider':'Oxford Online English','url':'https://www.oxfordonlineenglish.com/how-to-negotiate-in-business','skill':'business_communication','topic':'Negotiating conditions','watch_task':'Listen for conditional offers. Write one proposal and one boundary for a supplier containment discussion.'},
]

def check(question, options, answer, en, ar):
    return {'question':question,'options':options,'answer':answer,'explanation_en':en,'explanation_ar':ar}
def block(heading,en,ar,examples):
    return {'heading':heading,'en':en,'ar':ar,'examples':examples}

LESSONS = [
 {'code':'ncr-facts','module':1,'module_title':'Grammar for reliable quality reports','title':'NCR: describe defects without losing the facts','title_ar':'وصف العيوب في تقرير عدم المطابقة','skill':'grammar','cefr':'B2','minutes':10,'video':'passive',
  'objective':'Choose active or passive voice and keep part, lot, quantity and inspection stage explicit.',
  'objective_ar':'اختار المبني للمعلوم أو المجهول مع الحفاظ على رقم الدفعة والكمية ومرحلة الفحص.',
  'blocks':[
   block('Focus on the finding','Use be + past participle when the finding matters more than who found it. Match be to the subject. Use active voice when someone must own an action.','استخدم be والتصريف الثالث لما تكون النتيجة هي الأهم. الفعل يطابق المفرد والجمع. استخدم المعلوم لتحديد المسؤول عن الإجراء.',[
    'Twelve panels were rejected during incoming inspection.','Lot PV-204 was placed on hold.','The supplier quality engineer will confirm containment by 14:00.']),
   block('Evidence before conclusions','A useful NCR statement names the item, observed defect, sample and requirement. Do not present a suspected cause as a verified cause. These examples are fictional, not inspection instructions.','اذكر الجزء والعيب المشاهد والعينة والمتطلب. السبب المحتمل مش سبب مؤكد. الأمثلة خيالية وليست تعليمات فحص.',[
    'In lot PV-204, 12 of 200 panels showed dead pixels during incoming inspection.','The observation did not meet the agreed visual acceptance requirement.','A handling issue is suspected; the cause has not been confirmed.'])],
  'checks':[
   check('Choose the correct finding.', ['Twelve panels was rejected.','Twelve panels were rejected.','Twelve panels were reject.'],1,'Plural panels takes were; rejected is the past participle.','panels جمع، فنستخدم were مع التصريف الثالث rejected.'),
   check('Which sentence clearly assigns the next action?',['Containment will be done.','Someone should contain it.','The supplier quality engineer will confirm containment by 14:00.'],2,'An owner and deadline make the request actionable.','الجملة تحدد المسؤول والموعد بدل إجراء بدون صاحب.')],
  'transfer':'Write two NCR sentences about 6 cracked cartons in a sample of 80 from lot CT-18. State the observation, not an invented cause.',
  'transfer_model':'In lot CT-18, 6 of 80 cartons were found cracked during inspection. The observation did not meet the agreed packaging requirement; the cause has not been confirmed.',
  'watch_task':'Watch how the passive puts the finding first. Write one passive NCR sentence and one active sentence that names who acts.'},
 {'code':'status-tense','module':1,'module_title':'Grammar for reliable quality reports','title':'8D updates: finished events versus current status','title_ar':'الأزمنة في متابعة تقرير 8D','skill':'grammar','cefr':'B2','minutes':10,
  'objective':'Separate a dated action from progress that is still relevant now.','objective_ar':'فرّق بين إجراء حصل في وقت محدد وحالة مستمرة حتى الآن.',
  'blocks':[
   block('Past simple or present perfect?','Use past simple for an action at a finished time such as yesterday or on 18 November. Use present perfect for an action completed with a current result, without a finished-time expression.','الماضي البسيط مع وقت انتهى زي yesterday. المضارع التام have/has مع التصريف الثالث لنتيجة مهمة دلوقتي من غير وقت ماضٍ محدد.',[
    'We inspected the replacement boards yesterday.','We have inspected all replacement boards, so they are ready for review.','The supplier has not submitted the D4 analysis yet.']),
   block('Keep status honest','Use still, already and yet to describe progress. A submitted report is not the same as a verified effective action.','وضح الحالة باستخدام still وalready وyet. استلام التقرير مش معناه إن فعالية الإجراء اتأكدت.',[
    'Containment is complete, but effectiveness verification is still in progress.','We received the revised 8D on Monday. We have not approved it yet.'])],
  'checks':[
   check('Choose the sentence with a finished-time expression.',['We have inspected the boards yesterday.','We inspected the boards yesterday.','We has inspected the boards yesterday.'],1,'Yesterday is a finished time, so use past simple.','yesterday وقت انتهى، فاستخدم الماضي البسيط.'),
   check('The D4 analysis is still missing. Choose a current-status update.',['The supplier has not submitted D4 yet.','The supplier did not submitted D4.','The supplier not submit D4 yet.'],0,'Has not + past participle describes the status up to now.','has not مع submitted وyet تصف الحالة حتى الآن.')],
  'transfer':'Write one dated action and one current-status sentence about a delayed D4 analysis. Do not claim verification is complete.',
  'transfer_model':'We received the revised D4 analysis on Monday. The effectiveness verification is still in progress.'},
 {'code':'supplier-requests','module':2,'module_title':'Supplier writing and escalation','title':'Supplier emails: clear requests, owners and deadlines','title_ar':'طلبات واضحة في إيميلات الموردين','skill':'writing','cefr':'B2','minutes':12,'video':'email',
  'objective':'Write a short email that states the issue, evidence and requested response.','objective_ar':'اكتب رسالة قصيرة فيها المشكلة والدليل والمطلوب والموعد.',
  'blocks':[
   block('Purpose, evidence, action','Start with the reason for writing. Give only the facts the recipient needs. Finish with a specific request and deadline, including a time zone if teams are in different locations.','ابدأ بسبب الرسالة، بعده الحقائق المهمة فقط، واختم بطلب محدد وموعد بمنطقته الزمنية لو الفريق في بلد تانية.',[
    'I am writing about the label mismatch in lot LB-31.','We found 8 incorrect labels in the 100 cartons checked.','Could you please send the containment plan by 15:00 Cairo time tomorrow?']),
   block('Polite does not mean vague','Use could you please + base verb. Do not use an extra to after could. Use the following, not the followings, before a list.','بعد could استخدم المصدر بدون to. قبل القائمة اكتب the following مش the followings.',[
    'Could you please confirm the action owner?','Please provide the following: affected lots, containment status and the next update time.'])],
  'checks':[
   check('Choose the correct request.',['Could you please to send the plan?','Could you please send the plan?','Could you please sending the plan?'],1,'Modal could takes the base verb send.','بعد could نستخدم send بدون to أو ing.'),
   check('Which ending gives a clear next step?',['Please do the needful ASAP.','We await your kind reply soon.','Please confirm the action owner and send the plan by 15:00 Cairo time tomorrow.'],2,'The requested output and deadline are explicit.','المطلوب والموعد واضحين، مش مجرد ASAP.')],
  'transfer':'Write a 60-word email using the LB-31 facts above. Ask for containment and an owner without adding a root cause.',
  'transfer_model':'Subject: Label mismatch in lot LB-31. I am writing about the label mismatch in lot LB-31. We found 8 incorrect labels in the 100 cartons checked. Could you please send the containment plan and confirm the action owner by 15:00 Cairo time tomorrow? The lot stays on hold until the corrected labels are confirmed.',
  'watch_task':'Watch the purpose and call-to-action parts. Write a three-sentence supplier follow-up with an owner and a deadline.'},
 {'code':'evidence-escalation','module':2,'module_title':'Supplier writing and escalation','title':'C1 writing: escalate firmly without accusing','title_ar':'تصعيد مهني واضح بدون اتهام','skill':'writing','cefr':'C1','minutes':12,'video':'email',
  'objective':'Separate evidence, impact, uncertainty and the decision you need.','objective_ar':'افصل بين الدليل والأثر والمعلومات غير المؤكدة والقرار المطلوب.',
  'blocks':[
   block('State evidence, not motive','Report the missed commitment without guessing why it happened. Use although, however and therefore to connect facts and consequences.','اذكر الالتزام اللي اتأخر بدون افتراض نية المورد. استخدم روابط توضح العلاقة بين الوقائع والنتيجة.',[
    'Although containment was due at 10:00, we have not received confirmation.','The shipment remains on hold; therefore, a recovery decision is needed.','We cannot confirm the production impact until the usable stock is checked.']),
   block('Make the escalation useful','Ask for a decision, responsible person and next update. Do not invent authority to release a lot or promise acceptance.','اطلب قرار ومسؤول وموعد تحديث. متخترعش صلاحية للإفراج عن الدفعة أو وعد بقبولها.',[
    'Please assign a recovery owner and confirm the next update by 16:00 Cairo time.','If the deadline cannot be met, please propose an alternative time and explain the constraint.'])],
  'checks':[
   check('Which sentence is evidence-based?',['You obviously ignored our request.','We have not received the containment confirmation due at 10:00.','Your team never cares about quality.'],1,'It states an observable missed commitment, not a motive.','بتذكر واقعة قابلة للتحقق مش حكم على النية.'),
   check('Which sentence preserves uncertainty?',['The line will definitely stop, although stock has not been checked.','No production impact is possible.','Production impact cannot be confirmed until usable stock is checked.'],2,'It makes the information gap visible.','بتوضح نقص المعلومات بدل يقين بدون دليل.')],
  'transfer':'Write a four-sentence escalation: missed deadline, known status, unknown impact, and requested decision. Use only fictional details.',
  'transfer_model':'The containment update was due on 12 December and has not arrived. The last known status is that sorting of local stock is in progress. The effect on customer stock is not yet known. Could you please confirm by 16:00 whether sorting will finish this week, so we can decide on the shipment?',
  'watch_task':'Watch how a firm email separates the missed commitment from the person. Write one sentence that states the miss without blaming.'},
 {'code':'8d-cause','module':3,'module_title':'8D and CAPA reasoning in English','title':'8D: distinguish a hypothesis from a verified cause','title_ar':'السبب المحتمل والسبب المؤكد في 8D','skill':'writing','cefr':'B2','minutes':10,
  'objective':'Use cautious language for hypotheses and evidence language for verified findings.','objective_ar':'استخدم لغة احتمالية للفرضيات ولغة مبنية على دليل للنتائج المؤكدة.',
  'blocks':[
   block('Cause and evidence','May, might and could express a possibility. Was caused by states a cause as fact. Only use that certainty when the investigation supports it.','may وmight وcould تعبر عن احتمال. was caused by بتقرر السبب كحقيقة، فاستخدمها لما التحقيق يدعمها.',[
    'The intermittent fault may be related to a loose connector.','The test reproduced the fault when the connector was loosened.','Further checks are required before the cause can be confirmed.']),
   block('Do not confuse containment with corrective action','In this learning example, sorting isolates suspect material. A corrective action addresses the supported cause, and its effectiveness still needs evidence. Follow your own approved quality process.','في المثال التعليمي الفرز بيعزل المادة المشتبه فيها. الإجراء التصحيحي يستهدف السبب المدعوم بالدليل وفعاليته تحتاج تحقق. اتبع إجراءات الجودة المعتمدة عندك.',[
    'The suspect boards were isolated as containment.','The corrective action is proposed, not yet verified.'])],
  'checks':[
   check('The cause is not confirmed. Choose the accurate sentence.',['The fault was definitely caused by handling.','The fault may be related to handling; investigation is ongoing.','Handling is always the cause.'],1,'May be related to preserves the uncertainty.','may be related to بتحافظ على عدم التأكد.'),
   check('Sorting is complete. What can you safely report?',['All causes have been eliminated.','Containment sorting is complete; corrective-action effectiveness is not yet verified.','CAPA is permanently closed.'],1,'Completing containment alone does not prove effectiveness.','إكمال الاحتواء وحده مش دليل فعالية الإجراء التصحيحي.')],
  'transfer':'Write three sentences: a suspected connector issue, the test you need, and a containment status. Label the cause as unconfirmed.',
  'transfer_model':'A connector seating issue is suspected, but the cause is not confirmed. We need a pull test on ten returned units to see whether the connector moves under load. Containment is in place: affected units are on hold pending that test.'},
 {'code':'capa-cohesion','module':3,'module_title':'8D and CAPA reasoning in English','title':'C1 CAPA summaries: connect evidence and limitations','title_ar':'ربط الأدلة وحدودها في ملخص CAPA','skill':'writing','cefr':'C1','minutes':12,'video':'email',
  'objective':'Write a concise summary with a finding, action, observed result and limitation.','objective_ar':'اكتب ملخص فيه النتيجة والإجراء والأثر المرصود وحدود الاستنتاج.',
  'blocks':[
   block('One paragraph, four jobs','Use a clear subject in each sentence. Because introduces a reason; therefore introduces a result. However marks a contrast. Do not hide important limits in long sentences.','خلي لكل جملة فاعل واضح. because للسبب وtherefore للنتيجة وhowever للتباين. متخبيش حدود الدليل في جملة طويلة.',[
    'The fixture was adjusted because the checks showed inconsistent alignment.','No misalignment was observed in the next 150 units. However, long-term monitoring is still pending.']),
   block('Match the claim to the sample','A zero-defect sample does not prove zero risk. State the sample and monitoring period. Do not upgrade observed improvement to a guarantee.','عدم وجود عيوب في عينة مش معناه إن المخاطر صفر. اذكر حجم العينة وفترة المتابعة بدون ضمان غير مثبت.',[
    'The initial results suggest improvement, but the monitoring period is not complete.','Closure remains subject to the agreed verification review.'])],
  'checks':[
   check('Which conclusion matches a 150-unit sample with no observed defect?',['There can never be another defect.','No defect was observed in the 150 units checked; monitoring continues.','The whole future production is defect-free.'],1,'It limits the claim to observed evidence.','الاستنتاج مقصور على الدليل المرصود.'),
   check('Choose the connector for a contrast.',['The results improved. However, monitoring is not complete.','The results improved because monitoring is not complete.','The results improved therefore monitoring is not complete.'],0,'However signals the limitation despite the positive result.','However توضح حد الاستنتاج رغم النتيجة الإيجابية.')],
  'transfer':'Summarise a fictional CAPA in 70 words using the fixture adjustment and 150-unit result. Include the pending monitoring limitation.',
  'transfer_model':'The fixture adjustment reduced the failure rate on the 150-unit run, and the result matches the expected direction. Monitoring is still pending, so the improvement is not yet proven over time; the CAPA stays open until that monitoring closes.',
  'watch_task':'Watch how a short summary keeps evidence and limits in the same paragraph. Write two sentences: the result, then what is still unproven.'},
 {'code':'quality-meeting','module':4,'module_title':'Real workplace conversations','title':'Quality meetings: clarify, disagree and close actions','title_ar':'التوضيح والاختلاف وتحديد الإجراءات في اجتماع الجودة','skill':'business_communication','cefr':'B2','minutes':10,'video':'meeting',
  'objective':'Clarify an ambiguous claim and turn discussion into an owned action.','objective_ar':'وضح المعلومة المبهمة وحوّل النقاش لإجراء بمسؤول وموعد.',
  'blocks':[
   block('Clarify before agreeing','Ask what a claim covers. Use an indirect question with statement word order: Could you clarify which lots are affected? Not which lots are they affected.','اسأل عن نطاق الكلام قبل الموافقة. في السؤال غير المباشر ترتيب الجملة عادي بعد Could you clarify.',[
    'Could you clarify whether the result covers all three lots?','When you say complete, do you mean sorting or effectiveness verification?']),
   block('Disagree with the proposal, not the person','Acknowledge the point, explain the evidence gap and propose the next check. Finish by confirming the owner and deadline.','ناقش الاقتراح مش الشخص. اذكر نقطة الاتفاق والفجوة في الدليل واقترح الفحص التالي، وبعدها أكد المسؤول والموعد.',[
    'I understand the delivery concern. However, the verification evidence is still missing.','Could we review the test results before discussing release?','To confirm, Salma will share the results by 11:00 Cairo time tomorrow.'])],
  'checks':[
   check('Choose the correct indirect question.',['Could you clarify which lots are affected?','Could you clarify which lots are they affected?','Could you clarify which are lots affected?'],0,'An embedded question uses statement word order.','السؤال غير المباشر يستخدم ترتيب الجملة العادي.'),
   check('Which response is constructive?',['That is a stupid proposal.','I understand the delivery concern, but we still need verification evidence. Could we review the results first?','Fine, release everything without checking.'],1,'It acknowledges the concern and proposes an evidence-based step.','بتعترف بالمشكلة وتقترح خطوة مبنية على دليل.')],
  'transfer':'Write a clarification question, a polite disagreement and an action summary for a quality meeting.',
  'transfer_model':'Could you clarify which lot the 12 rejects came from? I see the timing differently: the hold was placed before the shipment, not after. Action: Ahmed confirms the containment date, and I send the updated chart by Thursday.',
  'watch_task':'Listen for clarification and disagreement phrases. Adapt two of them to a quality review meeting.'},
 {'code':'supplier-negotiation','module':4,'module_title':'Real workplace conversations','title':'C1 negotiation: conditional proposals and clear boundaries','title_ar':'عروض مشروطة وحدود واضحة في التفاوض','skill':'business_communication','cefr':'C1','minutes':12,'video':'negotiation',
  'objective':'Explore options without making an unsupported commitment.','objective_ar':'ناقش بدائل بدون التزام أو وعد مش من صلاحيتك.',
  'blocks':[
   block('Real condition or tentative proposal?','Use if + present, can/will for a practical condition. Use if + past, could/would for a more tentative proposal. Neither form grants quality approval.','if مع المضارع ثم can/will لشرط عملي. if مع الماضي ثم could/would لاقتراح أكثر تحفظًا. الصياغة مش موافقة جودة.',[
    'If you send the evidence today, we can review it tomorrow.','If you provided a separate sorting team, could we agree on an earlier update?']),
   block('Separate review from approval','Be explicit about what you can offer and what still needs approval. Summarise only what both sides have actually agreed.','وضح اللي تقدر تعرضه واللي لسه محتاج موافقة. في الملخص اكتب المتفق عليه فعلًا فقط.',[
    'We can review an expedited plan, but we cannot promise release before verification.','Let me summarise the proposal, subject to our quality manager\'s approval.','Could you confirm whether that deadline is feasible?'])],
  'checks':[
   check('Choose a correct practical conditional.',['If you will send the report, we can review it.','If you send the report today, we can review it tomorrow.','If you sent the report today, we can reviewed it.'],1,'Use present simple in the if-clause for this practical future condition.','للشرط العملي المستقبلي هنا نستخدم المضارع البسيط بعد if.'),
   check('Which statement avoids an unsupported commitment?',['We guarantee release regardless of the evidence.','All your lots are accepted now.','We can review the plan, but release remains subject to verification and approval.'],2,'A review offer is not a release decision.','عرض مراجعة الخطة مش قرار إفراج.')],
  'transfer':'Propose a faster evidence review with an if-sentence. State a clear boundary about release approval, then ask for confirmation.',
  'transfer_model':'If you send the evidence review by Wednesday, we can start the assessment the same week. We cannot approve release until the containment evidence is verified. Could you confirm that timing works for you?',
  'watch_task':'Listen for conditional offers. Write one proposal with if, and one boundary sentence.'},
]
