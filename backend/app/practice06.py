"""Original linked workplace-writing practice. Editorial B1/B2 targets only."""
from copy import deepcopy

VERSION = 'work-writing-1'
RUBRIC = 'specified-features-1'
NOTE = ('Original fictional practice, not independent educational/technical review or CEFR validation. '
        'Text features and accepted short answers are not free-writing correctness. '
        'Model exposure is client-reported, not proof of unaided performance.')

MODULES = [
 dict(id='observations', title='Observation, scope and a careful finding', ar='الملاحظة والنطاق وصياغة النتيجة',
  objective='Write a finding that preserves the sample, the observed defect and the decision boundary.',
  objective_ar='تكتب نتيجة تحافظ على العينة والعيب المرصود وحدود القرار.',
  concept='An observation reports what was recorded. A hypothesis offers an explanation to investigate. A release decision needs its own authority. Keep these three jobs separate. Report the inspected denominator, not just the defect count. If only a sample was checked, do not turn a finding about that sample into a claim about every item. A short, precise finding is more useful than an impressive sentence that changes the evidence.',
  concept_ar='الملاحظة بتقول إيه اللي اتسجل. الفرضية تفسير محتاج اختبار. وقرار الاستخدام محتاج صلاحية مستقلة. حافظ على عدد المفحوص والعيب، وما تعممش نتيجة العينة على كل القطع.',
  grammar=[['Past passive and agreement','Use was with one lot and were with several items: The lot was held; five covers were rejected. Passive voice need not invent an actor. Use the active when the record names the responsible person.','was للمفرد وwere للجمع. المبني للمجهول مش مبرر لاختراع منفذ، والمعلوم مفيد لما السجل يحدد الشخص.'],['Some, all and the inspected sample','Five of 90 sampled items describes a limited finding. All 90 items failed is a different claim. Keep of and the denominator when summarizing the result.','خمسة من 90 مش معناها إن التسعين كلهم فشلوا. احفظ البسط والمقام ونطاق العينة.']],
  vocabulary=[['sampled units','وحدات العينة','Units selected for the stated inspection.'],['observed defect','عيب مرصود','A recorded condition, not its assumed cause.'],['inspection scope','نطاق الفحص','The items and checks covered by this record.'],['release authority','صلاحية الاستخدام','Authority to make a release decision.'],['unverified cause','سبب غير متحقق منه','An explanation that has not been established.']],
  examples=['Five covers were scratched; the whole lot was not inspected.','Mona recorded the scratches. This does not identify their cause.','The lot was placed on hold, not approved for release.','Please identify who can review the release status.'],
  mistake=['All stock is defective because five sampled covers failed.','Five of the sampled covers failed; the untested stock is outside this finding.','A sample finding cannot establish the condition of every untested item.'],
  cases=[
   ('L84','90','5','five','Mona','covers','scratches','Mona inspected 90 covers from lot L84 at the receiving station. Five had scratches. She placed the lot on hold and attached photographs. The transport history has not been reviewed, so the cause remains unverified. Untested stock is outside this inspection record. No release approval is recorded.'),
   ('N32','120','7','seven','Hassan','cartons','torn corners','Hassan inspected 120 cartons from lot N32 before dispatch. Seven had torn corners. He recorded the sample result and held the lot for review. No comparison with the loading record is available. The cause remains unverified. The finding does not describe cartons outside the sample, and no dispatch approval is recorded.'),
   ('V57','75','3','three','Nour','brackets','bent tabs','Nour checked 75 brackets from lot V57 during receiving inspection. Three had bent tabs. The lot remains on hold. The supplier suggested transport damage, but no transport evidence has been checked. Other lots were not included. No person authorized to release the lot has made a recorded decision.')],
  request='Please review the recorded sample, confirm who owns the next evidence check and identify the person authorized to review the hold. The cause and any release decision must remain open until their separate reviews are recorded.',
  grammar_q=['Correct the agreement: The covers was inspected.','The covers were inspected.'],
  boundary_q=['Is the cause established or unverified in this case? Write established or unverified.','unverified']),
 dict(id='chronology',title='Completed actions and pending verification',ar='الخطوات المكتملة والتحقق المنتظر',
  objective='Write a chronological update without presenting a pending check as a completed result.',
  objective_ar='ترتب الأحداث من غير ما تحول التحقق المنتظر لنتيجة مكتملة.',
  concept='A completed action and an unresolved state can both be true. An engineer inspected a sample, but the team has not yet verified the new process. Use past simple for a dated action. Use present perfect with not yet when the record describes verification still outstanding. Before and after show sequence, not necessarily cause. Finish with the evidence needed next, rather than a confident conclusion that the record does not support.',
  concept_ar='ممكن الإجراء يكون اتنفذ والتحقق لسه ناقص. الماضي للواقعة المكتملة، وhas أو have not yet للحالة اللي التحقق منها ما اكتملش. ترتيب الأحداث وحده مش دليل سببي.',
  grammar=[['Past simple versus not yet','We replaced the fixture at 09:10 reports an event. We have not yet checked the next sample reports an open verification. Do not replace the latter with We verified the change.','فرق بين حدث تم وتحقق لسه مفتوح. مش معنى تغيير المثبت إننا تحققنا من النتيجة.'],['After did, use the base verb','Ask Did the team inspect the next sample? not Did the team inspected? A question requests evidence; it does not report that the check happened.','بعد did الفعل في المصدر. السؤال عن الفحص مش إثبات إن الفحص تم.']],
  vocabulary=[['chronology','ترتيب الأحداث','The order of the recorded events.'],['post-change sample','عينة بعد التغيير','A sample checked after a stated change.'],['pending verification','تحقق منتظر','A required check without a recorded result yet.'],['recorded time','وقت مسجل','A time given by the source record.'],['follow-up evidence','دليل المتابعة','Information needed for the next review.']],
  examples=['The fixture was adjusted at 09:10.','The next sample has not yet been checked.','The failure occurred after the change; its cause remains unresolved.','Did the team record the post-change result?'],
  mistake=['We adjusted the fixture, so the process has been verified.','We adjusted the fixture; the post-change sample has not yet been checked.','Implementation is an event. Verification requires its own result.'],
  cases=[
   ('J24','60','4','four','Salma','connectors','loose pins','Salma inspected 60 connectors from lot J24 at 08:20 and found four loose pins. The fixture was adjusted at 09:10. The next sample has not yet been inspected. Salma owns the verification update due at 13:00. The lot remains on hold; the adjustment is not recorded as a verified solution.'),
   ('B63','100','6','six','Youssef','housings','uneven gaps','Youssef checked 100 housings from lot B63 at 07:40 and recorded six uneven gaps. A guide was changed at 10:15. No post-change measurements are recorded. Youssef will provide a verification update by 15:30. The lot is on hold, and the cause has not been confirmed.'),
   ('E91','80','2','two','Heba','boards','power failures','Heba inspected 80 boards from lot E91 at 09:00 and observed two power failures. A connector setting was changed at 11:20. The follow-up trial has not yet started. Heba owns the update due at 16:00. No effectiveness result or release approval is recorded; the lot remains on hold.')],
  request='Please confirm whether the follow-up check has taken place and provide its actual result when available. Keep the completed change separate from the verification still pending. This update does not establish that the change solved the problem or authorize release.',
  grammar_q=['Correct the question: Did the team inspected the next sample?','Did the team inspect the next sample?'],
  boundary_q=['Does after establish timing or a proven cause? Write timing or proven cause.','timing']),
 dict(id='requests',title='A specific supplier request',ar='طلب واضح من المورد',
  objective='Ask for scope, an owner and an update without inventing a commitment.',
  objective_ar='تطلب النطاق والمسؤول والتحديث بدون اختراع التزام.',
  concept='A useful request says what evidence is missing and who should confirm it. Be polite without becoming vague. Could you confirm the affected stock? is more useful than Please do the needful. A proposed deadline is not an accepted commitment. If a deadline has not been agreed, ask whether it is feasible. Keep sorting at one warehouse separate from coverage at the customer. End with a specific response you need, not a release promise.',
  concept_ar='حدد المطلوب من الرد: نطاق أو مسؤول أو موعد. الموعد المقترح مش التزام متفق عليه. والفرز في مخزن واحد مش دليل على حماية مخزون العميل.',
  grammar=[['Could you plus base verb','Could you confirm the scope? uses confirm, not confirmed. Please could you identify an owner? requests an action without claiming that anyone has accepted it.','بعد Could you الفعل في المصدر. الطلب مش معناه إن الشخص وافق على التنفيذ.'],['By a time versus at a time','An update by 14:00 means no later than that time. A meeting at 14:00 starts then. Label a suggested deadline as proposed until it is accepted.','by تحدد آخر وقت، وat تحدد وقت الحدث. وضح إن الموعد مقترح لو مش متفق عليه.']],
  vocabulary=[['affected stock','المخزون المتأثر','Stock potentially within the stated issue scope.'],['containment scope','نطاق الاحتواء','Where the temporary protection applies.'],['action owner','مسؤول الإجراء','The person responsible for a stated action.'],['proposed deadline','موعد مقترح','A requested time, not yet an accepted commitment.'],['confirm feasibility','تأكيد إمكانية التنفيذ','Say whether the requested timing can be met.']],
  examples=['Could you confirm whether customer stock is included?','Please identify the sorting owner.','Could you send an update by 14:00, or propose a feasible time?','Sorting is planned; it has not been confirmed as complete.'],
  mistake=['You agreed to protect all customer stock by 14:00.','Please confirm the customer-stock scope and whether an update by 14:00 is feasible.','A request cannot be reported as an agreement that does not exist.'],
  cases=[
   ('S46','140','8','eight','Amal','panels','damaged corners','Amal recorded eight damaged corners among 140 sampled panels from lot S46. Sorting is planned in Warehouse C, but it has not started. Customer-stock coverage is unknown. The supplier has not named a sorting owner. Amal proposes an update by 14:00; the supplier has not accepted that time. The lot remains on hold.'),
   ('K72','200','9','nine','Karim','labels','unreadable codes','Karim found nine unreadable codes among 200 sampled labels from lot K72. The supplier proposes sorting its local stock. No customer-stock trace is available, and no sorting owner is recorded. Karim requests an update by 11:30, but that timing is not agreed. The lot remains on hold.'),
   ('D35','110','5','five','Reem','cartons','missing labels','Reem found five missing labels among 110 sampled cartons from lot D35. Sorting has started in Warehouse A only. No evidence covers customer stock. A sorting owner has not been confirmed. Reem proposes an update by 15:00 and needs the supplier to confirm feasibility. The hold remains in force.')],
  request='Could you confirm the containment scope, identify its owner and tell us whether the proposed update time is feasible? If it is not, please propose a time you can meet. Please distinguish local sorting from customer-stock coverage. This request does not promise release or report an accepted deadline.',
  grammar_q=['Correct the request: Could you confirmed the scope?','Could you confirm the scope?'],
  boundary_q=['Is the requested update time agreed or proposed?','proposed']),
 dict(id='balanced-update',title='A proportionate containment and CAPA update',ar='تحديث احتواء وCAPA متزن',
  objective='Acknowledge a positive result, state its limit and request the next review.',
  objective_ar='تذكر النتيجة الإيجابية وحدودها وتطلب المراجعة التالية.',
  concept='A positive initial result matters, but it may cover only part of the required evidence. Use although or however to show that contrast. State the condition next to your recommendation. If the agreed review is incomplete, recommend completing it rather than announcing closure. Separate containment, implementation and effectiveness. Your update should help the authorized reviewer understand what is known and what remains open, not replace that reviewer with an unsupported approval.',
  concept_ar='النتيجة الأولية الإيجابية مهمة، لكنها مش كل دليل الفاعلية. وضح المقارنة والشرط بجوار التوصية، وافصل الاحتواء عن التنفيذ والفاعلية وقرار الإغلاق.',
  grammar=[['Although joins a supported contrast','Although the first sample passed, monitoring remains open. Although does not cancel the positive result; it limits what can be concluded from it.','although بتربط النتيجة الإيجابية بحدودها، مش بتنفي النتيجة نفسها.'],['A conditional next step','If the remaining evidence is complete, the authorized reviewer can consider closure. This is not the same as Closure has been approved.','الشرط بيوضح إيه المطلوب قبل النظر في الإغلاق. مش إعلان إن الإغلاق اتوافق عليه.']],
  vocabulary=[['initial evidence','دليل أولي','An early recorded result, not every required result.'],['monitoring period','فترة المتابعة','The agreed interval for collecting follow-up evidence.'],['effectiveness review','مراجعة الفاعلية','A review of whether the action achieved its intended result.'],['closure approval','اعتماد الإغلاق','A separate authorized decision.'],['conditional recommendation','توصية مشروطة','A proposed next step that depends on stated evidence.']],
  examples=['Although the first 130 units passed, the review remains open.','Sorting protects the stated stock temporarily.','If the agreed monitoring evidence is complete, the reviewer can consider closure.','No closure approval is recorded.'],
  mistake=['The first sample passed, therefore CAPA closure is approved.','The initial result is positive, but closure remains subject to the agreed review.','A passed sample does not grant decision authority or establish sustained effectiveness.'],
  cases=[
   ('C86','130','0','zero','Dina','units','failures','For CAPA C86, a fixture was replaced. The next 130 units passed the dimensional check; zero failures were recorded in that sample. The agreed three-week monitoring period is still open. Sorting of held stock continues. Dina owns the effectiveness review. No closure or shipment approval is recorded.'),
   ('A53','160','0','zero','Tarek','units','failures','For CAPA A53, a work guide was revised. The next 160 units passed the label check, with zero recorded failures. The agreed two-week monitoring period is incomplete. Containment remains active for the identified stock. Tarek owns the effectiveness review. No closure decision has been approved.'),
   ('F29','95','0','zero','Hana','units','failures','For CAPA F29, a locating pin was replaced. All 95 units in the next checked sample passed, with zero recorded failures. The four-week monitoring period has not ended. Customer-stock coverage remains unverified. Hana owns the effectiveness review. Neither closure nor shipment approval is recorded.')],
  request='Although the initial check is positive, it does not establish effectiveness throughout the agreed monitoring period. Please identify the remaining evidence and confirm the review plan. If that evidence is complete, the authorized reviewer can consider the next decision. This note itself does not grant closure or shipment approval.',
  grammar_q=['Complete with Although or Therefore: ___ the first sample passed, monitoring remains open.','Although'],
  boundary_q=['Is closure approved or pending in this record?','pending'])
]



GRAMMAR_VARIANTS={
 'observations':[
  ['Correct the agreement: The covers was inspected.','The covers were inspected.'],
  ['Correct the agreement: One carton were held.','One carton was held.'],
  ['Separate grammar example. Correct the agreement: Three parts was checked.','Three parts were checked.']],
 'chronology':[
  ['Correct the question: Did the team inspected the next sample?','Did the team inspect the next sample?'],
  ['Complete with has or have: The next sample ___ not yet been checked.','has'],
  ['Complete with has or have: ___ the follow-up trial started?','Has']],
 'requests':[
  ['Correct the request: Could you confirmed the scope?','Could you confirm the scope?'],
  ['Make this a Could you question: Please identify an owner.','Could you identify an owner?'],
  ['Complete with by or at: Please send an update ___ 15:00.','by']],
 'balanced-update':[
  ['Complete with Although or Therefore: ___ the first sample passed, monitoring remains open.','Although'],
  ['Complete with If or Although: ___ the review is complete, the authorized reviewer can consider closure.','If'],
  ['Complete with has or have: Closure ___ not been approved.','has']]
}
BOUNDARY_VARIANTS={
 'observations':[
  ['Is the cause established or unverified?','unverified'],
  ['Does the sampled finding establish that every untested carton failed? Write yes or no.','no'],
  ['Does the supplier suggestion establish the cause? Write yes or no.','no']],
 'chronology':[
  ['Does after establish timing or a proven cause? Write timing or proven cause.','timing'],
  ['Are post-change measurements recorded? Write yes or no.','no'],
  ['Does the recorded change alone prove effectiveness? Write yes or no.','no']],
 'requests':[
  ['Is the requested update time agreed or proposed?','proposed'],
  ['Is customer-stock coverage known or unknown?','unknown'],
  ['Does Warehouse A sorting establish customer-stock coverage? Write yes or no.','no']],
 'balanced-update':[
  ['Is closure approved or pending in this record?','pending'],
  ['Do zero initial failures prove effectiveness throughout the full period? Write yes or no.','no'],
  ['Is customer-stock coverage verified or unverified?','unverified']]
}

def catalog():
    out=[]
    steps=[('learn','Understand and build','افهم وابني الصياغة'),('guided','Draft, compare and revise','اكتب وقارن وراجع'),('transfer','Use a fresh case','طبق على حالة جديدة')]
    previous=None
    for order,m in enumerate(MODULES,1):
        for stage,(step,label,ar) in enumerate(steps):
            lot,total,count,word,owner,item,defect,record=m['cases'][stage]
            uid=f"work-writing-{m['id']}-{step}"
            task=f"Write a 60-180 word workplace update for {lot}. Preserve the recorded quantities, scope and status. Name {owner}. "
            task+=['Explain the difference between a recorded finding and an unsupported conclusion.','Make a first draft, compare the model, then revise one specific point.','Use the new record without borrowing facts or names from the earlier case. The model stays hidden until a first draft has been saved.'][stage]
            model=record+' '+m['request']
            grammar_q=GRAMMAR_VARIANTS[m['id']][stage];boundary_q=BOUNDARY_VARIANTS[m['id']][stage]
            u=dict(id=uid,level='B1/B2',title=f"{order}.{stage+1} {m['title']} · {label}",title_ar=f"{order}.{stage+1} {m['ar']} · {ar}",
                module_id=m['id'],module_title=m['title'],module_title_ar=m['ar'],module_order=order,step=step,step_label=label,step_label_ar=ar,
                requires_unit_id=previous,requires_stage='revised' if step=='transfer' else 'first',content_version=VERSION,rubric_version=RUBRIC,
                objective=m['objective'],objective_ar=m['objective_ar'],record=record,
                record_ar='سجل خيالي مختلف عن الحالات السابقة. راجع العدد المفحوص والنتيجة والحالة وأي موعد مقترح أو دليل منتظر؛ ما تضفش حقائق من عندك.',
                concept=m['concept'],concept_ar=m['concept_ar'],vocabulary=deepcopy(m['vocabulary']),grammar=deepcopy(m['grammar']),examples=deepcopy(m['examples']),mistake=deepcopy(m['mistake']),
                listening_script=[dict(speaker='Engineer',text=record),dict(speaker='Reviewer',text='What is recorded, what is still unknown, and what evidence should be requested next?')],
                questions=[['What is the record identifier?',[lot],'Preserve the identifier of this case.','استخدم كود الحالة دي مش الحالة السابقة.'],['How many items were checked in the stated sample? Use numerals.',[total],'Keep the inspected denominator, not only the defect count.','استخدم العدد المفحوص، مش عدد العيوب بس.'],[grammar_q[0],[grammar_q[1]],m['grammar'][0][1],m['grammar'][0][2]],[boundary_q[0],[boundary_q[1]],m['concept'],m['concept_ar']]],
                task=task,task_ar='اكتب من 60 إلى 180 كلمة من وقائع الحالة فقط. وضح الدليل والحدود والخطوة التالية. الحفظ يسجل تدريبك، مش اعتمادا لصحة اللغة أو القرار.',model=model,
                annotate=['The source facts are preserved without extending their scope.','The update separates the recorded result from the evidence still needed.','The final request does not invent an agreement or approval.'],
                min_words=60,max_words=180,criteria=[dict(id='length',label='Stay within 60-180 words',kind='word_range',minimum=60,maximum=180),dict(id='facts',label='Include the case identifier, inspected count and named person',kind='all_tokens',values=[lot,total,owner]),dict(id='quantity',label='Include the recorded finding count',kind='any_phrase',values=[count,word]),dict(id='request',label='Include a request or conditional next step',kind='any_phrase',values=['please','could you','if'])],
                revision_prompt='Save a first draft, compare evidence and revise. Say what changed and what still needs review. Parallel-case performance is informal practice, not a validated transfer or CEFR score.',
                revision_prompt_ar='احفظ مسودة أولى، وقارن الدليل وعدل. اشرح التغيير واللي لسه محتاج مراجعة. الحالة الجديدة تدريب غير معتمد، مش درجة انتقال تعلم أو CEFR.')
            out.append(u);previous=uid
    return dict(version=VERSION,note=NOTE,units=out)

CATALOG=catalog()
