# Slim Dictate

Dictation in any Android app, from a floating button or your keyboard's microphone key. Nothing else.

Slim Dictate is an unofficial fork of [Dictate](https://github.com/DevEmperor/DictateKeyboard) by
[DevEmperor](https://github.com/DevEmperor), which is itself a fork of
[FlorisBoard](https://github.com/florisboard/florisboard). It keeps the **floating pill** and removes the keyboard,
then adds a cleanup step that only calls a language model when a dictation needs it.

Please report problems with this fork [here](https://github.com/Ivan-Malinovski/slim-dictate/issues), not to the
upstream project. For the full app, with a keyboard and a Wear OS companion, use upstream Dictate.

## What is different

Based on Dictate 6.5.0.

**Removed** (most of the source stays in the tree, so upstream releases can still be merged; the keyboard's asset
files and the phone side of the watch sync are deleted)

- The keyboard, its spell checker and setup flow
- The Wear OS app and watch sync
- The translation bar, text scanning, stickers and clipboard entry points
- Dictate Cloud (upstream's paid credit service), Google Play billing, the "What's new" tours and changelog popup,
  the rate and donate reminders, and the page advertising other apps
- All CPU architectures except `arm64-v8a`

**Added**

- **Jev gate.** [Jev](https://openrouter.ai) (`typesafe/jev-1.14`, an alpha API on OpenRouter) answers yes/no
  questions about a transcript: is something misheard, restated, a list, a number written in words? Fillers can be
  removed without a language model, and the model is only called when something else needs fixing.
- **Name repair.** Misheard names are matched, by spelling and by sound, against your custom words and against names
  visible on screen, and Jev confirms each one. A name confirmed from the screen several times becomes a custom word.
- **Clock times and numbers** written as digits.
- **Spoken commands.** End with "cancel" to throw a dictation away, or "submit" to send it (presses Enter). Both
  words can be changed or switched off.
- **Styles per app.** A tone and a "one sentence per line" layout for chosen apps. A **Messenger** style is included,
  switched off, as an example.
- **Live text** while you speak, also with the on-device Parakeet model.
- **Pill:** opacity setting, fades, and drag to the bottom edge to hide it for a while.
- Redesigned settings with word replacements and custom words up front, and "Save words" from history.

## Install

Download the APK from [Releases](https://github.com/Ivan-Malinovski/slim-dictate/releases). It needs Android 8.0 or
newer on an arm64 device. It installs as its own app (`slimdictate.malinov.ski`), next to upstream Dictate if you
have it. Use only one of the two pills at a time.

Then, in the app:

1. Allow the microphone (the Home screen asks if it is missing).
2. Switch on the accessibility service. This is recommended even if you only dictate from a keyboard; see below.
3. Choose how to transcribe under AI providers: a cloud provider with your own API key, or an on-device model. A
   downloaded model is selected for you while the chosen provider has no key.
4. Add your own [OpenRouter](https://openrouter.ai) key under AI providers to use rewording and Jev.

## The accessibility service

The Home screen shows a card until the service is on. Tap **Turn on**, then pick "Slim Dictate" in Android's list.
For a sideloaded app Android may call it a restricted setting: open Slim Dictate's app info, tap the ⋮ menu, allow
restricted settings, and try again.

| With the service on | Without it |
|---|---|
| The floating pill appears and types into the focused field | No pill |
| SwiftKey dictations are inserted by Slim Dictate itself | Many apps silently lose the text |
| The voice popup SwiftKey opens covers chat bubbles such as Messenger's | It opens hidden underneath them |
| With an OpenRouter key, names on screen help to repair misheard ones | Only your custom words do |

The service can read and write text in other apps, which is a lot of trust. What it reads is listed under
[Privacy](#privacy). Some banking apps warn about any sideloaded app that has an accessibility service; switching it
off while you use such an app is the simple way around that.

## Use it with Microsoft SwiftKey

1. In SwiftKey's settings, under **Rich input**, turn off **Multimodal Voice Typing** (SwiftKey's own voice typing).
2. [Switch on the accessibility service](#the-accessibility-service).
3. Tap SwiftKey's microphone in any text field. If Android asks which app to use, choose Slim Dictate.

A card with live text opens at the bottom of the screen. It sends when you stop speaking, or at once when you tap it
or its send button; the X cancels. The finished text is typed into the field, or copied to the clipboard if the app
refuses it.

## Other keyboards and apps

Keyboards and apps can ask Slim Dictate to dictate for them, as with upstream Dictate:

- **As a voice keyboard.** Enable "Slim Dictate voice input" in Android's on-screen keyboard settings. Keyboards
  such as HeliBoard then switch to it from their mic key. The pill is hidden while it is in use.
- **As a voice popup**, for apps and keyboards that ask Android to recognise speech.
- **As a speech recognition service**, where Android or an app lets you choose one. On Android 15 and newer this
  works only while Slim Dictate is already running, for example with the pill switched on.

The keyboard decides whether it uses any of these. Gboard and Samsung Keyboard stick to their own or Google's voice
input. The popup shows live text where the transcription provider supports it (see "Live text" below); the voice
keyboard does not. "submit" is removed from the text but does not press Enter on these routes.

## Defaults

**No API key is included.** Without one, transcripts are inserted without the Jev and rewording steps.

| Setting | Default |
|---|---|
| Transcription provider | OpenAI (as upstream). A downloaded on-device model replaces it while it has no key |
| Rewording | OpenRouter, `qwen/qwen3.7-flash`, reasoning off, once you add a key |
| Automatic prompt | "Jev fix-up", written for **Danish and/or English** dictation |
| Jev, name repair, on-screen names, learning | On (they do nothing without a key) |
| Ambiguous clock times | Afternoon: "half past four" becomes 16:30 |
| Spoken words | "cancel" and "submit", on |
| Live text | On, with on-device Parakeet-type or streaming models and cloud realtime providers, not Whisper |
| Custom words and replacements | Empty |
| Messenger style | Off |

If you dictate in other languages, edit the "Jev fix-up" prompt. The time and name matching understands Danish and
English, and the question that asks Jev about a name assumes technical vocabulary
(see [`dictate/jev/`](app/src/main/kotlin/dev/patrickgold/florisboard/dictate/jev)).

## Privacy

The fork adds no server of its own, no analytics and no crash reporting.

- **Audio** goes to the transcription provider you choose. With an on-device model it stays on the phone.
- **Custom words** are sent to that provider along with the audio, as a spelling hint.
- **Rewording** sends the transcript to the rewording provider.
- **Jev** (when on and a key is set) sends the transcript to OpenRouter, with the candidate names it is asked about.
  Those can come from your custom words or from the screen.
- **Screen text.** The accessibility service reads the text field you dictate into and notes which app is in front.
  With "on-screen names" on, it also reads the visible text once when a dictation finishes (password fields are
  skipped). The matching happens on the phone; only matched names are sent to Jev. A name learned this way becomes
  a custom word, so it is later sent like any other. Both can be switched off on the Jev screen.
- **Voice input.** A keyboard or app that asks for voice input gets the finished text back (for SwiftKey, the
  accessibility service types it instead). Each request records
  with your chosen provider and keys.
- **History** and settings are stored on the phone. Android's backup, which in the cloud only runs end-to-end
  encrypted, and device-to-device transfer include the settings (API keys among them), not the history.
- **Downloads** such as on-device models come from upstream Dictate's GitHub releases.
- The logs written by the added features contain counts and timings, never dictated text.

## Build

You need JDK 21 and the Android SDK (platform 36, with the NDK and CMake versions the build asks for).

```sh
tools/fetch-sherpa-onnx.sh          # on-device speech libraries, not stored in git
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/
```

To sign a release, copy `keystore.properties.template` to `keystore.properties` and point it at your own key.
Without it the release APK is unsigned.

## License and credits

[Apache License 2.0](LICENSE), as upstream. See [NOTICE](NOTICE) for attributions. Dictate is made by DevEmperor,
who takes [donations](https://paypal.me/DevEmperor); FlorisBoard by The FlorisBoard Contributors. Neither is
affiliated with or endorses this fork. Files changed from upstream say so.

Much of the code added in this fork was written with AI coding agents.
