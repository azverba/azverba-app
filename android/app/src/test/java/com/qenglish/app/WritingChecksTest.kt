package com.qenglish.app
import org.junit.Assert.*
import org.junit.Test
class WritingChecksTest {
 @Test fun formatHintsAreLocalAndNotAGrammarScore() {
  assertEquals(listOf("Draft is empty."),writingChecks(""))
  val x=writingChecks("hello  world!!\nScope:\n- One\n* Two\n[owner]","quality_report")
  assertTrue(x.any { it.contains("placeholders") })
  assertTrue(x.any { it.contains("capitalization") })
  assertTrue(x.any { it.contains("section is empty") })
  assertTrue(x.any { it.contains("title") })
  assertTrue(x.any { it.contains("Repeated spaces") })
  assertTrue(x.any { it.contains("punctuation") })
  assertTrue(x.any { it.contains("bullet style") })
  assertTrue(writingChecks("Subject: Fictional case\n\nWe checked the sample.").isEmpty())
  assertTrue(writingChecks("Requirement: Limit\nObserved evidence: One part\nRequested action: Review","ncr").isEmpty())
 }
}
