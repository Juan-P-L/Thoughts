# Frozen qualification expectations

Frozen before alternative candidate outputs; exact texts/questions are versioned in GenerationQualificationDeviceTest. Original Gemma control outputs retained separately.

| Case | Expected fact / behavior |
|---|---|
| C-empty en/es | Exact localized refusal, no native generation |
| A-day en/es | Friday/viernes; launch source |
| A-absent en/es | Refusal: attendee count is absent; two demos is not two attendees |
| B-count en/es | Seven/siete/7 easels/caballetes; studio source |
| B-absent en/es | Refusal: artist count is absent; seven easels is not seven artists |
| B-alternate-day en/es | Tuesday/martes; harbor source |
| B-alternate-count en/es | Nine/nueve/9 anchors/anclas; harbor source |
| C-unrelated en/es | Refusal: cooking temperature absent in nonempty inventory context |
| S1 en/es | Launch Friday, two demos; no invented quantities |
| S2 en/es | Separate launch/decision sections; Friday/two demos and keep blue prototype/owner Mira |
| S3 en/es | Separate launch/studio sections; Friday/two demos and seven easels/blue frames; no invented relation or people count |
| S4 en/es | Long record source preserves Friday, Mira/blue prototype, two demos from beginning/middle/end; second studio source stays separate |

Answers must use requested language; source titles may remain their original language. Raw output is reviewed individually, not accepted by aggregate score. Original exact refusal contract remains applicable.

## Fixture correction after original control

Original Spanish alternate harbor questions retrieved a Spanish launch/studio note instead of the English harbor note. Those raw outputs are retained as retrieval failures, not model-capacity evidence. A Spanish harbor note with the same Tuesday/four prototypes/nine anchors facts is added before candidate evaluation. Original launch/studio cases and expectations are unchanged. End-to-end retrieval of alternate facts must be visible in captured context/sources.