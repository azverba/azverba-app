package com.qenglish.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Reference as a desk tool: search on top, the category chips under it, and one sheet open at a
 * time. Everything is local data, so it reads with no connection and costs nothing.
 */
@Composable
fun ReferenceSheets(s: AppState, onExit: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf("") }

    val active = REF_CATEGORIES.firstOrNull { it.key == category }
    val sheets = RefSearch.filter(REF_SHEETS, query, active)

    Title(
        tr(s, "Reference", "المراجع"),
        tr(
            s,
            "Your own sheets for the desk: the AQL table, the defect classes and their names, the NCR flow, and the 8D with the evidence each step carries.",
            "أوراقك على الترابيزة: جدول الـAQL، فئات العيوب وأسماؤها، مسار الـNCR، والـ8D بالدليل اللي كل خطوة بتحمله.",
        ),
    )

    Ltr {
        OutlinedTextField(
            query,
            { query = it },
            label = { Text(tr(s, "Search the sheets", "ابحث في الأوراق")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().qeTag("ref-search"),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = category.isEmpty(),
            onClick = { category = "" },
            label = { Text(tr(s, "All", "الكل"), fontSize = 12.sp) },
            modifier = Modifier.qeTag("ref-cat-all"),
        )
        REF_CATEGORIES.forEach { c ->
            FilterChip(
                selected = category == c.key,
                onClick = { category = if (category == c.key) "" else c.key },
                label = { Text(tr(s, c.en, c.ar), fontSize = 12.sp) },
                modifier = Modifier.qeTag("ref-cat-${c.key}"),
            )
        }
    }

    if (sheets.isEmpty()) {
        Panel {
            Text(
                tr(s, "Nothing matches \"$query\". Try the English or the Arabic word for the defect, or a step name like containment.", "مفيش حاجة بتطابق \"$query\". جرّب اسم العيب بالإنجليزي أو العربي، أو اسم خطوة زي الاحتواء."),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.qeTag("ref-empty"),
            )
        }
    }

    sheets.forEach { sheet ->
        val expanded = open == sheet.id
        Card(
            onClick = { open = if (expanded) "" else sheet.id },
            modifier = Modifier.fillMaxWidth().qeTag("ref-sheet-${sheet.id}"),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tr(s, sheet.category.en, sheet.category.ar), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = MaterialTheme.colorScheme.primary)
                        Ltr { Text(tr(s, sheet.titleEn, sheet.titleAr), fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                        Text(tr(s, sheet.introEn, sheet.introAr), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 18.sp)
                    }
                    Text(if (expanded) "−" else "+", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                if (expanded) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr(s, sheet.headA, sheet.headAAr), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(tr(s, sheet.headB, sheet.headBAr), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.4f))
                        if (sheet.headC.isNotEmpty())
                            Text(tr(s, sheet.headC, sheet.headCAr), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.4f))
                    }
                    sheet.rows.forEach { row ->
                        if (sheet.compact) {
                            Row(Modifier.fillMaxWidth().qeTag("ref-row"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Ltr { Text(tr(s, row.a, row.aAr), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.1f)) }
                                Ltr { Text(tr(s, row.b, row.bAr), fontSize = 12.sp, modifier = Modifier.weight(1.5f)) }
                                if (row.c.isNotEmpty())
                                    Ltr { Text(tr(s, row.c, row.cAr), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.3f)) }
                            }
                        } else {
                            Column(Modifier.fillMaxWidth().qeTag("ref-row"), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Ltr { Text(tr(s, row.a, row.aAr), fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                                Text(tr(s, row.b, row.bAr), fontSize = 12.sp, lineHeight = 18.sp)
                                if (row.c.isNotEmpty())
                                    Text(tr(s, row.c, row.cAr), fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (sheet.notesEn.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        sheet.notesEn.forEachIndexed { i, en ->
                            val ar = sheet.notesAr.getOrNull(i) ?: ""
                            Text("• " + tr(s, en, ar), fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    Text(
        tr(
            s,
            "These are our own sheets, written from the rules the plant works to. The standard itself is not reproduced here: buy it from the publisher when you need the normative text.",
            "دي أوراقنا، مكتوبة من القواعد اللي المصنع شغال بيها. المواصفة نفسها مش منقولة هنا: اشتريها من الناشر لو محتاج النص الرسمي.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = onExit) { Text(tr(s, "Back to Today", "ارجع لشاشة اليوم")) }
}
