# Script format

Tap scripts are plain UTF-8 text. They are authored in the **imported image's
pixel coordinates**, not screen coordinates — TapPaint maps each point onto the
region box at playback time.

## Directives

| Line | Meaning |
| --- | --- |
| `# group: <label>` | Starts a new group. Optional `, color #rrggbb` is kept for reference. |
| `tap <x> <y>` | One press at image pixel `(x, y)`. |
| `brush x1 y1 x2 y2 ...` | A continuous drag through the points. Two points = straight line, three or more = polyline. `-` and `->` between points are ignored. |
| `<x> <y>` / `<x>, <y>` / `<x>,<y>` | Same as `tap`, for pasted spreadsheet rows. |
| `# pause` | Ends the current group; a tool-change stop is inserted here. |
| `# ...` / `// ...` | Comment, ignored. |
| blank line | Ignored. |

`tap` is optional. A group is closed by the next `# group:`, by `# pause`, or by
the end of the file. Taps written before the first group header are collected
into an implicit "Group 1".

## Example

```text
# group: base fill, color #c9a84c
tap 412 880
tap 530 910
tap 512 640

# pause

# group: coast dots
tap 300 700
tap 304 702
tap 308 707

# pause

# group: border, color #2a2a2a
brush 20 20 60 20 100 20
brush 100 20 100 60
```

## Rules and edge cases

- **Coordinates must be positive integers.** Negative or non-numeric lines are
  skipped and listed as warnings in the app (`Line 7: could not read "tap a b"`).
- **Bounds are checked against the image.** With a 2000 × 1000 image, valid
  points are `0 ≤ x ≤ 1999` and `0 ≤ y ≤ 999`. Anything outside is counted as
  "outside the image" and never dispatched.
- **Every point is checked against the box too.** Because the box is locked to
  the image ratio, the mapping is linear on both axes; a point that maps outside
  the box is skipped rather than clamped.
- **Rounding.** Point `(0,0)` maps to the box's top-left corner and
  `(width-1, height-1)` to its bottom-right corner, so a full-canvas script
  covers the box edge to edge.
- **Taps vs strokes.** A `tap` is a stationary 40 ms press. A `brush` is one
  gesture: the path is sampled about every 6 screen pixels and dispatched as a
  single drag, so the brush never lifts mid-line. Duration scales with length
  (about 6 ms per sample, clamped to 60–2000 ms).
- **Strokes that leave the artwork or cross the floating pad are split.** Each
  uninterrupted run is dispatched as its own drag; a run shorter than one
  sample is dropped entirely rather than drawn as a stray dot.
- **No multi-touch.** Two-finger gestures, pinch and long-press are not
  expressible.
- **Group pauses are manual by default.** Playback stops at each boundary until
  you press **Continue** (in the app or the notification). The delay slider
  controls the gap *between taps inside a group*, not the group pause.

## Sharing a script to TapPaint

A script can arrive without touching the file picker: in the source app choose
**Share → TapPaint**. Anything shared as `text/plain` is parsed; if it contains
at least one tap it replaces the loaded script and the app reports the tap and
group counts.

## Limits

There is no cap on file size or tap count, but a very long script holds every
point in memory (about 8 bytes each) and takes `taps × delay` to play. A
15 000-tap script at 60 ms is roughly 15 minutes plus group pauses.
