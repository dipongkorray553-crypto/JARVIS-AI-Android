# S13 Threat Model (summary)

## Scope
Local Android app (JARVIS), Room/DataStore/files, OkHttp provider calls, Termux loopback, web research, Android STT/TTS, wake-word/overlay foreground services, accessibility/notification services, Skills import/execution, local action ledger.

## Findings (summary)

| Threat | Surface | Existing mitigation | Residual risk | Severity | Verification |
|---|---|---|---|---|---|
| API key leakage | logs/ledger/export | No key storage in ledger; SecretStore used; export excludes secrets | Compromised device can read app storage | High | Code review, tests |
| Prompt/private content leakage to ledger | ActionLedger events | Closed allowlist categories/actions/details; no raw content fields | Future code could add unsafe field (needs review) | High | S13PrivacyLedgerTest, code review |
| External intent spoofing of sensitive actions | MainActivity intent extras | Process-local one-time token + kind allowlist + payload bounds + explicit confirmation | External app can still navigate UI; no secret IPC channel | Medium | S127HardeningTest, code review |
| Unauthorized device action | automation intents | DeviceActionPolicy + confirmation gates + ledger | User may confirm wrong action | High | existing tests/code review |
| Provider failover consent bypass | routing policy | Explicit DISABLED/LOCAL_ONLY/CONSENTED policy; no key/availability as consent | Misconfiguration by user | High | S12.6/S12.7 tests |
| Config/auth/invalid failover bypass | ChatRepository | S12.6.1 guards; allowsFailover only transient | Regression risk | High | tests/code review |
| SSRF/cleartext endpoint abuse | provider/online TTS endpoints | EndpointSecurity HTTPS-only except loopback; network security config | Loopback/local services still reachable by design | Medium | VoiceSecurityS12Test/code review |
| Malicious skill import (zip/path/script) | GitHubSkillImporter/SkillFileStore/Validator | path validation, size/count limits, no script execution, allowlisted tools | Untrusted instructions remain prompt-injection risk | Medium | skill tests/code review |
| Prompt injection via skill context | prompt builder | delimited untrusted context, no tool/permission grant from prompt | Model may follow malicious text | Medium | code review |
| Ledger tampering | local JSONL file | SHA-256 sidecar detects corruption/casual modification | Not tamper-proof on rooted/compromised device | Medium | S127HardeningTest |
| Data deletion misunderstanding | privacy center | explicit confirmation; local-only scope stated; API keys not deleted by history delete | Remote provider copies not deletable | Medium | code review/manual QA |
| Wake-word false listening / restart loop | VoiceWakeWordService | bounded backoff/max errors, explicit error/paused state, permission checks | OEM kills/restrictions; not always-on | Medium | code review/S127 policy test |
| Background mic capture without consent | wake-word service | Android permission + explicit enable + foreground notification | User grants permission then forgets | Medium | manifest/code review |

## Limitations
- Android permissions, SHA-256 sidecars, and process-local tokens are not absolute security.
- No physical-device penetration/runtime validation was performed.
- Rooted/compromised devices can bypass local protections.
