# Cognitive Brain Architecture (Phases 2–3)

JARVIS AI now exposes a self-owned cognitive brain surface on top of the existing pure routing core in
`com.jarvisai.assistant.domain.CognitiveBrain`. The existing `CognitiveBrain` is preserved (backward compatible);
it now holds references to the new self-owned engines instead of duplicating them.

New package: `com.jarvisai.assistant.domain.brain` (pure Kotlin, JVM-testable, no Android dependencies).

## Modules

| Module | Type | Responsibility |
|---|---|---|
| `ReasoningEngine` | object | Decomposes a goal into bounded explicit steps (separators: comma, semicolon, "and", "then"). |
| `DecisionEngine` | object | Picks the highest-scoring option for a `ContextSnapshot`. |
| `ContextAwarenessEngine` | object | Builds a `ContextSnapshot` (facts, recent messages, vision cues, active screen) and a deterministic summary. |
| `WorkingMemory` | class | Bounded short-term buffer (default capacity 50). |
| `LongTermMemory` | interface + `InMemoryLongTermMemory` | Stores user-approved typed `MemoryFact`s (source, timestamp, confidence, expiry, project, keywords, enabled); update/approval/enable/clear/search/forgetExpired/export; active facts require approved + enabled + non-expired. |
| `EpisodicMemory` | interface + `InMemoryEpisodicMemory` | Stores timestamped `Episode` records; list and delete supported. |
| `KnowledgeGraph` | class | Directed graph over string ids; add node/edge (edges require known endpoints), find by label, list edges touching a node. |
| `PlanningEngine` | class | Builds a bounded `ExecutionPlan` from a goal; `canExecute` verifies that step dependencies point at earlier steps. |
| `PersonalityEngine` | object | Explicit persona profile (length policy, tone, emotion/tone style preference, language) → max response length, normalizers, explicit-preference update, honest language-aware instruction. |
| `MemoryRetrieval` | object | Deterministic ranking of active facts (keyword overlap, project boost, recency decay, confidence) with bounded results. |
| `MemoryRetention` | object | Retention-days expiry computation (`0` = keep forever) and expiry check. |
| `MemoryExport` | object | Pure-Kotlin JSON export of memory facts with escaping. |
| `MemoryInferenceEngine` | object | Conservative rule-based extraction of explicit personal facts (English/Bengali/Hindi) into `MemoryCandidate`s only; never persists. |
| `EmotionalContextEngine` | object | Derives an `EmotionalContext` only from explicit user feedback; never infers emotions. |
| `SelfReflectionEngine` | object | Compares expected vs observed and produces a factual `ReflectionRecord`. |
| `ControlledSelfCorrection` | object | Given a failed input and candidate retries, proposes a corrected retry. |
| `ToolExecutionEngine` | class | Executes `Tool`s and returns a typed `ToolResult` (`Succeeded`, `Failed`, `NeedsConfirmation`, `Unsupported`). |
| `ActionVerificationEngine` | class | Verifies an `ActionExecution` with an `ActionVerifier` (default: only `Succeeded` results pass). |

## Integration with the existing CognitiveBrain

`com.jarvisai.assistant.domain.CognitiveBrain` now exposes the engines as members (see `CognitiveBrain.kt`):
`reasoningEngine`, `decisionEngine`, `contextEngine`, `workingMemory`, `longTermMemory`, `episodicMemory`,
`knowledgeGraph`, `planningEngine`, `personalityEngine`, `emotionalContextEngine`, `selfReflectionEngine`,
`controlledSelfCorrection`, `toolExecutionEngine`, `actionVerificationEngine`, and (Phase 3)
`memoryInferenceEngine`, `memoryRetrieval`, `memoryRetention`, `memoryExport`.

Existing routing (`CognitiveBrain.plan`, `respondToVision`, `answerVisionQuestion`) keeps its public
signatures; Phase 4 updates `answerVisionQuestion` to delegate scene answers to the pure
`SceneUnderstandingEngine` (with both a `SceneFrame` overload and a legacy observation overload),
while the new engines remain additive and do not replace the pure routing, intent allowlist, or
cloud-provider paths.

## Phase 4 — Grounded scene understanding

`domain/vision/SceneUnderstandingEngine` provides pure-Kotlin scene models and answers:
- `ObjectDetectionMapper` normalizes boxes to `[0..1]`, handles invalid rectangles, optional/NaN
  confidence and unknown labels without inventing names.
- `SceneFrame`/`CurrentFrameStore` hold the latest transient observation with timestamp and sequence.
- `SceneUnderstandingEngine.routeQuestion/answer/summarize` routes read/face/scene questions in English,
  Bangla and Hindi, rejects stale frames (> 2 s) and stale OCR (> 3 s), separates confident/uncertain/
  unclassified objects, and reports only visible face cues (never identity or emotion).
- `CognitiveBrain.answerVisionQuestion(question, frame, nowMillis, languageCode)` uses this engine;
  the legacy observation/OCR overload builds a synthetic fresh frame for existing callers/tests.
See `docs/REALTIME_VISION_ARCHITECTURE.md` for the full pipeline.

## Honesty rules

- Emotional context is derived only from explicit user feedback (`EmotionalContextEngine.fromFeedback`).
- Self-reflection statements are factual comparisons; they do not claim self-awareness.
- Tool results are typed; only `Succeeded` passes action verification by default.


## Phase 3 — Advanced memory and personality

### Typed memory and Room persistence

`MemoryFact` carries `id`, `text`, `source`, `timestamp`, `approved`, `confidence`, `expiresAt`, `project`,
`keywords`, and `enabled` (all new fields defaulted for backward compatibility). Room schema version 2 adds
`source`, `confidence`, `expiresAt`, `project`, `approved` to `memory_facts` via `MIGRATION_1_2`; existing
rows become enabled, approved manual facts. `MemoryDao` adds `getAllFacts`, `deleteAll`, `deleteExpired`.
`ProductivityRepository` exposes typed save, update, delete/toggle, delete-all, purge-expired, and JSON export.

### Retrieval, expiry, and controls

- Active gate (`MemoryRetrieval.isActive`): approved, enabled, and not expired (`expiresAt == null || expiresAt > now`).
- Ranking (`MemoryRetrieval.rank`): query text/keywords overlap + project boost + recency decay (30-day window)
  + confidence, deterministic tie-break, bounded `limit`; returns only active facts.
- `ChatRepository.buildSystemPrompt` ranks enabled Room facts with the current user message (`limit = 15`),
  excludes disabled/unapproved/expired facts, and preserves the `- key: value` prompt line format.
- `MemoryRetention` computes expiry from retention days (`0` = forever); `JarvisSettings.memoryRetentionDays`
  is stored in DataStore and applied to new manual facts and user-confirmed candidates.
- Memory settings UI supports inspect (source, confidence, project, expiry), edit, delete, toggle, forget-all
  with confirmation, retention selector, export JSON via share sheet, and add with optional project. Expired
  facts are purged when the memory settings ViewModel initializes.

### Conversation inference confirmation

`MemoryInferenceEngine` detects only explicit first-person statements in English, Bengali, and Hindi (name,
preference; English location/profession) and returns `MemoryCandidate`s with source
`"conversation inference"` and rule confidence. `ChatViewModel` stores pending candidates after a user
message; `ChatScreen` shows a Save/Dismiss dialog. Only Save persists the fact (approved, confidence,
retention expiry); Dismiss discards it. Nothing is auto-saved.

### Explicit personality profiles

`PersonalityProfile` adds defaulted `emotionTonePreference` and `languageCode`; `PersonalityEngine` keeps
`maxResponseLength` (80/200/400) and adds allowed-value normalization, `defaultProfile()`,
`applyExplicitPreference()` (ignores null/unknown values), and `instruction()` that includes tone, length,
the explicit style preference, honesty wording ("never claim real emotions or consciousness"), and
language guidance.

`PersonalizationStore` persists response length policy, tone, and emotion/tone preference in encrypted
Keystore-backed vault slots and exposes `StateFlow<PersonalityProfile>`. Only explicit user actions mutate
these values; there is no implicit adaptation. `PersonalizationSettingsScreen` provides the chip controls.
`ChatRepository.buildSystemPrompt` appends `PersonalityEngine.instruction(...)`.

## Phase 3 honesty and verification notes

- Style preferences are preferences only; JARVIS never claims feelings, consciousness, or automatic
  emotional adaptation.
- Verification: JVM unit tests (108 tests, 28 files, 0 failed), Android Lint, and Debug APK build passed in
  CI run `50028020738` on commit `e3f7c66`. Details and limitations: `docs/PHASE_3_IMPLEMENTATION_REPORT.md`.
