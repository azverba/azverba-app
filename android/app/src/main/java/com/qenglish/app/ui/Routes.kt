package com.qenglish.app

/**
 * Every screen the shell can show, in one place.
 *
 * The slug is what a route carries and what a saved state restores; [section] is the bottom bar
 * entry it belongs to; [parent] is where Back goes. A slug that is not in this enum is a bug in the
 * app, not a screen: [Screen.of] returns null and the shell says so on screen instead of quietly
 * showing Today.
 */
enum class Section(val slug: String) {
    TODAY("today"),
    LEARN("learn"),
    PRACTICE("practice"),
    PROGRESS("progress"),
    SETTINGS("settings"),
    ;

    companion object {
        /** The four bottom-bar sections, in the order the bar shows them. */
        val bar: List<Section> = listOf(TODAY, LEARN, PRACTICE, PROGRESS)
    }
}

enum class Screen(val slug: String, val section: Section, val parent: Screen?) {
    TODAY("today", Section.TODAY, null),
    WORK_SESSION("work-session", Section.TODAY, TODAY),

    LEARN("learn", Section.LEARN, null),
    LESSONS("lessons", Section.LEARN, LEARN),
    LESSON("lesson", Section.LEARN, LESSONS),
    VOCAB("vocab", Section.LEARN, LEARN),

    PRACTICE("practice", Section.PRACTICE, null),
    PRACTICE_STUDIO("practice-studio", Section.PRACTICE, PRACTICE),
    WRITING("writing", Section.PRACTICE, PRACTICE),
    MY_WORDS("my-words", Section.PRACTICE, PRACTICE),
    MOCK_INTERVIEW("mock-interview", Section.PRACTICE, PRACTICE),
    INTERVIEW("interview", Section.PRACTICE, PRACTICE),
    MISTAKES("mistakes", Section.PRACTICE, PRACTICE),
    CONVERSATION("conversation", Section.PRACTICE, PRACTICE),
    SPEAKING("speaking", Section.PRACTICE, PRACTICE),
    INSPECTION_PATH("inspection-path", Section.PRACTICE, PRACTICE),
    INVESTIGATION_PATH("investigation-path", Section.PRACTICE, PRACTICE),
    HANDOFF_PATH("handoff-path", Section.PRACTICE, PRACTICE),
    SYSTEMS_PATH("systems-path", Section.PRACTICE, PRACTICE),
    FAILURE_ANALYSIS("failure-analysis", Section.PRACTICE, PRACTICE),

    PROGRESS("progress", Section.PROGRESS, null),
    ASSESSMENT("assessment", Section.PROGRESS, PROGRESS),
    REPORT("report", Section.PROGRESS, PROGRESS),
    ROADMAP("roadmap", Section.PROGRESS, PROGRESS),

    INSPECT("inspect", Section.TODAY, TODAY),
    MONTHLY_REPORT("monthly-report", Section.TODAY, TODAY),
    DECIDE_LOT("decide-lot", Section.TODAY, TODAY),
    SUPPLIER_TALK("supplier-talk", Section.TODAY, TODAY),
    REFERENCE("reference", Section.TODAY, TODAY),
    SECTION("section", Section.TODAY, TODAY),

    SETTINGS("settings", Section.SETTINGS, TODAY),
    SIGN_IN("sign-in", Section.SETTINGS, SETTINGS);

    companion object {
        private val bySlug: Map<String, Screen> = entries.associateBy { it.slug }

        fun of(slug: String): Screen? = bySlug[slug]
    }
}
