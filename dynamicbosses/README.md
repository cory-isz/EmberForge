# DynamicBosses

Three roaming world bosses for any SMP: the Runestone Warden (golem), the Hornbreaker (minotaur) and the Frostmaw (yeti).
One jar for Paper 1.21.11 – 26.3.

## Model credits

All three models are by **yair**, licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

| File | Original |
|---|---|
| `db_golem.bbmodel` | [Runestone Warden Golem](https://blockbenchworkshop.com/model/yair/runestone-warden-golem) |
| `db_minotaur.bbmodel` | [Hornbreaker Minotaur](https://blockbenchworkshop.com/model/yair/hornbreaker-minotaur) |
| `db_yeti.bbmodel` | [Frostmaw Yeti Alpha](https://blockbenchworkshop.com/model/yair/frostmaw-yeti-alpha) |

**Changes:** the files were renamed. Nothing inside them was modified.

## Animations and hit frames

Read from the files. Sizes are the resting pose, in blocks (16 px = 1 block). The hit frame is when the fist or axe
lands (or sweeps across the front), found by replaying the bones. The attack damage is timed to it.

| Model | Width × height | Cubes | `idle` | `walk` | `attack_1` | `attack_2` | `special` | `death` |
|---|---|---|---|---|---|---|---|---|
| Golem | 3.0 × 3.7 | 297 | 4.0 s | 2.4 s | 2.4 s | 2.0 s | 3.6 s | 3.2 s |
| Minotaur | 2.5 × 4.3 | 238 | 3.2 s | 1.6 s | 1.9 s | 1.9 s | 3.4 s | 3.4 s |
| Yeti | 2.8 × 4.1 | 258 | 3.6 s | 2.0 s | 2.2 s | 1.9 s | 4.0 s | 3.6 s |

| Boss | `attack_1` hits at | `attack_2` hits at | `special` |
|---|---|---|---|
| Golem | 1.25 s, both fists reach the ground (Slam) | 0.95 s, right fist crosses the front (Backhand) | arms up from 0.9 to 3.1 s while the rune rings pulse; rings leave at 1.2, 1.9 and 2.6 s |
| Minotaur | 1.00 s, axe reaches the ground (Chop) | 0.95 s, axe crosses the front (Sweep) | two stomps, head down by 1.2 s, charge from 1.5 s |
| Yeti | 1.15 s, both hands reach the ground (Pound) | 0.95 s, right claw crosses the front (Swipe) | chest beating, arms thrown up at 2.5 s, when the spikes erupt (warning at 1.5 s) |
