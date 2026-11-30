# App language and AI guidance: independent validation

- Verdict: ACCEPT after scoped repairs (2026-11-30). All three original findings below are closed; they are retained as review history.
- Base7da336a23097729340541a2ba0d02f869bc6d310, issue52. No code/status/commit changes by validator.

## Evidence inspected

- Current raw JVM XML:491tests,0failures/errors,1intentional skip. Connected XML:51tests,0failures/errors/skips, device en-US. Screenshot XML:83tests,0failures/errors. Raw host logs end BUILD SUCCESSFUL; lint0errors23warnings is22baseline plus upstream version notice, not a source regression.
- Production language provider/context wrapper, preference/Hilt storage, shell/route snapshots, Settings radio semantics, guidance and resource changes reviewed. The wrapper preserves the original context chain for Activity/result/back ownership. Existing navigation/Settings tests instantiate SAF launchers successfully; no model/retrieval filtering/schema/dependency change.
- Inspected large Spanish Settings screenshot: selector and helper text remain readable at320dp/2x with scrolling. Other references and comparison are recorded; no claim of manual TalkBack listening.
- No tests or device/radio operations repeated. Source/test timestamps precede the final unit/device gates; screenshot previews do not execute the runtime provider. init.sh remains unchanged and is not redundantly rerun.

## Findings and implementation repair brief

### 1. Language write failure escapes the UI coroutine

- Severity: High correctness.
- Evidence: Navigation.kt launches appLanguageStore.set(selected) directly in rememberCoroutineScope without exception handling. DataStoreAppLanguageStore.set delegates to dataStore.edit, which propagates IOException on storage/I/O failures. Supervisor scope does not consume an uncaught launch exception; Android's uncaught coroutine exception path can terminate the app.
- Impact: tapping a preference can crash the otherwise usable notes app when its small preference file cannot be written.
- Required repair: contain expected persistence failures at the language-selection boundary, retain the last successfully persisted/visible language, and expose an actionable localized failure/retry. Preserve coroutine cancellation rather than swallowing it. Do not silently pretend a failed choice persisted.
- Focused verification: deterministic failing AppLanguageStore/DataStore write proves no uncaught exception, old language remains selected, failure is visible, and later successful retry applies the choice. Add only the necessary focused UI/state coverage; unchanged broad model/quality gates need no rerun.

### 2. Required Spanish-base first-launch/provider scenario has no executed proof

- Severity: High verification gap against acceptance scenario1 and explicit provider risk.
- Evidence: all51device tests ran with device locale en-US. freshStateIsEnglishAndSpanishAppliesImmediatelyAndPersists never supplies/asserts a non-English base. LayoutLib previews explicitly bypass AppLanguageProvider, so the crossed/default preview is not runtime proof.
- Required repair: a focused instrumented test with Spanish base context/configuration and unset preference/English resolved default must execute the real AppLanguageProvider/shell, assert English resources, and verify density/font/orientation and Activity/result/back ownership remain available. It can inject a localized base context; do not change device locale or radios. Keep the existing inverse es-choice/en-base case.

### 3. Recorded source fingerprint is not reproducible

- Severity: Medium evidence provenance.
- Recorded446-file app/src hash11026492ea48dec9a847a0bf66b0d8171ef1e60104f62d4028e733d6a80c074f does not match independently computed current raw-byte ordinal hashf5a329aede82d9f8efbe710882537c79d5e8a706eb7f1f00fd81eea4a724d0bb. Both calculations use446files; no original per-file manifest was found in the cited evidence.
- Required repair: after repairs, capture a reproducible per-file manifest (repository-relative slash paths ordinal-sorted; path+TAB+lowercase SHA256(file bytes)+LF; outer SHA256 UTF8noBOM), record the exact algorithm and final hash consistently. Reconcile or mark the previous value historical/incorrect, without overwriting raw prior results. Fresh focused tests should name this final source state. No broad rerun solely for hash bookkeeping if source identity can be established.

## Security and scope

No additional blocking security finding. This change adds local preferences/resources only; no secrets, outbound calls, permissions, model choices or language-based exclusion. Keep original grounding/summary lifecycle/final physical acceptance separate. Durable docs otherwise reflect the implemented boundary; final evidence/status must be updated after repairs. Parent should route this scoped repair brief to implementer, then return for independent revalidation.

## Independent revalidation after repairs (2026-11-30)

- Reproduced451app/src SHA256 b814a9992fd521fcff5e4853a33c210debfd25fd529c30ce082de2859701622a and verified source-manifest.tsv exactly matches current ordinal-sorted slash-path/raw-byte file hashes. Previous unreproducible110264 value is explicitly disclaimed in repair-evidence.md; raw earlier evidence preserved. Finding3 closed.
- Reviewed AppLanguageSelection mutex/write feedback and shell wiring: IOException contained, persisted store is sole locale source, localized error/retry rendered with polite semantics; cancellation propagates. Raw fresh JVM XML8tests/0failures/errors/skips includes failure/retained choice/retry, cancellation and later explicit choice. Finding1 closed.
- Raw fresh connected XML5tests/0failures/errors/skips: actual AppLanguageProvider receives Spanish base context and unset-store English default, resolves English strings while preserving complete adjusted Configuration, Activity/result/back/saved-state owners and SAF launcher creation. Injected write failure UI retains English and successful retry selects Spanish. Existing Settings/Ask/Summary classes re-executed against repaired shell. No system locale/radio mutation needed. Finding2 closed.
- Raw screenshot XML85tests/0failures/errors. New Spanish320dp/2x failure/retry reference independently visually inspected: readable error text and wrapping action in existing scrollable content. Fresh logs focused1m11s/screens49s end BUILD SUCCESSFUL. Lint0errors11warnings in explicit cached --offline mode; earlier23 online warnings included more version notices, dependencies/pins unchanged.
- Reused earlier491JVM/51device results only for unchanged historical regression scope; original bytes not retroactively certified. Fresh focused tests compile repaired variant; no routine full gate or device/radio operation repeated by validator. Source identity, raw XML/logs and current diff inspected independently; git diff --check passes.
- No remaining Critical/High/Medium or blocking security finding. Original semantic/lifecycle/final physical acceptance remain separate. Parent may persist accepted, commit and publish the owner-authorized PR. Validator changed this record only, not implementation/status/commits.
