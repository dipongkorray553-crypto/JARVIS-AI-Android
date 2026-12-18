# JARVIS Hybrid TTS — সম্পূর্ণ ডকুমেন্টেশন

> এই ডকুমেন্টটি `phase4/advanced-voice-vision` ব্রাঞ্চের বাস্তব কোডের ভিত্তিতে লেখা।
> যেখানে কিছু এখনো বাস্তবোয়িত বা পরীক্ষিত নয়, তা স্পষ্টভাবে **Planned** বা **Not Tested** হিসেবে চিহ্নিত।

---

## 1. Project Overview

### Hybrid TTS কী?

JARVIS-এর Hybrid TTS হলো এমন একটি ভয়েস আউটপুট সিস্টেম, যেখানে একাধিক TTS (Text-to-Speech) ইঞ্জিন ধাপে ধাপে ব্যবহৃত হয়:

1. **Online TTS** (নেটওয়ার্ক থাকলে)
2. **Offline TTS** (ডিভাইসে ইনস্টল করা Android voice)
3. **Android Native TTS fallback** (সবশেষে নিরাপদ পতন)

### কেন Online + Offline একসাথে?

| পরিস্থিতি | Online TTS | Offline TTS |
|---|---|---|
| উচ্চমানের বাংলা কণ্ঠ | সাধারণত ভালো | ডিভাইসের ভয়েস ডেটার উপর নির্ভরশীল |
| ইন্টারনেট ছাড়া | ❌ কাজ করে না | ✅ কাজ করতে পারে |
| ভয়েস ডেটা না থাকলে | ✅ কাজ করে | ❌ কাজ করে না |
| লেটেন্সি | নেটওয়ার্কের উপর নির্ভরশীল | সাধারণত কম |

একটির ব্যর্থতা অন্যটি দিয়ে পূরণ করা হয়, তাই ইন্টারনেট বা ভয়েস ডেটা না থাকলেও JARVIS সম্পূর্ণ নীরব থাকে না।

### মূল উদ্দেশ্য ও সুবিধা

- বাংলা, ইংরেজি ও হিন্দি ভাষায় উত্তর শোনানো
- কোনো একটি ইঞ্জিন ব্যর্থ হলে স্বয়ংক্রিয়ভাবে পরবর্তী ইঞ্জিনে যাওয়া
- Bengali-English মিশ্র বাক্য সঠিকভাবে পড়া
- Markdown-যুক্ত AI উত্তরকে মানুষের শোনার উপযোগী বাক্যে রূপান্তর
- সবসময় সৎ স্ট্যাটাস দেখানো (কোন ইঞ্জিন আসলে ব্যবহার হচ্ছে)

---

## 2. Architecture

### মূল কম্পোনেন্ট

| কম্পোনেন্ট | ফাইল | কাজ |
|---|---|---|
| `VoiceRouting` | `voice/VoiceRouting.kt` | খাঁটি Kotlin সিদ্ধান্ত-লজিক: কোন ইঞ্জিন ব্যবহার হবে |
| `VoiceOutputEngine` | `voice/SpeechAndTtsEngine.kt` | প্রকৃত TTS ও অডিও প্লেব্যাক |
| `TtsVoiceInspector` | `voice/TtsVoiceInspector.kt` | ইনস্টল করা ভয়েস ও নেটওয়ার্ক ক্ষমতা মাপা |
| `OnlineTtsClient` | `voice/OnlineTtsClient.kt` | অনলাইন এন্ডপয়েন্ট থেকে অডিও ফাইল নামানো |
| `ElevenLabsClient` | `network/ElevenLabsClient.kt` | ElevenLabs premium কণ্ঠ |
| `TermuxNeuralTtsClient` | `voice/TermuxNeuralTtsClient.kt` | Termux-এ চলা Mithi নিউরাল TTS সার্ভারের ক্লায়েন্ট |
| `VoiceSessionCoordinator` | `voice/VoiceSessionCoordinator.kt` | মাইক্রোফোন ও স্পিকারের একক-মালিকানা নিয়ন্ত্রণ |
| `BengaliSpeechPreprocessor` | `voice/BengaliSpeechPreprocessor.kt` | সংখ্যা, তারিখ, সময়, মুদ্রা বাংলা শব্দে রূপান্তর |
| `SpeechOutputFormatter` | `voice/SpeechOutputFormatter.kt` | Markdown → শোনার উপযোগী টেক্সট |
| `SpeechDeliveryPlanner` | `voice/SpeechDeliveryPlanner.kt` | আবেগ-ভিত্তিক বিরতি ও অংশ পরিকল্পনা |
| `EmotionEngine` | `domain/cognitive/EmotionEngine.kt` | সম্ভাব্য আবেগ শনাক্ত (EN/BN/HI) |
| `PersonaEngine` | `domain/cognitive/PersonaEngine.kt` | JARVIS-এর ধারাবাহিক ব্যক্তিত্ব |

### Architecture Diagram

```mermaid
flowchart TD
    A[AI উত্তর / Chat reply] --> B[SpeechOutputFormatter<br/>Markdown পরিষ্কার]
    B --> C{VoiceRouting.choose<br/>preference + capability + network}
    C -- ElevenLabs selected & key exists --> D[ElevenLabsClient<br/>premium online]
    C -- Online TTS selected/fallback --> E[OnlineTtsClient<br/>HTTP GET audio]
    C -- Installed device voice --> F[Android TextToSpeech<br/>offline/online voice]
    C -- কোনো ভয়েস নেই --> G[English on-device fallback]
    G --> H{তাও নেই?}
    H -- হ্যাঁ --> I[VoiceDelivery.NONE<br/>সৎ ব্যর্থতা বার্তা]
    H -- না --> F

    B -. Bengali হলে .-> J[BengaliSpeechPreprocessor<br/>সংখ্যা/তারিখ/সময়/মুদ্রা]
    J --> F

    K[Termux Mithi server<br/>127.0.0.1:3002] -. default-off .-> L[TermuxNeuralTtsClient]
    L -. সফল হলে .-> M[MediaPlayer]
    D --> M
    E --> M
    F --> N[Android TTS speaker]
```

> Mermaid সাপোর্ট না থাকলে উপরের বর্ণনাটি সমানভাবে প্রযোজ্য: চারটি আউটপুট পথ (`PREMIUM`, `ONLINE`, `OFFLINE`, `NONE`) এবং একটি ঐচ্ছিক নিউরাল পথ।

---

## 3. How It Works (ধাপে ধাপে)

1. **AI থেকে উত্তর পাওয়া** — Chat/voice reply টেক্সট হিসেবে আসে (streaming শেষে চূড়ান্ত উত্তর)।
2. **উত্তর TTS Engine-এ পাঠানো** — `VoiceOutputEngine.speak(text)` ডাকা হয়। এটি প্রথমে `SpeechOutputFormatter.format()` দিয়ে Markdown সরায় এবং মাইক/স্পিকার session claim করে।
3. **ইন্টারনেট থাকলে Online TTS** — `VoiceRouting.choose()` নেটওয়ার্ক (validated internet) ও অনলাইন এন্ডপয়েন্ট থাকলে `VoiceDelivery.ONLINE` দেয়; `OnlineTtsClient` অডিও ফাইল নামায়।
4. **Online TTS ব্যর্থ হলে Offline TTS** — নেটওয়ার্ক নেই বা অনলাইন ব্যর্থ হলে ইনস্টল করা Android voice-এর দিকে যায় (`OFFLINE`)।
5. **Offline Engine ব্যর্থ হলে Android Native TTS** — `VoiceOutputEngine` সবসময় Android `TextToSpeech` ইঞ্জিনকেই শেষ অবলম্বন হিসেবে ব্যবহার করে; কোনো ভয়েসই না থাকলে English on-device voice চেষ্টা করে, তাও না থাকলে `VoiceDelivery.NONE` সৎ বার্তা দেয়।
6. **তৈরি হওয়া অডিও JARVIS-এ বাজানো** — ফাইল হলে `MediaPlayer`; Android TTS হলে সরাসরি `TextToSpeech.speak()` (utterance ID ট্র্যাকিং সহ)। ব্যবহারকারী থামালে `interruptByUser()`।

### Automatic Provider Switching

`VoiceRouting.choose()` একটি খাঁটি (pure) ফাংশন — Android ছাড়াই ইউনিট টেস্ট করা যায় (`VoiceRoutingTest`):

| Preference | অবস্থা | ফলাফল |
|---|---|---|
| `SYSTEM_TTS` | language voice আছে + offline voice আছে | `OFFLINE` |
| `SYSTEM_TTS` | language voice আছে, শুধু network voice | `ONLINE` |
| `ONLINE_TTS` | internet আছে | `ONLINE` |
| `ELEVENLABS_PREMIUM` | key আছে + enabled | `PREMIUM` |
| `ELEVENLABS_PREMIUM` | key নেই | ইনস্টল করা Android voice / online fallback |
| যে কোনো | নেটওয়ার্ক নেই, offline voice আছে | `OFFLINE` |
| যে কোনো | কোনো voice নেই | English fallback → নাহলে `NONE` |

---

## 4. Online TTS

### ব্যবহৃত Provider ও API

| Provider | API | Key দরকার? |
|---|---|---|
| **Default online endpoint** | Google Translate TTS (অনানুষ্ঠানিক, `translate_tts`) | না |
| **কাস্টম এন্ডপয়েন্ট** | ব্যবহারকারীর দেওয়া URL টেমপ্লেট (`{lang}`, `{text}`) | এন্ডপয়েন্ট-নির্ভর |
| **ElevenLabs** (আলাদা premium অপশন) | `api.elevenlabs.io` ভয়েস সিনথেসিস | হ্যাঁ (নিজের key) |

ডিফল্ট এন্ডপয়েন্ট:

```
https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl={lang}&q={text}
```

`{lang}` = `bn` (বাংলা), `hi`, `en`; `{text}` = URL-encoded বাক্য।

### বাংলা ভাষা ও নারী কণ্ঠ

- ডিফল্ট এন্ডপয়েন্ট বাংলা (`bn`) সাপোর্ট করে, তবে এটি একটি **অনানুষ্ঠানিক পাবলিক এন্ডপয়েন্ট** — কোনো গ্যারান্টি বা SLA নেই, যেকোনো সময় পরিবর্তন হতে পারে।
- নারী কণ্ঠ: ডিফল্ট এন্ডপয়েন্টে ভয়েস বেছে নেওয়ার কোনো প্যারামিটার নেই। নারী কণ্ঠ নির্বাচন সম্ভব **ElevenLabs premium**-এ (ভয়েস প্রোফাইল থেকে) অথবা **Android system voice** তালিকা থেকে (`systemVoiceName`) — নির্ভর করে ইনস্টল করা ভয়েস ডেটার উপর।

### API Key কোথায় রাখতে হবে

`SecretStore` (Android Keystore-backed AES-GCM) — slot: `provider_<id>` (ElevenLabs-এর জন্য আলাদা slot `elevenlabs_api_key`)। কখনো `BuildConfig`, কোড বা Git-এ রাখা হবে না।

### Request/Response Flow

```text
স্পিক করার অনুরোধ
   │
   ▼
URL তৈরি: template.replace({lang}).replace({text}, URLEncoder UTF-8)
   │
   ▼
HTTP GET  (Accept: audio/mpeg, audio/*)
   │
   ├─ 200 + audio Content-Type → cacheDir/jarvis_online_tts_<ts>.mp3 → MediaPlayer
   ├─ non-audio content-type → IllegalStateException (সৎ ব্যর্থতা)
   └─ ব্যর্থ/খালি → Result.failure → Android TTS fallback
```

### Internet না থাকলে কী হবে

`TtsVoiceInspector.isNetworkAvailable()` (ConnectivityManager, `NET_CAPABILITY_VALIDATED`) false হলে `VoiceRouting` অনলাইন route দেয় না; ইনস্টল করা offline voice ব্যবহার হবে।

### Free Tier, Billing ও সম্ভাব্য খরচ

- ডিফল্ট Google Translate TTS এন্ডপয়েন্ট: **কোনো API key বা billing নেই**, কিন্তু অনানুষ্ঠানিক ও সীমিত।
- **ElevenLabs একটি paid subscription সার্ভিস** — শুধুমাত্র ব্যবহারকারী নিজে key দিলে ও চালু করলে ব্যবহার হবে; কখনো স্বয়ংক্রিয়ভাবে চালু হয় না। খরচ ElevenLabs-এর নিজস্ব প্ল্যান অনুযায়ী।
- Termux Mithi নিউরাল TTS সম্পূর্ণ বিনামূল্যে/ওপেন-সোর্স (Apache-2.0)। কোনো credential ছাড়াই চলে।

---

## 5. Offline TTS

### ব্যবহৃত Engine

Android-এর ইনস্টল করা **System TextToSpeech** ইঞ্জিন (যেমন Google Speech Services / Samsung TTS)। JARVIS নিজে কোনো মডেল বান্ডেল করে না।

`TtsVoiceInspector.inspect()` প্রতিটি language-এর জন্য মাপে:
- `languageAvailable` — ভাষাটি সাপোর্টেড কিনা
- `offlineVoiceAvailable` — ইনস্টল করা ভয়েস নেটওয়ার্ক ছাড়া চলবে কিনা
- `onlineVoiceAvailable` — শুধু network voice আছে কিনা
- `voiceName`, `engineLabel`

### Model Download ও Installation

Voice ডেটা **Android সিস্টেম সেটিংস** থেকে ইনস্টল করতে হয়:

1. Settings → System → Languages & input → Text-to-speech output
2. ইঞ্জিন নির্বাচন → Install voice data
3. Bengali (Bangladesh) ডেটা ডাউনলোড

JARVIS-এর ভেতর থেকেও `TtsVoiceInspector.openVoiceInstallation()` দিয়ে সিস্টেম সেটিংস খোলা যায় (Voice Console / Diagnostics-এ বাটন আছে)।

### প্রথমবার সেটআপ

প্রথমবার চালু হলে `VoiceOutputEngine` Android `TextToSpeech` ইঞ্জিন ইনিশিয়ালাইজ করে, তারপর ইনস্টল করা ভয়েস তালিকা মাপে। কোনো Bengali voice না থাকলে সৎভাবে "Voice data missing" নোট দেখায় এবং English/online fallback ব্যবহার করে।

### Internet ছাড়া

যদি ইনস্টল করা ভয়েস truly offline হয় → কাজ করবে। Speech **recognition** (STT)-এর জন্য: Android `SpeechRecognizer` নেটওয়ার্ক ব্যবহার করতে পারে, তাই JARVIS কখনো "গ্যারান্টেড offline STT" দাবি করে না (`OfflineSpeechCapability` এটা স্পষ্ট লিখে রাখে)।

### Model Storage Location

ভয়েস ডেটা Android সিস্টেমের নিজস্ব জায়গায় থাকে (সাধারণত `/data/user/0/<tts-engine-package>/...`)। JARVIS সেগুলো পড়ে না, কেবল Android API-এর মাধ্যমে ব্যবহার করে।

### Voice Quality ও সীমাবদ্ধতা

- Bengali voice quality নির্ভর করে ইনস্টল করা ডেটা ও ইঞ্জিনের উপর
- অনেক ডিভাইসে বাংলা voice ডিফল্টে থাকে না
- Emotional intonation সীমিত — Android TTS শুধু `speechRate` ও `pitch` সমর্থন করে
- `SpeechRecognizer`-এর offline ক্ষমতা ডিভাইস-নির্ভর

---

## 6. Bengali Voice Configuration

### ভাষা নির্বাচন

`AssistantLanguage`: `bn-BD` (বাংলা), `en-US`, `hi-IN`। পুরনো বা সংক্ষিপ্ত ট্যাগ (`bn`, `bn-IN`) স্বয়ংক্রিয়ভাবে `bn-BD`-তে ম্যাপ হয় (বাংলাদেশি বাংলা অগ্রাধিকার)।

### নারী কণ্ঠ নির্বাচন

- **Android voice:** `systemVoiceName` সেটিংসে ইনস্টল করা ভয়েসের তালিকা থেকে বেছে নেওয়া যায় (`TtsVoiceInspector.voiceOptions`)। কোনো ভয়েসের নামে "female" লেবেল থাকলে তা তালিকায় দেখাবে; কোনো জাল "female" ফ্ল্যাগ নেই।
- **ElevenLabs:** `activeVoiceProfileId` দিয়ে প্রোফাইল-ভিত্তিক কণ্ঠ (stability, similarity, style সহ)।
- **Mithi (Termux):** পাঁচটি নারী কণ্ঠ — `charvi`, `ahana`, `vaidehi`, `malini`, `jahnavi` (এগুলো শুধু নাম; শুনে মূল্যায়ন করা হয়নি)।

### Speed, Pitch, Emotion ও Pronunciation

| নিয়ন্ত্রণ | কীভাবে |
|---|---|
| Speed | `speechRate` (0.5–2.0), Android `setSpeechRate` |
| Pitch | `speechPitch` (0.5–2.0), Android `setPitch` |
| Emotion | `EmotionEngine` শুধু **rate/pitch/বিরতি পরিকল্পনা** করে — কখনো দাবি করে না যে pitch বদলালেই সত্যিকারের আবেগ তৈরি হয় |
| Professional Bengali cadence | `professionalBengaliVoice` — বাংলায় থিতু, ধীর, শান্ত delivery |
| Pronunciation | `BengaliSpeechPreprocessor` সংখ্যা/তারিখ/সময়/মুদ্রা শব্দে রূপান্তর করে |

### Bengali Text Normalization

`BengaliSpeechPreprocessor.prepare()`:

1. Unicode **NFC** normalization
2. বাংলা অঙ্ক (`১২৩`) → সমসংখ্যক ASCII → শব্দে (`বারো`, `তিন` …)
3. Punctuation normalization (`!!!` → `!`, `..` → `…`)
4. Abbreviation expansion (`e.g.` → `for example`, `Dr.` → `Doctor`)
5. সময়: `10:30` → `দশটা ত্রিশ মিনিট`
6. তারিখ: `18/12/2026` → `আঠারো ডিসেম্বর দুই হাজার ছাব্বিশ`
7. মুদ্রা: `৳500` → `পাঁচশত টাকা`, `$5` → `five dollars`
8. সংখ্যা: বাংলা প্রসঙ্গে বাংলা শব্দ (কোটি/লক্ষ/হাজার গ্রুপিং), নাহলে ইংরেজি শব্দ

### ইংরেজি শব্দ ও মিশ্র বাক্য

বাংলা বাক্যের ভেতরে ইংরেজি টেকনিক্যাল শব্দ (যেমন `Termux`, `server`) অপরিবর্তিত থাকে — পুরো ইংরেজি অংশ বাংলা লিপিতে ট্রান্সলিটারেট করা হয় না। `BengaliIntelligence.detect()` script মিশ্রণ শনাক্ত করে এবং `replyInstruction()` স্বাভাবিক মিশ্রণ ধরে রাখতে বলে।

### Markdown ও Long Answer

`SpeechOutputFormatter`:
- কোড ব্লক পড়া হয় না → "Code omitted"
- লিংক: দৃশ্যমান লেবেল রাখে
- URL: `example dot com slash v1` হিসেবে পড়ে
- Heading/table/quote চিহ্ন সরায়, অর্থ অপরিবর্তিত
- `chunk(maxChars)` লম্বা উত্তর শব্দ না কেটে ভাগ করে

---

## 7. Installation & Setup

### প্রয়োজনীয়তা

| জিনিস | সংস্করণ |
|---|---|
| JDK | 17 (CI-তে Temurin 17) |
| Gradle | Wrapper 8.9 (`gradle-wrapper.properties`) |
| Android SDK | compileSdk 35, targetSdk 35, minSdk 26 |
| Kotlin | 2.0.21 |

### Repository ক্লোন

```bash
git clone https://github.com/dipongkorray553-crypto/JARVIS-AI-Android.git
cd JARVIS-AI-Android
git checkout phase4/advanced-voice-vision
```

### Android Studio/Gradle Setup

```bash
# Android Studio-তে: File > Open > JARVIS-AI-Android ফোল্ডার
# অথবা কমান্ডলাইন:
./gradlew tasks
```

### Dependencies

প্রধান TTS-সম্পর্কিত: OkHttp (+ logging interceptor), Gson, Kotlinx Coroutines, Koin, Room, Compose। নতুন কোনো TTS লাইব্রেরি যোগ করা হয়নি।

### API Configuration

- ElevenLabs key: অ্যাপের ভেতরে API Vault/ElevenLabs সেটিংস থেকে (এনক্রিপ্টেড সংরক্ষণ)
- Online TTS এন্ডপয়েন্ট: ElevenLabs সেটিংস স্ক্রিনে টেমপ্লেট লেখা যায়
- Termux গেটওয়ে টোকেন: Provider Settings-এ (ঐচ্ছিক)

### Offline Model Installation

সিস্টেম TTS সেটিংস থেকে Bengali voice ডেটা ইনস্টল করতে হবে (উপরের Section 5)।

### Permissions

`AndroidManifest.xml` থেকে প্রাসঙ্গিক:

| Permission | কেন |
|---|---|
| `INTERNET` | Online TTS, AI provider, Termux |
| `RECORD_AUDIO` | ভয়েস ইনপুট (TTS আউটপুটের জন্য নয়) |
| `POST_NOTIFICATIONS` | Foreground voice notification |
| `FOREGROUND_SERVICE*` | Background voice service |
| `SYSTEM_ALERT_WINDOW` | Floating orb overlay |

### Build ও APK Installation

```bash
./gradlew assembleDebug          # APK: app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Termux Neural TTS (ঐচ্ছিক, বর্তমানে default-off)

বিস্তারিত কমান্ড `tools/termux/mithi_tts_server.py`-এর হেডারে আছে। এই সার্ভারটি ডেভেলপমেন্ট পরিবেশে চালানো হয়নি — ফোনে চালিয়ে `/health` যাচাই করতে হবে।

---

## 8. How to Use

### Online Voice চালু করা

1. Sidebar → Voice Console → Settings (বা ElevenLabs সেটিংস স্ক্রিন)
2. Voice Engine → **Online TTS**
3. (ঐচ্ছিক) নিজের এন্ডপয়েন্ট টেমপ্লেট দিন

### Offline Voice চালু করা

1. সিস্টেম TTS ইনস্টল করা ভয়েস ডেটা নিশ্চিত করুন
2. Voice Engine → **Android system TTS**
3. Voice তালিকা থেকে পছন্দের বাংলা voice বাছাই করুন

### Automatic Mode

আলাদা "Automatic" সুইচ নেই — routing নিজে থেকেই কাজ করে: পছন্দের ইঞ্জিন ব্যর্থ হলে পরের ইঞ্জিনে যায় (Section 3-এর টেবিল)। কোনোবার `NONE` হলে এর কারণ Voice Console-এ দেখতে পাবেন।

### Voice পরিবর্তন

Voice Engine স্ক্রিন → installed voice তালিকা → নির্বাচন।

### Speed/Pitch পরিবর্তন

স্লাইডার: Speech Speed (0.5x–2.0x), Voice Pitch (0.5–2.0)। বাংলা professional cadence চাইলে টগল।

### API Key পরিবর্তন

API Vault → provider/key → নতুন key লিখে Save। খালি লিখে Save করলে key মুছে যাবে।

### Offline Model Download

সিস্টেম TTS সেটিংস → Install voice data → Bengali। (JARVIS ইনস্টলেশন স্ক্রিন খোলার বাটন দেয়।)

---

## 9. Troubleshooting

| সমস্যা | সম্ভাব্য কারণ | সমাধান |
|---|---|---|
| বাংলা উচ্চারণ ভুল | voice ডেটা নেই বা ভুল voice নির্বাচিত | Bengali voice ডেটা ইনস্টল, ভিন্ন voice চেষ্টা, Online TTS ব্যবহার |
| Online API ব্যর্থ | ইন্টারনেট নেই / এন্ডপয়েন্ট বন্ধ | নেটওয়ার্ক চেক; কাস্টম এন্ডপয়েন্ট ঠিক আছে কিনা দেখুন |
| Offline Model Load Error | Bengali voice ইনস্টল নেই | সিস্টেম TTS সেটিংস থেকে ডেটা ইনস্টল |
| No Internet | কানেকশন নেই | offline voice ব্যবহার হবে; বাংলা voice না থাকলে English fallback |
| Audio Playback Error | ফাইল নষ্ট/খালি | আবার চেষ্টা করুন; online TTS বন্ধ করে Android TTS ব্যবহার |
| Voice খুব রোবটিক | Android TTS-এর সীমাবদ্ধতা | Online TTS/ElevenLabs চেষ্টা; speed কমানো |
| App Crash | rare; CI-verified code | Diagnostics স্ক্রিন থেকে services restart; logcat রিপোর্ট করুন |
| API Authentication Error | ভুল/মেয়াদোত্তীর্ণ key | API Vault-এ নতুন key; HTTP 401 বার্তা চেক |

**Logcat থেকে সমস্যা দেখতে (কোনো secret ছাড়া):**

```bash
adb logcat -d -v threadtime | grep -E "AndroidRuntime|FATAL|jarvisai" | tail -n 100
```

---

## 10. Security & Privacy

- **API Key সংরক্ষণ:** `SecretStore` — Android Keystore-এ রাখা key দিয়ে AES-GCM এনক্রিপশন। Key কখনো plain text, Git বা Logcat-এ যায় না। `HttpLoggingInterceptor` শুধু `BASIC` লেভেল এবং `Authorization`/`xi-api-key` হেডার redact করা।
- **কথোপকথন কোথায় যায়:** Online TTS/ElevenLabs/LLM ব্যবহার করলে প্রয়োজনীয় টেক্সট সংশ্লিষ্ট সার্ভারে পাঠানো হয় (সেবার শর্ত প্রযোজ্য)।
- **Offline Mode-এ ডেটা:** Android TTS offline voice হলে টেক্সট ডিভাইস ছাড়ে না। STT offline গ্যারান্টেড নয় (`OfflineSpeechCapability`)।
- **Network Permission:** `INTERNET` ব্যতীত online কোনো সেবা কাজ করে না; loopback cleartext শুধু localhost-এ অনুমোদিত (`network_security_config.xml`), বাকি সব HTTP নিষিদ্ধ।
- **Logging নীতি:** কোনো API key, পুরো Authorization হেডার বা sensitive memory Logcat/UI-তে দেখানো হয় না।

---

## 11. Testing & Verification

### স্বয়ংক্রিয়ভাবে পরীক্ষিত (CI-তে পাস)

`phase4/advanced-voice-vision` @ `8e6d856`-এ সর্বশেষ পূর্ণ CI (GitHub Actions run `50270988951`): **270 tests / 0 failed / 0 ignored**, Lint pass, Debug APK build pass।

TTS-সংক্রান্ত টেস্ট ফাইল:

| টেস্ট ফাইল | কী যাচাই করে |
|---|---|
| `VoiceRoutingTest.kt` | Online/offline/premium/fallback সিদ্ধান্ত |
| `VoiceSessionCoordinatorTest.kt` | মাইক/স্পিকার একক-মালিকানা, interruption |
| `OfflineSpeechCapabilityTest.kt` | সৎ offline মূল্যায়ন |
| `ProfessionalVoiceTest.kt` | বাংলা cadence |
| `BengaliSpeechPipelineTest.kt` | সংখ্যা/তারিখ/সময়/মুদ্রা, Markdown, chunking, pause plan |
| `EmotionPersonaBengaliTest.kt` | আবেগ শনাক্তকরণ, persona, বাংলা script |

### যা বাস্তবে এখনো পরীক্ষা করা হয়নি (Not Tested)

- **Online TTS Test** (আসল নেটওয়ার্কে Google Translate এন্ডপয়েন্ট) — Not Tested
- **Offline TTS Test** (ডিভাইসে বাংলা voice) — Not Tested on device
- **Automatic Fallback Test** (ডিভাইসে) — শুধু ইউনিট লজিক পরীক্ষিত
- **Bengali Female Voice Test** (শুনে মূল্যায়ন) — Not Tested
- **Airplane Mode Test** — Not Tested on device
- **Audio Output Test** (স্পিকার/হেডফোন) — Not Tested on device
- **Mithi neural TTS** (`/tts` real audio) — Not Tested; সার্ভার কখনো চালানো হয়নি

> উপরের যেকোনো ফিচার "Tested" হিসেবে দাবি করা হয় না, যতক্ষণ না বাস্তব ডিভাইসে যাচাই হয়।

---

## 12. Current Implementation Status

| ফিচার | স্ট্যাটাস | ব্যাখ্যা |
|---|---|---|
| VoiceRouting (pure decision logic) | ✅ Implemented | ইউনিট টেস্ট পাস |
| Android TTS path (speak, rate, pitch, voice) | ✅ Implemented | Compile + unit; ডিভাইস আউটপুট Not Tested |
| Online TTS client (default + custom endpoint) | ✅ Implemented | ক্লায়েন্ট কোড সম্পূর্ণ; আসল নেটওয়ার্ক কল Not Tested |
| ElevenLabs premium path | ✅ Implemented | Key এনক্রিপ্টেড; আসল synth Not Tested |
| Bengali preprocessor / formatter / planner | ✅ Implemented | ১৮টি টেস্ট পাস |
| Emotion detection + persona + prosody plan | ✅ Implemented | টেস্ট পাস; শোনার মান Not Tested |
| Termux neural TTS client (`TermuxNeuralTtsClient`) | ✅ Implemented (code) | default-off; সার্ভার ছাড়া ব্যবহার করা যাবে না |
| Termux Mithi server script | ⚠️ Written, NOT executed | `tools/termux/mithi_tts_server.py` — ফোনে চালিয়ে যাচাই দরকার |
| Neural TTS settings UI | ⬜ Planned | runtime যাচাই না হওয়া পর্যন্ত ইচ্ছাকৃতভাবে বন্ধ |
| Voice evaluation (5 female voices) | ❌ Not Started | শোনা প্রয়োজন |
| Audio focus management | ⚠️ Missing | বর্তমানে session coordinator আছে, `requestAudioFocus` নেই |
| Per-segment silence playback | ⬜ Planned | এখন pause punctuation-এ সীমাবদ্ধ |
| Offline STT guarantee | ⚠️ Not possible | কোনো বান্ডেল STT রানটাইম নেই — সৎভাবে জানানো হয় |
| Device-level verification (Moto G96 5G) | 🟥 Not Tested | ডিভাইস নেই |
| Background voice after Home | 🟥 Not Verified | ডিভাইসে পরীক্ষা প্রয়োজন |
| Overlay permission flow on device | 🟥 Not Verified | ডিভাইসে পরীক্ষা প্রয়োজন |

---

## 13. Developer Guide

### কোন ফাইল কোন কাজ করে

- `voice/VoiceRouting.kt` — routing সিদ্ধান্ত ও স্ট্যাটাস মডেল (Android-মুক্ত)
- `voice/SpeechAndTtsEngine.kt` — `VoiceRecognizerManager` (STT) ও `VoiceOutputEngine` (TTS + playback)
- `voice/TtsVoiceInspector.kt` — installed voice capability ও network মাপা
- `voice/OnlineTtsClient.kt` — online endpoint client
- `voice/TermuxNeuralTtsClient.kt` — Mithi server client + WAV cache
- `voice/BengaliSpeechPreprocessor.kt` / `SpeechOutputFormatter.kt` / `SpeechDeliveryPlanner.kt` — টেক্সট পাইপলাইন
- `domain/cognitive/EmotionEngine.kt` / `PersonaEngine.kt` / `BengaliIntelligence.kt` — ভাষা ও আবেগ
- `tools/termux/mithi_tts_server.py` — Termux server
- `voice/VoiceSessionCoordinator.kt` — mic/speaker ownership

### নতুন TTS Provider কীভাবে যুক্ত করবে

1. `OnlineTtsClient`-এর মতো একটি ক্লায়েন্ট ক্লাস লিখুন (`synthesizeToFile(...): Result<File>`)।
2. `VoiceDelivery`-এ নতুন মান (বা বিদ্যমান ONLINE ব্যবহার) ঠিক করুন।
3. `VoiceRouting.choose()`-এ শর্ত ও সৎ `reason` যোগ করুন এবং `VoiceRoutingTest`-এ কেস লিখুন।
4. `VoiceOutputEngine.speak()`-এর `when`-এ route বান্ড করুন।
5. Koin `AppModule`-এ ক্লায়েন্ট provide করুন।

### নতুন বাংলা Voice Model কীভাবে যুক্ত করবে (Mithi)

1. Termux-এ মডেল ইনস্টল করে `tools/termux/mithi_tts_server.py` চালান।
2. `/health` ও `/tts` curl দিয়ে যাচাই করুন।
3. অ্যাপে `localNeuralServerUrl` সঠিক পোর্টে সেট করুন (ডিফল্ট `http://127.0.0.1:3002`)।
4. `localNeuralTtsEnabled` চালু করুন (বর্তমানে প্রোগ্রাম্যাটিকভাবে; UI Planned)।
5. কণ্ঠ পছন্দের জন্য `localNeuralVoice` সেট করুন।
6. আসল WAV তৈরি হলে তখনই settings UI যোগ করবেন।

### ভবিষ্যতে Voice Quality উন্নতির পথ

- Bengali voice থাকা ডিভাইসে system voice নির্বাচনের সুপারিশ
- Neural path-এর জন্য multi-segment playback (প্রকৃত বিরতি সহ)
- Audio focus (AUDIOFOCUS_GAIN_TRANSIENT) যোগ করা
- শুনে voice মূল্যায়ন করে ডিফল্ট কণ্ঠ নির্ধারণ
- Online TTS এন্ডপয়েন্টের জন্য retry/backoff
- STT offline সক্ষমতা থাকলে তদানুযায়ী আপডেট

---

*ডকুমেন্ট শেষ। সর্বশেষ আপডেট: `phase4/advanced-voice-vision` @ `8e6d856`-পরবর্তী অবস্থা।*