package com.thoughts.app.ai.summarization

import com.thoughts.app.ai.prompting.SourceSummaryMarkdown
import com.thoughts.app.domain.ai.SummarySource

/** Expected facts for structural fakes and later manual real-model review; not model-quality proof. */
internal object SummaryFixtures {
  data class Case(val name: String, val language: String, val sources: List<SummarySource>, val facts: List<String>)

  val cases = listOf(
    Case("related-en", "en", listOf(
      SummarySource(1, "Museum", "EN_ALPHA: Museum opens at 09:00; ticket costs 12 euros."),
      SummarySource(2, "Train", "EN_BETA: Train to the museum leaves at 08:15; platform 4."),
    ), listOf("EN_ALPHA: Museum 09:00, 12 euros.", "EN_BETA: Train 08:15, platform 4.")),
    Case("unrelated-en", "en", listOf(
      SummarySource(3, "Travel", "EN_ALPHA: Lisbon train leaves Friday at 07:30."),
      SummarySource(4, "Garden", "EN_BETA: Water the basil every 2 days."),
    ), listOf("EN_ALPHA: Lisbon Friday 07:30.", "EN_BETA: Basil every 2 days.")),
    Case("related-es", "es", listOf(
      SummarySource(5, "Museo", "ES_ALPHA: El museo abre a las 09:00; la entrada cuesta 12 euros."),
      SummarySource(6, "Tren", "ES_BETA: El tren al museo sale a las 08:15; andén 4."),
    ), listOf("ES_ALPHA: Museo 09:00, 12 euros.", "ES_BETA: Tren 08:15, andén 4.")),
    Case("unrelated-es", "es", listOf(
      SummarySource(7, "Viaje", "ES_ALPHA: El tren de Lisboa sale el viernes a las 07:30."),
      SummarySource(8, "Huerto", "ES_BETA: Regar la albahaca cada 2 días."),
    ), listOf("ES_ALPHA: Lisboa viernes 07:30.", "ES_BETA: Albahaca cada 2 días.")),
  )

  fun heading(index: Int, source: SummarySource, language: String) =
    SourceSummaryMarkdown.heading(index + 1, source.title, language)
}
