package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What BuildConfig.API_BASE resolves to, in the variant this class was compiled against.
 *
 * Nothing asserted this before: assembleGate only proved the gate build compiles, and the single
 * consumer is Repository.API (Data.kt), which hands the string to Retrofit's baseUrl. A variant that
 * shipped a blank, relative or local base would have built and signed without a test noticing, and
 * Retrofit's baseUrl throws on anything that is not an absolute URL ending in "/".
 *
 * One class, compiled once per variant, so each variant's own BuildConfig is the one under test:
 * testDebugUnitTest, testReleaseUnitTest, testSmokeUnitTest and testGateUnitTest all run it and
 * assert their own value. The variants are told apart by BuildConfig.BUILD_TYPE, which AGP generates.
 *
 * The build input is honoured rather than second-guessed: -PapiBase is documented as the way to
 * build against a backend beside the device, and the only value it is used with in this repo is the
 * emulator override in acceptance.yml (assembleGate -PapiBase=http://10.0.2.2:8000/). That value is
 * allowed for the two variants that never reach a learner, and for no other variant and no other
 * value. Changing a value has to be a deliberate edit to this test, which is the point.
 */
class ApiBaseVariantTest {

 private val production = "https://qenglish-api.onrender.com/"
 private val emulator = "http://10.0.2.2:8000/"

 @Test fun apiBaseIsPinnedForThisVariant() {
  val base = BuildConfig.API_BASE
  val variant = BuildConfig.BUILD_TYPE

  // Retrofit.Builder().baseUrl(API) throws unless the base is absolute and ends with "/", so a
  // variant that breaks either rule cannot build a Repository at all.
  assertTrue("API_BASE in $variant is blank", base.isNotBlank())
  assertTrue(
   "API_BASE in $variant must be absolute, an http or https URL: $base",
   base.startsWith("http://") || base.startsWith("https://"))
  assertTrue("API_BASE in $variant must end with '/' for Retrofit's baseUrl: $base", base.endsWith("/"))

  when (variant) {
   // The two variants that reach a learner may only ever point at production. A local, cleartext or
   // test backend here is exactly the failure this test exists to catch.
   "release", "smoke" ->
    assertEquals("a $variant build must point at the production service", production, base)
   // debug and gate are the variants built against a backend beside the device, so they may carry
   // the documented emulator override - and nothing else.
   "debug", "gate" ->
    assertTrue(
     "$variant API_BASE is neither the production service nor the documented emulator override: $base",
     base == production || base == emulator)
   // A build type added later has to say what its base is instead of inheriting an assumption.
   else ->
    assertEquals("a new build type ($variant) must state what API_BASE is", production, base)
  }
 }
}
