package com.qenglish.app

/**
 * Reference: his own sheets, written here, for the desk.
 *
 * Nothing on this screen is copied from a standard: the tables are our own, built from the rules
 * his plant works to (ISO 2859-1 level II at AQL 0.65, WI-QA-01, IPC-A-610 class 2), the wording
 * is ours, and the standard itself is named only as the source of the rule. It is all local data,
 * so it reads offline and costs nothing.
 */
enum class RefCategory(val key: String, val en: String, val ar: String) {
    SAMPLING("sampling", "Sampling", "العينات"),
    DEFECTS("defects", "Defects", "العيوب"),
    NCR("ncr", "NCR", "الـNCR"),
    EIGHT_D("8d", "8D", "8D"),
}

data class RefRow(val a: String, val aAr: String, val b: String, val bAr: String, val c: String = "", val cAr: String = "")

data class RefSheet(
    val id: String,
    val category: RefCategory,
    val titleEn: String,
    val titleAr: String,
    val introEn: String,
    val introAr: String,
    val headA: String,
    val headAAr: String,
    val headB: String,
    val headBAr: String,
    val headC: String = "",
    val headCAr: String = "",
    val rows: List<RefRow>,
    val notesEn: List<String> = emptyList(),
    val notesAr: List<String> = emptyList(),
    /** A lookup table read in columns, rather than a step list read as prose. */
    val compact: Boolean = false,
) {
    /** Everything the search box looks at, in both languages. */
    val haystack: String
        get() =
            (listOf(titleEn, titleAr, introEn, introAr) +
                rows.flatMap { listOf(it.a, it.aAr, it.b, it.bAr, it.c, it.cAr) } +
                notesEn + notesAr).joinToString(" ").lowercase()
}

object RefSearch {
    fun filter(sheets: List<RefSheet>, query: String, category: RefCategory?): List<RefSheet> {
        val q = query.trim().lowercase()
        return sheets.filter { sheet ->
            (category == null || sheet.category == category) &&
                (q.isEmpty() || sheet.haystack.contains(q))
        }
    }
}

private fun aqlRows(): List<RefRow> =
    AQL_LADDER.map { plan ->
        RefRow(
            a = "${"%,d".format(plan.minLot)}–${"%,d".format(plan.maxLot)}",
            aAr = "${"%,d".format(plan.minLot)}–${"%,d".format(plan.maxLot)}",
            b = plan.code,
            bAr = plan.code,
            c = "${plan.sample} · ${plan.acRe}",
            cAr = "${plan.sample} · ${plan.acRe}",
        )
    }

val REF_SHEETS: List<RefSheet> =
    listOf(
        RefSheet(
            id = "aql",
            compact = true,
            category = RefCategory.SAMPLING,
            titleEn = "The AQL table you use",
            titleAr = "جدول الـAQL اللي بتستخدمه",
            introEn = "ISO 2859-1, general level II, AQL 0.65, single sampling, normal inspection. Read the lot size, take the code, then the sample and the accept/reject numbers.",
            introAr = "ISO 2859-1، مستوى التفتيش العام II، AQL 0.65، عينة واحدة، تفتيش عادي. اقرا حجم اللوط، خد الحرف، وبعده حجم العينة وأرقام القبول والرفض.",
            headA = "Lot size",
            headAAr = "حجم اللوط",
            headB = "Code",
            headBAr = "الحرف",
            headC = "Sample · accept/reject",
            headCAr = "العينة · اقبل/ارفض",
            rows = aqlRows(),
            notesEn =
                listOf(
                    "Accept at or under the accept number; reject at the reject number. There is no \"between\".",
                    "A critical defect has zero acceptance, whatever this table says.",
                    "Classes are counted separately: majors against the major plan, minors against the minor plan.",
                ),
            notesAr =
                listOf(
                    "اقبل لو العدد في حدود رقم القبول؛ ارفض عند رقم الرفض. مفيش \"بين الاتنين\".",
                    "العيب الـcritical قبوله صفر، مهما كان الجدول بيقول.",
                    "كل فئة بتتحسب لوحدها: الـmajor على خطة الـmajor، والـminor على خطة الـminor.",
                ),
        ),
        RefSheet(
            id = "classes",
            compact = true,
            category = RefCategory.DEFECTS,
            titleEn = "Critical, major, minor",
            titleAr = "critical و major و minor",
            introEn = "The class decides the acceptance number before the count does. Say the class out loud when you record the defect.",
            introAr = "الفئة هي اللي بتحدد رقم القبول قبل العدد. قول الفئة بصوت واضح وإنت بتسجل العيب.",
            headA = "Class",
            headAAr = "الفئة",
            headB = "What it means",
            headBAr = "معناها",
            headC = "From a TV plant",
            headCAr = "من مصنع تلفزيونات",
            rows =
                listOf(
                    RefRow("Critical", "Critical", "Safety, regulation, or the product cannot work at all. Zero acceptance.", "أمان أو قانون أو المنتج مش شغال خالص. قبول صفر.", "Exposed mains wiring, a short between live parts, a missing earth, a sharp edge that cuts.", "أسلاك كهربا مكشوفة، قصر بين أجزاء حاملة للتيار، أرضي ناقص، حرف حاد بيجرح."),
                    RefRow("Major", "Major", "The customer would return it: it does not work as sold, or it is visibly wrong.", "العميل هيرجعه: مش شغال زي ما اتباع، أو غلط بشكل ظاهر.", "Dead board, wrong model label, a deep scratch on the visible face, a terminal that pushes back.", "بوردة ميتة، ليبل موديل غلط، خدش غويط على الوش الظاهر، طرف بيرجع لورا."),
                    RefRow("Minor", "Minor", "Cosmetic or slight: no effect on function or sale.", "شكلي أو بسيط: مفيش تأثير على الوظيفة أو البيع.", "Light orange peel inside the boundary sample, a hidden sink mark, print 0.5 mm off centre.", "قشرة برتقال خفيفة جوه عينة الحد، انخفاض مخفي، طباعة متزحزحة ٠٫٥ مم."),
                ),
            notesEn = listOf("A lot can pass on majors and still fail on minors: they are separate counts.", "If you are not sure of the class, hold it and ask. Guessing a class is how a reject becomes a return."),
            notesAr = listOf("اللوط ممكن يعدي في الـmajor ويفشل في الـminor: كل واحد عدد لوحده.", "لو مش متأكد من الفئة، علّق واسأل. التخمين في الفئة هو اللي بيحوّل الرفض لمرتجع."),
        ),
        RefSheet(
            id = "defect-words",
            compact = true,
            category = RefCategory.DEFECTS,
            titleEn = "The words for what you see",
            titleAr = "كلمات اللي بتشوفه",
            introEn = "Name the defect in English the way the supplier's quality team names it, so the NCR cannot be argued about.",
            introAr = "سمّي العيب بالإنجليزي زي ما فريق الجودة عند المورد بيسميه، عشان الـNCR ما يبقاش قابل للجدل.",
            headA = "English",
            headAAr = "إنجليزي",
            headB = "Arabic",
            headBAr = "عربي",
            headC = "Where you see it",
            headCAr = "بتشوفه فين",
            rows =
                listOf(
                    RefRow("Scratch", "Scratch", "خدش", "خدش", "Painted cover, front frame", "الغطا المطلي، الفريم"),
                    RefRow("Dent", "Dent", "انبعاج", "انبعاج", "Metal cover, bracket", "الغطا المعدني، الكتيفة"),
                    RefRow("Flash", "Flash", "زوائد", "زوائد", "Moulded plastic edges", "حواف البلاستيك"),
                    RefRow("Burr", "Burr", "شوكة معدنية", "شوكة", "Stamped metal, holes", "المعادن المخرمة والفتحات"),
                    RefRow("Short shot", "Short shot", "نقص حقن", "نقص حقن", "Plastic corners, ribs", "أركان وضلوع البلاستيك"),
                    RefRow("Sink mark", "Sink mark", "انخفاض سطحي", "انخفاض", "Thick plastic sections", "أجزاء البلاستيك السميكة"),
                    RefRow("Warping", "Warping", "التواء", "التواء", "Large frames after moulding", "الفريمات الكبيرة بعد الحقن"),
                    RefRow("Colour mismatch", "Colour mismatch", "اختلاف لون", "اختلاف لون", "Painted cover against the standard panel", "الغطا المطلي مقابل لوحة اللون"),
                    RefRow("Orange peel", "Orange peel", "قشرة برتقال", "قشرة برتقال", "Paint surface", "سطح الدهان"),
                    RefRow("Paint run", "Paint run (sag)", "سيلان دهان", "سيلان", "Vertical painted faces", "الأسطح المطلية الرأسية"),
                    RefRow("Dust inclusion", "Dust in the paint", "غبار في الدهان", "غبار", "Painted cover under light", "الغطا المطلي تحت النور"),
                    RefRow("Cold joint", "Cold joint", "لحام بارد", "لحام بارد", "Through-hole and wave solder", "اللحام الموجي والمخترق"),
                    RefRow("Solder bridge", "Solder bridge", "كوبري لحام", "كوبري لحام", "Fine-pitch IC pins", "أطراف IC المسافات الضيقة"),
                    RefRow("Insufficient solder", "Insufficient solder", "لحام غير كافي", "لحام ناقص", "Pad fillets", "لحام البادات"),
                    RefRow("Tombstone", "Tombstone", "وقوف المكون", "وقوف المكون", "Small chip components", "المكونات الصغيرة"),
                    RefRow("Wrong component", "Wrong component", "مكون غلط", "مكون غلط", "SMT placement", "تركيب SMT"),
                    RefRow("Reversed polarity", "Reversed polarity", "قطبية معكوسة", "قطبية معكوسة", "Diodes, electrolytic caps", "الدايود والمكثفات"),
                    RefRow("Lifted pad", "Lifted pad", "باد مرفوع", "باد مرفوع", "After rework", "بعد إعادة الشغل"),
                    RefRow("Terminal push-back", "Terminal push-back", "رجوع الطرف", "رجوع الطرف", "Crimped connectors", "الموصلات المجدولة"),
                    RefRow("Bent pin", "Bent pin", "طرف معوج", "طرف معوج", "Connector housings", "بيوت الموصلات"),
                    RefRow("Missing seal", "Missing seal", "سيل ناقص", "سيل ناقص", "Sealed connectors", "الموصلات المحكمة"),
                    RefRow("Misregistration", "Print misregistration", "انزياح الطباعة", "انزياح طباعة", "Rating labels", "ليبل المواصفات"),
                    RefRow("Illegible date code", "Illegible date code", "كود تاريخ غير مقروء", "كود تاريخ غير مقروء", "Labels and cartons", "الليبل والكراتين"),
                    RefRow("Crushed carton", "Crushed carton", "كرتونة متكسرة", "كرتونة متكسرة", "Inbound packaging", "تغليف الوارد"),
                ),
            notesEn = listOf("One name per defect. \"Bad quality\" is not a defect name and cannot be closed."),
            notesAr = listOf("اسم واحد لكل عيب. \"جودة وحشة\" مش اسم عيب ومش بيتقفل."),
        ),
        RefSheet(
            id = "ncr-flow",
            category = RefCategory.NCR,
            titleEn = "NCR from detection to closure",
            titleAr = "الـNCR من الاكتشاف للقفل",
            introEn = "Seven steps. Each one needs something on paper before the next one starts.",
            introAr = "سبع خطوات. كل خطوة محتاجة حاجة مكتوبة قبل اللي بعدها.",
            headA = "Step",
            headAAr = "الخطوة",
            headB = "What it needs",
            headBAr = "محتاجة إيه",
            rows =
                listOf(
                    RefRow("1. Detect and stop", "١. اكتشف ووقّف", "Part, lot, quantity, the finding with its evidence (photo, measurement), and the lot on hold.", "القطعة، اللوط، الكمية، الملاحظة بدليلها (صورة أو قياس)، واللوط معلّق."),
                    RefRow("2. Record", "٢. سجّل", "NCR reference, the requirement it breaks (WI or spec, with revision), observed against required.", "رقم الـNCR، المواصفة اللي اتكسرت (WI أو spec بالمراجعة)، الملاحظ مقابل المطلوب."),
                    RefRow("3. Dispose", "٣. قرر", "Reject, return, 100% sort, rework, or accept under a written deviation — and who authorised it.", "رفض، إرجاع، فرز ١٠٠٪، إعادة شغل، أو قبول بانحراف مكتوب — ومين اللي اعتمده."),
                    RefRow("4. Notify the supplier", "٤. بلّغ المورد", "The NCR line plus the ask: containment, root cause, corrective action, a date for each.", "سطر الـNCR مع الطلب: احتواء، سبب جذري، إجراء تصحيحي، وميعاد لكل واحد."),
                    RefRow("5. Supplier response", "٥. رد المورد", "Root cause with evidence, containment of the shipped stock, the action with an owner and a date.", "سبب جذري بالدليل، احتواء للمخزون المشحون، الإجراء بمسؤول وميعاد."),
                    RefRow("6. Verify", "٦. تحقق", "The next lots checked against the same defect, and the data that shows the fix held.", "اللوطات الجاية تتفحص على نفس العيب، والبيانات اللي بتثبت إن الإصلاح صمد."),
                    RefRow("7. Close", "٧. اقفل", "The evidence file, the scorecard updated, and the lesson that goes into the next audit.", "ملف الأدلة، تحديث كارت المورد، والدرس اللي يدخل التدقيق الجاي."),
                ),
            notesEn = listOf("An NCR without a requirement and evidence is an opinion. It will come back.", "Closing is a decision with evidence, not a date on a form."),
            notesAr = listOf("الـNCR من غير مواصفة ودليل رأي. وهيرجعلك.", "القفل قرار بدليل، مش تاريخ على ورقة."),
        ),
        RefSheet(
            id = "eight-d",
            category = RefCategory.EIGHT_D,
            titleEn = "The eight disciplines, and the evidence each one carries",
            titleAr = "الـ8D والثمانية، والدليل اللي كل واحدة بتحمله",
            introEn = "Each D answers one question. If the evidence is missing, the D is not done, whatever the form says.",
            introAr = "كل D بتجاوب على سؤال واحد. لو الدليل ناقص، الـD مش خلصت، مهما كان الفورم بيقول.",
            headA = "Discipline",
            headAAr = "المرحلة",
            headB = "The question it answers",
            headBAr = "السؤال اللي بتجاوبه",
            headC = "The evidence it carries",
            headCAr = "الدليل اللي بتحمله",
            rows =
                listOf(
                    RefRow("D1 Team", "D1 الفريق", "Who owns this, and who has to be in the room?", "مين المسؤول، ومين لازم يكون موجود؟", "Names, roles, a champion and a sponsor.", "أسماء وأدوار، مسؤول ومُعتمد."),
                    RefRow("D2 Problem", "D2 المشكلة", "What is wrong, where, when, and how many?", "إيه الغلط، فين، إمتى، وكام؟", "The defect statement with counts, lots, dates and a photo.", "وصف العيب بعدد ولوطات وتواريخ وصورة."),
                    RefRow("D3 Containment", "D3 الاحتواء", "What stops it reaching the customer today?", "إيه اللي بيمنعه يوصل للعميل النهاردة؟", "Scope, quantities, the sort record, and the verification that it worked.", "النطاق والكميات وسجل الفرز والتحقق إنه نفع."),
                    RefRow("D4 Root cause", "D4 السبب الجذري", "Why did it happen, and why did we not catch it?", "ليه حصل، وليه ممسكناهوش؟", "The hypothesis, the test, the verified cause — occurrence and escape.", "الفرض، الاختبار، السبب المتحقق — الحدوث والهروب."),
                    RefRow("D5 Action", "D5 الإجراء", "Which fix, and why that one?", "أي إصلاح، وليه ده؟", "The options considered, the choice, the risk of each.", "البدائل اللي اتدرست، الاختيار، ومخاطر كل واحد."),
                    RefRow("D6 Implementation", "D6 التنفيذ", "What changed in the process, and when?", "إيه اللي اتغير في العملية، وإمتى؟", "The change record, the date, the owner, the training if needed.", "سجل التغيير، التاريخ، المسؤول، والتدريب لو محتاج."),
                    RefRow("D7 Prevention", "D7 المنع", "What stops it coming back in another product?", "إيه اللي يمنع رجوعه في منتج تاني؟", "The document or system updated: PFMEA, control plan, WI, checklist.", "المستند أو النظام اللي اتحدث: PFMEA، خطة التحكم، WI، تشيك ليست."),
                    RefRow("D8 Closure", "D8 القفل", "How do we know it is fixed, and who signs?", "إزاي نعرف إنه اتصلح، ومين بيعتمد؟", "Effectiveness data over the agreed lots, and the authorised signature.", "بيانات الفعالية على اللوطات المتفق عليها، والتوقيع المعتمد."),
                ),
            notesEn = listOf("D4 without a test is a guess with a heading.", "D6 without D7 means the same problem returns on the next program."),
            notesAr = listOf("D4 من غير اختبار تخمين بعنوان.", "D6 من غير D7 معناه إن نفس المشكلة ترجع في البرنامج اللي بعده."),
        ),
        RefSheet(
            id = "sampling-practice",
            category = RefCategory.SAMPLING,
            titleEn = "Sampling decisions that come up at the bench",
            titleAr = "قرارات العينات اللي بتقابلك على الترابيزة",
            introEn = "The table gives the plan. These are the situations the table does not draw for you.",
            introAr = "الجدول بيديك الخطة. دي المواقف اللي الجدول مش بيرسمها لك.",
            headA = "Situation",
            headAAr = "الموقف",
            headB = "What you do",
            headBAr = "تعمل إيه",
            rows =
                listOf(
                    RefRow("The lot arrives in mixed dates", "اللوط بيوصل بتواريخ مختلفة", "Sample across the dates. A suspect date is its own lot.", "خد العينة على التواريخ كلها. أي تاريخ مشكوك فيه يبقى لوط لوحده."),
                    RefRow("Production wants it today", "الإنتاج عايزه النهاردة", "Release only the part you inspected, and record who took the decision.", "افرِج عن الجزء اللي فحصته بس، وسجل مين خد القرار."),
                    RefRow("\"The last lot passed\"", "\"اللوط اللي فات عدّى\"", "Each lot stands on its own sample. The last lot is not evidence for this one.", "كل لوط بيتحكم بعينته. اللوط اللي فات مش دليل على ده."),
                    RefRow("Only minors, above the limit", "minor بس، أكتر من الحد", "Reject. Minors are counted separately and they still fail the lot.", "ارفض. الـminor بيتحسب لوحده ولسه بيفشّل اللوط."),
                    RefRow("One critical found", "لقيت critical واحد", "Reject at once. No AQL arithmetic, no sample size argument.", "ارفض فورًا. مفيش حساب AQL ولا جدال في حجم العينة."),
                    RefRow("Rework, then re-inspect", "إعادة شغل وبعدها فحص", "A new sample from the reworked lot, and the rework written on the record.", "عينة جديدة من اللوط المعاد شغله، وإعادة الشغل مكتوبة في السجل."),
                    RefRow("The sample is bigger than the lot", "العينة أكبر من اللوط", "Inspect 100%. Say so on the record.", "افحص ١٠٠٪. واكتب كده في السجل."),
                    RefRow("Two defects, different classes", "عيبين من فئتين", "Count each class against its own plan; do not add them together.", "احسب كل فئة على خطتها؛ متجمعهمش مع بعض."),
                ),
            notesEn = listOf("When the situation is not in the table, hold the lot and write down why. The decision can be defended; a guess cannot."),
            notesAr = listOf("لما الموقف مش في الجدول، علّق اللوط واكتب السبب. القرار يتدافع عنه؛ التخمين لأ."),
        ),
    )

val REF_CATEGORIES: List<RefCategory> = RefCategory.values().toList()
