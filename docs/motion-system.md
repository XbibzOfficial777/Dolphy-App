# Motion system

Status: **2.19** (`versionCode 40`). This document is the contract for every animation in Dolphy; it
exists because "make the animations smoother" is unfalsifiable without one, and because the app had 54
hand-written `tween(...)` calls with 11 different durations before this pass.

## The problem this fixed

- **The shared spring was a snap.** `LiquidMotion.SpringDamping/Stiffness` were `0.80f / 480f`. At 60 Hz
  that settles in roughly a frame and a half: it is described as a spring but behaves as an instant
  change. Every press, corner morph and selection in the app inherited it.
- **Timings sat at the bottom of DESIGN.md's ranges** (button feedback 120 ms against a 100-160 ms range,
  screen transitions 340 ms against 280-420 ms). The bottom of a range is the "fast" end; a state change
  that fast has 3-6 frames and reads as a cut.
- **Exits were slower than they should be relative to entrances** and were built from hand-rolled tweens:
  four durations per navigation direction (`160, 200` out vs `220, 260` in) with no shared easing.
- **Ambient loops were twitchy**: scanning pulses ran 800-1000 ms linear-reverse, a wave phase at 1.2 s, a
  5 s gradient restart. Watched for more than a few seconds these read as flicker, not breathing.
- **Nothing was interruptible by construction**: tweens restart from zero when their target changes,
  which is exactly the visible "stutter" when a user taps twice quickly.

## The system

`LiquidMotion` (in `LiquidDesignTokens.kt`) holds every number. `LiquidAnim.kt` turns those numbers into
specs and transitions. Nothing else in the app is allowed to invent a duration.

| Token | Value | Range in DESIGN.md §7.2 |
|---|---|---|
| `ButtonMillis` | 150 | 100-160 |
| `IconMillis` | 200 | 150-220 |
| `StateMillis` | 220 | 160-240 |
| `CardMillis` | 300 | 220-320 |
| `ScreenMillis` | 380 | 280-420 |
| `SheetMillis` | 420 | 300-450 |
| `ComplexMillis` | 480 | 350-550 |
| `BreathMillis` | 1900 | ambient loops, not in the table |

Springs:

| Purpose | Damping | Stiffness | Used by |
|---|---|---|---|
| `press` | 0.66 | 520 | touch feedback: button scale, corner morph, slider thumb |
| `Spring` (state) | 0.72 | 300 | selection, colour, toggle, toast, dialog |
| `surface` | 0.86 | 220 | sheets, panels, size changes |

Bouncy is forbidden by DESIGN.md §7.1, so damping never drops below 0.6; anything above 0.8 is a snap.

## Rules

1. **Interactive feedback is a spring, never a fixed duration.** Springs are interruptible: a second tap
   retargets instead of restarting, which is the difference between "fluid" and "stuttery".
2. **Entrances decelerate, exits accelerate, and exits are shorter.** `LiquidAnim.sectionEnter/Exit`,
   `pageEnter/Exit`, `sheetEnter/Exit`, `dialogEnter/Exit` encode this once.
3. **Linear is only for continuous rotation and progress.** An eased spinner pulses; a linear one reads as
   steady. Everything else uses a cubic-bezier (`EnterEasing`, `ExitEasing`, `MoveEasing`).
4. **Reduced motion collapses, it does not branch.** Every helper takes `motionEnabled` and returns a
   zero-duration spec, so the same code path runs and stays testable.
5. **Ambient motion is slow.** Breathing loops run at 1.9 s; that is also 60% fewer state writes per
   second than the old 800-1000 ms loops, which matters on mid-range hardware.

## What is covered

Navigation transitions (section + page push/pop), bottom bar show/hide, bottom bar tab expansion, all
shared components in `DesignSystem.kt` (settings rows, accent buttons, corner morph, nav squares), the
glass navigation's own springs, toasts, plugin manager cards, network diagnostic dialogs and
feedback switchers, the splash title, the slider thumb, and the ambient loops on the NFC, BLE, audio
scanner and network tool screens.

## What is *not* claimed

- CI runs unit tests on `LiquidMotion`/`LiquidAnim` (ranges, monotonicity, spring softness, reduced-motion
  collapse) but **cannot see** whether a transition looks smooth. Frame pacing on real hardware is still
  unverified.
- Per-screen `tween` calls inside plugin-provided or rarely used screens may still exist where they express
  a deliberate one-off; they are not a bug but they are not part of the shared language either.
