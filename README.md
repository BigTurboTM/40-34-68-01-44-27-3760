# Shanshan Keyboard

An on-screen keyboard for thumbs: large glass keys, a swipe down for symbols, and motion that follows the finger. It started
inside [shanshan-moonlight](https://github.com/BigTurboTM/shanshan-moonlight) and has its own project now. This is where it gets
better, and other projects take the improvements from here.

| Folder | What it is |
|---|---|
| `keyboard/` | The keyboard itself, as an Android library. It doesn't know where the keys go. |
| `app/` | The Android app that makes it the keyboard of a phone. |
| `docs/behavior.md` | Everything the keyboard does, with exact numbers. |
| `CHANGELOG.md` | What got better, for projects that keep their own copy. |

## For other projects

**On Android**, use the library. `KeyboardView` draws the keys and handles touches. It gives them to your `KeyReceiver`, which
says what a key does: `TextKeys` in `app/` types into a text field, and another one could send keys to a PC. `Suggestions`
fills the bar with words, and is optional.

**Everywhere else**, such as in a Linux client in C++, copy the behavior. `docs/behavior.md` has all of it, and
`CHANGELOG.md` says what is new since you last looked. Note the version that your copy has.

A change to the behavior always goes into the code, `docs/behavior.md` and `CHANGELOG.md` together.

## What comes next

1. ~~Typing in every app~~
2. Words: suggestions, fixes for typos, learning, and learning where the thumbs land
3. Speech to text, recognized on the phone
4. The look, from mockups
5. Smarter guesses from a language model on the phone

## Privacy

A keyboard sees everything that is typed. This app doesn't have Android's permission for the internet, and must never get it.
Typed text is never logged or saved.

## Building

With JDK 17 or later and the Android SDK (platform 36) at `ANDROID_HOME`:

```
./gradlew test                  # all tests
./gradlew :app:assembleDebug    # installs next to the released app
```

## Making a release

Android only updates an app if the new version is signed with the same key. It is the key of the Moonlight app, so that both apps
can trust each other later, and it's kept in that app's private repository. **It must never get into this one, which is public.**

```
export KEYBOARD_KEYSTORE=<path to the key> KEYBOARD_KEYSTORE_PASSWORD=<its password> KEYBOARD_KEY_ALIAS=<its name>
./gradlew :app:assembleRelease
```

Then attach `app/build/outputs/apk/release/app-release.apk` to a GitHub release. [Obtainium](https://github.com/ImranR98/Obtainium)
finds it there and updates the phone. The version number is the number of commits, so make releases from `main`.

## License

GPLv3, like Moonlight, where the code comes from. See `LICENSE`. The font is Inter, under the SIL Open Font License, see
`licenses/Inter-OFL.txt`.
