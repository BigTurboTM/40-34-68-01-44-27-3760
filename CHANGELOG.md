# Changelog

What changed in how the keyboard behaves, for projects that keep their own copy. The details are in `docs/behavior.md`.

## 0.2.18

- **One memory with Moonlight.** Moonlight on the same phone swaps learned words with this app, and brings them to the PCs and the
  other devices. Corrections after speaking are part of the learned words now, and known ones are kept. Forgetting words forgets
  them everywhere.
- **Speech for Moonlight.** Its keyboard can send sound to the speech model of this app and gets the words back, without a network.
  Both are described in `docs/sharing.md`, and only work for apps with the same key.

## 0.2.17

- **Speech between words.** Words that are spoken in front of another word get a space behind them, too.
- **Question marks in speech.** A spoken question ends with a question mark, but not where words are added within a sentence. All
  other marks except apostrophes and commas are still left out.

## 0.2.16

- **A speech model of its own.** The app comes with NVIDIA's Parakeet and no longer uses the system's recognizer, which often gave up.
  This makes the app about 700 MB. It still has no access to the internet. The code is in `speech/` and doesn't need Android.
- **Own words in speech.** Where the model isn't certain, a rare word that the user has typed before takes the place of one that sounds
  like it.

## 0.2.15

- **Paste from the bar.** What was copied in the last 5 minutes can be pasted with the middle suggestion, also images where the text
  field takes them. It is gone once something is typed. `Suggestions.all` can have empty places now, which are null.

## 0.2.14

- **Speech to text goes on.** It no longer stops at the first pause, or when the system's recognizer gives up. It stops after 20
  seconds without a word, or with a tap. If the recognizer keeps failing, the bar shows the system's error number.
- **It learns from corrections.** When a spoken word is corrected to one that sounds alike, twice, the right word is written from
  then on where it fits. The class is `keyboard/src/main/java/com/shanshan/keyboard/words/HeardWords.java`.

## 0.2.13

- **No word on the space bar.** Words are taken from the bar above the keys, so the space bar only types a space, and swiping up on it
  types nothing. `Suggestions.sure` and `WordPredictor.Guesses` are gone.

## 0.2.12

- **Spoken text has no grammar added.** Only the word "I" gets a capital, and only apostrophes and commas are written.

## 0.2.11

- **See-through.** The keyboard is dark frosted glass, and what the app draws behind it shows through. The system does the blur. How
  dark the glass is has a setting.
- **No rainy street, no light from the screen.** The street lights and the screen recording are gone, with their permissions.

## 0.2.10

- **No globe key.** It changed to another keyboard when it was touched by mistake. The space bar has its place.

## 0.2.9

- **Shift is off when typing begins** in a text field. It still turns on by itself for the sentences after that.

## 0.2.8

- **Speech to text.** A microphone at the right end of the bar writes what is said. Android's recognizer on the phone does the
  listening, so the app still has no access to the internet. It asks for the microphone at the first use.

## 0.2.7

- **Taps between two letters** type the likelier one, going by the word so far and by where the thumbs usually land for each letter.
  The middle of a key is always for that key, and a swipe for a symbol is still for the key under the finger.
- **Landings are learned** from words that turned out right, under the same rules, switch and button as learned words. The class is
  `keyboard/src/main/java/com/shanshan/keyboard/Aim.java`.

## 0.2.6

- **Rainy street.** The ground reflects street lights in the colors of the app's icon, instead of one large glow from the wallpaper.
- **Light from the screen.** A switch, off at first: the ground reflects what is above the keyboard. The light glides between
  pictures at the screen's full rate, where Moonlight's moved in steps.

## 0.2

- **Words.** The bar above the letters suggests the word that is being typed or the next one, and offers fixes for typos. The
  word logic is Moonlight's and lives in `keyboard/src/main/java/com/shanshan/keyboard/words`, with its files in
  `keyboard/src/main/assets`. The guesses of a language model on a PC are left out.
- **The text field decides, not a memory of the keys.** Guesses use everything in front of the cursor, also what was there before.
  Fixes and learning are only about what was typed since the cursor came there, and only if the field has it.
- **Fixes appear at once.** There is no wait for a PC, and an older word is changed without moving the cursor there.
- **Suggestions follow Shift.** They have a capital where the next letter has one, and are all capitals with caps lock.
- **Learning** counts the last word when the message is sent and the field is empty after that. Text that was pasted isn't learned.

## 0.1.4

- **The keys are higher.** The last row is 10 units above what the system needs at the lower edge, instead of 1.8. It has a setting.
- **Low taps type.** Touches under the last row are for its nearest key, and the keys are away from where the system takes touches for
  the swipe up that leaves the app. That swipe, and a finger that rests there to hold the phone, still type nothing.

## 0.1

The starting point is the keyboard of shanshan-moonlight, branch `claude/project-thread-rsj0o1` at `655d481`. New since then:

- **Size.** A row of letters is 13.36 units high, 9.2 mm on a Galaxy Z Flip 7. There is no row with Esc, Tab, Win and arrows.
- **Leaving the app types nothing.** Every key in the lowest row waits until the finger lifts, because a swipe up from the
  screen's edge starts there. If the system takes the touch away, nothing is typed.
- **Caps lock.** Two quick taps on Shift.
- **Shift only changes letters.** A comma at the start of a sentence stays a comma.
- **Letters don't repeat** when a finger rests on them, except in terminals and games.
- **No keys for a PC:** Ctrl, Alt, Win, Esc, PgUp, PgDn and the F keys are gone. € and £ are new on the symbol page.
- **Pages for numbers, phone numbers and dates**, with large digits.
- **Still light.** The light on the keys doesn't move. Moonlight's reflection followed the picture at about 30 times a second,
  which looked as if the app was slow. What moves has to move with every picture of the screen, or stay still.
