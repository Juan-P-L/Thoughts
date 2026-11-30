# Validation: index-rebuild-and-resilience

- Verdict: ACCEPT after one High version-repair durability finding and scoped repair.
- Reviewed base: 5d3d4e8706cffd80e11a9099538599094a0b2771 plus final feature working tree.
- Independently reproduced 403-file app/src canonical SHA256: ea7f81afc8db775347672ad55b5f17014a42cbbcf7081f4f6a2186d1d9003d3e (PROGRESS Session060 algorithm).

## Findings and repair

The initial pass kept version drift only in memory. First publication of current global markers could hide remaining old vectors after interruption or a competing worker. The final IndexVersionGuard runs under shared stage ownership before production index writers. It durably marks incompatible INDEXED rows STALE before replacement markers can be published; failed invalidation prevents the stage from running. Remaining repair therefore survives process death/current global markers. Three real ObjectBox regressions exercise interruption/reopen, a remaining failed note followed by retry, and a worker publishing before startup. Finding closed; no remaining Critical, High or Medium findings.

## Evidence independently inspected

- Initial full raw JVM XML/log: 478 tests, 0 failures/errors, 1 existing skip; lint 0 errors/19 warnings; test APK packaging passed. PROGRESS Session059 records exact commands and logs.
- Fresh repair raw C:/Users/JP/AppData/Local/Temp/thoughts-resilience-repair.log and current XML: recovery12 + coordinator10 + persistence8 = 30 tests, 0 failures/errors/skips. Production sources and Hilt graph compile in this gate.
- Device raw thoughts-resilience-restart/: Settings1, seed1 and verify1 executed successfully. Actual process identities5898/6123, automatic startup chunk repair, unchanged content/time, editability and owned fixture cleanup inspected. Reused for unchanged startup request/UI/fixture behavior; version-guard-specific behavior is covered by fresh ObjectBox tests. This is not real model inference qualification.
- Source fingerprint above and git diff --check independently verified. No broad test/build/device reruns: no missing evidence requiring them.

## Scope and security

Recovery is finite, local and asynchronous; installed-pack validation uses existing download serialization without automatic network access. Import and index mutations share stage ownership; explicit checkpoint/cancel/finalization contracts and contained storage failures remain intact. No new permissions, production model choices, secrets, arbitrary file paths or note payload logging were introduced. Feature-scoped security checklist found no blocking issue.

Primary ObjectBox structural corruption/arbitrary physical native index damage remains outside disposable-row recovery. Storage exhaustion can reject failure/checkpoint writes until space is restored. Existing generated grounding/language quality and final physical acceptance remain pending. Docs and harness accurately record these limits. Orchestrator must persist accepted status and commit; validator did neither.