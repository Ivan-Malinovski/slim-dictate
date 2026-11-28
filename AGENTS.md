# Slim Dictate: notes for contributors and coding agents

A fork of `DevEmperor/DictateKeyboard` (Apache-2.0, itself a FlorisBoard fork) that keeps only the **floating pill**
(an accessibility-service overlay that dictates into any app). `README.md` lists what differs for users.

## Rules

- **Keep the diff against upstream small.** Removed features are removed from the manifest, setup flow and settings,
  and R8 drops the dead code, but the source stays so upstream releases still merge. Do not delete the keyboard source.
  Only `app/src/main/assets/ime`, the phone-side `dictate/wear/` files and the Wear settings screen are deleted.
- **Dictated text is private.** Logs written by the fork's features contain counts, flags and timings only, never
  text. Test with made-up sentences.
- **No secrets in the repository or the build.** API keys are entered in the app. Nothing is baked into `BuildConfig`.
- Mark local changes with a comment, and keep the "Modified for Slim Dictate" notice in changed upstream files.

## Build and test

See the README. Release signing reads the untracked `keystore.properties`. Unit tests run on a desktop JVM.

Version (`gradle.properties`): the name is `<upstream>-slim.N` and the code is `<upstream code> * 100 + N`, so
it keeps rising across upstream merges. Release tags are `v<name>`.

## Layout of the additions

**Pill-only changes**
- `AndroidManifest.xml`: no keyboard, spell checker, translation service, or sticker, scan, clipboard, extension and
  Wear entry points. Voice input (`dictate/recognition/`: voice IME, popup activity, recognition service) is kept.
- `FlorisApplication`: the extension, clipboard and dictionary managers are not started; no Wear publisher.
  `FlorisAppActivity`: `isImeSetUp = true`.
- `provider/OnDeviceDefault`: selects a downloaded model when the active transcription provider has no key (at app
  start, after a download and after saving a provider), since upstream does this in the skipped setup wizard.
- Voice input records through `DictateController` with live text. A request the controller refuses or drops must
  still end the session (`endRecognitionWithout`), or the caller's popup waits for ever.
- `recognition/SwiftKeyHandback`: SwiftKey commits a popup result to the first connection its target app makes,
  which many apps replace within milliseconds. With the accessibility service on, `RecognitionActivity` returns
  nothing and closes at once, and the service shows the popup (`recognition/RecognitionOverlay`, the same
  `RecognitionCard`) and inserts the text once the field stops reconnecting
  (`DictateAccessibilityService.onCreateInputMethod`). Logs `DictateHandback`.
- The overlay has to be a `TYPE_ACCESSIBILITY_OVERLAY`: app overlays (chat heads) cover every activity. While it
  is up, `stopMicForeground` does nothing, because the pill's state collector would otherwise drop the microphone
  promotion before recording starts. It composes from a service, so theme code must not assume an `Activity`.
- `recognition/VoiceSetup`: the popup says so when the microphone permission is missing, and offers "Set up" when
  SwiftKey asks while the accessibility service is off. Both open Home. The popup cannot ask for the permission
  itself: it is a `noHistory` activity.
- `app/setup/Slim*` replaces upstream's setup wizard (`SetupScreen` stays, unused except for
  `isProviderConfigured`). `FlorisAppActivity` opens it over Home when `claimStartSetup` says so; a phone that already
  has a model, the microphone and the service is marked done without showing it. A step counts as done only when it
  works: model on disk, key accepted by a test call, accessibility service running (enabled but not running is
  "stalled"). Decisions without Android are in `SlimSetupPlan` (unit tested). A model picked in the setup takes over
  when its download ends (`SlimModelChoice`, called from `LocalModelDownloads`). The API key field is never saved
  state and never logged. Pasted and signed-in keys are both stored by `saveOpenRouterKey`.
- `dictate/openrouter/`: "Sign in with OpenRouter" (OAuth PKCE), used by the setup's cleanup page and the Smart cleanup screen.
  `OpenRouterOAuth` has no Android in it (unit tested, with real loopback sockets). The callback is
  `http://localhost:<port>/callback` (port 48571, or a free one), listening on both loopback addresses only while a
  sign-in waits. A code counts only with the `state` of that sign-in. `OpenRouterSignIn` holds the one running
  sign-in outside any screen. The browser opens as a custom tab (an intent extra, no library) from the activity, so
  that bringing `FlorisAppActivity` forward closes it. Never log the address, the code, the verifier or the key.
- `HomeScreen`: a fix card lists what is missing and opens that one setup step. The service
  is labelled with the app name and described by `slim__accessibility_*` strings (untranslated, so upstream's
  floating-button wording does not show in other languages).
- Nothing paid or promotional: Dictate Cloud is left out of `ProviderListing.offered` (use that, not
  `ProviderRegistry.presets`, for anything the user picks from), its route, search entries and billing permission are
  gone, the billing library is `compileOnly`, `FlorisAppActivity` shows no What's-new tour or changelog dialog, the
  "More apps" page is unlinked, and Help opens the README. After an upstream merge, check that none of these came back.
- Build: `arm64-v8a` only, `assets/ime` removed, the bergamot and ML Kit OCR native libraries excluded
  (`verifyBergamotLib` is not wired into `preBuild`). `:wear` is not included; `wear/` stays.

**Jev gate (`dictate/jev/`)**, wired in `DictateController.postProcessTranscript`
- `JevClient` calls OpenRouter `/api/alpha/decisions`, one batched request per step. It is an alpha API; the gate
  fails open, so the LLM runs as it would without Jev.
- `JevGate` order: term repair, one call for the problem flags (`misheard`, `broken`, `mixed_language`,
  `disfluent`, `restated`, `list`, `numbers`), clock times and `new_sentence`; then, if `disfluent` and not
  `restated` (deleting word by word mangles a self-correction), filler removal and a re-check; then the first
  letter's case. The LLM runs only when a flag other than `disfluent` remains (`Outcome.needsLlm`). Budgets and
  thresholds are in `JevConfig`.
- `ClockTimes`: numeric and spoken times in English and Danish; ambiguous ones default to PM; explicit a.m./p.m. is
  left alone; a bare "twelve" is never a time.
- `TermRepair`: fuzzy match against custom words (cutoff 0.78) and on-screen names (0.6, same first letter), plus
  sound matching (`skeleton()` folds consonants and voicing).
- `ScreenVocabulary` + `DictateAccessibilityService.visibleTexts()`: one on-demand read of visible window text when a
  dictation finishes (skips own windows and password fields; node and time limits).
- `JevLearning`: a name corrected from the screen three times becomes a custom word. The log never says which.
- `LocalTextRules`: the cancel and submit words. They run first in `finalizeAndCommit`.
- `JevDefaults.seed` (once per `VERSION`, at app start): OpenRouter account defaults without a key, the model with
  reasoning `none` (it answers nothing otherwise), and the "Jev fix-up" auto prompt. Rows the user has not edited are
  upgraded. Behind the gate the LLM's answer is kept only if its length is 0.5 to 1.5 times the input.

**Pill (`dictate/overlay/`)**: `DictateBubbleController`, `BubbleSnoozeUi`. Opacity is the *window's* alpha: a view
with alpha below 1 draws through an offscreen layer that clips the button's shadow, so never set `alpha` on the skin
root. **Windows are removed by a timer, never by an animation callback**: `withEndAction` is silently dropped when
another animation cancels it, and a dark screen draws no frames, which once left the pill over the always-on display.

**Live text**: `provider/LocalPseudoRealtimeSession` re-decodes the audio since the last pause with an offline model
and settles it at a pause. Only the finished, processed text goes into the field.

**Styles per app**: `dictate/styles/AppStyles`, one JSON preference. The first enabled style listing the foreground
package wins. The tone is appended to the last auto-apply prompt (or makes its own request if none runs); the layout
is deterministic. The single-call multimodal path gets the layout, not the tone.

**App screens**: four tabs, Home, Dictionary, Tone and Settings (`settings/slim/`). The tab bar and its routes are
`SlimTab` in `SlimUi.kt`, which also holds the shared page, card, row and button pieces; use `SlimPage` for a new
screen. Colours and the Figtree font are in `apptheme/SlimTheme.kt`. Decisions without Android are in
`SlimScreenPlan` (unit tested).

**Wide windows** (an unfolded foldable): from 600 dp the tabs are a rail at the side (`SlimTabRail`), and pages split
into two columns with `SlimColumns` where the content is wide enough. `SlimColumns` composes the same way in both
shapes, so folding keeps state. `SlimPage` and upstream's `FlorisScreen` and the setup keep their content to a centred
column of limited width. Check both shapes after changing a screen.
- Home (`settings/HomeScreen.kt`): status, add a word or shortcut, copy the last dictation, history, time saved. It
  shows no history list on purpose.
- Dictionary (`SlimDictionaryScreen`): custom words and shortcuts (custom mappings). The on-phone speech models take
  no word list, so there words only work through the online name fixing; the screen says so
  (`SlimScreenPlan.customWordsUsed`).
- Tone (`DictateStylesScreen`): ready-made tones (`ToneChoice`) per style. A tone needs a rewording account; the
  screen says so when there is none. A tone the user wrote is never overwritten without asking.
- Settings (`SlimSettingsScreen`, with `SlimAdvancedScreen`): the Languages row shows only when the speech engine
  reads it (`SlimScreenPlan.languageMatters`), the Punctuation row only for online engines.
- Smart cleanup (`DictateJevScreen`): the Jev switches, the cancel and send words, and the OpenRouter account.
- Screens further down are still upstream's and only take the theme. `settings/dictate/DictateModernUi.kt` holds their
  shared pieces. Titles are literals, not string resources.

## Logs

- `DictateJev gate ms=… needsLlm=… changed=… chars=a->b screen=N cands=M terms=accepted/M cand=[…] flags=[…]`
- `DictateJev llm …`, `rules …`, `seeded LLM defaults …`
- `DictateLive session …`, `DictateStyle …`, and upstream's `DictateLatency`

## Gotchas

- **Android regex:** never use `(?U)` or `UNICODE_CHARACTER_CLASS`; Android throws `PatternSyntaxException` at class
  init. `\w` is Unicode on Android but ASCII on the test JVM, so write `[\p{L}\p{N}_]`.
- A preference default never changes a saved value. Defaults for accounts or prompts need seeding code.
- "No API key set" with a local model chosen means the *active transcription provider* is still a cloud one.
- The accessibility service reads only visible text; nothing scrolled out of view reaches the on-screen vocabulary.

## Tests

Upstream tests that read the deleted keyboard assets are excluded in `app/build.gradle.kts`.

`app/src/test/.../dictate/jev/JevPortTest.kt`, `dictate/styles/AppStylesTest.kt`, `app/setup/SlimSetupPlanTest.kt`,
`app/settings/slim/SlimScreenPlanTest.kt` and `dictate/openrouter/OpenRouterOAuthTest.kt`. `JevLiveTest` calls the real
API with made-up sentences and runs only when `JEV_KEY` is set. Run them after changes to `dictate/jev/`.
