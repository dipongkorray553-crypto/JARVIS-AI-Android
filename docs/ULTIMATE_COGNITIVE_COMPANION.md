# Ultimate Cognitive Companion — Architecture & Honest Status

JARVIS claims no consciousness and no human emotions. Everything below is
engineering: deterministic engines, real state flows, and explicit unavailable
states where a capability is not implemented.

## Cognitive pipeline (what actually runs)

Every chat turn still routes through the existing `CognitiveBrain.plan`
(IntentParser allowlist → local actions / research / provider / offline).
Around it, `CognitiveOrchestrator` (`domain/cognitive/`) coordinates:

| Module | Implementation | Integration |
|---|---|---|
| Intent understanding | Existing `IntentParser` + `CognitiveBrain.plan` | Unchanged, every turn |
| Context understanding | `ConversationEngine` (goal + slot facts from the user's own words) | `ChatViewModel` observes every user turn |
| Reasoning / Decision / Planning / Problem solving | Existing Phase-2 brain engines (`ReasoningEngine`, `DecisionEngine`, `PlanningEngine`, knowledge graph) | Retained as pure modules; orchestrator does not fake their execution |
| Response generation | Existing provider streaming (`ChatRepository`) + offline enrichment | `CognitiveOrchestrator.enrichOfflineReply` adds only real saved-item hits and slot-driven follow-ups |
| Self-correction | Existing `ControlledSelfCorrection` / `SelfReflectionEngine` | Retained pure modules |
| Knowledge retrieval | `KnowledgeRetrievalEngine` — lexical ranking over saved notes + approved memory with source attribution and freshness | Wired into the offline path in `ChatViewModel` |
| Memory retrieval | Existing Room memory facts + `MemoryRetrieval` | Unchanged; inference candidates still require user approval |
| Proactive initiative | `ProactiveEngine` — level thresholds, quiet hours (incl. midnight wrap), cooldowns, duplicate prevention, call/media/mic/generation interruption policy | Level persisted (`initiativeLevel` setting, shown in Diagnostics). The engine decides; it never activates mic/camera |
| Tool selection/execution | Existing `DeviceActionPolicy` + `PhoneAutomationManager` | Every `execute()` now appends a verified `ActionAuditRecord` (success from the real outcome, confirmation flags, timestamp) exposed via `AutomationViewModel.auditLog` |
| Safety | Existing allowlist + confirmation gates + permission checks | Unchanged; sensitive actions still require in-app confirmation |

Conversation follow-ups are slot-driven, not scripted: the engine detects a
goal (app/study/work) from the user's words, fills slots only from real
answers (platform, focus, problem, timeline, subject), resolves references
("that project", "the previous one", BN/HI equivalents) to the tracked goal
title, and asks for clarification on vague turns only when no context exists.
Supported question languages: English, Bengali, Hindi.

## API-independent intelligence (honest status)

`ProviderSelectionPolicy` chooses exactly one of:

- `LOCAL_MODEL` — only when a real local provider reports available.
- `CLOUD_PROVIDER` — only when a key is configured **and** a validated connection exists.
- `OFFLINE_RULES` — otherwise: local commands, saved notes/memory retrieval, conversation follow-ups.

`UnavailableLocalModelProvider` is the first-class local provider in this
build and reports **unavailable**: no GGUF model or llama.cpp runtime is
bundled, and large models are never auto-downloaded
(`recommendedTier` is a capability recommendation only, never a claim that a
model fits or is installed). The orchestrator, memory, planning helpers,
local commands and safety engine therefore work fully offline, while
generative replies require either a future user-consented local model
installation or a configured cloud provider.

## Memory architecture

Existing Room persistence remains the source of truth (approved facts with
source/confidence/expiry/enabled). Working/short-term context lives in
`ConversationEngine` + `WorkingMemory`; episodic/semantic helpers from
Phase 2/3 are retained. Inferred candidates are never auto-saved — the
existing confirm dialog gates every permanent fact. Knowledge retrieval over
notes/memory is lexical with freshness ranking (documented as such, not
semantic search).

## Personality, expression and avatar

`expressionFor(OrbVisualState, followUpActive)` derives avatar expressions
from real signals only (ERROR→ERROR, OFFLINE→WARNING, wake/follow-up→CURIOUS,
listening, thinking, processing, speaking, vision). HAPPY_STYLE and CONFUSED
exist in the vocabulary but are not triggered without a real sentiment
signal. The Orb/Female/Male selector above the core persists via
`AssistantAvatarMode`; Female/Male are procedural Canvas bust holograms with
expression-aware brows/eyes and RMS-driven lip-sync while speaking. No GIF is
used for the home core.

## Vision and proactive privacy

Camera remains explicit-start only with a visible indicator, on-device ML Kit
processing, no uploads, no identity/emotion inference, and permission-revoke
handling via `CameraAccessPolicy` (Phase 4). `ProactiveEngine` hard-blocks
suggestions during calls, media playback, microphone use, generation, quiet
hours and cooldowns, and prevents duplicates.

## Diagnostics (self-monitoring)

Service Diagnostics now shows Intelligence mode (computed live from provider
key presence + validated connectivity + local availability) and the persisted
proactive initiative level, alongside the existing voice/service/permission
rows. `CognitiveHealthSnapshot` provides the same mode/counts programmatically
without exposing reasoning traces or user content.

## Known limitations (explicit)

- No bundled local LLM (llama.cpp/GGUF): offline generative chat is unavailable; offline = rules + retrieval + follow-ups.
- No semantic embeddings: knowledge/memory retrieval is lexical (+ freshness), not vector search.
- Proactive suggestions are policy-ready and displayed in diagnostics; automatic spoken proactive utterances are not enabled (by design — initiative must be explicitly enabled by the user in a future release).
- Avatar Female/Male are stylized procedural holograms, not photorealistic assets (image generation was unavailable in the build environment).
- No device/cloud runtime claims beyond CI: camera, microphone, TTS, wake-word and thermal behavior still require the physical-device checklist.
