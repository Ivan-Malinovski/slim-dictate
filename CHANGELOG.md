# Slim Dictate changelog

## 6.5.0-slim.4 · 14 December 2026

**If automatic cleanup stalls, Slim Dictate keeps your transcript.** After eight seconds it falls back to the original transcription. If Android takes longer than 350 milliseconds to read the screen, cleanup continues without screen vocabulary.

### Spelling and meaning

- Screen vocabulary now includes ordinary words. They need a closer match than names and technical terms. Matching runs on the phone, then Jev checks candidates against the sentence.
- The built-in cleanup prompt handles spoken reversals such as “actually, no” more carefully. New checks help prevent losing a reversal or changing a product number.
- The Chat tone keeps more of your original wording. We removed the Short and direct preset because it could cut important words. Custom tones stay as written.

### Three optional settings

All three are off by default under **Settings → Smart cleanup**.

- **Conversation context** recognises multi-word names and model numbers such as “Android Studio” and “Fold 8”. When you read aloud, it compares phrases locally. It remembers up to 24 terms from recent dictations for three minutes in the current app window. Chats sharing that window can share hints. Up to six topic terms, including words you didn't say, can go to OpenRouter with existing cleanup requests. Turn on **Words and names** and **Use words on screen** to use it.
- **Clean while you talk** sends live text to OpenRouter during pauses to reduce the wait after recording. This includes text from recordings you later cancel.
- **Learn from your corrections** watches for edits for up to a minute after floating-button dictation. It sends the corrected sentence to Jev to check for a misheard word.

### Updating from the earlier build

The APK for this release was updated on 14 December. The version name stayed the same and the Android build number increased from 14304 to 14305. If you already installed the earlier build, download the APK again and install it over your existing app to keep your settings. Update tools that check only the release tag may miss this replacement.
