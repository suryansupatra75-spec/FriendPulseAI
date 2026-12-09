# FriendPulse AI

FriendPulse AI is a native Android assistant (Kotlin + Jetpack Compose) that acts like a helpful AI friend for your messaging apps. It listens for incoming message notifications, remembers past conversation context locally on your phone, lets you chat directly with your AI friend companion, and drafts or sends context-aware replies in your chosen tone—at **$0 cost** using the built-in Offline Friend Brain or free-tier cloud AI keys.

---

## Key Features

- **Native Android Notification Auto-Responder**: Uses Android's official `NotificationListenerService` and messaging notifications' `RemoteInput` quick-reply mechanism (no root or Accessibility screen scraping).
- **Multi-App Connections**: Supports **WhatsApp**, **WhatsApp Business**, **Telegram**, **Telegram X**, **Instagram**, **Messenger**, **Google Messages (SMS)**, **Samsung Messages**, **Discord**, **Signal**, plus custom Android package names.
- **100% Free AI Options + Offline Fallback**:
  - **Offline Friend Brain**: Built-in, zero setup, works offline with no API key. Also serves as an automatic fallback whenever you have no internet or hit an API limit.
  - **Google Gemini (Free Tier)**: Uses `gemini-2.5-flash` via Google AI Studio.
  - **Groq Cloud (Free Tier)**: Uses fast Llama 3.3 (`llama-3.3-70b-versatile`).
  - **OpenRouter Free / Local Ollama**: Any OpenAI-compatible free endpoint or self-hosted Ollama URL.
- **Conversation Memory & Friend Chat**: Stores past threads and messages locally in SQLite (`friendpulse.db`) so replies stay grounded in your actual chat history, and lets you talk to your AI friend about past conversations.
- **Reply Styles & Custom AI Agents**: Switch between **Friend**, **Chill**, **Polite**, **Witty**, **Busy**, and **Custom** styles, or create custom AI agents with their own persona prompt, Auto-Send vs. Draft approval mode, app filters, contact filters, and keyword triggers.
- **Built-in Simulator**: Test incoming messages, custom agents, and AI responses safely inside the app before enabling live auto-replies.

---

## 1. Get the FREE APK Using GitHub Actions (No Android Studio Needed!)

You do **not** need to install Android Studio or configure a local Android SDK to get an installable APK. GitHub Actions builds it for free in the cloud:

1. **Create a free GitHub account** at [github.com](https://github.com) if you do not have one yet.
2. **Create a new repository** on GitHub and push this `FriendPulseAI` project folder to the `main` (or `master`) branch.
3. Open your repository on GitHub and click the **Actions** tab at the top.
4. Select **Build Debug APK** from the workflows list.
   - Pushing to `main` or `master` starts the build automatically.
   - You can also click **Run workflow** at any time to trigger a manual build.
5. Wait ~2–4 minutes for the workflow run to finish with a green checkmark.
6. Click the completed workflow run, scroll down to **Artifacts**, and download **`FriendPulseAI-debug-apk`**.
7. **Unzip** the downloaded `.zip` file on your computer or phone to extract `app-debug.apk`.
8. Transfer `app-debug.apk` to your Android phone (Android 8.0 / API 26 or newer) and tap it to install (allow *Install unknown apps* when Android asks).

### Optional: Build Locally with Gradle

If you already have JDK 17, Android SDK (API 35), and Gradle 8.9 installed locally:

```bash
gradle testDebugUnitTest assembleDebug --no-daemon
```

The debug APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`

---

## 2. Set Up Your $0 AI Brain (Offline or Free API Key)

### Option A: Offline Friend Brain (Zero Setup, $0 Forever)
- Selected by default!
- Requires **no API key** and **no internet connection**.
- Automatically kicks in as a fallback if a cloud provider times out or reaches a rate limit.

### Option B: Google Gemini Free Tier (Recommended for Smart Cloud Replies)
1. Go to [Google AI Studio](https://aistudio.google.com) and sign in with your Google account.
2. Click **Get API key** → **Create API key**.
3. Copy the generated key.
4. Open **FriendPulse AI** → Settings, choose **Google Gemini (Free Tier)**, and paste your API key.

### Option C: Groq Cloud Free Tier (Ultra-Fast Llama 3.3)
1. Go to [Groq Console](https://console.groq.com) and sign up for free.
2. Open **API Keys** → **Create API Key** and copy the key.
3. In **FriendPulse AI** → Settings, choose **Groq Cloud (Free Tier)** and paste your key.

### Option D: OpenRouter Free Models or Local Ollama
- Choose **OpenRouter Free / Ollama** in Settings.
- For **OpenRouter**, paste a free OpenRouter key and use a free model such as `meta-llama/llama-3.3-70b-instruct:free`.
- For **Ollama** on your local network, set the base URL to `http://<your-computer-ip>:11434/v1` and enter your local model name (for example `llama3.2`).

---

## 3. Grant Notification Access on Android

For FriendPulse AI to read incoming chat notifications and reply through your messaging apps:

1. Open **FriendPulse AI** and tap the Notification Access prompt (or open **Android Settings → Apps → Special app access → Notification access**).
2. Find **FriendPulse AI Auto-Reply** and turn it **ON**.
3. On Android 13+, also allow **Notifications** permission when prompted so you can see pending draft alerts.

> **Android 13 / 14 / 15 "Restricted Settings" Tip:**
> Because you installed the APK directly instead of via Google Play, Android may initially grey out the Notification Access toggle. To unlock it:
> 1. Open **Android Settings → Apps → See all apps → FriendPulse AI**.
> 2. Tap the **⋮ (three dots)** menu in the top-right corner.
> 3. Tap **Allow restricted settings** and confirm with your PIN/fingerprint.
> 4. Return to **Notification access** and toggle **FriendPulse AI Auto-Reply** ON.

### Disable Battery Optimization (Keep Replying When Screen Is Off)

Android's Doze mode can pause background network requests when your phone's screen is locked. To make sure FriendPulse AI keeps catching incoming messages and sending replies while your screen is off:

1. On the **Home** screen, look for the **Keep Running When Screen Is Off** card and tap **Disable Battery Optimization**.
2. Tap **Allow** when Android prompts you to let FriendPulse AI ignore battery optimizations (or set **Battery usage → Unrestricted** under **Android Settings → Apps → FriendPulse AI → Battery**).
3. FriendPulse AI uses a short partial wake lock only during incoming notification processing, so standby battery impact stays minimal.

---

## 4. Pick Reply Styles, Reply Language & Custom AI Agents

- **Auto-Match Language (Hindi / Hinglish / English)**:
  - By default (**Auto-Match Sender**), FriendPulse AI detects the language and script of your friend's incoming message and automatically replies in the same language—**English**, **Hindi (हिन्दी in Devanagari)**, or **Hinglish** (Romanized Hindi such as *"haan bhai, abhi free hu"*).
  - You can also switch **Reply Language** in **Settings** anytime to lock replies to **Auto-Match Sender**, **English**, **Hindi (हिन्दी)**, or **Hinglish**.
- **Reply Styles**: Choose **Friend**, **Chill**, **Polite**, **Witty**, **Busy**, or **Custom** globally or per conversation thread.
- **Starter Agents**:
  - **Buddy** (Friend style): Warm, supportive everyday replies.
  - **Work Shield** (Polite style, Draft-only by default): Respectful, concise replies for coworkers or clients so you review before sending.
  - **Focus Guard** (Busy style): Quick "busy right now, will get back soon" updates.
  - **Banter Pal** (Witty style): Playful jokes and quick banter with close friends.
- **Custom Agents**: Create your own agents with custom system instructions, choose **Auto-Send** vs. **Save as Pending Draft**, filter by specific messaging apps, target specific contacts, or match trigger keywords.
- **Safety Guardrails**: Master Auto-Reply switch, cooldown timer between replies, option to ignore group chats, and Quiet Hours.

---

## 5. Test Safely Using the Built-in Simulator

Before turning on the Master Auto-Reply switch for live chats:

1. Open the **Simulator** inside FriendPulse AI (and optionally load sample chats to explore conversation memory).
2. Pick a simulated app (like WhatsApp or Telegram), enter a sender name and sample incoming message, and trigger a simulated reply.
3. Inspect the generated primary reply plus alternate **Friend**, **Chill**, and **Polite** options, and verify how past conversation memory and your custom agents behave.
4. Switch over to the **Friend Chat** screen to chat directly with your AI friend and ask it to summarize or help reply to past threads.

---

## 6. Floating Dynamic Island, Free News, Reply Reports & Direct Reply Commands

FriendPulse AI includes an always-ready floating assistant so you can interact with your AI friend while using other apps:

- **Floating AI & Dynamic Island**:
  - On the **Home** screen, tap **Grant Overlay Permission** (Display over other apps) and toggle **Floating AI Popup** ON.
  - Switch anytime between the sleek top-center **Dynamic Island Pill** (shows your active agent emoji + live auto-reply status) and the compact **Small Floating Orb**.
  - Drag the pill/orb anywhere on screen, tap it to expand a compact floating chat popup over WhatsApp/Instagram/etc., tap the agent header to switch agents, or collapse/close it anytime.
- **Free Live News (`📰 Latest News`)**:
  - Ask your AI friend *"news"*, *"tech news"*, or tap the **Latest News** quick chip in Friend Chat or the floating popup to fetch top headlines via free RSS feeds ($0 cost, no API key needed).
- **AI Reply Reports (`📊 AI Reply Report`)**:
  - Ask *"report"* or *"what did you reply today?"* (or tap **AI Reply Report**) to view a clean summary of who FriendPulse AI replied to, on which app, which agent responded, and any pending drafts.
- **Direct Reply Commands (`💬 Reply to Someone`)**:
  - Tell your AI friend directly—in Friend Chat or the floating popup—to send a message, e.g. *"reply to Maya that I am on my way"*, *"tell Rahul on instagram haan bhai 5 min"*, or *"Maya ko bolo ki abhi busy hu"*. FriendPulse AI matches the thread and sends through the live notification reply handle (or saves it locally if no active notification reply handle is cached).

---

## 7. Continuous Voice Friend Mode & Text-to-Voice Replies

Talk hands-free with your AI friend companion—both inside **Friend AI** and from the **Floating Dynamic Island / Popup**:

- **Continuous Hands-Free Voice Loop**:
  - Grant Microphone permission (`RECORD_AUDIO`) when prompted and tap **Start Voice** in **Friend AI** (or the **🎙️** button in the floating popup).
  - FriendPulse AI cycles seamlessly through **Listening…** → **Thinking…** → **Speaking…** and keeps listening again after each reply without requiring repeated taps.
  - While active, the **Dynamic Island Pill** updates live with voice status (`🎙️ Listening...`, `🤔 Thinking...`, `🔊 Speaking...`).
- **Voice Stop Commands**:
  - Say **`"stop"`**, **`"chup"`**, **`"bas karo"`** (or *"stop listening"*, *"band karo"*, *"bye buddy"*) anytime to end hands-free voice mode immediately.
- **Text-to-Voice Replies & Language Selection**:
  - When **Speak Text Replies Aloud** is enabled (ON by default in **Settings → Voice & Speech**, with a quick **🔊 Auto-Speak Replies** toggle in **Friend AI**), typed Friend Chat messages are also read aloud automatically, and every AI chat bubble includes a **🔊** button to replay speech on demand.
  - Choose **Voice Language** in **Settings** (`en-IN` for English/Hinglish India, `hi-IN` for Hindi, or `en-US` for US English); Devanagari Hindi replies automatically switch to `hi-IN`.

---

## 8. Live AI Voice Call & ElevenLabs Girl Voice

Have a natural phone-call-style conversation with your AI friend while it runs messaging tasks for you in the background:

- **Phone-Call Mode (`Call AI Friend`)**:
  - Tap **Call AI Friend** in **Friend AI** (granting Microphone permission if prompted) to open the full-screen live call screen with a live `MM:SS` call timer and animated voice status—no text input box or Send button required.
  - Use **Mute/Unmute**, switch your active AI agent mid-call, or tap **End Call** anytime (or say `"stop"` / `"chup"` / `"bas karo"`).
  - **Parallel Task Execution**: While talking naturally on the call, ask your AI friend to reply to someone (*"reply to Maya that I'm on my way"*), check headlines (*"tech news"*), or summarize activity (*"report"*); a live status strip displays background tasks completing in real time.
- **ElevenLabs Girl Voice (Optional)**:
  - Open **Settings → Girl Voice & ElevenLabs API**, toggle ElevenLabs **ON**, paste your ElevenLabs API key, and pick a natural female voice preset (**Rachel**, **Bella**, **Elli**, or **Aria**) or enter a custom Voice ID.
  - Tap **Test Voice Key** to verify your key without spending TTS characters. If ElevenLabs is disabled, offline, or out of quota, FriendPulse AI falls back automatically to your device's built-in voice.

---

## 9. AI Screen Control & Recent Message Memory

FriendPulse AI can both recall recent incoming texts/auto-replies in conversation and perform hands-free actions across apps on your screen:

- **Enable Screen Control Access**:
  - On the **Home** screen, tap **Enable Screen Access** in the **Screen Control Access** card (or open **Android Settings → Accessibility → FriendPulse AI Screen Control** and toggle it **ON**).
  - *Android 13–15 Tip*: If Android greys out the toggle for a sideloaded APK, first enable **Allow restricted settings** in **Android Settings → Apps → FriendPulse AI → ⋮**.
- **Voice & Text Screen Commands**:
  - Open apps & search: *"open YouTube and search lofi music"*, *"launch Spotify"*, *"Instagram kholo"*
  - Interact with the screen: *"scroll down"*, *"tap Send"*, *"type hello friend"*, *"go back"*, *"what is on my screen?"*
- **Full Automation Memory**:
  - Ask your AI friend or call companion anytime: *"what did Maya text?"*, *"who messaged me?"*, or *"what did you reply today?"*—it reads recent incoming messages, auto-replies, and pending drafts directly from your local chat memory.

---

## 10. 11 Special Features

FriendPulse AI packs 11 built-in productivity, safety, and personalization features:

1. **VIP & Blocklist Rules**: Star important people as **VIP ⭐**, block auto-replies per thread (**Block Auto-Reply 🚫**) or via **Blocked Contacts** in **Settings**, or turn on **VIP-Only Mode**.
2. **Smart Message Batching**: Configure **Smart Batch Delay** (`0–10s`) in **Settings → Smart Rules & Personality** so rapid back-to-back messages from the same friend merge into one thoughtful reply.
3. **Contact Memory Notes**: Save custom context notes inside any chat thread (e.g., *"College friend, prefers Hinglish"*); FriendPulse AI uses those notes automatically when replying.
4. **1-Tap Quick Status Modes**: Switch between **Driving**, **Studying**, **Sleeping**, **Gaming**, or **Meeting** on the **Home** screen with automatic timer expiry (`30m`, `1h`, `2h`, or `Until Off`).
5. **Daily Catch-Up Digest**: Tap **What Did I Miss?** at the top of **Chats** (or ask *"daily catch up"* / *"what did i miss"*) for an instant summary of today's unread chats and open follow-ups.
6. **Smart Follow-Up Reminders**: Automatically spots commitments and time-sensitive requests (like *"call me"*, *"meet at 6"*, *"kal milte"*, *"bhej dena"*) and turns them into checkable reminders on **Home**.
7. **Message Translator**: Tap **🌐 Translate** on any incoming message inside a thread to view an inline English translation (via cloud AI or built-in offline Hinglish/Hindi fallback).
8. **Custom Voice Macros**: Trigger multi-step briefings with one phrase (such as *"morning routine"* or *"night check"* combining Catch-Up, News, and Reply Report), customizable in **Settings → Voice Macros**.
9. **JSON Backup & Restore**: Export and restore your custom AI agents, contact notes/VIP/block flags, and voice macros as portable JSON in **Settings → Backup & Restore**.
10. **OTP / Sensitive-Code Shield**: Enabled by default in **Settings**—automatically prevents auto-replying or drafting responses to OTPs, 2FA/verification codes, CVVs, and bank alerts.
11. **Reply Length & Emoji Level Controls**: Fine-tune response personality in **Settings → Smart Rules & Personality** with **Short / Normal / Detailed** length and **None / Light / Expressive** emoji levels.

---

## Privacy & Architecture Notes

- **Local-First Storage**: Conversation threads, messages, pending drafts, agent definitions, and settings live locally on your device (`friendpulse.db` and `SharedPreferences`).
- **No Telemetry or Backend Server**: FriendPulse AI has no middleman server. Requests go directly from your device to whichever AI endpoint you configure (or stay 100% on-device with Offline Friend Brain).
- **Clean CI Build**: `.github/workflows/build-apk.yml` uses `gradle/actions/setup-gradle@v4` with Gradle `8.9`, JDK `17`, and `android-actions/setup-android@v3`, so no binary `gradle-wrapper.jar` is stored in source control.
