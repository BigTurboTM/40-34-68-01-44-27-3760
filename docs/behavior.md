# How the keyboard behaves

This is for projects that can't use the code in `keyboard/`. It describes what is there today. A **unit** is one hundredth of the
narrow side of the screen. All sizes are in units, so that everything scales together.

## Principles

- **Comfortable typing comes first.** Letters are as wide as the screen allows, and 9.2 mm tall on a phone.
- **Nothing delays typing.** Everything reacts to a touch in the next picture, and only takes its time to settle.
- **Motion is smooth or absent.** What moves is drawn at the screen's full rate, 120 Hz where there is that. Anything slower looks
  as if the keyboard performs badly and uses up the battery. When nothing moves, nothing is drawn.
- **Typed text is private.** It is never logged, saved or sent.

## Places

| What | Units |
|---|---|
| Margin around the keys | 1.8 |
| Gap between keys | 1 |
| From the last row down to what the system needs | 10, which is 6.9 mm on a phone |
| Height of a row | 13.36 |
| Height of the bar with suggestions | 0.75 of a row |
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

- A touch between two keys is for the nearest one. So is a touch in the margin.
- Touches in the lowest quarter of the bar are for the letters below it.
- A key without a swipe is typed when the finger lands. The others wait until the finger lifts.
- **The next finger ends the wait.** When it lands, the letter under the one before is typed first. This keeps the order of fast typing.
- A finger that rests for 200 ms types the letter and holds it. It doesn't rest if it is more than 20 % of the key's height above or
  below where it landed. When Shift is let go, a letter that is
  still waiting is typed first, as a capital.
- **A touch in the room under the keys is for the nearest key of the last row**, because thumbs that reach low land there. So do
  swipes to leave the app and fingers that hold the phone. So it types when the finger lifts or the next one lands, if that is within
  400 ms. It never holds a key, never types a symbol or a word by swiping, and the device ticks as it types, not as the finger lands.
- **A swipe up from the last row or from below it types nothing**, from 42 % of the key's height on, unless it takes the word on Space.
  So keys in the last row always wait. If the system takes a touch away, nothing is typed
  either, unless the finger was still: less than 8 dp from where it landed. That was a tap.
- Swipes from the left and right edge are for the keys, not for the system's way back.
- Held keys repeat after 400 ms, every 40 ms: Backspace, Del, Space, the arrows and the like. Letters and symbols don't, except in
  terminals and games. Enter doesn't when it sends or searches.

## Swipes

A swipe down types the symbol that is shown small above the letter:

```
q w e r t y u i o p     a s d f g h j k l     z x c v b n m     , .
1 2 3 4 5 6 7 8 9 0     @ # $ & * ( ) ' "     % - + = / ; :     ! ?

1 2 3 4 5 6 7 8 9 0     - = [ ] \ ; ' ` /
! @ # $ % ^ & * ( )     _ + { } | : " ~ ?
```

- It needs 42 % of the key's height. A swipe up on Space, for the word that is shown there, needs 55 %, because a word by mistake costs more.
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

## Other keys

- **Enter** shows what it does in this field: Go, Search, Send, Next, Done or Back. Otherwise it is a new line.
- **Backspace** deletes the selection, or what looks like one character, so an emoji goes at once.
- **The globe** changes to the next keyboard. Held, it shows all of them.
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

- Frosted glass keys on a dark ground. They bend the light at their edges.
- One large, soft glow from above, in the wallpaper's two main colors: a strong one left of the middle, and one about half as
  strong on the right. It doesn't move.
- The light never gets so bright that white letters are hard to read: 4.5 to 1.
- A touched key is the light at its place, bright enough for dark text.
- The font is Inter Medium. Letters are 5.2 units, names of keys 3, symbols above letters 3, suggestions 4.
- Suggestions are plain text at 80 %, with a thin line between them and nothing around them.

## Suggestions

The code can show them, but nothing suggests words yet.

- The bar has three places of the same size, which never move.
- A tap takes a word. A swipe away, farther than the bar is high, dismisses it.
- A word that is probably right is also on the space bar, with a small arrow above it. A swipe up takes it.
