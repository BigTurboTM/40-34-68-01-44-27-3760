# Sharing with Moonlight

The user types on this keyboard and on the one in their Moonlight app, on several devices. All of them learn into one memory, and on
the phone both use the speech model of this app.

- **This app works alone.** It learns, stores, suggests and writes down speech on the phone, also without a network.
- **It has no access to the internet**, and must never get it. Moonlight asks for the words, and brings them to the PCs and back when
  it can: whenever its keyboard opens, every five minutes while it streams, and twice a day.
- **Only apps with the same key get an answer.** `ShareProvider` checks that in code. A permission would depend on which app was
  installed first. Moonlight checks the same the other way.
- **Nothing that is shared gets into a log**, neither words nor sound.

Both apps have a copy of the classes `LearnedWords` and `HeardWords`, so a change to what they save goes into both. Older versions
have to be able to read it.

## The provider

A `ContentProvider` with the authority `com.shanshan.keyboard.share`. Everything goes through `call`. It returns null for methods that
it doesn't know, so that newer apps can tell.

### `words`

| | Name | Type | |
|---|---|---|---|
| In | `message` | `SharedMemory` | A message in JSON, in UTF-8 |
| Out | `answer` | `SharedMemory` | The answer in JSON. Missing if there are no words. |

It's shared memory because a year of words is larger than a message between two apps can be.

Every device counts in a part of its own, with a revision that goes up with every change, so the newest copy of a part is always
right. Two copies of all parts become the same with two messages each way:

1. `{"epoch": 3, "revisions": {"<id>": 17, ...}}` says which parts there are. The answer
   `{"epoch": 3, "parts": [...], "wanted": ["<id>", ...]}` has those that are newer here, and names those that are older or missing.
2. `{"epoch": 3, "parts": [...]}` brings the wanted ones.

The epoch goes up when someone forgets everything. Whoever hears of a higher one drops all parts and goes on with that one.

A part is `{"id", "epoch", "revision", "words", "forms", "after", "heard"}`. `heard` has the corrections after speaking:
`{"cole": {"kohl": 3}}` means that "cole" was corrected to "kohl" three times. A count can be below 0, because a device can only
take back in its own part what another one has counted. All parts are added up. A correction counts from 2 on, and more than 6 make
no difference. Older versions don't have `heard`.

Not shared: words that weren't used often enough yet, of which there is only a fingerprint, and where the thumbs land, because every
device has keys of another size.

### `speech`

| | Name | Type | |
|---|---|---|---|
| In | `speaker` | String | A new random one each time someone begins to speak |
| In | `start` | boolean | Whether this is the first piece |
| In | `end` | boolean | Whether this is the last piece |
| In | `sound` | byte[] | What was said since the last piece: 16,000 samples per second, 16 bits each, the lower byte first |
| Out | `answer` | String | JSON, see below |

Moonlight records the sound itself, so its own permission for the microphone counts. It sends a piece every 0.2 seconds. The answer
never waits for the model, not even while that is loaded:

- `{"heard": [{"words": [["See", 0.93], ...], "certain": true}, ...], "done": false}` has what was found since the last answer. Each
  word comes with its certainty from 0 to 1. The words of an entry take the place of those of the last one that wasn't `certain`.
- After `end`, the last words can take a moment. Ask again with empty pieces until `done` is true.
- `{"over": true}`: someone else speaks now.
- `{"failed": true}`: the model can't be used.

If no piece comes for 10 seconds, the app is gone and listening ends. The model is let go a minute later. There is only one of it,
which this app's own keyboard uses as well.

Spelling, the user's own words and corrections are up to the app that asked, because it knows the text around them.
