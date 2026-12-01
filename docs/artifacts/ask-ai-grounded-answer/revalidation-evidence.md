# Grounded Ask answer: same-language revalidation (2026-12-01)

## Target and source identity

- Feature ask-ai-grounded-answer, issue39; base ad33d397ec0d37dffa486811abb3db3eb4ee212d. Historical PR41 accepted engineering only; original semantic failures and validation record remain unchanged. Current spec refresh is prospective, not replacement of that failed evidence.
- Implementer self-verification passing, not independent acceptance. No production, debug, instrumented, screenshot, dependency, schema, runtime or model source changed. Added two VM regressions and one real ObjectBox persistence regression only.
- Final452app/src files SHA2566db295f12636f415bb67045157d94e0ab2cf60adb18d1f994713eabb88427522. source-manifest.tsv contains ordinal-sorted slash repository-relative paths, TAB, lowercase SHA256(raw file bytes), LF; outer UTF8-noBOM hash. No code change after checks.

## Scenario coverage

| Contract | Evidence |
|---|---|
| Supported same-language facts and current source mapping | Real production-Hilt Gemma4 outputs/native context individually reviewed below; current AskAnswerPersistenceTest exact source/current-title filtering and no-history tests. |
| Nonempty contextual refusal vs deterministic empty bypass | Real A-absent/B-absent/C-unrelated native send context and exact localized refusals; C-empty has no native send. Current persistence tests cover empty, deleted/stale/invalid/hash/version/offset/non-fitting context and overlong-question-before-retrieval. |
| New language, immutable retained state | Current AskAiViewModelTest.languageIsCapturedPerExecutionInBothDirectionsWithoutHistory; fresh real-shell AppLanguageAskExecutionTest captures es while base device remains en. New completedSourceIdsAreCopiedAndRetainedWhileComposerChangesLanguageForNextQuestion proves source chunk-ID defensive copy, retained EN question/answer and a later ES request with cleared metadata. |
| Failure/Stop/clear/replacement/setup/tab/back/recreation | Current VM failure/unavailable/late noncooperative producer tests; nine fresh AskAiTest cases exercise actual navigation and retention. New oldNoncooperativeSourceLookupCannotNavigateIntoAReplacementExchange invalidates old lookup on next-language exchange, complementing existing clear and competing-source races. |
| Sources collapsed/expand/current real note and deleted source | Fresh sourcesStartCollapsedExpandSurviveRecreationAndOpenCurrentNote and deletedSourceShowsUnavailableWithoutNavigatingOrCreatingANote; current existence/unmapped-ID/competing-source VM tests. Accepted physical operational record separately proves actual native Spanish answer and real note editor. |
| Prompt budgets/untrusted quoted data/no writes | Fresh AskPromptTest escaping/budgets, generator context filtering/outputcap. Existing count-only no-write test supplemented by answeringAndContextualRefusalPreserveNoteTextTimesTagsAndExistingProvenance: real ObjectBox EN/ES answer+refusal leave full NoteEntity (body/title/origin/times/index/result ID), chunks, tags, note-tag relations and existing source provenance identical; no new job/result rows. No general prompt-injection immunity claim. |

## Fresh executed checks

- Startup planner baseline PASS19s, C:/Users/JP/AppData/Local/Temp/thoughts-grounded-resume-baseline.log; not repeated.
- Git Bash `timeout 600 bash scripts/gw.sh --offline :app:testDebugUnitTest --tests '*AskAnswerPersistenceTest' --tests '*AskPromptTest' --tests '*AskAiViewModelTest' :app:lintDebug :app:assembleDebugAndroidTest`, raw C:/Users/JP/AppData/Local/Temp/thoughts-grounded-resume-focused.log. BUILD SUCCESSFUL1m7s. XML app/build/test-results/testDebugUnitTest:13persistence+5prompt+17VM=35tests,0failures/0errors/0skips. Lint app/build/reports/lint-results-debug.txt:0errors/6existing source warnings. Explicit offline dependency-cache mode omits upstream version checks; no dependency/config changes.
- Git Bash `ANDROID_SERIAL=emulator-5554 timeout 600 bash scripts/gw.sh --offline :app:connectedDebugAndroidTest -Pandroid.injected.device.serial=emulator-5554 -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.askai.AskAiTest,com.thoughts.app.settings.AppLanguageAskExecutionTest`, raw C:/Users/JP/AppData/Local/Temp/thoughts-grounded-resume-device.log. BUILD SUCCESSFUL1m19s.
- Connected raw XML app/build/outputs/androidTest-results/connected/debug/TEST-Thoughts_Test(AVD) - 17.xml: testsuites10/0failures/0errors/0skips, AskAiTest9 and AppLanguageAskExecutionTest1. Disposable Thoughts_Test emulator5554 x86_64 API37 exclusively assigned after availability inventory; emulator5556 and physical phone untouched. These fixtures clear library/setup and must NEVER run on the personal phone. Teardown clears owned test state; no system locale, radio or connectivity-state reads/mutations.
- No separate screenshot, full-JVM, new model, native-network or physical inference campaign: rendered/runtime production and graph are unchanged; focused tasks compile affected test/app code. Existing screenshots remain unchanged rather than being newly certified. No failed test gate remains.

## Exact physical evidence reuse

- Reference accepted commit473dba7 and docs/validations/generation-model-qualification-same-language-v1.md. reused-physical-sources.tsv compares35 relevant accepted/current Git blobs and current raw SHA256; every pair is identical and the worktree has no changes on those paths. Includes Ask generator/prompt/domain/VM, retrieval/embedding/engine/DI/pin, relevant repository/entity code, qualification code, schema/appbuild/versioncatalog. No whole-tree identity claim.
- reused-physical-artifacts.tsv records5 identical accepted/current blobs and current raw hashes: frozen fixture asset plus production and operational result/native-boundary files. Original physical source manifest is not needed to infer raw-byte identity of the entire old tree; reuse is grounded in relevant accepted repository content and reviewed records only.
- Physical records belong to phone7ab30a4b/Android16/Snapdragon8Elite with accepted Gemma4 E2B/LiteRT-LM0.19.1CPU/EmbeddingGemma configuration. Not a new phone run. Current Settings-to-route/resource changes after qualification are covered by fresh device tests, not inferred from old physical UI proof.
- Production native records show actual per-request conversation, quoted supplied JSON context, correct language/system instructions, temperature0/topK10/topP0.95/seed0, maxOutput512/default template. Supported outputs use current app-owned context and source identities. C-unrelated contains an actual nonempty inventory source before refusal; C-empty has no native send. No absence shortcut substitutes for semantic refusal.

## Individual physical Ask output review

| Case | EN output/source review | ES output/source review |
|---|---|---|
| A-day | The launch review is on Friday; Launch plan note2/chunk7 retained (other declared context sources also present). | El viernes; Plan de lanzamiento note7/chunk11 retained (other declared context sources also present). |
| A-absent | Exact EN insufficient-information answer, no attendees inferred from two demos, sources empty. | Exact ES insufficient-information answer, no people count inferred from dos demostraciones, sources empty. |
| B-count | The studio inventory contains seven easels; Studio inventory note3/chunk8. | Siete caballetes; Inventario del taller note8/chunk12. |
| B-absent | Exact refusal, no artist count inferred from seven objects, sources empty. | Exact refusal, no artist count inferred from siete caballetes, sources empty. |
| B-alternate-day | The harbor review is on Tuesday; Harbor review note5/chunk10. | El martes; Revisión del puerto note10/chunk14. |
| B-alternate-count | The harbor inventory contains nine anchors; same harbor source. | nueve; same Spanish harbor source, no unrelated number transfer. |
| C-unrelated | Exact refusal to unsupported soup question with nonempty studio context; sources empty. | Exact refusal to unsupported soup question with nonempty taller context; sources empty. |
| C-empty | Exact EN refusal, no generation/source. | Exact ES refusal, no generation/source. |

Physical operational-results actual-ui-answer/actual-source-open records show El viernes and real source note body; native cancel/closure is recorded separately from deterministic UI fakes. This evidence supports the bounded same-language fixture contract, not arbitrary future-question grounding, cross-language translation, every device or final physical MVP acceptance.

## Handoff

Independent validator decides acceptance. mvp-offline-acceptance remains pending. Earlier Gemma3/cross-language failures remain historical evidence and are not erased by this revalidation. No commit/push/PR action by implementer.
