package com.qenglish.app

import android.app.Application
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The landscape shape of the visual suite.
 * The body is AzverbaScreenBody, shared with the other shape so a fix cannot
 * cover half the suite; this class carries only its qualifiers.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="w844dp-h390dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AzverbaLandscapeTest(screen:String,ar:Boolean) : AzverbaScreenBody(screen,ar,"azverba-landscape"){
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="{0}-{1}")
        fun cases():List<Array<Any>> = AzverbaScreenBody.cases()
    }
}
