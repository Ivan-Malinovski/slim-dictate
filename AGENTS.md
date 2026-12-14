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

Version (`gradle.properties`): use `<upstream>-slim.N` and tag `v<name>`. Use the higher of
`<upstream code> * 100 + N` and the last published Android version code plus one. The replacement
6.5.0-slim.4 APK uses 14305, so the next build needs at least 14306.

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
- `JevClient` calls OpenRouter `/api/alpha/decisions`, one batched request per step; cancelling the coroutine
  cancels the request. The gate takes a `JevDecider`, so tests use a stand-in. It is an alpha API; the gate fails
  open, so the LLM runs as it would without Jev.
- `JevGate` order: at the same time, on the text as spoken, term repair, the problem flags (`misheard`, `broken`,
  `mixed_language`, `disfluent`, `restated`, `list`, `numbers`) with clock times and `new_sentence`, and, only if
  the text visibly has fillers or a doubled word, filler removal. Names and times are then written in together. If
  `disfluent` and not `restated` (deleting word by word mangles a self-correction), filler removal applies (asked
  again if the text had changed or it was not asked ahead). If the text changed and a flag remains, the flags are
  asked once more. Then the first letter's case. The LLM runs only when a flag other than a handled `disfluent`
  remains (`Outcome.needsLlm`). Budgets and thresholds are in `JevConfig`.
- `ClockTimes`: numeric and spoken times in English and Danish; ambiguous ones default to PM; explicit a.m./p.m. is
  left alone; a bare "twelve" is never a time.
- `TermRepair`: fuzzy match against custom words (cutoff 0.78) and on-screen names (0.6, same first letter), plus
  sound matching (`skeleton()` folds consonants and voicing). Ordinary screen words have a separate 150-word
  allowance. They match single words with the same initial at 0.85, or 0.75 with
  identical consonant skeletons of length three or more. Only names and identifiers feed automatic screen learning.
- `ScreenVocabulary` + `DictateAccessibilityService.visibleTexts()`: one on-demand read of visible window text when a
  dictation finishes, and at each pause with clean while you talk (skips own windows and password fields; node and
  time limits).
- Clean while you talk (`dictate__jev_clean_ahead`, off by default, live text only): at each pause
  (`onFinalSegment`; for a stream that replaces its whole text, after 600 ms without a change)
  `DictateController.cleanAhead` runs `DictateJev.commands` and `postProcessTranscript` with `RequestMemo.Ahead` in
  the coroutine context. All Jev calls there and `requestRewordRaw` go through `RequestMemo.shared`, so the stop
  reuses identical requests and sends anything else as before. **Anything in that chain with a side effect must check
  `RequestMemo.isAhead()`** (UI state, notices, learning, statistics). `endCleanAhead` clears the memo at a new
  session, cancel, interrupt and after the finalize. Cleaning sentence by sentence was tested and rejected: it broke
  self-corrections across sentences and some numbers, and was often no faster.
- `ConversationContext` (off by default) extracts short phrases and caches up to 24 recent terms for three
  minutes per active editor window. Only successful final output updates it. Context-only candidates share
  the flag request. Never log hints, persist the cache or include hints in custom prompts. Test with
  `ConversationContextTest` (optional synthetic live comparison with `SLIM_CONTEXT_TEST_KEY`).
- `ScreenOverlap` compares spoken words with one visible passage at a time. Only candidate terms go to Jev,
  never the adjacent screen words. Overlap questions ask whether a difference is deliberate, so a **low**
  probability supports correction. Missing answers preserve speech. `MeaningCheck` guards the built-in prompt
  against losing an explicit reversal or changing model numbers. `ScreenOverlapTest` includes a synthetic live
  example when `SLIM_CONTEXT_TEST_KEY` is set.
- `JevLearning`: a name corrected from the screen three times becomes a custom word. The log never says which.
- Learning from hand corrections (off by default, floating button only): `CorrectionWatch` (no Android) finds small
  swaps in the field's text, `CorrectionLearning` asks Jev whether each fixed a mishearing, stores
  `heard<TAB>meant<TAB>count` and offers a pair seen twice to the gate's term step, where Jev decides again in
  context. `CorrectionLearner` runs one watch: started by the controller after the commit, fed by the service's
  text-changed events (never a node fetch there), ended by an emptied field, 60 s, or any write by the service's
  companion (so our own writes are not learned). Log tag `DictateLearn`: counts only; `events=0` means the app
  reported no text changes.
- `LocalTextRules`: the cancel and submit words. `DictateJev.commands` runs them first in `finalizeAndCommit`.
  A word that continues a sentence (`Result.inSentence`) goes to `CommandCheck`, one Jev question; no key, no
  answer or an error means it is a command.
- `JevDefaults.seed` (once per `VERSION`, at app start): OpenRouter account defaults without a key, the model with
  reasoning `none` (it answers nothing otherwise), and the "Jev fix-up" auto prompt. Rows the user has not edited are
  upgraded. Behind the gate the LLM's answer is kept only if `FixCheck.isFix` says it is a fix: 0.5 to 1.5 times the
  input length, or shorter with no new words and only numbers and fillers gone (or Jev flags `restated` and the input
  is short). Test changes there with `FixCheckTest`, including answers that must be thrown away.

**Pill (`dictate/overlay/`)**: `DictateBubbleController`, `BubbleSnoozeUi`. Opacity is the *window's* alpha: a view
with alpha below 1 draws through an offscreen layer that clips the button's shadow, so never set `alpha` on the skin
root. **Windows are removed by a timer, never by an animation callback**: `withEndAction` is silently dropped when
another animation cancels it, and a dark screen draws no frames, which once left the pill over the always-on display.

**Live text**: `provider/LocalPseudoRealtimeSession` re-decodes the audio since the last pause with an offline model
and settles it at a pause. Only the finished, processed text goes into the field.

**Styles per app**: `dictate/styles/AppStyles`, one JSON preference. The first enabled style listing the foreground
package wins. The tone is appended to the last auto-apply prompt (or makes its own request if none runs); the layout
is deterministic. The single-call multimodal path gets the layout, not the tone. A ready-made tone is saved as its
text: when you change or remove one, upgrade the old text in `AppStyles.Serializer`. A tone must not invite the model to
shorten or rephrase ("relaxed and short" turned "Shall I wait?" into other questions); test a new one with the real
model and short made-up questions.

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
- `DictateAhead sent=… used=… waitedMs=…` after a recording with early requests; `gate` and `llm` lines say `ahead=`

## Gotchas

- **Android regex:** never use `(?U)` or `UNICODE_CHARACTER_CLASS`; Android throws `PatternSyntaxException` at class
  init. `\w` is Unicode on Android but ASCII on the test JVM, so write `[\p{L}\p{N}_]`.
- A preference default never changes a saved value. Defaults for accounts or prompts need seeding code.
- "No API key set" with a local model chosen means the *active transcription provider* is still a cloud one.
- The accessibility service reads only visible text; nothing scrolled out of view reaches the on-screen vocabulary.

## Tests

Upstream tests that read the deleted keyboard assets are excluded in `app/build.gradle.kts`.

`app/src/test/.../dictate/jev/JevPortTest.kt`, `dictate/jev/JevGateTest.kt`, `dictate/jev/CorrectionTest.kt`,
`dictate/jev/RequestMemoTest.kt`, `dictate/jev/FixCheckTest.kt`, `dictate/styles/AppStylesTest.kt`, `app/setup/SlimSetupPlanTest.kt`,
`app/settings/slim/SlimScreenPlanTest.kt` and `dictate/openrouter/OpenRouterOAuthTest.kt`. `JevLiveTest` calls the real
API with made-up sentences and runs only when `JEV_KEY` is set. Run them after changes to `dictate/jev/`.

`CleanupBenchTest` and `CorrectionBenchTest` (shared code in `BenchSupport.kt`) measure the same features against the
real models and print `BENCH|` lines. They also need `JEV_KEY`, take some minutes and cost a few cents. The lines are
in `app/build/test-results/`. Some language model requests can fail with a rate limit.
