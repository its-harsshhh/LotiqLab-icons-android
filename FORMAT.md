# `.lqi`: the LotiqLab icon file (format `lqi/1`)

One JSON file per icon, read by LotiqLab's iOS and Android packages. It holds
both motions (Light and Strong) and, for icons with two states, the way back.
Style, weight and color are picked when the icon plays, so one file covers
every look.

`npx lotiqlab add bell` downloads `https://lotiqlab.com/animated-icons/lqi/bell.lqi`.

The reference player is `src/engine/icons/lqi.ts` (`evalLqi`). The Swift and
Kotlin players port it and are tested against `golden.json`.

## Document

```jsonc
{
  "format": "lqi/1",
  "id": "check", "label": "Check",
  "size": 32,          // square artboard
  "fps": 60,
  "states": ["pending", "complete"],   // only for icons with two states
  "motions": {
    "light":  { "play": Anim, "back": Anim },   // back: two-state icons only
    "strong": { "play": Anim, "back": Anim }
  }
}
```

**Anim**

| Field | Meaning |
|---|---|
| `frames` | Length of the timeline. |
| `end` | An action plays frames 0 → `end`, then shows `rest`. |
| `rest` | The frame shown at rest. |
| `loop` | `true`: play 0 → `frames` again and again (loaders). |
| `layers` | Top first. Draw them **last to first**. |
| `pool` | Tracks used by more than one layer. `{ "r": i }` anywhere a track goes means `pool[i]`. |

**Layer**

| Field | Meaning |
|---|---|
| `parent` | Index in `layers`. A parent passes its transform, **not** its opacity. |
| `ip`, `op` | Drawn while `ip <= frame < op`. |
| `a` | Anchor, static `[x, y]`. |
| `p` or `px` + `py` | Position (track), or its two axes as separate tracks. |
| `r` | Rotation in degrees, clockwise (track). |
| `s` | Scale in percent, static `[sx, sy]`. |
| `o` | Opacity 0–100 (track). Multiplies every paint of the layer. |
| `paths` | `[{ "d": track, "c": closed }]`. A path value is 6 numbers per vertex: `x, y, inX, inY, outX, outY`. The tangents are relative to the vertex. |
| `paints` | In **draw order**. `{ "k": "s" \| "f", "style"?, "o"?, "w"? }`, explained below. |
| `trim` | `{ "s", "e", "o" }`: start and end in percent, offset in degrees. Every path of the layer is trimmed the same way. |
| `masks` | `[{ "d", "c", "o"? }]`. Each mask is **subtracted** from the layer, in the layer's space. |
| `matte` | Index of the layer whose alpha cuts this one out (inverted alpha matte). |
| `src` | This layer is only drawn as another layer's matte. Skip it in the main pass. |

Transform: `M = translate(p) · rotate(r) · scale(s) · translate(−a)`. With a
parent: `M = M(parent) · M`, repeated up the chain.

**Track**

- A static value: `[number, …]`.
- Keys: `{ "k": [{ "t": frame, "v": [number, …], "e": ease }] }`.
  - The `e` on a key is the ease of the segment that starts there: a cubic `[x1, y1, x2, y2]`, `"h"` (hold), or one cubic per dimension.
  - Before the first key, use the first value; after the last key, the last value.
  - Inside a segment: `x = (frame − t0) / (t1 − t0)`. Solve the cubic's x for `x`, and its y at that parameter is the progress. Then `v = v0 + (v1 − v0) · progress`, the same as CSS `cubic-bezier`.
- A reference: `{ "r": index }` into the anim's `pool`.

## Paints and the look

Each paint is drawn in the icon's color, which the app chooses. Fills use
the non-zero rule. Strokes have round caps and round joins.

- `w` (strokes only) is the width: a number, or `"weight"` for the look's weight.
- `style` sets the paint's opacity from the look:

| Look | `outline.light` | `outline.regular` | `outline.bold` | `solid` | `tint` | `"weight"` width |
|---|---|---|---|---|---|---|
| Outline, weight 1.5 / 2 / 2.5 | that weight's style: 1, the others: 0 | | | 0 | 0 | 2 |
| Outline, any other weight 1–3 | 0 | 1 | 0 | 0 | 0 | the weight |
| Solid | 0 | 0 | 0 | 1 | 0 | 2 |
| Duotone | same as outline | | | 0 | 0.18 | same as outline |

- With no `style`, the opacity is `o` / 100, or 1 when `o` is absent.
- Skip paints whose final opacity is 0.

## Drawing a frame

1. For each layer, last to first, skip it if it is a `src` or outside `ip..op`.
2. Clip to everything outside its masks: one clip per mask, so that together they remove the union of the masks. A single even-odd clip would let a mask nested inside another (a letter's hole) cancel it out.
3. Fill or stroke its paths (trimmed) with each paint.
4. If the layer has a `matte`, draw the layer on its own, draw the matte
   layer's shapes on top with *destination-out*, then composite the result.

**Trim.**
1. Swap `s` and `e` if `s > e`.
2. The visible part runs from `s + o/360` to `e + o/360`, as fractions of
   each path's length.
3. Take the start modulo 1. If the part runs past 1, it wraps to the start of
   the path (draw two pieces).
4. A length of 0 draws nothing. A length of 1 draws the whole path.

Clamp the frame to `[0, frames − 0.001]`: the last frame of a loop is its
first again.

## Checking a player

`golden.json` holds:
- `icons`: ten `.lqi` documents that cover holds, two states, a loop, masks, mattes, trims and parents;
- `samples`: the expected draw list, `evalLqi(anim, frame, look)`, at several frames and looks.

Every number must match to within 1e-3.
