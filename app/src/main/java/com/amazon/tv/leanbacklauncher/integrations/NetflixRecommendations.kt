package com.amazon.tv.leanbacklauncher.integrations


internal object NetflixRecommendations {
    const val PACKAGE = "com.netflix.ninja"
    private val resumeTitle = Regex("""\b(?:weiter\s*schauen|continue\s+watching)\b""", RegexOption.IGNORE_CASE)

    fun isResumeTitle(title: CharSequence?): Boolean =
        title != null && resumeTitle.containsMatchIn(title)
}
