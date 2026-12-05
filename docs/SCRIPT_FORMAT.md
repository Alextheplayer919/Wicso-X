# Script format

Tap scripts are plain UTF-8 text. They are authored in the **imported image's
pixel coordinates**, not screen coordinates — TapPaint maps each point onto the
region box at playback time.

## Directives

| Line | Meaning |
| --- | --- |
| `# group: <label>` | Starts a new group. Options in the header: `color #rrggbb` (reference only) and `speed N` (ms per 6 px of stroke, 45–160, default 45; anything faster is raised to the floor). |
| `tap <x> <y>` | One press at image pixel `(x, y)`. |
| `brush x1 y1 x2 y2 ...` | A continuous drag through the points. Two points = straight line, three or more = polyline. Any direction — diagonals, L-bends, zig-zags. |
| `curve x1 y1 x2 y2 ...` | Same points, smoothed into a Catmull-Rom curve that passes through every point. |
| `shape x1 y1 x2 y2 ...` | A closed polyline: the path returns to its first point. |
| `blob x1 y1 x2 y2 ...` | Curved **and** closed — the natural choice for coastlines and islands. |
| `<x> <y>` / `<x>, <y>` / `<x>,<y>` | Same as `tap`, for pasted spreadsheet rows. |
| `# pause` | Ends the current group; a tool-change stop is inserted here. |
| `# ...` / `// ...` | Comment, ignored. |
| blank line | Ignored. |

`tap` is optional. A group is closed by the next `# group:`, by `# pause`, or by
the end of the file. Taps written before the first group header are collected
into an implicit "Group 1".

## Relative points

Points are absolute image pixels, but a `+x +y` / `-x -y` pair is an **offset from
the previous point**. That makes repeated patterns (island chains, hatching,
borders) short and easy to shift around:

```text
blob 500 500 +60 0 +60 +60 -60 +60 -60 -60
```

The first point is absolute; the rest walk from it. A resulting negative
coordinate is rejected, because it cannot be on the image.

## Example

```text
# group: base fill, color #c9a84c
tap 412 880
tap 530 910

# pause

# group: coastline, color #2a2a2a, speed 18
blob 300 700 420 660 520 700 500 800 380 840 290 790

# pause

# group: rivers, color #6fa8c9, speed 12
curve 380 760 420 700 470 660 520 640
brush 520 640 560 620 600 610

# pause

# group: borders
shape 20 20 1040 20 1040 1040 20 1040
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
- **Taps vs strokes.** A `tap` is a stationary 40 ms press. A stroke is one
  gesture: the path is sampled about every 6 screen pixels and dispatched as a
  single drag, so the brush never lifts mid-line. Its duration is
  `samples × speed` (the group's `speed`, clamped 1.2–30 s), i.e. roughly
  130 px per second at the default — slow enough for a painting app to follow
  the whole line instead of dropping it after a few pixels.
- **Playback waits for each gesture to finish** before starting the next one,
  plus the delay slider (and 250 ms more after a stroke). Nothing can cancel a
  stroke half-way.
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
