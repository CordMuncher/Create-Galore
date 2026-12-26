# Ask the Book casebook

Every way Ask the Book has gone wrong is kept here as a case, with the verdict the book's checks should give. The
casebook replays them all on a test server, so a change to the book can be checked against every past failure before
it ships. A fix that breaks an older one shows up as a FAIL.

## Running it

```
server/install-server.sh /path/to/test-server     # once; any throwaway server folder
tools/bridge-mod/build.sh /path/to/test-server    # builds the Bridge jar into pack/mods
tools/book-casebook/run.sh /path/to/test-server [CASE]
```

`run.sh` copies the Bridge jar into the server, switches it to a flat offline world called `casebook`, adds
`-Dcreate_galore_bridge.casebook=true` to its `user_jvm_args.txt`, starts it, runs
`/fieldguide casebook run <this folder>`, prints the report (also written to `casebook-report.md` here, which git
ignores) and stops the server. No API key is needed, because the replay runs the book's checks and tools without a
model. The casebook commands read and write files anywhere on the host, so they exist only on a server started with
that flag: on such a test server an operator (or the console) can run `/fieldguide casebook run "<folder>" [case]`
directly. Never add the flag to a real server.

Exit status 0 means nothing regressed.

| Verdict | Meaning |
|---|---|
| PASS | The checks give the verdict the case expects. |
| FAIL | A case that used to pass doesn't any more. This is a regression. |
| OPEN | A failure the book still has. It is expected to fail until the work named in `fixed_by` lands. |
| FIXED | An open case now passes. Remove its `open` flag so it guards the fix from then on. |
| SKIPPED | A question case. These need a model and belong to the answer eval, not the replay. |

## Cases

One JSON file per case in `cases/`, named `<kind letter><number>-<what>.json`.

| Field | |
|---|---|
| `title` | What the book must get right, in one line. |
| `from` | Where the failure came from (pack version and PR, or the report). |
| `roots` | Root causes from the rethink: R1 words never checked, R2 looking is optional, R3 checks hunt faults instead of proving the goal, R4 the player is missing from the checks, R5 the loop runs on reminders, R6 fixes leave no tests. |
| `open`, `fixed_by` | A known failure and the work that should fix it. |
| `kind` | `model`, `schematic`, `world`, `tool`, `answer`, `loop` or `question` (see below). |
| `expect` | `built` (models: built or refused), `has` (text the result must hold) and `lacks` (text it must not hold). Text matching ignores case. |

- **model**: `model` is a build_model input exactly as the book would send it. `inventory` (optional) gives the
  stand-in player items, for the materials tally.
- **schematic**: `schematic` is the name of a finished build in `schematics/` (without `.nbt`), checked with its block data
  and glue as if the book had built it. `open_by_request` (default true) says the player wanted an open vehicle. A build
  that ran in the game must pass: when the check refuses one, the check is wrong.
  `/fieldguide casebook schematic "<folder or file>" "<out folder>"` runs any schematics and writes each report to a file.
- **world**: `setup` is a list of commands run from the case's spot high above the world. `~` works, and `{x}`,
  `{y+2}` and so on give absolute coordinates (belts need their controller's). After `ticks` (default 40) the live machine
  check runs on every block in `box` (`[x1,y1,z1,x2,y2,z2]` relative to the spot), or `tool` runs there instead. The
  box is cleared afterwards. `models` instead is a list of build_model inputs made in order, as the book makes them in
  one answer (sharing its drafts and design briefs), with the setup's blocks marked as the player's own build so
  from_world copies them; `{x-4}` and the like work in them too, and every result is judged under its number.
- **tool**: `tool` and `input` are one tool call, made as a stand-in player holding `inventory`.
- **answer**: `answer` is a finished answer as the book wrote it and `diagrams` the drawings and models it made; the
  answer audit checks its item ids, recipes and diagrams as it does before a real answer reaches the player.
- **loop**: `question` and `turns`, the API's replies in order (`stop_reason`, `content`, `usage`), as a model would
  send them. The book's own loop runs against them with no model, so the case shows how an answer ends for the player:
  `ANSWER:` what they read, `NOTE:` the line under it, `KEPT:` whether the turn joins the page and `CALLS:` how each
  call went out (tools open or closed, effort, the blocks of the last turn sent). A call the API would refuse for a tool
  call left without its result shows as `REFUSED:` in the note. The loop never lets an empty answer through.
  When the book ends its turn with a card of choices, `CARD:` shows it and `BEFORE IT:` the line above it; `reply` is what
  the player answers, and the loop goes on from there.
- **question**: `question`, `player` (the situation in words) and `rubric` (what a good answer does). The answer eval
  uses these with a model. To set the asking player up for real, `world` is a list of commands run at a spot of its own
  (as `setup`, with `{x}` and the like), `box` what they build (cleared before the next question), `built` the part of
  the box that counts as the player's own build (default: all of it; leave trees and ground out), `stand`
  (`[dx, dy, dz, yaw, pitch]`) where the player stands and looks, `inventory` what they hold, `advancements` the
  advancements they have (ids, or `"create:*"` for all of a mod's) and `crafted` and `placed` (`{item id: count}`) their
  statistics. `assemble` (a box like `built`) turns that part into an assembled Sable ship once it is marked as the
  player's, as a Physics Assembler does, for questions about a vehicle they already built; the ship goes with the case.

## The answer eval

`standin.sh` turns a test server into the asking player, so a model (or a person) can play the book against it with
the book's real prompt and tools, and the answers can be graded against each case's rubric:

```
tools/book-casebook/standin.sh start /path/to/test-server   # writes the prompt to standin/ (persona, reference, tools)
tools/book-casebook/standin.sh as cases/q05-fan-line-works.json standin/q05.txt   # the question, as the book gets it
tools/book-casebook/standin.sh call trace_build in.json out.txt                   # one tool call
tools/book-casebook/standin.sh stop
```

`as ... plain` asks the way the book did before the player snapshot and design briefs, for comparing.

## Fixing the book

Add the case first, then fix the book so it passes. Fix it in a check, the player snapshot or a design brief. Add a
prompt sentence only as a last resort.
