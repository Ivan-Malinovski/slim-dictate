# Slim Dictate

Slim Dictate is an Android app for dictation. You speak, and the app puts the text into other apps. It is intended as an alternative to Wispr Flow.

AI disclaimer: All my changes are entirely AI slop made with Sonnet 5.5. I did not read a single line of code, but I have used Slim Dictate for weeks, and it's been working great. If you're not into vibe coded apps, Slim Dictate isn't for you. 

Slim Dictate is an unofficial fork of [Dictate Keyboard](https://github.com/DevEmperor/DictateKeyboard) by
[DevEmperor](https://github.com/DevEmperor). It is a smaller version: it keeps the dictation functions and removes the keyboard. It also adds some improvements, for example to the text cleanup.

If you want a keyboard or a Wear OS app, use Dictate Keyboard. Report problems with Slim Dictate
[in this repository](https://github.com/Ivan-Malinovski/slim-dictate/issues), not to the Dictate Keyboard project.

<p align="center">
  <img src="docs/media/pill-dictation.gif" width="412" alt="A dictation with the floating pill: the live text appears, then the result goes into the text field">
</p>
<p align="center">
  <img src="docs/media/swiftkey.jpg" width="412" alt="The Slim Dictate voice card above SwiftKey, with live text, a cancel button and a send button">
</p>
<p align="center">
  <img src="docs/media/app-home.jpg" width="260" alt="The Home screen: add a word or a shortcut, copy the last dictation, open the history and see the time saved">
  <img src="docs/media/app-dictionary.jpg" width="260" alt="The Dictionary screen with a list of your own names and words">
  <img src="docs/media/app-tone.jpg" width="260" alt="The Tone screen: select an app, then select how your words come out">
</p>

## Changes from Dictate Keyboard

Slim Dictate is based on Dictate Keyboard 6.5.0.

### Removed

- The keyboard, the spell checker and the keyboard setup
- The Wear OS app and the watch sync
- The translation bar, text scan, stickers and the clipboard screens
- Dictate Cloud (the paid credit service) and Google Play billing
- The "What's new" screens, the changelog popup, the rate and donate reminders, and the page for other apps
- All processor types other than `arm64-v8a`

Most of the source code for these functions stays in the repository. This makes it easier to merge new versions of
Dictate Keyboard.

### Added or changed

- A [text cleanup](#text-cleanup) step that uses a language model only when it is necessary
- Correction of misheard words and names, with optional [conversation context](#conversation-context)
- Optional: [learning from your corrections](#learn-from-your-corrections)
- Optional: [cleanup while you talk](#clean-while-you-talk), so that the text is ready sooner
- Clock times and numbers as digits
- The spoken commands "cancel" and "submit"
- A text style for each app that you select
- Live text with the on-device Parakeet model
- Text insertion and a voice card for [Microsoft SwiftKey](#microsoft-swiftkey)
- A floating pill that can fade, and that you can drag to the bottom edge to hide it for some time
- A guided setup
- New app screens, with a wide layout for unfolded foldables

## Install

See the [changelog](CHANGELOG.md) for recent changes and update instructions.

You need Android 8.0 or later on an `arm64` device.

1. Download the APK from [Releases](https://github.com/Ivan-Malinovski/slim-dictate/releases).
2. Install the APK and open Slim Dictate.
3. Follow the setup. It takes a few minutes, and most of that time is one download.

To get updates automatically, add `https://github.com/Ivan-Malinovski/slim-dictate` to
[Obtainium](https://github.com/ImranR98/Obtainium).

The setup helps you to do these things:

1. Select and download a [speech model](#recommended-speech-models). The download continues during the next steps.
2. Allow the microphone and notifications.
3. Turn on the [accessibility service](#accessibility-service). This also turns on the floating pill.
4. Optional: connect [OpenRouter](https://openrouter.ai) for [text cleanup](#text-cleanup). Tap
   **Sign in with OpenRouter**, or paste an API key. The setup tests the key.
5. Add names that you use often, and select the spoken commands.
6. Try a dictation.

You can skip each step. The Home screen shows what is still necessary. To see the setup again, open **Settings** and
tap **Setup guide**. To use a cloud provider or a different model, open **Settings** and tap **Speech engine**.

The app ID is `slimdictate.malinov.ski`. You can have Slim Dictate and Dictate Keyboard on the same device. Use only
one floating pill at a time.

## Recommended speech models

For on-device transcription, we recommend these two models. Both know 25 European languages, add punctuation and show
[live text](#default-settings). Your audio stays on the phone.

| Model | Download | Notes |
|---|---|---|
| [Fluid Speech Pro](https://huggingface.co/FluidVoice-Labs/fluid-speech-pro) by FluidVoice | Approximately 730 MB | Fewer errors than Parakeet Ultra in a test by Dictate Keyboard, but a little slower |
| [Parakeet Ultra](https://huggingface.co/moondream/parakeet-ultra) by moondream | Approximately 670 MB | A little faster and smaller |

To download a model, open **Settings** and tap **Speech engine**.

## Accessibility service

We recommend that you turn on the service, also if you dictate only from a keyboard.

| Service on | Service off |
|---|---|
| The floating pill can put text into the selected text field | There is no floating pill |
| Slim Dictate puts SwiftKey dictations into the text field | Many apps lose the text |
| The SwiftKey voice card shows above chat bubbles, for example Messenger bubbles | The card can be behind the bubbles |
| With an OpenRouter key, words and names on the screen help correct misheard speech | Only your custom words help |
| Slim Dictate can [learn from your corrections](#learn-from-your-corrections), if you turn that on | It cannot |

To turn on the service:

1. On the Home screen, tap **Turn it on** in the card about unfinished setup.
2. Tap **Open accessibility settings**.
3. In the Android list, select **Slim Dictate** and turn it on.

Android can block this for an app that you did not install from an app store. If it does, open the app info for Slim
Dictate, tap the ⋮ menu and allow restricted settings. Then turn on the service again. The setup shows these steps.

Remember these points:

- The service can read and change text in other apps. See [Privacy](#privacy) for what Slim Dictate reads.
- Some bank apps show a warning when such a service is on. Turn off the service while you use the bank app.
- If the floating pill does not show after an update, turn the service off and then on again.

## Microsoft SwiftKey

1. In the SwiftKey settings, open **Rich input** and turn off **Multimodal Voice Typing**.
2. Turn on the [accessibility service](#accessibility-service).
3. In a text field, tap the SwiftKey microphone. If Android asks for an app, select Slim Dictate.

<p align="center">
  <img src="docs/media/swiftkey.jpg" width="412" alt="The Slim Dictate voice card above SwiftKey, with live text, a cancel button and a send button">
</p>

A card shows at the bottom of the screen and records. It ends the dictation when you stop speaking. To end it
immediately, tap the card or the send button. To cancel, tap **X**.

Slim Dictate puts the text into the field. If the app does not accept the text, Slim Dictate copies it to the
clipboard. If the service is off, the card shows a **Set up** button.

## Other keyboards and apps

Other keyboards and apps can use Slim Dictate in three ways:

- **Voice keyboard.** In the Android keyboard settings, turn on **Slim Dictate voice input**. Keyboards such as
  HeliBoard can then open it with their microphone key. The floating pill is hidden during this time.
- **Voice popup.** Apps and keyboards that ask Android for speech recognition can open it.
- **Speech recognition service.** You can select it where Android or an app gives you the choice. On Android 15 and
  later, Slim Dictate must already run, for example with the floating pill on.

Each keyboard decides which voice input it uses. Gboard and Samsung Keyboard use their own or Google's voice input.
The voice keyboard does not show live text. In these three ways, and with SwiftKey, "submit" does not press Enter.

## Text cleanup

A cloud provider or an on-device model changes your speech into text. Then Slim Dictate looks for a spoken command at
the end:

- "cancel" discards the dictation.
- "submit" removes the word. With the floating pill, it also presses Enter.

You can change these words or turn them off. They work without an API key.

Sometimes the word is part of your sentence, as in "Tell them that I had to cancel". If Jev is on and has a key, and
the word follows other words in the same sentence, Slim Dictate asks Jev. If Jev decides that it is not a command, the
word stays in the text. A word that stands alone, or that follows a full stop, a question mark or an exclamation mark,
is always a command. Without Jev, or if Jev does not answer, the word is a command.

The Jev steps below need an OpenRouter API key. Without this key, Slim Dictate does not do them.

### Sign in with OpenRouter

You can get the key without copying it:

1. Tap **Sign in with OpenRouter** in the setup, or on the **Smart cleanup** screen.
2. Approve Slim Dictate on the OpenRouter page in your browser. The page suggests a spending limit of 5 USD for this
   app. You can change the limit.
3. The browser returns to Slim Dictate. If it does not, open Slim Dictate again.

OpenRouter makes a new API key with the name "Slim Dictate". You can remove it on openrouter.ai. The sign-in uses
OAuth with PKCE. The browser sends the answer to an address on the phone (`localhost`), which is open only during the
sign-in. No other server is involved.

### Jev

Jev (`typesafe/jev-1.14`) is a model on OpenRouter. It does not write text. It gives the probability that the answer
to a yes/no question is "yes". Slim Dictate uses an alpha interface for Jev, which can change.

Slim Dictate uses Jev to do these tasks:

- Check whether a similar word or name fits the sentence.
- Decide if a number is a clock time, and write it in the 24-hour format. If the sentence does not show morning or
  afternoon, Slim Dictate uses the afternoon.
- Remove filler words and repeated words. This step can only delete words.
- Set the first letter to upper case or lower case.
- Decide if the language model is necessary.
- Decide if "cancel" or "submit" at the end of a sentence is a command.
- Decide if a change that you made to a dictation corrected a mistake, if you turned that on.

Slim Dictate sends the requests that do not depend on each other at the same time, so that you wait less.

### Words and names on the screen

When a dictation ends, the accessibility service reads the visible text on the screen one time. With
[Clean while you talk](#clean-while-you-talk) on, it also reads the screen at each pause. The phone then does these
steps:

1. It keeps up to 150 names and identifiers and 150 ordinary words, each 4 to 32 characters long.
2. It compares spelling and sound on the phone. Ordinary words need a closer match and can only replace a single word.
3. If two words are similar, Jev decides if Slim Dictate must replace the word.

Slim Dictate does the same with your custom words. With **Learn new names** on, three accepted fixes for the same
name or identifier add it to your custom words. Ordinary screen words stay out of automatic learning.

The screen read has a short time limit, so it can miss some text. It does not read password fields, text that you
cannot see or the screens of Slim Dictate. To turn off these functions, open **Settings** and tap **Smart cleanup**.

### Conversation context

This option is off by default. In **Settings → Smart cleanup**, turn on **Words and names**, **Use words on screen**
and **Conversation context**. It needs Jev and a focused text field that the accessibility service can read.

Slim Dictate looks for names such as “Fluid Speech Pro” and recurring words in the current window. It also
remembers up to 24 terms from successful dictations in that window for three minutes. Switching apps clears
this memory. Two chats in one app can share a window, so they can share hints too.

The phone recognises names containing short model numbers, such as “Fold 8” and “Qwen 3.7 Flash”.
When you read aloud, it also compares surrounding words on the phone. A split name can match a single
written word. To suggest a different product number or a different name, it looks for two separate long
matches within one visible passage. Jev checks for intentional differences. This is a guess, so check
names and numbers before sending.

When a term resembles something you said, Slim Dictate can include up to six terms, including related terms
you didn't say, in existing OpenRouter checks and the built-in Jev fix-up prompt. This may include private
names. The feature keeps no separate history and sends no screenshots, whole previous messages or audio.
With **Clean while you talk**, hints may be sent during pauses. Speech recognition itself is unchanged.

### Learn from your corrections

This function is off. To turn it on, open **Settings**, tap **Smart cleanup** and turn on
**Learn from your corrections**. It works with the floating pill and needs the accessibility service and an OpenRouter
key.

1. The pill puts a dictation into a text field.
2. For one minute, Slim Dictate follows the changes to that field. It stops sooner if you send the message or if Slim
   Dictate writes new text.
3. It keeps only small changes: one to three words that you replaced with words that look or sound almost the same.
4. Jev decides if you corrected a mistake of the transcription, or if you changed what you wanted to say.
5. After the same correction two times, Slim Dictate remembers it.
6. When the word comes again, Jev decides from the sentence if Slim Dictate must replace it.

The **Dictionary** screen shows the corrections under **From your corrections**. You can remove them there. If you
change a replaced word back, Slim Dictate also removes the correction.

Some apps report text changes late or not at all. In these apps, Slim Dictate learns nothing.

### Clean while you talk

This function is off. To turn it on, open **Settings**, tap **Smart cleanup** and turn on
**Clean while you talk**. It needs live text and an OpenRouter key. It does not work with Whisper or with other speech
models that give no text before you stop.

1. When you pause, Slim Dictate sends the text so far to the cleanup steps.
2. It does not show or type the result.
3. If you tap stop and you said nothing more, Slim Dictate uses the answers that it already has.
4. If you said more, it cleans the full text again.

Each time, the cleanup steps get the full text, as they do when this function is off. Thus the models can still
correct a sentence that you change later.

The wait gets shorter only if there is a short time between your last word and your tap on stop. We tested this in
November 2026 with made-up dictations that needed the language model:

| Time between the last word and stop | Mean wait after stop, off | Mean wait after stop, on |
|---|---|---|
| 1 second | 1.1 seconds | 0.8 seconds |
| 1.5 seconds | 1.1 seconds | 0.3 seconds |
| 2.5 seconds | 1.1 seconds | Less than 0.1 seconds |

The test measured only the cleanup. It did not include the speech model. If you tap stop less than 0.7 seconds after
the last word, there is no difference.

This function costs more, because each pause can send requests. In the test, with a pause after each sentence, it used
2.5 times as many language model requests and approximately 3 times the Jev cost.

### Language model

The language model gets the transcript if Jev finds one of these problems:

- A word that looks wrong
- A sentence that stops early or has no punctuation
- A mix of Danish and English that looks wrong
- A phrase that you said again or corrected
- A list
- A number in words

The "Jev fix-up" prompt tells the model to correct these problems. It also tells the model not to rewrite, summarize,
translate or add text. Slim Dictate discards an answer that is more than 1.5 times as long as the input. It also
discards an answer that is less than half as long, with two exceptions. In both, the answer must use your words. It
can also contain digits and short units, such as "km".

- Only numbers and filler words are gone, as in "three hundred and twenty" that becomes "320".
- Jev heard that you corrected yourself or said something again, and the input has 200 characters or less.

If Slim Dictate discards an answer, or if the model fails, you get the text from the Jev step.

| Condition | Result |
|---|---|
| Rewording is off | Only the Jev changes apply |
| Rewording is on, Jev is off | The language model gets each dictation |
| Rewording is on, Slim Dictate cannot connect to Jev | The language model gets the dictation |
| Rewording is on, and the app in front has a text style with a tone | The language model also applies the tone |

### Default model

The default language model is `qwen/qwen3.7-flash`. In a small test, it was one of the fastest models that gave the
result that we wanted. We did the test in October 2026, with some made-up sentences in Danish and English. The test
used a desktop version of this cleanup and a shorter prompt.

| Model | Result in the test |
|---|---|
| Qwen 3.7 Flash | 1.1 to 1.6 seconds. It corrected names and technical words, and kept both languages. |
| Gemini 2.5 Flash Lite | Approximately 0.5 seconds, but no upper case letters or punctuation |
| Qwen 3.8 27B | A similar result in 0.4 to 2.3 seconds, with one answer after 6 seconds |
| Other models | Slower, or with errors, translated words or a changed meaning |

In the same test, the Jev check took approximately 0.25 seconds. These numbers are not a benchmark.

You can select a different model on the **AI providers** screen (**Settings**, then **Speech engine**). Keep reasoning
off for Qwen. With reasoning on, it gave no text.

## Default settings

The app contains no API key.

| Setting | Default |
|---|---|
| Transcription provider | OpenAI. If it has no key, a downloaded on-device model replaces it. |
| Rewording | OpenRouter with `qwen/qwen3.7-flash`, reasoning off. It needs your key. |
| Automatic prompt | "Jev fix-up", for Danish and English |
| Jev and name correction | On. They need your key. |
| Learn from your corrections | Off |
| Clean while you talk | Off |
| Clock times | Afternoon if the time is not clear. "Half past four" becomes 16:30. |
| Spoken commands | "cancel" and "submit" |
| Live text | On. It works with Parakeet and streaming on-device models and with cloud realtime providers, but not with Whisper. |
| Custom words and replacements | Empty |
| Messenger text style (an example) | Off |

For other languages, change the "Jev fix-up" prompt. The clock time function knows Danish and English. See [`dictate/jev/`](app/src/main/kotlin/dev/patrickgold/florisboard/dictate/jev).

## Privacy

Slim Dictate adds no server, no analytics and no crash reports.

| Data | Where it goes |
|---|---|
| Audio | To your transcription provider. With an on-device model, it stays on the phone. |
| Custom words | To your transcription provider with the audio, to help with spelling |
| Transcript, when the language model runs | To your rewording provider |
| Transcript, when Jev is on and has a key | To OpenRouter |
| Word and name matches | To OpenRouter: all your custom words, and matching words and names from the screen |
| Conversation context (optional) | Up to six topic terms from the current window and recent dictations go to OpenRouter |
| Other text that the spelling check reads | It stays on the phone |
| With "Learn from your corrections" on: a sentence that you corrected, before and after the change | To OpenRouter. Your saved corrections stay on the phone and are sent only when the word comes again. |
| With "Clean while you talk" on: the text so far, and the matches above, at each pause | To the same services as at the end of a dictation, but while you record. They are sent also if you cancel the dictation later. |
| History and settings | They stay on the phone, but see Android backup below |

- The accessibility service reads the text field that you dictate into. It also reads which app is in front.
- With "Learn from your corrections" on, the service also follows that field for up to one minute after a dictation.
  The text stays in memory for that time only. It does not follow password fields.
- A name that Slim Dictate learns from the screen becomes a custom word. It then goes where your custom words go.
- A keyboard or app that asks for voice input gets the final text.
- Android backup and device transfer include the settings and the API keys, but not the history. The Android cloud
  backup runs only with end-to-end encryption.
- On-device models download from the GitHub releases of Dictate Keyboard.
- The logs of the added functions contain counts and times. They do not contain dictated text.

## Build

You need JDK 21 and the Android SDK (platform 36, and the NDK and CMake versions that the build asks for).

```sh
tools/fetch-sherpa-onnx.sh          # gets the on-device speech libraries
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease      # output: app/build/outputs/apk/release/
```

To sign the APK, copy `keystore.properties.template` to `keystore.properties` and enter your key. Without this file,
the release APK has no signature.

## Credits

Most of Slim Dictate is the work of other people.

- **[Dictate Keyboard](https://github.com/DevEmperor/DictateKeyboard)** by
  [DevEmperor](https://github.com/DevEmperor) is the app that Slim Dictate comes from. The dictation, the providers
  and the floating button are from this app. You can [support DevEmperor](https://paypal.me/DevEmperor).
- **[FlorisBoard](https://github.com/florisboard/florisboard)** by Patrick Goldinger and The FlorisBoard
  Contributors is the keyboard that Dictate Keyboard comes from.
- **[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)** and
  [ONNX Runtime](https://github.com/microsoft/onnxruntime) run speech recognition on the device.
- **Speech models** come from NVIDIA, OpenAI, Banafo, FluidVoice, moondream, Alibaba, DataoceanAI, SaluteDevices and
  others. The app also uses the Silero VAD and Smart Turn models. [NOTICE](NOTICE) gives the authors and licenses.
- **[thinking-orbs](https://github.com/Jakubantalik/thinking-orbs)** by Jakub Antalik (MIT) is the source of the
  Lattice button design.

AI coding agents wrote much of the code that this fork adds.

DevEmperor and The FlorisBoard Contributors have no connection with Slim Dictate and do not endorse it.

## License

Slim Dictate uses the [Apache License 2.0](LICENSE), the same as Dictate Keyboard. [NOTICE](NOTICE) contains the
attributions. Changed files have a notice.
