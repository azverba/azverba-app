package com.qenglish.app

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * A semantics tag for the automated screens, and nothing at all in a release build.
 *
 * The tags exist so the UI tests can find a control without depending on a coordinate or on the
 * text of the moment. In a release build they are dead weight: the strings ship, the semantics
 * tree carries entries nobody reads, and a reader of the shipped code sees test scaffolding mixed
 * into the product. So every call site asks for a tag through here, and this returns the modifier
 * unchanged unless this is a debug build.
 *
 * BuildConfig.DEBUG is a compile-time constant per variant, so R8 folds the release branch away and
 * the tag strings with it. The UI tests run on the debug variant, which is where the tags exist.
 */
fun Modifier.qeTag(name: String): Modifier = if (BuildConfig.DEBUG) testTag(name) else this
