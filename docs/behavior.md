# How the keyboard behaves

This is for projects that can't use the code in `keyboard/`. It describes what is there today. A **unit** is one hundredth of the
narrow side of the screen. All sizes are in units, so that everything scales together.

## Principles

- **Comfortable typing comes first.** Letters are as wide as the screen allows, and 9.2 mm tall on a phone.
- **Nothing delays typing.** Everything reacts to a touch in the next picture, and only takes its time to settle.
- **Motion is smooth or absent.** What moves is drawn at the screen's full rate, 120 Hz where there is that. Anything slower looks
  as if the keyboard performs badly and uses up the battery. When nothing moves, nothing is drawn.
- **Typed text is private.** It is never logged, saved or sent. What is saved is how often words are
  used, which spoken words were corrected and where thumbs land, see Learning.

## Places

| What | Units |
|---|---|
| Margin around the keys | 1.8 |
| Gap between keys | 1 |
| From the last row down to what the system needs | 10, which is 6.9 mm on a phone |
| Height of a row | 13.36 |
| Height of the bar with suggestions | 0.75 of a row |
| Width of the microphone's place at the right end of the bar | 15 |
| Corners of a key | 2.1 |

The rows take half of the screen's height at most, and get lower to fit.

**The room under the last row** lets thumbs reach the space bar without losing the grip on the phone, and keeps the keys away from
the swipe up that leaves the app. It is on top of what the system needs for its buttons and for that swipe, and has a setting, from
2 to 26 units. Screens less than 1.5 times as tall as wide only have the margin there.

A row is as wide as the screen. The numbers after the colons are how wide a key is next to the others, 1 if there is none. `_` is a gap.

**Letters**

```
q w e r t y u i o p
_:0.5 a s d f g h j k l _:0.5
Shift:1.5 z x c v b n m Bksp:1.5
123:1.5 , Space:5.9 . Enter:1.7
```

**Symbols**

```
1 2 3 4 5 6 7 8 9 0
- = [ ] \ ; ' ` / < >
Tab:1.5 Home End € £ | ~ Del Bksp:1.5
abc:1.5 Left Up Down Right Space:3.1 Enter:1.7
```

If the system wants a key that changes to another keyboard, it comes after the first key of the last row, 1.1 wide, and Space is
1.2 narrower.

**Other fields**

- Email addresses have `@` in place of `,`, and web addresses `/`.
- Numbers, phone numbers and dates start with large digits, which have no symbols to swipe for. `abc` leads to the letters.

```
1:2 2:2 3:2 Bksp:1.6        number: -  +        last row: abc , 0:2 .:2 Enter:1.6
4:2 5:2 6:2 …:1.6           phone:  +  -        last row: abc * 0:2 #:2 Enter:1.6
7:2 8:2 9:2 …:1.6           date:   -  :        last row: abc / 0:2 Space:2 Enter:1.6
```

## Touches

- A touch between two keys is for the nearest one, or for the likelier one if both are letters, see Aim. The same
  goes for a touch in the margin.
- Touches in the lowest quarter of the bar are for the letters below it.
- A key without a swipe is typed when the finger lands. The others wait until the finger lifts.
- **The next finger ends the wait.** When it lands, the letter under the one before is typed first. This keeps the order of fast typing.
- A finger that rests for 200 ms types the letter and holds it. It doesn't rest if it is more than 20 % of the key's height above or
  below where it landed. When Shift is let go, a letter that is
  still waiting is typed first, as a capital.
- **A touch in the room under the keys is for the nearest key of the last row**, because thumbs that reach low land there. So do
  swipes to leave the app and fingers that hold the phone. So it types when the finger lifts or the next one lands, if that is within
  400 ms. It never holds a key, never types a symbol by swiping, and the device ticks as it types, not as the finger lands.
- **A swipe up from the last row or from below it types nothing**, from 42 % of the key's height on.
  So keys in the last row always wait. If the system takes a touch away, nothing is typed
  either, unless the finger was still: less than 8 dp from where it landed. That was a tap.
- Swipes from the left and right edge are for the keys, not for the system's way back.
- Held keys repeat after 400 ms, every 40 ms: Backspace, Del, Space, the arrows and the like. Letters and symbols don't, except in
  terminals and games. Enter doesn't when it sends or searches.

## Aim

A touch near the edge of a letter can be for the letter beside it. This is decided as the finger lands, and only between letters.

- The middle of a key, half of its width by half of its height, is always for that key.
- Otherwise the letters within 2.5 units of the touch are compared, and the highest score wins:
  `−(distance²) / (2 × 2.3²) + ln(0.8 × chance + 0.2 / 26)`. The distance is to where the thumb usually lands for that letter, which
  is the middle of the key at first. The second part is left out where nothing is known about the word.
- The chance is the share of the words that go on with this letter, among those that begin like the letters so far. It uses the two
  words before and the user's own words, like suggestions do.
- **Where the thumb lands** is an average for each letter, as if 15 touches in the middle came before the first one. It is at most 2
  units to the side and 3 up or down. After 200 touches of a letter all of them count half.
- A phone on its side has averages of its own, because it is held in another way.
- A swipe for a symbol is for the key under the finger, because nothing says which symbol is likely.
- Fields without the bar, such as passwords, always use the nearest key.

In a simulation of thumbs that miss the middle by about 2 units on average and spread by 2.3, 9 % of the letters were wrong with the
nearest key and 3 % with this. No real typing has been measured.

## Swipes

A swipe down types the symbol that is shown small above the letter:

```
q w e r t y u i o p     a s d f g h j k l     z x c v b n m     , .
1 2 3 4 5 6 7 8 9 0     @ # $ & * ( ) ' "     % - + = / ; :     ! ?

1 2 3 4 5 6 7 8 9 0     - = [ ] \ ; ' ` /
! @ # $ % ^ & * ( )     _ + { } | : " ~ ?
```

- It needs 42 % of the key's height.
- The first quarter of the way does nothing, because thumbs roll a millimeter or two while they tap.
- It has to go farther down than sideways.
- Once far enough, it stays one until the finger is back at about 62 % of the way, because fingers slip as they lift.
- The device ticks when the swipe is far enough.

The 42 % and 55 % are guesses that haven't been confirmed on a phone.

## Shift

- A tap is for the next letter, and another tap turns it off. Two taps within 300 ms keep it on until the next tap, and the key
  says CAPS. Held, it is on for as long as it's held.
- It only changes letters. A symbol doesn't use it up.
- It turns on by itself where the text field wants a capital, such as at the start of a sentence. Turned off by hand, it stays
  off until something is typed.
- It is off when typing begins: in a field where nothing has been typed yet, whatever is already in it, and as long as there is no
  letter or digit in the 100 characters in front of the cursor. Fields that want only capitals are the exception.

## Other keys

- **Enter** shows what it does in this field: Go, Search, Send, Next, Done or Back. Otherwise it is a new line.
- **Backspace** deletes the selection, or what looks like one character, so an emoji goes at once.
- No key changes to another keyboard. A tap on it by mistake left this one. Android has its own ways to change it.
- Terminals and games that have no text field get real key presses.

## Motion

| What | How |
|---|---|
| A touched key | Fully lit at once, and half of its growth of 7 %. The other half swings in. |
| Let go | The light fades over 220 ms, and the size swings back. |
| A swiped key | Follows the finger, less the farther it goes: `0.5 × (1 − e^(−way / 0.5))` of its height. In the other direction 0.3 of that. |
| Keys around it | Move along with 28 % of that, and less with distance, down to nothing 14 units away. |
| Swipe far enough | The symbol grows by 30 % with a swing. |
| Symbol or word that was taken | Flies up 12 units in 420 ms. It can be read for the first 40 % of the time, then fades. |
| New suggestions | Come from 1.4 units below in 140 ms, and are 45 % visible from the start. |
| Another page | Comes from 2.4 units below in 200 ms. Keys that are on both pages stay. |

A swing takes 480 ms: `1 − e^(−6t) × (cos 11t + 6/11 × sin 11t)`, with t from 0 to 1. The others slow down towards the end:
`1 − (1 − t)³`. Everything stays still if the system's animations are off.

**Touch.** A light tick for every key, when the finger lands. It has a setting of its own, because phones often have the system's
touch feedback turned off.

## Look

- The keyboard is a pane of dark frosted glass, and the keys are lighter tiles on it with lit edges.
- What the app draws behind the keyboard shows through, blurred by 9 % of the screen's narrow side. The system does that for every
  picture of the screen, and the keyboard never gets to see it. On Android it is the window's background blur, and on Samsung
  phones, where that is off, their own `View.semSetBlurInfo`.
- Many apps draw nothing there but their background color.
- The pane is #0A0C10 at 62 %, which is a setting from 10 % to 90 %. Over a white app the letters still have a contrast of 4.5 to 1.
- A key is white at 12 % at its top, 7.5 % in the middle and 5 % at its bottom. Its edge is .28 units wide, at 44, 10 and 24 %, and
  the inner 1.3 units get up to 8 % more. Keys with a name have three quarters of that.
- Without the blur, with the battery saver on or where the system reduces transparency, there is a dark color behind the glass in the
  hue of the app's icon, or of the wallpaper if the icon has no colors.
- The light stands still. Nothing is drawn while nothing is touched.
- A touched key is white at 88 %, with dark text.
- The font is Inter Medium. Letters are 5.2 units, names of keys 3, symbols above letters 3, suggestions 4.
- Suggestions are plain text at 80 %, with a thin line between them and nothing around them.

## Suggestions

- The bar has three places of the same size, which never move.
- A tap takes a word. A swipe away, farther than the bar is high, dismisses it.
- Nothing is suggested on the space bar.
- The bar isn't there in fields for passwords, email and web addresses, numbers, phone numbers and dates, and not where the app
  says that it wants no suggestions.

**What it shows**, from left to right:

1. The way back from the last fix, such as "Undo don't".
2. Fixes, such as "teh → the": one while a word is being typed, and otherwise up to two, together with the way back. All of them
   for the last word, and only the best one for older words, up to 400 characters back.
3. Words. Before the first letter it's the next word, and then those that go on like this. If no word does, it's what may have been
   meant.

**Taking a word** puts it in place of the letters so far, with a space, unless there is one after the cursor. Then `. , ! ? ; : )`
take the place of that space.

**Capitals.** The next word has one if the next letter would. A word that was begun with two or more capitals goes on in them, and
so do all words with caps lock. Names are written the way the user writes them.

**Nothing is suggested** if something is selected, or if the cursor is in front of a letter or digit.

## Pasting

- What was copied in the last 5 minutes takes the middle place in the bar: "Paste", or "Paste image", with a small clipboard in
  front. The words that would be in the first two places are beside it.
- **It goes away once something is typed or a word is taken.** Words are often taken one after the other, and none of those taps
  must paste. It comes back in another field, when the keyboard is opened again, and when something else is copied.
- Once it was pasted or swiped away, it isn't offered again until something is copied.
- Images are only offered in fields that say they take that type. The app gets the image itself, not a copy.
- Text is pasted without its formatting, in place of the selection. It isn't fixed or learned.
- Until it is tapped, the keyboard only looks at the time and the type of what was copied. The content is never kept or shown.

The 5 minutes are a guess.

## Speech to text

- The microphone is at the right end of the bar, where there is one. A tap starts it, and another tap stops it.
- **Speech is recognized in the app**, never on a server, with [Parakeet TDT 0.6B v2](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2)
  by NVIDIA. It only knows English. On recordings of many speakers 9 to 10 of 100 words were wrong. The sound is only in memory, until
  it is written down.
- The model takes about 900 MB of memory. 670 of them are the file itself, which the phone can drop and read again. It is loaded at
  the tap, while the sound is already taken in, and let go a minute after the end.
- The permission for the microphone is asked for at the first tap.
- Words are in the field as soon as they are heard, underlined until they are certain.
- It goes on through pauses. It ends after 20 seconds without a word, or when a key is typed, the cursor goes elsewhere or the
  keyboard goes away. What was heard so far stays. After the second tap the last words can take a moment.
- A space goes in front if the text needs one, and one behind if a word follows, so that words can be added between two others. No
  space goes in front of a mark that ends something, such as a comma or a closing bracket. Straight quotes and dashes only get one
  if there is a space or nothing before the cursor.
- **No grammar is added.** Everything is lowercase, names and the start of a sentence too, except the word "I", also in "I'm".
  Apostrophes, commas and question marks are the only punctuation. Dashes and dots between words become a space. Marks inside a number (10:30,
  3.5) or an address (example.com) stay.
- **Question marks** come from the model, which goes by the words and the voice. On recordings of 100 questions that were read out it
  wrote 92, and on 321 statements 2. At the end of an utterance the mark is only written once the words are certain, because the model
  often takes the end of what it has heard so far for the end of a question. It is left out there if a mark follows the cursor, or if
  a word follows and the text before the cursor is an unfinished sentence. A pause of 0.7 seconds within a question can put a mark
  there.
- A small second model tells voices from other sounds. An utterance begins 0.4 seconds before the voice does, and ends after a pause
  of 0.7 seconds. After 12 seconds a pause of 0.2 is enough, and after 20 seconds it ends in any case.
- The utterance is written down again every 0.4 seconds or as often as the phone manages, and one last time when it ends. Only then
  its words are certain.
- **The user's own words** take the place of uncertain ones that sound like them. Own words are those that the user has typed, that
  have 4 letters or more and aren't among the 8,000 most common ones. How alike they sound is judged by their letters. A common word
  has to be less than 40 % certain and at most 20 % different, any other less than 90 % certain and at most 30 % different. With the
  rare words of 240 recordings as own words, this fixed 38 words and broke none.
- Spoken words aren't fixed like typed ones. They don't count as used words, but corrections are learned, see Learning.
- While it listens, the microphone is dark on a white pill, 11 by 8 units, and the bar says "Listening" in place of suggestions.
  Nine bars beside that move with the voice, from 1 to 6 units high, at the screen's full rate. In silence they are dots that
  stay still.

## Fixes

- A typo is only fixed when its fix is tapped. A dismissed fix doesn't come back in this field, and the word counts as right from
  then on.
- Two things are fixed by themselves as soon as the word is over: a missing apostrophe (dont), and an "i" that stands alone.
  Not if more than 20 characters were typed after the word.
- The way back stays until the next word is finished. After an apostrophe it stays for three more. For "I" it is in the last
  place, and only before a word is begun, because it would always be in the way.
- Whoever deletes such a fix and types the word again means it, so it stays.
- Only words that were typed since the cursor came to this place are fixed. What was there before is left alone.
- Words are made of the letters a to z and apostrophes. Anything with other characters in it, such as an address, isn't a word.

## Learning

- A word is learned once the text around it is over: after Enter, when the cursor goes elsewhere, when the message is gone, or when
  the keyboard goes away. Until then it can still be corrected.
- A word that isn't in the dictionary counts after three uses, and words in a row after two. Until then there is only a short
  fingerprint of them, which many other words share.
- A fix that was taken back twice makes the word a known one.
- After 200,000 words all counts are halved, so that old habits fade.
- Nothing is learned in fields without the bar, where the app asks not to learn, as private browser tabs do, or from text that was
  pasted or was there before.
- **Landings** are learned as a word ends, if it is a word, from the touches that typed it. If a fix or a suggestion is taken, the
  touches were for its letters. Touches more than 9 units to the side or 12 up or down of a letter weren't meant for it. Deleted
  letters, symbols and touches below the last row don't count. Only a count and two sums are kept for each letter.
- **Corrected speech** is learned when the message is sent, or the field or the keyboard goes away. The last text before that is
  compared with what was written. Up to three words in a row that became other words count as a correction if both sound alike,
  judged by their letters, and if the words around them are still there.
- A correction counts from the second time on. Until then there is only a fingerprint of it. Then the right words are written in
  place of the wrong ones where they fit between the words around them. That takes little for a rare word, and more between two
  common ones, such as "there" and "their". Changing it back takes one use away.
- Learned words, corrections and landings are in no backup by Android, and typed text and learned words never get into a log.
- **Learned words and corrections are shared with Moonlight**, if it is on this phone and signed with the same key. It brings them to
  the PCs and the user's other devices, and theirs back. The keyboard works without it, and has no access to the internet itself.
  What was only typed or corrected once, and landings, stay on the phone. See `docs/sharing.md`.
- There is a switch that stops learning, and a button that forgets everything. Words that are forgotten on one device are forgotten
  on all of them.
