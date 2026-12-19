# S13 Privacy, Observability & Production Readiness (partial delivery)

## Baseline
- Starting branch: `s12.7-complete-hardening`
- Starting SHA: `3814d50ab2b64fcdec03782d2df1498a78a2f322` (S12.7 CI green: run 50475572022)
- Target branch: `s13-privacy-observability`

## Delivered (code + tests)
- **S13.1 Privacy Ledger 2.0 (partial/real):** Extended allowlisted ledger model with additive categories: `PROVIDER`, `WEB_RESEARCH`, `VOICE`, `PRIVACY` (+ existing ACTION/CONFIRMATION/SKILL). Added optional bounded allowlisted `detail` metadata (no raw prompts/messages/contacts/keys). Added factory methods and strict validation. Added provider lifecycle/failover/timeout/cancel/failure recording in `ChatRepository` (safe provider id only). Added web research lifecycle recording in `WebResearchClient` (no query stored). Preserved S12.7 SHA-256 integrity sidecar and clear behavior.
- **S13.2 Data Privacy Center (real):** New `PrivacyCenterScreen` + `PrivacyCenterViewModel` showing real settings/provider/failover consent state, real wake/orb running state, real microphone permission state, real voice status (TTS/STT availability/network/issue), real permission statuses, real ledger summary/integrity warning, retention setting, and working controls (open provider/voice/permission settings, open activity timeline, export privacy-safe ledger JSON, export conversation summary action, clear ledger, delete conversation history/notes+reminders/memory facts with confirmation). Wired into navigation and module launcher.
- **S13.3 Data lifecycle (partial):** Local data inventory shown in UI. Privacy-safe ledger export implemented. Conversation/notes/reminders/memory local deletion implemented with explicit confirmation and ledger event. API keys not deleted by conversation deletion. Remote provider-side deletion limitation stated.
- **S13.5/S13.6 reliability/integration (partial):** Existing S12.7 wake-word bounded restart preserved. Provider cancellation/failure recorded as distinguishable outcomes. Koin/nav/timeline filters updated for new categories.
- **S13.7 tests:** `S13PrivacyLedgerTest` added (allowlist/export, prohibited payload rejection, summary/filter). Existing S12/S12.7 regressions preserved.

## Not fully completed / blocked by scope
- Full per-category runtime emission for every microphone/TTS/permission-state transition (partial wiring only; no fake events added).
- Configurable ledger retention UI beyond existing bounded MAX_EVENTS/memory retention display.
- Keystore-backed ledger authenticity (explicitly not claimed; SHA-256 sidecar is corruption/casual-tamper detection only).
- Full instrumented physical-device/runtime validation.
- Full security doc set beyond threat model summary (this report + `S13_THREAT_MODEL.md`).

## Honest limitations
- No physical Moto G96 5G validation.
- Ledger integrity is not cryptographic authenticity on rooted/compromised device.
- Web research/provider requests still transmit data to selected third-party endpoints only when used/configured; export/delete cannot remove remote provider-side data.
- Some S13.1 categories exist and are recorded for provider/web research/privacy; voice/permission lifecycle coverage is partial and code-reviewed.
