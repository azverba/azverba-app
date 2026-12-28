import json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def choice(id,question,question_ar,options,correct,why,why_ar):
 return dict(id=id,question=question,question_ar=question_ar,options=[dict(id=str(i),text=t) for i,t in enumerate(options)],correct_option=str(correct),feedback=why,feedback_ar=why_ar)
def dialogue(*turns): return [dict(speaker=s,text=t) for s,t in turns]
unit={
 'id':'failure-analysis-listen-reconcile-08','version':'failure-analysis-1','status':'LOCAL_CANDIDATE_NOT_RELEASED',
 'title':'Failure analysis: reconcile the spoken correction before reporting',
 'title_ar':'تحليل الأعطال: اسمع التصحيح واكتب التقرير',
 'domain':'Failure Analysis','level':'Unvalidated intermediate working-English practice, not a CEFR placement',
 'purpose':'Preserve unique-unit counts, test conditions and uncertainty when a spoken update corrects a preliminary written record.',
 'purpose_ar':'تحافظ على عدد الوحدات المختلفة وظروف الاختبار وحدود المعرفة لما تحديث مسموع يصحح سجل مبدئي.',
 'disclaimer':'All people, lots and results are fictional. Language practice only, not a test procedure, release decision or technical advice.',
 'disclaimer_ar':'الأشخاص والدفعات والنتائج خيالية. تدريب لغة فقط، مش إجراء اختبار أو قرار استخدام أو نصيحة فنية.',
 'prerequisite':'Read a short record and distinguish an observation from a suspected cause. No asserted prior mastery or automatic level promotion.',
 'flow':[
  {'id':'prepare','mode':'read','purpose':'Read the preliminary record and identify what the count represents.'},
  {'id':'listen','mode':'existing_device_playback','purpose':'Hear a new correction and follow-up, not a repetition of the written passage. Record answers before opening the transcript.'},
  {'id':'reconcile','mode':'controlled_questions','purpose':'Explain which earlier claim changed and which uncertainties remain.'},
  {'id':'language','mode':'worked_contrast','purpose':'Compare a condition-limited finding with an unsupported causal claim.'},
  {'id':'write','mode':'original_writing_then_self_review','purpose':'Write from both sources before opening the model. Save first and revised versions separately when supported.'},
  {'id':'transfer','mode':'different_case','purpose':'Use a new record and spoken update. No example before first response; help remains allowed but recorded as exposure, not failure.'},
  {'id':'delayed','mode':'independent_revisit','purpose':'Return after a learner-chosen gap with a third case. Do not label a same-session retry as delayed or independent.'}
 ],
 'vocabulary':[
  {'term':'failure entry','arabic':'قيد لواقعة فشل','meaning':'One logged event; several entries may concern the same unit.','example':'The preliminary log contains four failure entries.'},
  {'term':'distinct unit','arabic':'وحدة مختلفة','meaning':'A separately identified item, counted once in a unit total.','example':'The four entries concern three distinct boards.'},
  {'term':'reproduce a fault','arabic':'تكرر ظهور العطل في الاختبار','meaning':'Observe the fault again under stated conditions; this alone does not identify its cause.','example':'The fault was reproduced on two retested boards.'},
  {'term':'under the recorded conditions','arabic':'في الظروف المسجلة','meaning':'Limits a statement to the conditions actually covered.','example':'Both boards failed under the recorded cold conditions.'},
  {'term':'preliminary result','arabic':'نتيجة مبدئية','meaning':'A result that may need checking or correction.','example':'The preliminary count included a duplicate entry.'},
  {'term':'failure mechanism','arabic':'آلية حدوث الفشل','meaning':'How the failure occurs; a sequence of events is not by itself a verified explanation.','example':'The failure mechanism has not been established.'}
 ],
 'grammar':[
  {'contrast':'after is not because of','explanation':'After locates an event in time. Because of asserts a reason. Do not change one to the other without evidence.','explanation_ar':'after بترتب الأحداث زمنيًا. because of بتقرر السبب. ما تبدّلش الأولى بالتانية من غير دليل.','unsafe':'The boards failed because the cold damaged their components.','safer':'Three boards failed during the cold check; the mechanism has not been established.'},
  {'contrast':'events versus distinct items','explanation':'Four failure entries does not necessarily mean four failed boards. Preserve the thing being counted.','explanation_ar':'أربع مرات فشل مسجلة مش لازم معناها أربع لوحات مختلفة. سمّي الحاجة اللي بتعدها.','unsafe':'Four different boards failed.','safer':'Four entries were logged, but one duplicated an earlier entry. Three distinct boards were affected.'},
  {'contrast':'did not recur versus cannot recur','explanation':'A limited observation does not guarantee a future outcome. Use the stated conditions and retest scope.','explanation_ar':'عدم تكرار العطل في فحص محدود مش ضمان للمستقبل. اذكر الظروف والعدد اللي اتعاد فحصه.','unsafe':'The fault cannot happen at room temperature.','safer':'The boards started in the initial room-temperature check. This does not establish that the fault cannot recur.'}
 ],
 'worked_case':{
  'id':'FA-R17','reading_title':'Preliminary log, before the spoken correction',
  'reading':'Sara checked 24 power boards from returned lot R17. All 24 started once at room temperature. The preliminary cold-check log contains four failure entries. The number of distinct affected boards has not yet been confirmed. No failure mechanism or release decision is recorded.',
  'reading_ar_support':'سجل مبدئي: 24 لوحة، وأربع قيود فشل، لكن عدد اللوحات المختلفة المتأثرة لسه مش متأكد. اسمع التصحيح بدل ما تفترض إن كل قيد لوحة جديدة.',
  'audio':dialogue(('Sara','Update on R17. One of the four failure entries was a duplicate. Three different boards failed during the cold check, not four.'),('Omar','Were all three checked again?'),('Sara','No. We repeated the cold check on two of those three boards. Both failed again. The third has not been retested. The initial room-temperature result is unchanged.'),('Omar','Do we know the cause?'),('Sara','Not yet. The condition log is still under review. We have no recorded release decision. Please ask who will review the log and propose the next update time.')),
  'facts':{'sample_units':24,'preliminary_failure_entries':4,'duplicate_entries':1,'distinct_affected_units':3,'cold_retested_units':2,'repeat_failures':2,'affected_units_not_retested':1,'cause_verified':False,'release_recorded':False,'update_time_agreed':False},
  'questions':[
   choice('count','What is the corrected number of distinct affected boards?','إيه العدد المصحح للوحات المختلفة المتأثرة؟',['2','3','4','24'],1,'Three distinct boards. Four was the number of entries before removing the duplicate.','ثلاث لوحات مختلفة. الأربعة كانوا عدد القيود قبل تصحيح التكرار.'),
   choice('retest','Which statement describes the repeated cold check?','أنهي جملة بتوصف إعادة الفحص البارد؟',['All 24 boards were checked again.','All three affected boards passed.','Two affected boards were checked again and both failed.','Only the duplicate entry was retested.'],2,'Two of the three affected boards were retested. Both failed again; the third was not retested.','اتعاد الفحص لاثنتين من الثلاثة وفشلوا تاني. الثالثة لسه ما اتفحصتش تاني.'),
   choice('denominator','What does 24 refer to?','العدد 24 بيشير لإيه؟',['Failure events','Initially checked boards','Boards retested in the cold','Confirmed root causes'],1,'Twenty-four is the original checked sample, not the retest count or the failure-entry count.','24 حجم العينة الأصلية، مش عدد إعادة الفحص ولا قيود الفشل.'),
   choice('cause','What has the spoken update established about the cause?','التحديث المسموع أثبت إيه بخصوص السبب؟',['Cold damaged the components.','A supplier caused the failure.','The failure mechanism remains unverified.','Room temperature permanently fixes the fault.'],2,'Reproducing a fault under conditions does not identify its mechanism. The log is still under review.','تكرار العطل في ظروف محددة مش تحديد لآليته. السجل لسه بيتراجع.'),
   choice('correct','Which correction should appear in the report?','إيه التصحيح اللي لازم يظهر في التقرير؟',['Change 24 sampled boards to 24 failures.','Explain that four entries concern three distinct boards.','Remove the room-temperature result because it was not repeated.','State that all affected boards passed the repeat check.'],1,'Keep the original sample and the correction. Do not silently turn entries into unique boards.','حافظ على العينة الأصلية ووضح التصحيح. ما تحوّلش عدد القيود لعدد لوحات مختلفة.'),
   choice('request','Which next step is supported by the update?','إيه الخطوة التالية اللي التحديث طلبها فعلًا؟',['Record an agreed deadline of 14:00.','Approve lot R17 for shipment.','Ask for the log-review owner and a proposed next update time.','Confirm that the log review is complete.'],2,'The owner and update time are requested, not already agreed. No release is recorded.','المسؤول والميعاد لسه مطلوبين، مش متفق عليهم. ومفيش قرار استخدام مسجل.')
  ],
  'writing_prompt':'Write an 80–140 word update for the quality manager. Reconcile the preliminary log and spoken correction. Include the sample, distinct affected count, limited repeat check, remaining uncertainty and the specific request. Do not invent an owner, agreed deadline, mechanism or release.',
  'writing_prompt_ar':'اكتب تحديث من 80 إلى 140 كلمة لمدير الجودة. اجمع السجل المبدئي والتصحيح المسموع، واحفظ العينة والتكرار وحدود إعادة الفحص. ما تخترعش سبب أو موافقة أو مسؤول أو ميعاد متفق عليه.',
  'model':'Subject: R17 cold-check update and record correction\n\nSara initially checked 24 power boards from returned lot R17. All started once at room temperature. The preliminary cold-check log listed four failure entries, but one was a duplicate. Three distinct boards were affected. Two of these three were checked again under the cold conditions, and both failed again. The third has not been retested. These observations do not establish the failure mechanism. The condition log is still under review, and no release decision is recorded. Please confirm who will review the log and propose a time for the next update.',
  'model_note':'One possible response, not a required phrase match or a guaranteed technical conclusion.'
 },
 'transfer_case':{
  'id':'FA-D28','reading':'Lina checked 40 display modules from lot D28. All displayed an image during the initial stationary check. A later vibration-check log lists five image-loss events. The distinct-unit count has not yet been checked. No release decision is recorded.',
  'audio':dialogue(('Lina','Correction for D28: five events involved three different modules. One module lost its image three times. The other two lost it once each.'),('Reviewer','Have you repeated the vibration check on all three?'),('Lina','No. One of the three was checked again and the image loss recurred. The other two have not been retested. A connector issue is only a hypothesis; no mechanism has been established. Please request a review owner and a proposed update time.')),
  'facts':{'sample_units':40,'failure_events':5,'distinct_affected_units':3,'vibration_retested_units':1,'repeat_failures':1,'affected_units_not_retested':2,'cause_verified':False,'release_recorded':False},
  'questions':[
   choice('events','How many distinct modules account for the five events?','خمس مرات فقد الصورة كانوا في كام وحدة مختلفة؟',['1','2','3','5'],2,'Three modules: three events on one, plus one event on each of two others.','ثلاث وحدات: ثلاث مرات في واحدة، ومرة في كل واحدة من وحدتين تانيين.'),
   choice('limit','What remains outside the repeated vibration check?','إيه اللي لسه خارج إعادة فحص الاهتزاز؟',['The two affected modules that were not retested','All three affected modules','Only the original log','Nothing; all 40 were retested'],0,'Only one affected module was retested. The other two remain outside that repeat result.','اتعاد الفحص لوحدة واحدة من المتأثرين. نتيجة الإعادة ما تشملش الوحدتين الباقيين.'),
   choice('hypothesis','How should a connector issue be described?','توصف احتمال مشكلة الموصل إزاي؟',['Confirmed root cause','Verified corrective action','A hypothesis, not an established mechanism','A reason to release all stock'],2,'The update explicitly calls it a hypothesis. Preserve that uncertainty.','التحديث سماه فرضية بوضوح. حافظ على عدم اليقين ده.')
  ],
  'writing_prompt':'Write a new 80–140 word manager update from D28 only, before seeing any model. Include events versus distinct modules, the limited repeat result, the hypothesis and the requested next step. Do not reuse R17 names, numbers or test conditions.',
  'model':None,
  'review_facts':['40 modules initially checked; five events across three modules','One affected module retested; image loss recurred','Two affected modules not retested','Connector issue is a hypothesis; no established mechanism or release','Request a review owner and proposed update time'],
  'review_facts_visibility':'after_first_response'
 },
 'delayed_case':{
  'id':'FA-P39','schedule':'Learner-chosen later session; an authoring suggestion is at least two days. Not an evidence-based spacing optimum or an automatic reminder.',
  'reading':'A preliminary note for lot P39 records 18 power boards checked once under steady input conditions. All started. A later interrupted-input check logged six failed-start events; the distinct-unit count is pending. No cause or release decision is recorded.',
  'audio':dialogue(('Engineer','The six events came from four different boards. One board failed three times; the other three failed once each.'),('Reviewer','What did the repeat check show?'),('Engineer','We repeated the interrupted-input check on two of the four affected boards. One failed again and one started. The other two have not been retested. The result does not establish a mechanism. The condition log still needs review. Please request the review owner and a proposed update time.')),
  'facts':{'sample_units':18,'failure_events':6,'distinct_affected_units':4,'retested_units':2,'repeat_failures':1,'repeat_starts':1,'affected_units_not_retested':2,'cause_verified':False,'release_recorded':False},
  'prompt':'Without reopening an earlier model, produce a concise update reconciling both sources. Afterwards explain one statement you deliberately did not make and why. If you used help, record it; this remains useful practice, but is not an independent attempt.',
  'prompt_ar':'من غير ما تفتح مثال قديم، اكتب تحديث يجمع المصدرين. بعده وضّح جملة تجنبت تقولها وسببك. لو استعنت بمساعدة سجّل ده؛ التدريب لسه مفيد، لكنه مش محاولة مستقلة.',
  'model':None
 },
 'self_review':[
  {'criterion':'Record reconciliation','question':'Did I distinguish events/entries from distinct affected units and preserve the corrected count?'},
  {'criterion':'Scope','question':'Did I distinguish the initial sample, affected units and retested subset?'},
  {'criterion':'Meaning','question':'Did I keep a condition-limited observation separate from a causal explanation?'},
  {'criterion':'Status','question':'Did I preserve what is unverified, not retested and not approved?'},
  {'criterion':'Audience and action','question':'Can the manager identify the evidence gap and the requested next step without reading invented facts?'},
  {'criterion':'Language','question':'Are the subject, verb and thing being counted clear? Did I use after, during or under without turning them into because of?'}
 ],
 'assessment_limits':{'controlled_questions':'Only these question answers can be deterministically checked. No CEFR or free-writing grade.','original_writing':'Learner self-review only at this stage; no validated automatic judgment.','exposure':'Transcript, hints, answer feedback and model exposure must be visible as separate help signals. Missing historical metadata stays unknown.','independence':'A different case is transfer practice, not proof of delayed independent use or mastery.','completion':'Do not mark the unit passed from opening content, playing audio or saving text alone.'},
 'implementation_acceptance':{'not_implemented':['App renderer and first-answer transcript gate','Existing-device playback and replay usability','Accessible no-audio/transcript alternative without penalty','Account-scoped drafts, save/revision and exposure wiring','EN/AR mobile/web visual checks','Physical-device playback checks','Delayed-session state and independent-use interpretation'], 'storage_rule':'No new schema or account changes. Evaluate existing draft/snapshot fields first. Unknown exposure remains unknown.','cost':{'new_service':False,'new_key':False,'new_recurring_cost':False,'existing_playback_required':True,'offline_content_possible':True,'cloud_save_requires_network':True,'audio_voice_availability':'Device-dependent; not yet verified for this unit.'}},
 'design_sources':[
  'https://www.teachingenglish.org.uk/professional-development/teachers/teaching-knowledge-database/n-p/process-writing',
  'https://www.coe.int/en/web/common-european-framework-reference-languages/classroom-assessment',
  'https://ies.ed.gov/ncee/wwc/Docs/practiceguide/wwc_secondary_writing_110116.pdf'
 ],
 'source_limit':'Sources inform instructional design, not validation of this unit or its original fictional quality-engineering scenarios. Much of the writing evidence concerns school learners, not adult EFL software.'
}
unit['self_review_ar']=['هل فرقت بين عدد الوقائع وعدد الوحدات المختلفة وحافظت على التصحيح؟','هل فصلت العينة الأصلية والوحدات المتأثرة والجزء اللي اتعاد فحصه؟','هل وصفت ظروف ظهور العطل من غير ما تحولها لسبب مؤكد؟','هل حافظت على اللي لسه مش معروف أو ما اتفحصش تاني أو ما اتوافقش عليه؟','هل المدير يقدر يحدد نقص الدليل والخطوة المطلوبة من غير حقائق مختلقة؟','هل الفاعل والفعل والحاجة اللي بتتعد واضحين؟ هل حافظت على الفرق بين after وbecause of؟']
unit['transfer_case']['writing_prompt_ar']='اكتب تحديث جديد من 80 إلى 140 كلمة للمدير من وقائع D28 فقط. فرّق بين مرات العطل والوحدات المختلفة، وحدد حدود إعادة الفحص والفرضية والخطوة المطلوبة. ما تستخدمش أسماء أو أرقام R17.'
unit['transfer_case']['review_facts_ar']=['40 وحدة اتفحصت في البداية؛ خمس مرات فقد صورة في ثلاث وحدات مختلفة.','اتعاد فحص وحدة واحدة من المتأثرين واتكرر فقد الصورة.','وحدتين متأثرتين لسه ما اتفحصوش تاني.','مشكلة الموصل فرضية، مش آلية مؤكدة، ومفيش قرار استخدام مسجل.','اطلب مسؤول مراجعة وميعاد مقترح للتحديث.']
unit['delayed_case']['review_facts']=['18 boards initially checked; six events across four distinct boards','Two affected boards retested: one failed and one started','Two affected boards not retested','No established mechanism or recorded release decision','Ask for the review owner and a proposed update time']
unit['delayed_case']['review_facts_ar']=['18 لوحة اتفحصت في البداية؛ ست مرات فشل في أربع لوحات مختلفة.','اتعاد فحص لوحتين متأثرتين: واحدة فشلت وواحدة اشتغلت.','لوحتين متأثرتين لسه ما اتفحصوش تاني.','مفيش آلية فشل مؤكدة أو قرار استخدام مسجل.','اطلب مسؤول مراجعة وميعاد مقترح للتحديث.']
unit['delayed_case']['writing_prompt']=unit['delayed_case']['prompt']+' Write 80–140 words.'
unit['delayed_case']['writing_prompt_ar']=unit['delayed_case']['prompt_ar']+' اكتب من 80 إلى 140 كلمة.'
unit['implementation_acceptance']['not_implemented']=['Physical-phone playback and installed-voice acceptance','Cross-device sync for this separate local unit, intentionally not added','Validated free-writing grading or learning-effectiveness evidence','Release packaging, deployment and downloaded-back delivery verification at this local candidate checkpoint']
encoded=json.dumps(unit,ensure_ascii=False,indent=2)+'\n'
for relative in ['backend/app/content/failure_analysis08.json','web/lib/failure_analysis08.json']:
 (ROOT/relative).write_text(encoded)
print('Wrote matching local candidate content for both clients; not released.')
