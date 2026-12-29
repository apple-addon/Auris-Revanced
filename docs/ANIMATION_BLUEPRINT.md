# Animation blueprint

2026-12-23. Code audited: branch `Exclusive-V3` at `bddd0914`. Nothing in the app has been changed for this plan.
Try the feel first: [`preview/motion-sandbox.html`](../preview/motion-sandbox.html), every scene with a Current / Proposed switch.

**S** = `app/src/main/java/com/music/bitchord/`, **U** = `sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/`.

How sure each statement is:

| Mark | Meaning |
|---|---|
| R | Read in the code; line numbers checked against `bddd0914` |
| R* | Read during the audit; the line number was not checked a second time |
| G | Found by search; only the lines around the call were read |
| Measured | Timed on a phone, or proven by a test that was run |
| Estimated | Reasoned from the code. **Every cost figure for a proposal is an estimate** until its test build is measured |

## 1. The short version

The base is good. The app already has central springs, a slow-frame guard (`frameSafe`), three motion modes, and pages that retarget well. What spoils the feel is not missing effects. It is five breaks in continuity:

1. **Speed is thrown away when a movement turns round.** Back during the Audiophiles or audio pipeline slide restarts it from speed 0. *Measured* with a unit test on the real Compose runtime: -4.58 before Back, 0.0 after; aiming the same animation elsewhere keeps -4.58. The player loses its speed on Back in the same way, and a song swipe loses it on every release.
2. **A closing player ignores the finger** (`pullBy` returns 0 while closing).
3. **The player's sheets close in one frame.** Their exit animation is written but never runs, and while dragged they trail the finger.
4. **Two quick tab taps make pages jump**, because each tap starts a new animation from nothing.
5. **Press feedback is uneven.** The player's play button sinks under the finger. The same button on the glass mini player, the star, the dots, and the lyrics, output and queue icons do not.

Fixing these costs almost nothing per frame, because the same layers move as today.

**Second round (same day):** the sideways slides, the hard cuts and the bare system windows of settings, sub-pages and pop-ups are listed and redesigned in section 3A.

## 2. Versions

| What | Version | Where |
|---|---|---|
| Compose animation, foundation, runtime, ui (in the APK) | 1.10.5 | `app/build.gradle.kts:445-453` asks for BOM 2024.12.01 and foundation 1.10.0; Compose Multiplatform 1.10.3 lifts it |
| Material 3 | 1.3.1 | `sharedUi/build.gradle.kts:74` (1.7.3 multiplatform) |
| Kotlin, AGP, R8 | 2.3.20, 8.10.1, 8.13.23 | `build.gradle.kts:32-43` |
| activity-compose, navigation-compose | 1.9.3, 2.8.5 | `app/build.gradle.kts:459-460` |
| media3, haze | 1.11.0, 1.3.1 | `app/build.gradle.kts:473-508` |
| minSdk, targetSdk, compileSdk | 29, 36, 37 | `app/build.gradle.kts:98-109` |

`enableOnBackInvokedCallback` is not in the manifest. With targetSdk 36 the live back swipe is on by default from Android 16; on Android 13 to 15 it needs that flag.

## 3. The motion system

One small file, already there: `U ui/motion/AppMotion.kt`. No new library and no second system.

### Springs

| Token | Stiffness | Damping | Ends at | Settles (computed) | For |
|---|---|---|---|---|---|
| `Page` (unchanged) | 223.8 | 1.00 | 1 px, or 0.0005 of the width | 669 ms | pages, Back |
| `Sheet` | 195.0 | **1.00** (was 0.92, no caller) | 0.5 px in, 1 px out | 761 ms | player, sheets, queue |
| `Snappy` (unchanged) | 438.6 | 0.88 | 0.01 | 290 ms | press down, toggles, lit tiles, seek bar |
| `Tab` (new name for a value in use) | 438.6 | 1.00 | 0.001 | 441 ms | tab change, cover leaving, menu exit |
| `Lively` (unchanged) | 341.5 | 0.72 | 0.01 | 373 ms | letting go of a button, play/pause |
| `Menu` (new) | 341.5 | 0.84 | 0.01 | 336 ms | the three menus, which use 330/0.83, 340/0.84 and 380/0.86 today |

"Settles" is when Compose stops the animation. The eye sees it finished at about half that time. `Lively` passes its target by 3.8 %, `Menu` by 0.8 %, `Snappy` by 0.3 %, the others never.

**Fades:** 150 ms (quick) and 240 ms (standard), FastOutSlowIn, as today. **Press sizes:** glyph 0.86, disc 0.90, row 0.975.

### The tokens file

```kotlin
// U ui/motion/AppMotion.kt (additions; everything else stays)
object MotionSpec {
    val Sheet: damping 0.92f -> 1f
    val MenuStiffness = stiffness(0.34f); const val MenuDamping = 0.84f

    fun pageFraction(mode: MotionMode): FiniteAnimationSpec<Float>      // Page on 0..1, frameSafe
    fun sheetPx(mode: MotionMode, endPx: Float = 0.5f): FiniteAnimationSpec<Float> // Sheet, frameSafe
    fun tab(mode: MotionMode): FiniteAnimationSpec<Float>               // frameSafe
    fun <T> menu(mode: MotionMode, threshold: T? = null): FiniteAnimationSpec<T>

    /** A finger's speed made safe to hand to a spring: NaN and infinity become 0, the rest is clamped. */
    fun thrown(velocity: Float, max: Float): Float
}
object PressSize { const val GLYPH = 0.86f; const val DISC = 0.90f; const val ROW = 0.975f }
fun <T> frameSafe(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T>  // internal -> public
```

`thrown` is not called `releaseVelocity`, because `NowPlayingDock` already uses that name for "how fast at the moment of letting go".

### Rules every proposal follows

- **Interrupting.** Call `animateTo` on the running `Animatable` from a remembered scope, or pass the last velocity to `animate()`. Never restart a movement by re-keying a `LaunchedEffect`: that is what sets the speed to 0.
- **Catching.** Finger down on a moving surface cancels the settle and keeps the position. The finger then moves it 1:1.
- **Letting go.** Speed comes from `VelocityTracker` in px/s, through `thrown(v, ViewConfiguration.maximumFlingVelocity)`. A finger still for more than 40 ms counts as speed 0. Surfaces that rest on a screen edge also clamp their position, so no gap can show.
- **Slow frames.** Every page, sheet, tab and player movement goes through `frameSafe`, which allows at most 34 ms of motion in one frame. *Computed:* a 100 ms stall moves the player 41 % in one jump without it, and 8 % with it.
- **Phase.** Position, size and strength are read inside `graphicsLayer {}`, `offset {}` or a draw block, never in composition.
- **At rest, nothing runs.** No loop in the background, under the open player, or when paused.

### Reduced and Off

| | Full | Reduced (battery saver, the light performance tier) | Off (system "remove animations", or the app's setting) |
|---|---|---|---|
| Under the finger | 1:1 | 1:1 | 1:1 |
| Pages, sheets, player | spring | the same spring | jump |
| Press | spring | the same spring (rows 90 ms) | no size change; ripple stays |
| Fades | full time | 60 to 110 ms | none |
| Endless decoration | allowed while visible | none | none |

Compose applies the system's other animation scales (0.5x, 2x) by itself. The app maps 0 to Off (`AppSettings.kt:2276-2298`).

### 60 Hz

There is no 60 Hz phone here, so this part is reasoned. All motion is a function of time: the sandbox's solver gives identical positions at 60 and 120 Hz at the same moments. The fastest moment of a full player slide on a 1080 px phone moves about 150 px per frame at 60 Hz and 75 px at 120 Hz. That is normal for a full-height sheet, and no proposal makes it faster. The budget is 16.7 ms per frame at 60 Hz. What breaks it in this app is building a page (*measured*: 69 to 306 ms worst frames on the S22), not moving one, so nothing here adds building work to a moving frame.

## 3A. Settings, sub-pages and pop-ups: two tiers, no sideways slides

Asked for on 2026-12-23. Try it in the sandbox's first scene, "Settings & Sub-page Transitions". Nothing here is built until you pick an option.

### Every weak transition found

New motion: **Page** = the option you pick, **Pop-up** = a card that grows in place, **Sheet** = rises from the bottom edge, **Swap** = contents change in place with a short fade. All line numbers were read in the code (R) unless marked.

| ID | What | Where | Today | New |
|---|---|---|---|---|
| | **Sideways slides** | | | |
| P-01 | Settings to a category | S SettingsSheet 253-300 | full-width slide; the page under moves a third to the left and fades to 25 % | Page |
| P-02 | Settings to Audiophiles | S MainActivity 6088-6171 | slides over a still page under a 45 % shade; Back restarts from speed 0; no live Back swipe | Page |
| P-03 | Audiophiles to its pages | S AudiophileAudioSettings 334-345, S ui/motion/PagePush 20-31 | same slide as P-01; no live Back swipe | Page |
| P-04 | Audio Pipeline to its settings pages | S AudioPipelineLinks 59-127 | same slide as P-02, in a window of its own | Page |
| P-05 | Equalizer and Sound Character | S PawsEqScreen 180-232, 288-318, 2049-2053 | slides over everything, no slow-frame guard | Page |
| P-06 | Every other page: accounts, sources, support, history, Replay, album, artist, playlist | S MainActivity 4568-4782 | same slide as P-01; only some follow the Back swipe (3658-3685, 3722-3768) | Page |
| P-07 | Songs / Artists / Albums in Local music and Downloads | S LocalMusicScreen 357-366 | slides; every change plays the Back direction; ignores Off | Swap |
| P-08 | Welcome steps | S OnboardingFlow 296 | quarter-width slide | Swap |
| P-09 | Tab change | S MainActivity 9817-9933 | an eighth of the width sideways | stays as in T1-05, see section 13 |
| | **Hard cuts** | | | |
| P-10 | Audio Pipeline opening and closing | U NowPlayingOverlays 108, S AudioPopupCard 58 | one frame, both ways; dims the player 40 % | Pop-up |
| P-11 | Cast | S CastDialog 56, same card | one frame, both ways | Pop-up |
| P-12 | Lyrics sources, translation language, app language, update notice, announcement, Spotify import | S ui/components, one file each | no animation call in any of the six files | Pop-up |
| P-13 | Google and Spotify sign-in pages | S MainActivity 8756-8880, S SpotifyCanvasAuthScreen | one frame, both ways | Page |
| P-14 | Replay stories | S MainActivity 5513, S ReplayStories | one frame, both ways | Page |
| P-15 | The glass pop-ups (10 uses) | S MenuPopups 117-200 | open well (92 % to 100 %), **close in one frame** | add the way out |
| P-16 | Audio Pipeline presets | S AudioPipelineLinks | one frame, both ways | Pop-up |
| P-17 | Equalizer's four tabs | S PawsEqScreen, `when (page)` | one frame | Swap |
| P-18 | Equalizer's preset list | S PawsEqScreen 1841 | one frame; darkens the page 60 % | Pop-up |
| P-19 | Audiophiles search results | S AudiophileAudioSettings 275-300 | page replaced in one frame | Swap |
| P-20 | Library to "Show all" and back | S MainActivity 4568 | one frame | Page |
| P-21 | Source, party server and Discord editors | S MainActivity 8778-8800 | raised by a plain `if`; their insides were not read (G) | Pop-up |
| | **Android windows with no motion of their own** | | | |
| P-22 | Audio Info | S AudiophileAudioSettings 490-545 | the system's window pop-up | Pop-up |
| P-23 | "Read more" notes | S DetailScreen 2883-2941 | the system's window pop-up, page darkened by the system; drawn as a sheet but cannot be pulled | Sheet |
| P-24 | Film, TV list, TV show, TV player, person, music video, video page | T1-11 | seven windows; Back cuts; two of them drop the finger's speed | Page, in its own branch |

**Leave alone:** artist shelf swap (DetailScreen 896), Material's own sheets and alerts, the held menus (T2-06), the player (T1-02), the player's sheets (T1-06).

### Which phone gets which tier

| Tier | When | 
|---|---|
| **Flagship** | motion is Full and the screen can do more than 60 Hz. A 90 Hz phone gets the same movement at 90 frames a second |
| **Budget** | motion is Reduced (light performance tier, battery saver), **or** the screen's fastest rate is 60 Hz |
| None | motion is Off: the page changes at once |

Decided from the fastest rate the screen supports, never the rate right now: *measured* today, the S22 shows 60 Hz while the app rests and 90 Hz when it moves. Battery saver already turns Full into Reduced, so it switches tier by itself. The S22 lands in Budget, the POCO and the S24 in Flagship.

### The three options

One number `p` runs from 0 (closed) to 1 (open). Everything else is worked out from it, so Back can turn a page round at any moment and keep its speed.

| | A. Depth zoom | B. From the tapped row | C. Float and dissolve |
|---|---|---|---|
| **Flagship** spring | 304.6 / 1.00 | 246.7 / 1.00 | 341.5 / 1.00 |
| new page | 92 % to 100 %, fades in while p is 0.10 to 0.40, corners 28 dp to 0 | opens from the row's box to the full screen, corners 12 to 24 to 0 dp, row colour turns into page colour | rises 24 dp, fades in while p is 0.10 to 0.50 |
| page behind | 100 % to 96 %, shade to 45 % | 100 % to 98 %, shade to 45 % | lifts 8 dp, dims by half by p = 0.45 |
| 99 % there after | 392 ms | 434 ms | 375 ms |
| see-through frames, opening and Back | 19 of 144 | 27 of 168 | 22 of 138 |
| **Budget** spring | 584.0 / 1.00 | 584.0 / 1.00 | 584.0 / 1.00 |
| new page, fading in while p is 0.05 to 0.50 | 96 % to 100 % | 94 % to 100 %, centred on the row | rises 16 dp |
| page behind | does not move or dim | does not move or dim | does not move or dim |
| 99 % there after | 284 ms | 284 ms | 284 ms |
| see-through frames at 60 Hz, opening and Back | 11 | 11 | 11 |

Today's slide is 99 % there after 459 ms. All times come from the sandbox at a steady 120 Hz clock.

**How Budget fades cheaply.** A see-through full-screen page normally makes the graphics chip draw it into a spare buffer first. Budget fades with `CompositingStrategy.ModulateAlpha` instead: the strength goes into each drawing step and no buffer is needed. Where a card lies on the page the blend is not exact, which nobody can see in about 5 frames at 60 Hz. *Reasoned, to be checked on the S22:* if anything looks wrong there, the fallback is one spare buffer for those few frames, which is still less than today's slide, where the page behind is see-through for 150 ms going in and up to 300 ms on Back.

**Tried and dropped:** covering the old page with the page colour and then uncovering the new one. It needs no fade at all, but the screen is empty for a moment, like a shutter. You saw it in the sandbox.

**Light theme:** the shade is 20 % instead of 45 %, to be judged on a phone. Album pages use their own page colour behind the fade, as `pageShade` does today.

### Pop-ups, sheets and swaps, the same in all options

| | Flagship | Budget | Out |
|---|---|---|---|
| Pop-up | 92 % to 100 % and fade, the option's spring; in B from the tapped row | the same with the budget spring; it is a small layer, so the fade is cheap | the same way back, from wherever it is |
| Sheet | up from the bottom edge, `sheetPx`, follows the finger (T1-06) | the same | slides down, keeps the finger's speed |
| Swap | old out in 60 ms, new in over 150 ms, no movement | 60 and 90 ms | n/a |

Pop-ups never dim or blur the page, so P-10 and P-18 lose their dimming.

### How it is built

```kotlin
// U ui/motion/PageMotion.kt (new, on top of AppMotion.kt)
enum class PageTier { FLAGSHIP, BUDGET }
fun resolvePageTier(mode: MotionMode, fastestHz: Int): PageTier   // the table above, unit-tested
object PageSpec { fun spring(tier: PageTier, mode: MotionMode): FiniteAnimationSpec<Float> }  // frameSafe; Off = snap
class PageMotion { val p: Animatable<Float, *>; val back: Animatable<Float, *>
    fun open(); fun close(onGone: () -> Unit); fun preview(progress: Float); fun cancelPreview() }
fun Modifier.pageOver(m: PageMotion, tier: PageTier, origin: Rect? = null): Modifier   // graphicsLayer only
fun Modifier.pageUnder(m: PageMotion, tier: PageTier): Modifier                        // graphicsLayer only
```

- **The page behind stays drawn until the new one covers it, and is ready again before Back starts.** The sandbox stuttered until this was so; the app needs the same care.
- **Nothing recomposes while moving.** `p` is read only inside `graphicsLayer {}` and `drawBehind {}`. Option B clips with the layer's own rounded outline; the page is laid out once at full size.
- **At rest nothing runs.** At p = 1 the page behind is not drawn, corners and clip are off, and no frame is asked for.
- **`AnimatedContent` pages** (P-01, P-03, P-06) keep their state handling. The slide pair is replaced by `transition.animateFloat` read in the layer, which keeps its speed when turned round.
- **Building.** A page's first frame still costs 23 to 34 ms (*measured* earlier). The movement starts after it, and `frameSafe` stops a late frame from making a jump. Settings rows keep arriving a few per frame.
- **Back swipe, on every page.** The page shrinks to 90 % with 32 dp corners under the finger, as the settings categories do today. In B on Flagship it folds towards its row instead. Letting go runs the normal way back from there; cancelling returns with the same spring.
- **Row position (B only).** The tapped row's box is written down at the tap, as `LongPressOrigin` does for held rows. Without a row (search, a link) B falls back to A.
- **Off:** pages change in one frame. **Reduced:** always Budget.

**"Locked at 120" is the target, not a promise.** The check is the app's own frame log on the POCO and S24: no late frame after the first, and never more late frames than today's slide. On the S22: worst frame no more than 10 % above today.

**Risks:** the album cover's flight must land on a page that is still growing (P-06, check first); Back order when P-04, P-22 and P-23 leave their own windows; the kept tabs follow the page's sideways position today and need the new value instead.

### Recommendation

**Option A.** It works everywhere, also where no row was tapped. It matches the glass pop-ups, which already open from 92 %, and it is quicker than B. B is the most striking one for lists, but it needs the row's position and has a long way to go from the lowest rows. C is the quietest.

## 4. Tier 1: the most feel for the least cost

Costs: **CPU** is main-thread work per moving frame, **GPU** is extra layers. RAM is under 100 KB for each item unless it says otherwise. Battery is nil at rest for all of them.

### T1-01 Tokens
- **Files:** `U ui/motion/AppMotion.kt:21-128, 188`; tests beside `AppMotionTest`.
- **Now → proposed:** private numbers in about 15 files → the table above. Nothing visible changes in this step.
- **Cost, risk:** none; low.
- **Verify:** tests for each token's stiffness and damping, Off = snap, and `thrown` with NaN, infinity and too-fast values.

### T1-02 Player: keeps its speed and can be caught
- **Files:** `S ui/player/PlayerSheetMotion.kt:31, 145-157, 193-211, 288-302, 328-368`.
- **Now:** spring 195 / 1.00. Turning round by Back or a tap starts from speed 0. A closing player cannot be caught. A slow frame makes it leap.
- **Proposed:** the same spring as `sheetPx`. The last velocity is kept from `animate { value, velocity -> }` and passed to the next slide. `pullBy` during a close calls `reopening()`, cancels the settle and takes over at the same position.
- **Interrupting:** tap, Back and finger can each take over from any other, at any moment.
- **Reduced / Off:** same spring / no slide, as today.
- **Cost:** none, the same panel moves. **Risk:** medium. `handOver()` (379-394) and the pill's `beginPanelTravel()` must not run twice when a close is caught.
- **Verify:** unit test for a caught close (position kept, `closing` false, no hand-over). `AppixTrace` "player opens" and "player closes" no worse than before. On the phone: tap, Back at once, then grab it on the way down.

### T1-03 Mini player: play and next answer the finger
- **Files:** `S ui/components/GlassNavBar.kt:206-239`, `S ui/player/PlayerPanel.kt:525-553`. Pattern to copy: `S ui/components/MiniPlayer.kt:631-668`.
- **Now → proposed:** ripple only → ripple and `pressFeedback(source, PressSize.GLYPH)`: Snappy down, Lively up.
- **Interrupting:** `pressFeedback` already retargets with its speed. **Reduced / Off:** same / ripple only.
- **Cost:** two small layers, only redrawn while pressed. **Risk:** low.
- **Verify:** on the POCO and S24 (glass bar) and the S22 (solid bar, already right). Rapid taps still count each one.

### T1-04 Player's small buttons
- **Files:** `U ui/player/PlayerControls.kt:1166-1221` (queue mode pills), `1271-1301` (star, dots), `1656-1758` (lyrics, output, queue); `U ui/player/PlayerLyrics.kt:1247-1257, 1299-1309` (translate, romanize).
- **Now:** nothing moves under the finger, and the lit tile appears in one frame.
- **Proposed:** `pressFeedback(source, PressSize.DISC)` on the drawing inside the clickable, so the touch area keeps its size. The tile's strength is a `Snappy` value read in the draw block. The offscreen layer stays only while that value is above 0, as the comment at 1700 asks.
- **Interrupting:** retargets. **Reduced / Off:** same / tile switches at once.
- **Cost:** GPU: one 52 dp offscreen layer for about 0.3 s when a tile lights or goes out. **Risk:** low.
- **Verify:** tile and glyph cut-out look the same at rest (screenshot comparison). TalkBack still reads each button once.

### T1-05 Tab change
- **Files:** `S MainActivity.kt:9817-9933` (`KeptTabPages`; the spring is at 9837-9850, drawing at 9887-9925).
- **Now:** spring 438.6 / 1.00 in an `Animatable` made anew for each tab. A second tap jumps.
- **Proposed:** each kept page owns its x and its strength, and a tap only changes their targets, with `MotionSpec.tab(mode)`. Same distances (1/8 in, 1/10 out) and the same 1.35 strength curve.
- **Interrupting:** any number of fast taps. Pages that reach strength 0 stop being drawn.
- **Reduced / Off:** same / instant.
- **Cost:** two full-screen layers while moving, as today; a third only when tapping mid-change. **Risk:** medium, because `kept.settled` and page building depend on `progress`.
- **Verify:** `RootPageMotionTest` extended with a tap in mid-change (no step above 0.3 in one frame). `AppixTrace` "page tab" lines on the S22 no worse.

### T1-06 Player sheets: follow the finger and slide out
- **Files:** `U ui/player/PlayerDrawer.kt:87, 118-280`, `U ui/player/LyricsOffsetSheet.kt:76-135`, `U ui/player/NowPlayingOverlays.kt:188-225`. Users: audio output, lyrics provider, Listen Together members, lyrics share.
- **Now:** in over 260 ms with the shade at full strength from the first frame; the drag runs through a 400 / 1.00 spring, so the sheet trails; a flick is ignored; **closing is a cut**. The shade is read in composition, so the whole sheet recomposes while dragged.
- **Proposed:** one shared `DrawerMotion` state holding a single position in px. `sheetPx` in and out, 1:1 drag, closes on a flick over 400 dp/s or past 25 %, and the shade is drawn from the position. The content leaves only after the slide ends.
- **Interrupting:** can be caught while opening or closing; Back during opening turns it round with its speed.
- **Reduced / Off:** same / appears and disappears at once.
- **Cost:** less CPU than today, since a drag no longer recomposes. **Risk:** medium. The Back handlers clear a flag directly; they must ask the sheet to close and clear the flag when it has left. Order of the handlers must stay (see the comments there).
- **Verify:** unit test for the close decision and for "flag cleared only after the slide". On the phone: scroll the list inside the sheet to the top and keep pulling; Back twice quickly.

### T1-07 Song swipe keeps the flick
- **Files:** `U ui/player/TrackChangeMotion.kt:235-271, 334-345`, `U ui/player/NowPlayingDock.kt:321-358`.
- **Now:** the speed decides whether the song changes, then is dropped. The cover leaves over 180 ms from a stop, or springs back with 400 / 0.75.
- **Proposed:** `commit(direction, velocity)` and `springBack(velocity)`. Leaving uses `Tab` and counts as gone at 0.9 of the width; springing back uses `Snappy`. The song still changes at the same moment as today.
- **Interrupting:** grabbing the cover again works as today. **Reduced / Off:** the fades of today / instant.
- **Cost:** none. **Risk:** low.
- **Verify:** `TrackChangeMotionTest` extended: a flick leaves faster than a slow release, never slower than today. Playback calls unchanged.

### T1-08 Seek bar without the wobble
- **Files:** `U ui/player/ThinSlider.kt:91-98`.
- **Now → proposed:** 7 to 12 dp with 400 / **0.50**, which reaches 12.8 dp and wobbles back → `Snappy`, which stops at 12.0 (*measured in the sandbox*).
- **Reduced / Off:** same / changes size at once; today it ignores Off.
- **Cost, risk:** none; low.
- **Verify:** touch, hold, let go; scrubbing position unchanged.

### T1-09 Audio pages keep their speed on Back
Now part of section 3A (P-02, P-04, P-05): the slide itself goes, and this fix stays whichever option is picked.
- **Files:** `S MainActivity.kt:6088-6106`, `S ui/components/AudioPipelineLinks.kt:59-74`, `S ui/reference/PawsEqScreen.kt:180-214, 2049-2053` (only the slow-frame guard).
- **Now → proposed:** `LaunchedEffect` re-keyed on Back, Page spring without a guard → one remembered `Animatable`, `animateTo` from a remembered scope, `pageFraction(mode)`.
- **Interrupting:** Back, and Back again, at any moment with the speed kept. The second quick Back still goes to the page underneath (`HandBackOn`).
- **Reduced / Off:** same / instant. **Cost:** none. **Risk:** low.
- **Verify:** the unit test already written for this (`/root/appix-tools/trace/ReversalSpeedTest.kt`) joins the app's tests. Equalizer first frame on the S22 stays near 34 ms.

### T1-10 Player follows the Back swipe
- **Files:** `S ui/player/PlayerPanelHost.kt:96-117`.
- **Now → proposed:** Back closes the player when the finger lifts → `handleOnBackStarted / Progressed / Cancelled` lower the panel by up to 10 % of its travel, then `close()` goes on from there; a cancelled swipe returns with `sheetPx`.
- **Works on:** Android 16 without other changes. Older phones behave as today.
- **Reduced / Off:** same / as today. **Cost:** none. **Risk:** medium: must yield to the queue, lyrics and sheets, whose handlers come first.
- **Verify:** swipe and hold, swipe and return, swipe with a sheet open.

### T1-11 Film, TV and video pages without their own window (later, not in the first branch)
This is P-24. Audio Info (P-22) and the "Read more" notes (P-23) no longer wait for it; they are in batch 6.
- **Files:** `S ui/components/AppleMovieSheet.kt:89, 146-187`, `TvListPage.kt:112`, `ApplePersonProfileDialog.kt:67`, `AppleMusicVideoDialog.kt:92`, `AppleTvDialogs.kt:71, 322`, `VideoNowPlaying.kt:116`, `S ui/audiophile/AudiophileAudioSettings.kt:494`.
- **Now → proposed:** a `Dialog` window each, no slide of the app's own, cut on Back → `PageOverApp` with a `Page` or `Sheet` slide.
- **Gain:** the same change took the Equalizer on the S22 from 153 to 34 ms (*measured*). The gain here is an estimate.
- **Risk:** the highest in this plan: Back order, keyboard, video surfaces, full screen. It deserves its own branch.

## 5. Tier 2: polish, after Tier 1 is approved

| ID | Files | Now → proposed | API | Interrupted / Off | Cost, risk | Verify |
|---|---|---|---|---|---|---|
| T2-01 | U NowPlayingScreen 1565-1579, 3478-3519 | queue pull computes the flick, then settles on a 420 ms curve → keeps the flick | `sheetPx`-type spring on 0..1 with velocity | caught by the next pull / jump | none, low | slow pull and flick, both ways |
| T2-02 | U NowPlayingScreen 1626-1630, 1847, 1877-1881 | cover to header over 420 ms → `Sheet` spring | `Animatable`, one value for all three | retargets / jump | none, medium: a panel fade is timed to the 420 | side-by-side recording |
| T2-03 | U PlayerLyrics 1897-1904, 1962, 2110 | every visible line recomposes and gets a new blur each frame for 400 ms at each line change → each line's blur level set once, 4 cached effects | `graphicsLayer { renderEffect = cached[level] }` | n/a / no blur | **saves** CPU and GPU on phones with lyric blur; low | frame log during a song, before and after |
| T2-04 | U PlayerLyrics 1957 | the gap row's height recomposes per frame → read in layout only | `Modifier.layout {}` | retargets / jump | saves CPU, low | instrumental gap in a song |
| T2-05 | U PlayerQueue 871-877, S Arrange 243-256, S LyricsSourcesDialog 315-377 | a dropped row jumps to its slot → settles with `Snappy` | `graphicsLayer` translation | a new grab takes over / jump | none, low | drop between two rows, drop while scrolling |
| T2-06 | S GlassActionMenu 85-113, HeldContextMenu 95-126, MenuPopups 145-148, MainActivity 9384-9460 | three private springs, two menus with no exit, a sort menu with no motion → `Menu` in, `Tab` out | `Animatable`, scale and alpha | closes from where it is / instant | none, low. **No blur, no dimming** | open and close quickly |
| T2-07 | S MiniPlayer 357-371 | sideways swipe changes the song with no movement → title follows the finger | `offset {}`, `Snappy` back | caught / as today | **Left out for now (your decision, 2026-12-23)** | |
| T2-08 | S AppSwitch.kt | Material switch: 100 ms, colour in one frame, cannot be dragged → drawn switch, draggable | `Snappy`, draw phase | caught / instant | less layout work, medium: accessibility role must stay | TalkBack, all 3 themes |
| T2-09 | S SettingsSheet 1315-1384 | each segment fades alone → one pill slides | `Snappy`, draw phase | retargets / instant | fewer recompositions, low | |
| T2-10 | 7 dialogs, listed under the table in section 7 | pressed colour cuts in and out → in at once, out in 150 ms | draw phase | retargets / cut | none, low | |
| T2-11 | U PlayerControls 1231-1259 | star pop snaps to 0.82 → starts from where it is with a push | `Lively`, initial velocity about -5/s | adds up / none | none, low | tap five times fast |
| T2-12 | S DetailScreen 2883-2941 | "Read more" notes appear in a window → moved to section 3A, P-23 | | | | |

## 6. Existing animations to fix or simplify

| ID | Where | Problem → fix | Gain (estimated) |
|---|---|---|---|
| F-01 | U AppleDancingBars 34-46 | four endless loops wherever a playing row is shown, also under the open player and in Reduced → stop when covered, still bars in Reduced and Off | the main thread rests while music plays on a list page: the best battery item that needs no decision. **In the main plan, batch 2** |
| F-02 | S AudioPipelineDialog 254-300 | endless 2.4 s pulse checks only the system's setting → the app's motion mode | stops it on the S22. **In the main plan, batch 2** |
| F-03 | S VideoNowPlaying 150-187 | changes the window's dimming on every drag frame, drops the finger's speed → draw the shade, pass the speed | smoother pull |
| F-04 | U ArrivalMotion 59-73, used in S DetailScreen 3840-3919 | returns a number, so the album header recomposes each frame for 260 ms → return a `State`, read it in the layer | fewer slow frames as an album opens |
| F-05 | S MainActivity 9947, 3680, 3763 | page Back waits a fixed 600 ms; cancel uses a private 600 spring → end of the transition; `Page` | input is free sooner |
| F-06 | U LongPressOrigin 161-206 | each row reads the press in composition; the scale itself is already in the layer → one `Modifier.Node` | small, about 50 places: test alone |
| F-07 | S GlassActionMenu 89, HeldContextMenu 97, AudioPipelineDialog 259 | each reads the system's animation scale again → `rememberMotionMode()` | clean-up |
| F-08 | small default animations (section 7) | ignore the app's Off → pass the mode | correctness |
| F-09 | S MainActivity 656-669 | holds the screen at its highest rate all the time the app is open → let it rest after a few idle seconds | **approved 2026-12-23 and built** (`RateRest.kt`); numbers below |
| F-10 | S ListenTogetherSheets 105-126 | endless glow, read in composition, in every mode → decorative only, read in the layer | small; only while that sheet is open |

### F-09 The numbers (measured 2026-12-24, app code unchanged)

High performance mode switched on and off in the app, nobody touching the screen, nothing playing.

| Phone, page | Mode on | Mode off |
|---|---|---|
| S24, Home with moving covers | **120 Hz, 321 mA**; again after the off test: 120 Hz, 289 mA | **60 Hz, 179 mA** |
| S24, still settings page | 60 Hz, 212 mA | 60 Hz, 219, 210 and 203 mA |
| POCO, still settings page | 120 Hz | 120 Hz |
| S22, Home (mode is off there) | not tested | 60 Hz |

- **What it means:** on a still page Samsung lowers the rate by itself, so our setting costs nothing. On Home the moving covers keep the screen awake and our setting then holds it at 120 Hz. That costs about 110 to 140 mA, roughly 40 % of what the phone draws there. The covers themselves need far less than 60 frames a second.
- **Built:** the request goes 3 seconds after the last touch and comes back with the next one. It stays while a list still runs or another window (an editor, a dialog) has the touches. "High performance mode" stays on in Settings; its line now says "less at rest".
- **The first touch must not lay out the window.** Asking through the window (`preferredRefreshRate`) cost 3 to 11 ms about 45 ms after the finger on the S24. On Android 15 and newer the first touch only sets the view's own request; the window's follows once nothing has moved for 0.7 s.
- **First scroll after a rest (S24 FE, 6 s without a touch, 2026-12-24):** 12.3 % of the frames took 17 ms or more (4 scrolls: 1, 20, 17 and 12 %), against 7.5 % for scrolls while in use (3 scrolls) and 16.7 % in the first version, which had the window laid out again on the first touch. At rest the screen's drawing rate reads 30 Hz; right after the touch 120 Hz. So the first scroll is still a little less even than the next ones.
- **How sure:** 14 readings per case and one off test on Home; the ranges overlap a little (225 to 457 against 145 to 298 mA). The direction is clear, the exact size is not. The POCO was on a USB cable, so its battery readings say little, and its screen stays at 120 Hz with our setting off as well.

### F-11 The glass bar filled the graphics memory (found in the phone logs; approved 2026-12-23, fixed)

*Measured* 2026-12-24 with Android's own list (`dumpsys gfxinfo`), app freshly started:

| Off-screen surfaces held | POCO | S24 | S22 (plain bar) |
|---|---|---|---|
| Home and New opened once | 222 | 240 | 2 |
| Home tapped 5 times, no tab change | 222 | 240 | 2 |
| bar folded and unfolded 4 times | **460** | **461** | 1 |
| 6 tab changes more | **499** | **485** | 3 |
| after 8 s of rest | 461 | 439 | 3 |
| after the Home key and back | 396 | 308 | 1 |

After an evening of use the POCO held **1,462 surfaces and 740 MB of graphics memory**, 90 minutes after the last touch. The S24 held 592 and 118 MB.

- **What is proven:** folding the glass bar leaves about 55 to 60 surfaces behind each time it folds and opens again, and rest does not free them. The plain bar leaves none.
- **Reason, proven by switching the parts off one by one:** the rim and the shadow were drawn with a blur mask (`BlurMaskFilter`). Android keeps the blurred copy for every size it has seen, and the bar has a new size on every frame of a fold. The blur of the page behind the glass was not the cause.
- **Fix** (`S backdrop/internal/SoftEdge.kt`): the rim is a few sharp lines whose strengths add up to the blurred one; the shadow is one small picture, stretched, from a store of at most 64.
- **After it:** POCO 49 at the start, 75 after 16 folds, 51 to 88 after 8 tab changes; S24 45, 63 after 8 folds, 46. Before: about 460 after 4 folds. The bar at rest differs by at most 6 of 255 from the old drawing.
- **Why it matters:** less memory for covers, and Android closes a big app sooner in the background.
- **Check:** `/root/appix-tools/trace/gpu_leak.sh`; the count must stay level after 20 folds.

**Already good, leave alone:** the play/pause shape change, lyric line scrolling, the folding bar's curve (approved), the list edge bounce, the cover's 0.85 when paused (Apple's own value), the system ripple, and Material's own sheets, alerts and the pull-to-refresh circle.

## 7. Inventory

248 animation calls in 83 files (appendix A). The main ones:

| File:line | What | Spec | Verdict | Mark |
|---|---|---|---|---|
| S MainActivity 4568 | page push/back | Page spring | retargets well, but a sideways slide: P-06 | R |
| S MainActivity 9842 | tab swap | 438.6/1 re-made | jumps when interrupted | R |
| S MainActivity 6100/6102 | hub slide | Page Float 0.001 | not frameSafe, loses speed on Back | R |
| S MainActivity 3680/3763 | back cancel | spring 600 | off token | R |
| S MainActivity 9384-9460 | sort menu | none in or out; arrow tween 200 read in composition | abrupt | R |
| S PlayerSheetMotion 342/383 | player | see 3 | reversal loses speed | R |
| S AudioPipelineLinks 68 | pipeline pages | Page Float | as hub | R |
| S PawsEqScreen 189/202 | EQ slide | Page Float | not frameSafe | R |
| S PawsEqScreen 1122-1138 | gains glide | 300 ms, new list per frame | small waste | R |
| S PawsEqScreen 1173, PawsBandTools 581 | card, swatch colour | default spring | fine | G |
| S PawsBandTools 374/411/426/491 | tool bars | default slide/scale + fade | fine, ignores OFF | G |
| S PawsEqControls 143-150 | knob glide | tween 300, snaps while held | good | R |
| S AudiophileAudioSettings 334-345 | its page push | Page, fade 300 ms to 0.25 | weak sideways slide, no Back-swipe preview: P-03 | R |
| S AudioPipelineDialog 281-300 | signal pulse | endless 2400 ms while playing | checks only system scale, so runs in REDUCED (S22); 307 is a lambda, 333 draw phase | R |
| S AudioPipelineDialog 973 | score | tween 650 | fine | G |
| S VideoNowPlaying 150-187 | pull to close | tween 160 / default spring | drops velocity; `setDimAmount` per frame (154-156) | R |
| S AppleMovieSheet 146-187 | pull (TitleBackdrop, also TvListPage) | launch+snapTo per event; tween 180 / spring | drops velocity; 1800 px/s, not dp | R |
| S TvListPage 112, ApplePersonProfileDialog 67, AppleMusicVideoDialog 92, AppleTvDialogs 71/322, AppleMovieSheet 89, AudiophileAudioSettings 494 | full-window Dialogs | window animation only; Back cuts | window cost; no own slide | R |
| S DetailScreen 2883-2941 | read-more notes | Dialog, no slide | abrupt | R |
| S DetailScreen 660-712 | page colours | 300 ms | deliberate, read in composition | R |
| S DetailScreen 896 | shelf swap | fade 220/180 | fine | R |
| S DetailScreen 2644 | cover known | default spring | fine | R |
| S DetailScreen 3784 | picture arrival, 260 ms | Float returned from U ArrivalMotion 59-73 | recomposes the header per frame; used 3840-3919 | R |
| S DetailScreen 4412 | notes expand | animateContentSize default | fine | R |
| S HeldContextMenu 108/124 | held menu | 0.83/330 in, tween 230 out | good, private numbers | R |
| S GlassActionMenu 104-113 | menu | 0.84/340 in | no exit | R |
| S MenuPopups 145-148 | GlassPopup | 0.86/380 in, 0.92 to 1 | no exit | R |
| S AppSwitch.kt | M3 Switch wrapper | thumb tween 100 ms in the layout phase, track colour in one frame, not draggable | stiff | R + library |
| S SettingsSheet 1315-1384 | SegmentedControl | colour tween 160 per segment | its comment says "sliding pill"; it does not slide | R |
| S SettingsSheet 253-300 | category push | Page, 1/3 parallax, fade to 0.25 | weak sideways slide: P-01 | R |
| S FoldingTabBar 116/131 | bar fold | 380/340 (0.2,0,0,1); search 0.86/400 | user-approved, keep; ignores app OFF | R* |
| S FoldingTabGroup 125-260 | tab pill | DampedDragAnimation, pressed 78/56 | keep | R |
| S FloatingBottomBar 210/363/369 | solid bar pill | GlassSpring 0.8/500, tint 200 | offset read in composition | R |
| S floatingtabbar/FloatingTabBar.kt 147-204 | old SharedTransition bar | | no outside caller found: dead code; do not clean up in this branch | G |
| S QueueActionNotice 42 | notice | default fade + slide | fine; REDUCED = none | R |
| S OfflineBanner 34 | banner | default expand + fade | ignores OFF | R |
| S FrostedTopBar 177/354 | divider 220; actions pill size 1/400 | | fine (209 is commented out) | R |
| S BottomFadeScrim 87 | scrim height | tween 220 Dp in composition | small | R |
| S DownloadManagerSheet 90/96/105 | ring, tint, slot | 300/220/260 | fine | R |
| S IosOverscroll 194-220 | edge bounce | no bounce, velocity clamped | good | R |
| S DampedDragAnimation 99-175 | pill puck | settle, velocity | good | R |
| U NowPlayingScreen 1094-1118 | deck slide | tween 420, fade 700 | layout phase | R |
| U NowPlayingScreen 603-735, 1860, 2556 | ink, chrome 180, clip reveal 350 | | fine | R*/G |
| U NowPlayingOverlays 152 | queue search box | 160/200 in, 120/150 out | fine | R |
| U PlayerControls 1231-1259 | favourite pop | snapTo 0.82, spring 520/0.72 | rapid taps restart hard | R |
| U PlayerControls 1886/2016 | marquees | linear, 5 s rest | decorative-gated R* | G |
| U PlayerControls 2356 | shimmer | finite | fine | G |
| U PlayerControls 568/880/1392 | alphas | default spring | ignore OFF | R/G |
| U PlayerState 510 | volume glide | tween 220 | fine | G |
| U AppleMotionBackdrop 314 | backdrop | 1000 ms; a frame each 42 ms, only RESUMED and uncovered | Apple's, keep | R* |
| U MeshGradient 119-146 | mesh | 1400 colours, decorative-gated | fine | R*/G |
| U AppleDancingBars 34-46 | playing bars | 4 endless 270 ms loops | **not decorative-gated**: runs on the S22 and on a page hidden under the player (Common 623/671, PlayerQueue 1102). SearchPlayingBars (Common 807-838) is gated | R |
| U Skeletons 66-101 | shimmer | 1400 ms, gated | fine | R |
| U Common 582/588 | row colours | default spring | title colour read in composition | R |
| U ArtworkFlight 445/458 | cover flight | 420 ms | fine | G |
| U NowPlayingBackdrop 120/251/323, Credits 101 (300), Landscape 149, LandscapePlayer 207/461, AppleClipBackdrop 307 (500), Artwork 796 (350), S CanvasArtworkPlayer 802 (320), MiniArtClip 49 (350) | fades | | fine | G |
| U PlayerLyrics 1243/1295/1358/1444/1745/2064/2197/2376/2399/2426/2476/2671 | lyric details | | fine | R*/G |
| U HomeScreen 514, LibraryScreen 914, SearchScreen 1233, FlowScreen 259 | animateItem | AppMotion tween / default | fine | G |
| U SearchScreen 407, PlayerQueueSearch 409, AppleScreens 655, ArtworkPalette 146-154 | fades, colours | | fine | G |
| S AccountGate 230-270, 433 (22 s), 832 | welcome | | loop behind `animate` flag | G |
| S FlowScreen 191/323/354/382/425/546/634, DiscordScreen 250/322, SupportScreen 476/497, AddonPlans 628/806, ListenTogether 738/769, Sheets 105 (endless 2.6 s, gating unchecked), Replay 194/201/241/291, Onboarding 182/296/425/171/944, QrCode 84, AppleVideoPlayer 558/573/1018, LocalMusicScreen 357, GlassEffect 221/266 | small ones | mostly defaults | fine; several ignore app OFF | G |
| S OnboardingFlow 182-196, 296; OnboardingPages 171, 944 | welcome steps | 520 ms reveal, quarter-width slide + 220/160 fade, 1.04 lift | fine; the per-frame report ends with the reveal | R |
| S FlowScreen 425/546 | press 0.96, mood lift 1.04 | 400/1 | fine, private number | R |
| S ListenTogetherSheets 105-126 | glow round a face | endless 2.6 s and 3.4 s | **not gated**, read in composition (F-10) | R |
| S ListenTogetherScreen 769 | blinking caret | endless | only while a code is typed | G |
| U PlayerDrawer 87, 118-215 | player sheets | 260 ms in, no exit | T1-06 | R |
| U ThinSlider 91-98 | seek bar | 400/0.5 | T1-08 | R |
| U TrackChangeMotion 235-271 | song swipe | 180 ms, 400/0.75 | T1-07 | R |
| Material sheets (9 places), alerts (21), drop-down menus (6) | library motion | Material 3 1.3.1 | fine | G |
| U Common 925-957 | pull to refresh | own circle | fine | R |
| Haptics | 109 calls, 10 kinds | | wide enough; none added | G |

Hard-cut pressed rows (`if (pressed) colour else Transparent`, R): AccountAlerts 623, LyricsSourcesDialog 208, CastDialog 130, TranslationLanguageDialog 284, UpdateAvailableDialog 303, AppLanguageDialog 185, AudioPipelineDialog 1306.

## 8. Performance guardrails

1. Draw or layer phase first; layout only where size really changes; never composition per frame.
2. No endless animation unless it is decorative, visible, uncovered, and the mode is Full.
3. No new blur, shader or `RenderEffect` while something scrolls or is dragged.
4. One full-screen offscreen layer at most beyond today's, and only while moving.
5. Playback, prefetch, crossfade and quality are never touched to make a movement cheaper.
6. **Stop rule:** a batch whose `AppixTrace` worst frame on the S22 is more than 10 % above the build before it is taken out again.

## 9. Considered and dropped

| Idea | Why not |
|---|---|
| `SharedTransitionLayout` for covers | Does not cross windows or embedded views, and the app already has its own cover flight and player morph |
| Replacing the ripple everywhere | Android draws it off the main thread, so it stays smooth while a page is built; Apple's own Android app uses it in 84 layouts |
| Bouncy springs, idle glows, moving New tiles | Against the goal, or already decided by you |
| Blur or dimming behind menus | Product rule |
| `SurfaceView` album header, frozen glass while scrolling, a new folding-bar curve | Tried before; recorded as dead ends in `REFERENCE.md` |
| Lottie, Rive or another animation library | Not needed for anything here |
| A quicker or slower player spring | 195 / 1.00 is already right in feel. Apple's own timing could not be confirmed from the reference app |

## 10. What is in the branch

Branch `feat/motion-preview` from `Exclusive-V3`, built 2026-12-23 after you approved the sandbox.

| Part | State |
|---|---|
| T1-01 to T1-10 | done |
| Pages P-01 to P-06, P-09, P-14, P-20 (A Zoom) | done |
| Pop-ups, sheets, swaps P-07, P-08, P-10 to P-12, P-15, P-16, P-18, P-21 (without the Discord editor), P-22, P-23 | done |
| F-01 dancing bars, F-02 pipeline pulse, F-04 header arrival | done; F-04 went further, see below |
| Player follows a Back swipe (T1-10) | done; the Settings hub, Audiophiles, pipeline and Equalizer pages answer Back but do not follow the finger yet |

**Added while testing on the phones** (opening a playlist and scrolling, your last request):

- **Closing a page froze the screen** for 72 ms on the POCO and 23 ms on the S24. Its moving cover gave its picture surface back before the page knew it was closing, and the screen waited for the video decoder. `LeavingTextureView` in `CanvasArtworkPlayer.kt` notices in time.
- **A moving page is a picture of itself** (`CompositingStrategy.Offscreen`, both tiers, only while it moves). Without it two whole pages were painted again in every frame. The budget tier first had the strength put into each thing drawn instead (`ModulateAlpha`); on the S22, same build, alternating: 11.2 late frames an opening with that, 6.0 with the picture.
- **Budget tier: the page behind is not drawn once the one in front is solid.**
- **Rows come two a frame** while a page opens, one a frame on the budget tier (`firstFramesOf` in `DetailScreen.kt`); before, all but four came in one frame. The rest of the list waits until the page stands still, is scrolled, or 700 ms have passed.
- **Rows beyond the screen are made ready before they are scrolled to** (`pageListState()` in `MainActivity.kt`: three quarters of a screen ahead, half behind). The first frame of a fling on the S22 took 52 ms because several rows were built in it.
- **Moving covers are put away while a page is pulled by a Back swipe** (`PulledPageCovers`): they play behind the window, and the hole they are seen through would show the page behind.
- **A slow frame moves a page on by 12 ms at most** (17 ms on the budget tier). It was 34, and one slow frame took a page from a tenth to more than half visible.
- **The header picture no longer fades in by itself.** The page fades in as one piece; the second fade left a grey block beside finished text. `ArrivalMotion.kt` is gone.

**Measured, old build against this one** (2026-12-23, nothing playing; frames that reached the screen 34 ms or later, per movement):

| Movement | S22 | POCO | S24 FE |
|---|---|---|---|
| Playlist opens | 4.0 -> 6.7, see below | 4.0 -> 4.0 | 0.7 -> 0 |
| Album opens | 2.0 -> 5.0, see below | 4.0 -> 3.0 | 0 -> 0 |
| Back from a playlist | 1.3 -> 2.7 | 2.7 -> 0.7 | 0 -> 0 |
| Back from an album | 1.5 -> 1.0 | 3.0 -> 1.0 | 0 -> 0 |
| Settings opens | 4.0 -> 1.5 | 0 -> 0 | 0.5 -> 0.5 |
| Tab change | 9.0 -> 1.8 | 1.0 -> 0 | 1.8 -> 1.5 |
| Playlist scroll | 6.5 -> 2.8 | 0 -> 0.5 | 0.2 -> 0 |

The counter measures how long each frame waited, not how even the movement is: on the S22 the frames right behind the heavy first one of an opening each wait a little. The gaps on the screen (traced, `gaps.py`) got smaller there: first frame after the tap 86-104 -> 47-50 ms, longest gap after it 26-31 -> 19-21 ms. Each run holds 2 to 4 movements, so single numbers wobble by one or two.

**Left out, and why:**

| What | Why |
|---|---|
| P-13, Google and Spotify sign-in pages | a web page inside a fading layer can go blank; not worth the risk on a sign-in |
| P-17, the Equalizer's four tabs | the page builds itself in parts; a cross-fade would build two heavy pages at once |
| P-19, search results inside Audiophiles; the Discord editor | small, no complaint about them |
| The Settings page behind the Audiophiles hub | gets darker but does not step back |
| P-24 / T1-11, film, TV and video pages | own branch later, as planned |

### Second batch (2026-12-24)

| Your words | What it was | Now |
|---|---|---|
| tab glass is slow | it swelled, crossed, and only then went flat: about 540 ms | it travels and goes flat in one movement: flat in its slot after about 170 to 210 ms, with the page (`DampedDragAnimation.kt`) |
| out of an album, tap a playlist, a song plays | the closing page stayed on top for about half a second, unseen, and took every touch | whatever is leaving lets touches through at once (`letsTouchesThrough` in `PageMotion.kt`): pages, tabs, Settings, Audiophiles, Equalizer, pipeline, pop-ups, menus, sheets below half way |
| second tap of a double tap played a song | the page that had just appeared under the finger took it | taps in the first moments of an opening page are ignored (`ignoresEarlyTaps`) |
| Back sometimes jumped | a Settings swipe began where the last one had ended; a page opened again during its own closing stayed small for 0.6 s | both start from rest (`PageBackGesture.begin`, `reopened`) |

### Top buttons and the bottom bar's glass (2026-12-24)

- **Top buttons level with the title.** `topButtonsDrop()` in `FrostedTopBar.kt`: the row starts lower by the distance between its own middle and the middle of a 34sp title's capitals (20.7sp below the title's line), so it follows the phone's text size. `topBarHeight()` has it too, so pages with a back arrow, the room pages, an opened row's title, Audiophiles and the Equalizer moved with it. Seen level on the S24 FE, POCO and S22 on all five tabs.
- **"Matte bottom bar"** became the "Bottom bar" menu, see the third batch.

- **Speed (build `012d9dc2`):** the S22 is level with the build before. On the POCO, Home scrolling reads anything from 9 to 66 % of frames over 17 ms on the *same* build: new 8.9 %, old (`97a9664c`) 59.2 %, new again 66.3 %, one after the other. Its graphics chip has two speeds (about 15 and 18 ms a frame). Compare builds there only as new-old-new (`aba.sh`), never against another day. Home's 8 to 12 ms of graphics work a frame on the POCO is what is left to make lighter.

### Third batch (2026-12-24, whole-app sweep)

Build `743657c14e4535e8`, 2,237 tests. Checked frame by frame on the S22; the S24 FE was locked, the POCO not connected.

- **Two pages are never seen through each other.** `PageFade` in `PageMotion.kt`: the old page is gone in the first 30 % of the movement, the new one comes between 12 and 55 %. Pages, tabs, Settings, Audiophiles, pipeline and Equalizer use it; each button of the top bar goes and comes with its own page (`TopBarSlot`).
- **Lists do not push each other.** The songs of a short list (up to 100) are there in the first frame; until they are, placeholder rows of the very same height hold their place (`SongRowShape`), and so do the caption and the two lines of notes. Shelves below wait for the rows.
- **One colour a page.** An artist page takes its final colour from its cover at once (`rememberArtistCoverColour`). Replay's mesh waits for the cover's colours instead of showing the app's purple.
- **A header is never blank while its picture changes.** Apple's answer often names another tall picture than the card: the old one stays until the new one has come up over it (`TallPicture`; the artist header waits 160 ms before it lets go of its old one).
- **The bars turn with the page:** 45 ms after the change starts (`BARS_TURN_MS`), was 110 ms, made for the old sliding pages.
- **Skips.** The covers and backgrounds of the songs either side are fetched 0.9 s after the own cover, only with the player open and the screen on (`NeighbourCovers`). A tapped skip dissolves cover over cover. Lyrics and queue: one goes, then the other comes (`rememberPanelFades`).
- **Bottom bar: "Crystal", "Water drop", "Liquid drop", "Classic"** (one menu under Settings > Appearance > Liquid Glass; `AppSettings.bottomBarLook`; worked out with the user on pictures and a live sketch, 2026-12-24). Crystal is the default. Classic, last in the menu, is the bar from before: a flat patch that lifts out over the bar's edges on its way to another tab (`FoldingTabGroup`); it was called "Black matte" for a day.
  - **Bar colour** (`AppSettings.bottomBarTone`: Automatic, Black, Silver) is its own setting and goes with every look, the mini player and the solid bars. Black: the bars take their shade from a black "page" (`rememberBottomBarFill` in `PageShadedBars.kt`). Silver: the same black bar with 8 % white light over it (`barSheen`), the light a held tab once gave the glass; a light bar was refused ("not that much white"). In both, Classic's patch at rest gets the bar's own shade (`BottomBarTone.patch`); Automatic leaves it bare, as it always was.
  - All but Classic: the bar, the mini player, the folded circle, the search field and the closing player wear the *deep glass* the old lens showed: the finished glass, tint included, 1.5 times as colourful and 3 % darker (`barGlass`, `DeepGlass`, `surfaceFilter` in `DrawBackdropModifier.kt`: one layer the size of the bar). It cannot be done before the tint: strong colours would clip and come out dull.
  - No lens out of the bar, not under a finger either. A piece of glass stands inside the bar round the open tab (`MarkedTabGroup.kt`); its shape, bending, reflections and shadow are one AGSL shader over the recorded bar (`effects/TabMarker.kt`), plain shapes below Android 13.
  - Movement (`TabMarkerMotion.kt`, no Compose in it but the frame counter): all three slide, front edge ahead (stiffness 560, back 230). Liquid drop's own way over (a drop that pulled out of the old tab and let go) was taken out on the user's word, 2026-12-24. The light in the drops swings (stiffness 150, damping 0.24) and is at rest about 1.5 s later; in Water drop the crystal's top reflection swings with it. Then no frame is asked for.
  - Icons and names grow 1.2 times and turn red exactly where the glass is; the name turns bold when the glass stands on it. "Reduced": a plain slide. "Off": at once.
  - Seen on the real phones (build `17584d7e89c3fa75`): two faults the drawings could not show. The icons kept their old size, because `covered()` read values no drawing waits for (now it reads the frame counter; test `everythingDrawnByItIsDrawnAgainWhenItMoves`). With "Reduce dynamic blur" the page's text could be read through the bars at 43 %: the thin tint is made for blurred glass; now 94 % solid (`SolidSurfaceOpacity`).
  - Cost: the same for all four looks on the S22 with Liquid Glass on (middle frame 19 to 21 ms, eight tab changes each).
  - The shader can be tested without a phone: skia-python compiles the same text (`RuntimeEffect.MakeForShader`); pass its uniforms with `Data.MakeWithCopy`.
- **Battery.** The network re-check slept two seconds at a time for ever; now it sleeps until the network is lost.
- **Removed as unused:** 2 files, 17 shared pictures, a few resources, about 25 functions and values, unused imports in the app and shared code.
- **Speed:** level with the build before on the S22 (Home scrolling 48 % of frames over 17 ms against 45, opening a playlist 28 % against 25; one build read 66 % once and 48 % the next time, so single readings mean little).

**Keep it:** `git switch Exclusive-V3 && git merge feat/motion-preview`.
**Discard it:** `git switch Exclusive-V3 && git branch -D feat/motion-preview`, then rebuild and install `Exclusive-V3`. App data stays.

### Things that travel (2026-12-29)

The user: "why can't we have smooth transitions of the title ... same for the buttons and cover", "why doesn't the album open with the cover going to the top".

| From | To | What travels | Where |
|---|---|---|---|
| the song in the bar | the player, upright and on its side | cover, title, artist, E badge, Play, Next (and Previous, words, queue where the bar has them) | `ui/player/DockFlight.kt` (paths: `CoverTrip`), `PlayerDock.kt`, `NowPlayingDock.kt` |
| any cover that is tapped | the head of the page it opens, and back to its card | cover; title, credit, text and buttons come with it as one piece | `ui/motion/CoverFlight.kt` |
- **The songs come with the head** (`restDrops` in `CoverFlight.kt`, 2026-12-29): while the cover flies, the rows of the page stand under its words and buttons, as at the end, and not in their last place. For 80 ms they were read through each other.
- **One head row when the screen lies on its side** (`headInOneRow`, `PageTitle.kt`): name, search field and buttons share the row of the buttons. The shade behind the clock covers only what has scrolled up there, never a name at rest (`FadingPane`).

- One thing is on screen once: what is under way has a gap where it came from and where it goes.
- No clock of their own. The player's things stand where the panel stands, a cover where its page stands (`PageZoom`), so a finger or a Back half way turns them round.
- A tapped cover needs no wiring: every cover wears `thumbnailBorder`, which is a `flightCover`; the page finds the one under the finger, or the one the touched words belong to (`coverFor`). A page takes part with `flightHead` (square) or `flightWideHead` (as wide as the page), and `flightName` for what comes along.
- **Android empties a layer that is drawn nowhere for one frame**, and everything in it with a layer of its own (clipped pictures, buttons). A thing given to a flight is therefore drawn by the page until the flight has drawn it once (`FlightNode.aloft`), and by the flight in every frame from then on, also while it is not seen yet.
- What a page is answered while it opens waits until it has all but landed (`heldWhileOpening`): its rows are built in one go, 50 ms on a Tab S9.
- The constants of the player's paths were found by calculation: no button, name or seek bar crosses another at any moment. `CoverTripTest` holds them to it; change them together.
- With "reduce motion" nothing flies.

### Smooth everywhere (2026-12-29, second round)

The user: "make the transitions better and smooth", "the page closing has the going to right side wall effect, I don't want that effect anywhere".

- **Nothing leaves through the side.** A page closed by a Back swipe shrinks and fades in its place, exactly as by the button (`zoomed` in `PageMotion.kt`; `TouchThroughInteractionTest.aPageThatClosesStaysInTheMiddle`). Under the finger it shrinks over the app's own colour; the page behind is not shown beside it. A tab that goes stays where it is and only fades (`TAB_GOES_TO` 0). Search results swiped to the next tab fade where the finger left them.
- **One clock for the whole app** (`ui/motion/CalmClock.kt`, set for every window in `BitChordApplication.moveCalmly`): a picture that came late counts as one on time (17 ms at most), so fades, menus, switches and pills no longer leap over a slow one. At most 160 ms are held back in one movement, so a phone that is always slow is not made slower. Who compares a frame's time with real time adds `CalmClock.behind` (lyrics, `PlayerSheetMotion.calm`).
- **The app is compiled when it is installed.** The profile lies in the APK a second time as `assets/art-profile/baseline.prof`, where Android's own installer looks: `speed-profile` after a plain install (Tab S9, Android 17); before, every install by adb or browser stayed on `verify` until the phone's next idle night. Put in by `appix-fast-install`. Check: `pm art dump app.appix.music | grep status`.
- **A pill that glides** (`ui/components/SlidingPill.kt`): Settings' rows of choices and Replay's periods have one pill that moves, with the words in the other colour exactly under it; `slidingLine` for the tabs of Search.
- **The player's words and queue buttons**: the tile grows out of the middle of the glyph (cross-faded, the glyph was invisible half way).
- **The account picture** flies between the button and the head of Settings where the way is short (`FaceFlight.kt`, 420 dp at most), and is drawn from memory in a page's first frame.
- **Other content in one place** (`SoftSwap.kt`): the old is dimmed to 18 %, the new comes up from there; for lists, where an `AnimatedContent` would build both. Replay uses it for its periods.
- **The title on its way between player and bar** is read whole as long as it fits (`CoverTrip.reach` in `DockFlight.kt`): it is as long as its column lets it be at either end, the column moves along with it, and it stops at the panel's edge or at a button that stands at its height, where it gives way softly. It used to be cut at the column's place at rest, and an upright player's column is only as wide as its words ("I Love You B"). `CoverTripTest.a title that fits into the bar is read whole all the way, up to a button at its height`, with a tablet's measures too.
- **Another theme or accent** (`ui/components/ThemeFade.kt`): the app as it looked a moment ago lies over the new one and fades in 280 ms. The page used to turn from white to black in one picture while the bars took their time. At once with animations off.
- **Where something will stand on an opening page** (`PageRest`) is right from the first picture: a page that cannot be seen yet now has its size too. What flew to it (covers, the account picture) aimed beside it for the first pictures. `TouchThroughInteractionTest.whereSomethingWillStandIsKnownWhileItsPageOpens`.
- Measuring Back with `input keyevent 4` shows a pause of 60 ms that is not the app's: a key does not wake the screen to 120 Hz, a finger does. Use a swipe.

## 11. The sandbox and its checks

| Check | Result |
|---|---|
| Spring solver against independent step-by-step integration, 12 springs x 5 starts, 12,000 samples | largest error 8e-14 in position, 3e-12 in speed |
| End of each spring | never ends before the last visible movement |
| 60 against 120 Hz at the same moments | identical |
| `node --check` | passes |
| Every scene, both versions, all three motion modes, in Chrome with touch input | no error, no network request, no frame running once at rest |
| Turning the player round in mid-slide | Proposed keeps its speed, Current drops it |
| Grabbing a closing player | Proposed catches it, Current does not |
| Short flick on a sheet; distance behind the finger | Proposed closes, 0 px; Current stays, about 32 px |

New scene, "Settings & Sub-page Transitions", tested with a clock stepped by hand at 120 Hz:

| Check | Result |
|---|---|
| Current, A, B, C x flagship, budget, both x Full, Reduced, Off x every button: 216 runs | all come to rest; every page ends exactly full size, unmoved and solid; nothing left after Back |
| Back after 120 ms | A, B and C carry the speed on (5.0 to 2.4 in the next frame); today's Audiophiles slide drops to 0, as in the app |
| Every frame of opening and Back, all options and both tiers | the screen never dips towards empty: at least 83 % of a full picture (Budget: 100 %) |
| Real touch: tap a row, short swipe, long swipe, round Back button | opens; stays; goes back; goes back |
| Paint jobs in the browser during Open, after the stutter you reported was fixed | at most 8 (were up to 372); the pages are painted beforehand, only position, size and transparency change. Each page is one layer: a version with several full-screen layers and two rounded cut-outs per page dropped frames in B |

A browser shows the feel, not the phone's frame times. Drawings of the contents are stand-ins; each scene says what is approximate.

## 12. Not verified

- All costs of the proposals. Only a test build can give them.
- 60 Hz behaviour on a real 60 Hz phone.
- Apple's own player timing and whether Apple's mini player follows a sideways swipe.
- Desktop app, widgets and tablet layouts were not audited.
- The insides of the three editors in P-21.
- Samsung's and Xiaomi's own window animations: the sandbox shows Android's standard one for P-22 and P-23.
- The light theme's shade, and the look of each option over album pages with their own colours.

## 13. Decisions

| Question | Your answer, 2026-12-23 |
|---|---|
| Feel of Tier 1 | as proposed |
| Small round buttons | 0.90 |
| T2-07, sideways title drag on the mini player | left out for now |
| F-01 and F-02 | in the main plan (batch 2) |
| F-09, resting refresh rate | measure first, show the numbers, change nothing yet: **measured, see section 6** |
| Settings and sub-pages | **A, Zoom** (approved in the sandbox, 2026-12-23) |
| Player, play and pause, seek bar, sheets, pages and Back, tab change, song swipe | approved as shown in the sandbox; play and pause must stay smooth, so its shape change is untouched and only the press was added |
| Tab change (P-09) | approved with its small sideways nudge |
| Also wanted | playlist opening and scrolling: see section 10 |
| F-09 and F-11 | approved 2026-12-23, built: see section 6 |

## 14. Sources

| Finding | Source |
|---|---|
| Ripples run on the RenderThread; a custom Indication can jank if the click causes UI work. IndicationNodeFactory pattern | https://developer.android.com/develop/ui/compose/touch-input/user-interactions/handling-interactions |
| Shared elements: no View interop, including Dialog and ModalBottomSheet; scaleToBounds avoids remeasure | https://developer.android.com/develop/ui/compose/animation/shared-elements |
| Shared transition APIs stable in 1.10 (search summary, page not opened) | https://developer.android.com/jetpack/androidx/releases/compose-animation |
| Read changing state in lambda modifiers / draw phase | https://developer.android.com/develop/ui/compose/performance/bestpractices |
| `preferredFrameRate` float since 1.9, category 1.10; ARR needs Android 15 QPR1 (search summary) | https://developer.android.com/reference/kotlin/androidx/compose/ui/preferredFrameRate.modifier , https://developer.android.com/develop/ui/views/animations/adaptive-refresh-rate |
| Compose honours the animator scale; 0 ends on the next frame (search summary) | https://developer.android.com/reference/kotlin/androidx/compose/ui/MotionDurationScale |
| PredictiveBackHandler gives progress 0..1; cancel is a CancellationException (search summary) | https://developer.android.com/develop/ui/compose/system/predictive-back-progress |
| Alpha below 1 on a layer uses an offscreen buffer, doubling fill (search summary) | https://developer.android.com/develop/ui/compose/graphics/draw/modifiers |
| createBlurEffect takes its radius at creation and the class lists no setter, so a new radius means a new object | https://developer.android.com/reference/android/graphics/RenderEffect |

## Appendix A. Every animation call found

Search over `app/src/main/java`, `sharedUi/src/jvmSharedMain` and `sharedUi/src/androidMain` for animation calls. It does not list `.animateFloat(` inside an endless transition; those are in section 7. The two `CrossfadeController` hits are audio, not motion.

```
S/MainActivity.kt (7): 3680 3763 4568 6100 6102 9434 9842
S/playback/CrossfadeController.kt (2): 303 356
S/ui/audiophile/AudiophileAudioSettings.kt (1): 334
S/ui/auth/AccountGate.kt (10): 230 237 244 253 258 265 270 433 447 832
S/ui/components/AppleMovieSheet.kt (2): 179 182
S/ui/components/AppleVideoPlayer.kt (3): 558 573 1018
S/ui/components/Arrange.kt (1): 254
S/ui/components/AudioPipelineDialog.kt (3): 270 290 973
S/ui/components/AudioPipelineLinks.kt (1): 68
S/ui/components/backdrop/catalog/utils/DampedDragAnimation.kt (12): 104 105 106 123 124 125 126 159 161 174 175 176
S/ui/components/backdrop/catalog/utils/InteractiveHighlight.kt (4): 107 123 127 128
S/ui/components/BottomFadeScrim.kt (1): 87
S/ui/components/DownloadManagerSheet.kt (3): 90 96 105
S/ui/components/FloatingBottomBar.kt (3): 210 363 369
S/ui/components/floatingtabbar/FloatingTabBar.kt (4): 223 840 872 943
S/ui/components/foldingtabbar/FoldingTabBar.kt (2): 116 131
S/ui/components/foldingtabbar/FoldingTabGroup.kt (2): 152 219
S/ui/components/FrostedTopBar.kt (3): 177 209 354
S/ui/components/GlassActionMenu.kt (1): 104
S/ui/components/GlassEffect.kt (3): 221 222 266
S/ui/components/GlassNavBar.kt (1): 79
S/ui/components/HeldContextMenu.kt (2): 108 124
S/ui/components/MenuPopups.kt (1): 145
S/ui/components/MiniArtClip.kt (1): 49
S/ui/components/MiniPlayer.kt (2): 410 715
S/ui/components/OfflineBanner.kt (1): 34
S/ui/components/QrCode.kt (1): 84
S/ui/components/QueueActionNotice.kt (1): 42
S/ui/onboarding/OnboardingDesign.kt (1): 425
S/ui/onboarding/OnboardingFlow.kt (2): 182 296
S/ui/onboarding/OnboardingPages.kt (2): 171 944
S/ui/player/CanvasArtworkPlayer.kt (1): 802
S/ui/player/PlayerSheetMotion.kt (2): 342 383
S/ui/reference/PawsBandTools.kt (5): 374 411 426 491 581
S/ui/reference/PawsEqControls.kt (1): 147
S/ui/reference/PawsEqScreen.kt (5): 189 202 658 1173 1296
S/ui/replay/ReplayScreen.kt (1): 291
S/ui/replay/ReplayShareSheet.kt (1): 241
S/ui/replay/ReplayStories.kt (2): 194 201
S/ui/screens/AddonPlansScreen.kt (2): 628 806
S/ui/screens/DetailScreen.kt (6): 671 682 707 896 2644 4412
S/ui/screens/DiscordScreen.kt (2): 250 322
S/ui/screens/FlowScreen.kt (8): 191 259 323 354 382 425 546 634
S/ui/screens/ListenTogetherScreen.kt (2): 738 769
S/ui/screens/ListenTogetherSheets.kt (1): 105
S/ui/screens/LocalMusicScreen.kt (1): 357
S/ui/screens/SettingsSheet.kt (3): 253 1337 1346
S/ui/screens/SupportScreen.kt (2): 476 497
S/ui/utils/IosOverscroll.kt (1): 207
U/ui/components/AppleDancingBars.kt (2): 41 42
U/ui/components/ArrivalMotion.kt (1): 67
U/ui/components/ArtworkFlight.kt (2): 445 458
U/ui/components/Common.kt (3): 582 588 821
U/ui/components/LongPressOrigin.kt (1): 163
U/ui/components/Skeletons.kt (1): 77
U/ui/motion/AppMotion.kt (1): 164
U/ui/player/AppleClipBackdrop.kt (1): 307
U/ui/player/AppleMotionBackdrop.kt (2): 359 399
U/ui/player/ArtworkMeshBackdrop.kt (3): 302 310 646
U/ui/player/LandscapePlayer.kt (2): 207 461
U/ui/player/LyricsOffsetSheet.kt (2): 85 111
U/ui/player/MeshGradient.kt (4): 121 123 136 141
U/ui/player/NowPlayingArtwork.kt (1): 796
U/ui/player/NowPlayingBackdrop.kt (3): 120 251 323
U/ui/player/NowPlayingCredits.kt (1): 101
U/ui/player/NowPlayingLandscape.kt (1): 149
U/ui/player/NowPlayingOverlays.kt (1): 152
U/ui/player/NowPlayingPanels.kt (1): 244
U/ui/player/NowPlayingScreen.kt (21): 620 621 622 623 624 627 628 629 630 735 1094 1103 1112 1570 1596 1626 1667 1847 1860 1877 2556
U/ui/player/PlayerControls.kt (13): 568 880 1179 1183 1245 1284 1392 1423 1886 2016 2356 2357 2359
U/ui/player/PlayerDrawer.kt (2): 127 203
U/ui/player/PlayerLyrics.kt (18): 1243 1295 1358 1444 1594 1745 1897 1905 1940 2049 2064 2197 2376 2399 2426 2476 2480 2671
U/ui/player/PlayerQueue.kt (2): 136 522
U/ui/player/PlayerQueueSearch.kt (1): 409
U/ui/player/PlayerState.kt (1): 510
U/ui/player/QueueEdgeBounce.kt (1): 86
U/ui/player/ThinSlider.kt (4): 91 120 195 243
U/ui/player/TrackChangeMotion.kt (11): 240 242 259 280 321 324 339 340 343 353 354
U/ui/screens/AppleScreens.kt (1): 655
U/ui/screens/HomeScreen.kt (1): 514
U/ui/screens/LibraryScreen.kt (1): 914
U/ui/screens/SearchScreen.kt (2): 407 1233
U/ui/theme/ArtworkPalette.kt (7): 146 147 148 149 150 151 154
```
