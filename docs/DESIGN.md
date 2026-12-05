# Design and playback model

## The coordinate problem

A tap script can be written once and replayed on any phone, at any zoom, in any
painting app — as long as the points are expressed in the artwork, not the
screen. So TapPaint stores every point in **image pixels** and needs two things
to replay it:

1. the image's `width × height`, read from the file at import time;
2. the **region box**: a screen rectangle the user drags over the image where it
   is currently displayed.

The conversion is linear:

```
fx = x / (imageWidth - 1)
fy = y / (imageHeight - 1)
screenX = box.left + round(fx × box.width())
screenY = box.top  + round(fy × box.height())
```

The first image pixel maps to the box's top-left corner and the last image
pixel maps to its bottom-right corner, so a full-canvas script covers the box
edge to edge.

### Why the box is aspect-locked

If the box were free-form, a 2000 × 1000 image drawn into a 1000 × 900 box would
stretch a 12 px brush stroke into a 12 × 22 px smear, and every coastline point
would land in the wrong place on the stretched axis. So the picker locks the box
to `imageWidth / imageHeight`:

- the drag's longer axis decides the size, the other axis is derived;
- when the box would leave the screen it is **slid** back inside rather than
  clipped, because clipping one axis would break the ratio;
- rounding drift up to 5 % is tolerated by `RegionMath.matchesRatio`; beyond that
  the main screen warns "ratio drifted, redraw the box".

## Where a tap can be dropped

A point is skipped (counted, never dispatched) when:

| Condition | Reported as |
| --- | --- |
| `x` or `y` outside `0 .. width-1` / `0 .. height-1` | "outside the image" |
| mapped point outside the box | "skipped" in the progress line |
| the system refuses or cancels the gesture (dialog, secure window) | logged, playback continues |

TapPaint never clamps a point into the box: a tap you did not ask for is worse
than a tap that did not happen.

## Playback state machine

`PlaybackEngine` is pure Java with no Android imports, so the ordering rules are
unit tested on the JVM:

```
IDLE ──start()──► RUNNING ──tick() TAP × N──► GROUP_BOUNDARY
                    │  ▲                          │
             pause()│  │resume()        continueAfterGroup()
                    ▼  │                          ▼
                  PAUSED                     RUNNING (next group)
                                                 │ last group done
                                                 ▼
                                             FINISHED
```

- The service calls `tick(now)` on a `Handler`; the engine decides whether it is
  time for a tap, a group pause, or nothing yet.
- `millisUntilNextTick(now)` keeps the handler in step with the delay slider.
- Group boundaries never auto-advance: switching brush, colour or tool happens
  in *another* app, so the painter must press **Continue**.
- **Stop** returns to `IDLE` and resets counters. **Pause** freezes the position
  so **Resume** continues from the same tap.

## Dispatch

One `GestureDescription` per tap: a `Path` with a single `moveTo` and a 40 ms
stroke. A stationary 40 ms press is short enough to register as a tap in drawing
apps and long enough to be reliable. There is never a second point on the path,
so a tap can never become a swipe.

## Persistence

`AppState` keeps the image dimensions, image name, region box (`left,top,right,bottom`),
delay and script text in `SharedPreferences`; the artwork bytes are copied into
`filesDir/artwork.img` for the preview. The accessibility service reads the same
state, so a script can be started without the setup screen being in front.

Importing a new image clears the old box, because the box was locked to the old
aspect ratio.

## Deliberate omissions

- No screen reading, no accessibility event inspection, no OCR.
- No long presses, multi-touch or pinch. Brush strokes are the one dragging
  gesture: one `GestureDescription` per uninterrupted run of the path.
- No network permission.
- No image generation — TapPaint presses existing buttons in an app you already
  draw in; it does not paint by itself.
