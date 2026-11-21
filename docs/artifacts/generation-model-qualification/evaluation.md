# Bounded generation qualification results

## Verdict: no production configuration qualified

All captures use the real LiteRtLmEngine0.19.1 CPU adapter and real Ask/summary generators. Ask uses actual hybrid retrieval, restricted to owned fixture IDs before native prompts so personal text is not exported. Results are raw captures requiring semantic review, not passing assertions. Original production model pin remains unchanged.

| Configuration | Supported/refusal Ask | Summaries | Decision |
|---|---|---|---|
| Gemma3 1B QAT control | Spanish Friday false refusal; transfers2demos→attendees and7easels→artists | Instruction echo, lost long-source facts and English output underSpanish | Rejected |
| Qwen3-0.6B INT8, supported enable_thinking=false | Spanish cases improve, but English Friday/7easels/9anchors falsely refuse despite supplied facts | Not evaluated after decisive Ask failures | Rejected |
| Gemma4 E2B, original summary-v2/temperature0.2 | All14 nonempty Ask cases support expected facts/refusals in EN/ES | Required long facts survive but short summaries echo trailing task instructions | Not qualified |
| Gemma4 E2B, summary-v3 JSON/temperature0.2 | Same Ask criteria pass | ShortSpanish studio says siete cabaleros; longSpanish losesMira. RDS artifact is explained by captured split source word, not solely model hallucination | Rejected |
| Gemma4 E2B, frozen summary-v3/temperature0 | Same Ask criteria pass | S3/es still says siete cabaleros instead of caballetes; longSpanish still lacksMira in the pre-word-boundary-fix run | Rejected |

The independent short single-pass Spanish entity error is unaffected by the final long-input segmentation repair. No further candidate or prompt/config tuning was performed after the agreed bound. No winning artifact was published or production pin changed. Original blocked grounding/language features and final physical acceptance remain pending.

## Exact artifacts

- Original:584417280bytes; SHA2561325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be, existing production release.
- Qwen:613722264bytes; SHA256c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108; immutable revision8d42ab5f1db14cad987fac57aeb17d070f9e180d of litert-community/Qwen3-0.6B; Apache2 card. Standard CPU/GPU INT8 artifact, not NPU/web. Runtime-provided officialqwen3 template with supported extraContext enable_thinking=false; no output stripping.
- Gemma4:2588147712bytes; SHA256181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c; immutable revision2e12bfd869b2962984f97a1f2a26807316d534cc of litert-community/gemma-4-E2B-it-litert-lm; Apache2 card. Standard CPU artifact loaded/generated successfully on unchanged0.19.1. No runtime upgrade.

Official model cards/API metadata and downloaded verified bytes reside in hostTemp/thoughts-qualification-models. No model weights in Git. Raw results copied here; native boundary JSONL and strict instrumentation execution logs retained in hostTemp/thoughts-qualification-control, control-full, qwen, gemma4, gemma4-final, gemma4-temperature0.

## Physical and cleanup scope

Phone7ab30a4b,24129PN74G/dada,Snapdragon8Elite,Android16. Original model hashes verified. Initial control measured offline; owner subsequently instructed no further radio/network-state checks or changes, so later offline state is owner-confirmed, not agent-measured. System/per-app locale unchanged. Original note body/title/timestamps checked after owned fixture purge; original manifest restored, installed model/license metadata unchanged. Host runner force-stops disposable process afterward.

Observed Gemma4 load424ms and processVmHWM2064540kB are contextual samples, not performance acceptance or exhaustive memory measurements. Full runs completed without reported native crash/OOM/ANR. Native cancel/subsequent-request and live UI language/source-opening qualification were not completed because semantic selection failed; no operational pass is claimed.

## Supporting fixes and verification limits

Pinned0.19.1 Message.toString returns plain text, not object metadata/thought channels. Therefore no text-serialization repair was justified.

Summary-v3 separates JSON source data from task instructions. JSON escaping is accounted for in map input budgets. Initial repair bisected a word and supplied rds routine checks to the model; corrected splitting now prefers whitespace, with bounded no-whitespace/surrogate-safe fallback and regression. Long physical results above predate this last word-boundary correction and are not evidence of its final behavior. The independent S3 short failure remains decisive, so no extra physical rerun was performed.

Retry now accepts current rendered UI language and snapshots it at execution admission; existing runs/drafts are untouched. Focused VM tests exercise Stop→Retry both directions. This is mechanical support only, not original language-feature semantic acceptance; unused live UI host was removed after selection failed.