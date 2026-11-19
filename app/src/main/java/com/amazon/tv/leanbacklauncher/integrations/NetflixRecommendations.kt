package com.amazon.tv.leanbacklauncher.integrations


internal object NetflixRecommendations {
    const val PACKAGE = "com.netflix.ninja"
    private val resumeTitle = Regex("""\b(?:weiter\s*schauen|continue\s+watching)\b""", RegexOption.IGNORE_CASE)

    fun isResumeTitle(title: CharSequence?): Boolean =
        title != null && resumeTitle.containsMatchIn(title)
    fun cardText(title: CharSequence?, text: CharSequence?): Pair<CharSequence?, CharSequence?> {
        if (!isResumeTitle(title)) return title to text
        val description = text?.toString().orEmpty().trim()
        // The TV app currently sends "Content title, synopsis" for continue-watching cards.
        val name = description.substringBefore(", ").takeIf { it.isNotBlank() && it.length <= 120 }
        val episode = Regex("""(?i)(?:S\d{1,2}\s*E\d{1,3}|Staffel\s+\d+.{0,12}Folge\s+\d+)""")
            .find(description)?.value
        return (name ?: "Netflix") to episode
    }
}
