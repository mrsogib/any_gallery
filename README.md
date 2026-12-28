# Any Gallery

A gallery app for Android written **100% in Kotlin** (no Java files). It shows photos and videos, has a
Snapseed-style photo editor, a video trimmer, favourites, folders and its own Trash.
Works on **Android 6 (API 23) up to Android 16 and above**.
(API = Application Programming Interface level, the number Android uses for each version.)

---

## 1. OWNER'S RULES - KEEP THESE STRICTLY

These are the owner's instructions. **Do not change or remove a rule without the owner's approval.**
If the owner gives a new instruction, add it to this list and to the contribution log (section 2).

1. **Name:** "Any Gallery".
2. **Language and versions:** 100% Kotlin. Must work on Android 6 to 16 and above.
3. **Show all known kinds of graphic files** (photos, GIF, WebP, HEIC and so on, plus video).
4. **Editor:** usability at the level of Snapseed, with all the other Snapseed tools. No trained-model (machine learning) editing is needed.
5. **Free crop:**
   - The **4 corners** can be placed anywhere. The output image becomes a rectangle of suitable size.
   - The **4 sides** can be grabbed and dragged.
   - If the free crop gives a weird (stretched) rectangle, a **height reducing** control fixes the aspect ratio, with a similar **width control**.
   - Crop also has **preset ratios** (Original, 1:1, 4:3, 3:2, 16:9, 5:4 + portrait swap) and a **Custom** ratio the user types (W : H, decimals allowed), not only free crop.
6. **Video trimmer:** the user selects a part and either **keeps** it or **discards** it. Nothing more. Cuts must be **exact** (millisecond), not snapped to keyframes.
7. **Delete = Trash:**
   - Deleting moves the item to Trash **without asking by default**, for files **up to 3 GB**.
   - There is an **option to ask first**.
   - **Never delete for good at once.** The only exception the owner approved: files **over 3 GB** cannot go to Trash, so they are deleted permanently (always after a confirmation).
   - Inside the Trash screen the owner can delete items for good: tap an item (Restore / Delete forever) or select several and use the delete icon. Always asks first. There is still **no "empty trash" button**.
8. **Trash auto-delete:** only items **older than 45 days**, each by its own age. Never "everything every 45 days".
9. **Inspiration:** Goodwy's Right Gallery, **but** do not hand many options to the user. Ask the owner what to hand over and what to keep as a default.
10. **User options:** the owner wants behaviours to be **switchable options, not fixed**. All options live on one **Settings** screen (`SettingsActivity.kt`, keys `o_...` in `Prefs.kt`, "Reset all options" button): theme (dark / AMOLED / light) + accent colour, grid columns / spacing / corners, pinch columns, drag-select, filter chips, fast scroll, pinned folders, viewer swipe gestures, video gestures (skip seconds, hold speed, pinch zoom), editor layout (panel height, "More" chip, one slider at a time, hide rows while dragging), trash order, ask before Trash, start tab. New features should get an option the same way. Sort has a scope choice (this folder only / whole app).
11. **Layout rules from the owner:** Trash is hidden in the top dropdown menu (not on the main screen). Icons, not text, for actions on the photo and video views. The **Delete button is at the TOP** of the screen (so it is not hit by accident). Video player: swipe gestures for brightness and volume, selectable playback speed.
12. **Normal gallery features** are wanted: select, copy, move, delete, create folders, favourites, rename, details, share, search, slideshow, and so on.
13. **All files access** is fine on the owner's phone (used for silent Trash, copy, move, rename).
14. **Naming:** underscores in our own names (`any_gallery`, `any_goal`), not hyphens. Names that Android, Gradle or GitHub fix with a hyphen stay as they are.
15. **Repository zip:** the app code is at the top level of the zip (no extra folder around it).
16. **README + comments:** this README keeps the owner's rules strictly. Code blocks carry comments explaining **why** and **what** they do.
17. **Other apps:** the app must stay selectable as the gallery by the phone: camera gallery button, "open with" for photos/videos, and the wallpaper menu. Keep the intent filters in `AndroidManifest.xml` (`OpenActivity`, `WallpaperPickActivity`, `APP_GALLERY` on `MainActivity`).
18. **Future developers:** add your contribution to the log in section 2, keep this section, and update it when more things come up. The owner will keep giving recommendations.
19. **PROTECTED - Android versions:** the app works from API (Application Programming Interface level) 23 (Android 6.0) to the newest. Do **not** raise `minSdk`. Guard every newer function or constant with `if (Build.VERSION.SDK_INT >= n)`, never with a suppress annotation. The lint report (artifact `any_gallery-lint-report`) lists unguarded ones. The check never stops the APK build.
20. **Zip name and contents:** always `any_gallery.zip`, always the **full project** (never only the changed files). No `v2`, `full`, `fix` or similar in the name. The owner deletes the old zip before downloading the new one.
21. **Push method:** the owner pushes from Termux with the command in "How to push" below. It empties the repo folder first, so a partial zip would delete project files.

### How to push (Termux)

```bash
cd ~/any_gallery && unzip -l ~/storage/downloads/any_gallery.zip | grep -q settings.gradle.kts && git fetch origin && git reset --hard @{u} && find . -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} + && unzip -oq ~/storage/downloads/any_gallery.zip -d ~/any_gallery && ls && git add -A && git status --short | head -30 && { git diff --cached --quiet && echo "Already up to date" || git commit -m "Any Gallery: update"; } && git push
```

- `git reset --hard` discards uncommitted changes in `~/any_gallery`.
- The `unzip -l ... grep` check stops the command before anything is deleted if the zip is missing or is not the full project.

---

## 2. FOR FUTURE DEVELOPERS - READ, THEN ADD YOUR CONTRIBUTION

Please do all of these:

- Keep section 1 true. If the owner adds or changes a rule, update section 1 in the same commit.
- Comment new code with **why** and **what** (same style as the existing files).
- Spell out abbreviations the first time (for example EXIF = Exchangeable Image File Format).
- Add one row to the contribution log for every change.
- New decisions, limits or questions for the owner go in sections 5 and 6.

### Contribution log

| Date | Who | What changed | Why |
|------|-----|--------------|-----|
| 2026-12-19 | First version (Claude chat) | Gallery grid + albums, viewer, editor (4-corner crop, rotate, tune, filters), video trimmer, Trash (45 days per item) | Owner's first request |
| 2026-12-19 | Second version (Claude chat) | 29 editor tools (all Snapseed tools except Head Pose), Intensity sliders, ratio crop, Doodle, Undo/Redo on disk, Save / Replace / PNG; exact video cut (Media3); permanent delete over 3 GB; home redesign (icons, bottom tabs, date headers, sort, favourites, search, default tab, copy/move/new folder/rename/details, slideshow, set as); gesture video player with speed; Trash multi-restore | Owner's second and third requests |
| 2026-12-20 | Claude chat | Names use underscores: zip `any_gallery.zip`, Gradle project `any_gallery`, APK artifact `any_gallery_debug_apk` | Owner's naming rule (underscore, not hyphen). Hyphens that Android/Gradle/GitHub require stay (for example `mipmap-hdpi`, `app-debug.apk`, `runs-on`) |
| 2026-12-20 | Claude chat | Editor tools grouped into 5 sections (Adjust, Crop, Filters, Doodle, Effects) with two strips (sections, then tools of the open section); Crop gets a Custom W : H ratio input; sort scope option (this folder only / whole app, "Use app sort" to drop a folder's own sort); keyboard inset added to `applyInsets` and `adjustResize` for the editor | Owner's request: blunt edit panel, custom crop ratio, sort for current folder vs whole app |
| 2026-12-20 | Claude chat | Default sort: files in every folder new to old; the list of folders (Albums tab) has its own sort, default by name A-Z, set from the Sort dialog while on Albums | Owner's rule: files new to old, folders by name |
| 2026-12-28 | Claude chat | Trash: tap list is now Restore / Delete forever (was easy to mis-tap); selecting items now also has a Delete forever icon (multi), with a confirm | Owner: trash items were not deletable |
| 2026-12-28 | Claude chat | Works with other apps: stock camera's gallery button (APP_GALLERY), opening photos/videos from other apps (`OpenActivity`: VIEW + camera REVIEW), and Any Gallery in the phone's wallpaper menu (`WallpaperPickActivity`, SET_WALLPAPER permission) | Owner: stock camera and wallpaper menu did not find the app |
| 2026-12-28 | Claude chat | **Options batch:** Settings screen; theme dark / AMOLED / light + accent; pinch columns; drag-select; filter chips (All, Photos, Videos, Screenshots, Favourites); fast scroll with date bubble; pinned folders (long-press a folder); viewer swipe up = details, swipe down = close; trash order + red days-left badge; Auto enhance tool; editor options (panel height, More chip, one slider at a time, hide rows while dragging); video: hold to fast-forward, pinch zoom, skip seconds | Owner: "put everything you suggest, with options to play around" |
| 2026-12-28 | Claude chat | Crop box now starts at the picture's very edges (free and ratio); grid spacing: photos 4 dp gap, folders 12 dp gap with rounder corners, rounded badge | Owner: box was inset, no breathing room in the grid |
| 2026-12-28 | Claude chat | Android version check: lint block in `app/build.gradle.kts`, two workflow steps, rule 19, comment at `minSdk`; API guards in `WallpaperPickActivity.kt` (would crash on Android 6) and `MediaRepository.kt` (precaution) | Owner: same check as Any Board |
| 2026-12-28 | Claude chat | Build fix (FastScroller); safe "Replace original"; Trash list protected on errors; no crash on failed media read or leaving the editor early; video resumes; one shared copy/move | Owner: reduce redundancy, fix error handling and bugs |
| 2026-12-28 | Claude chat | README: rules 20 and 21 (one zip name, full project) and the push command | Owner's request |
| 2026-12-28 | Claude chat | `Ui.kt`: status-bar icon setup now runs after the screen is attached | Owner: app did not open |
| 2026-12-28 | Claude chat | `CrashActivity.kt`: a crash now shows the error with a Copy button | Owner: app installs but does not open |
| 2026-12-28 | Claude chat | `Sorter.kt`: `asReversed()` (older phones); `Perms.kt`: no crash if a settings screen is missing | Owner: trace the workflow for faults |
|  |  |  |  |

---

## 3. Where things are

| Topic | Files |
|-------|-------|
| Home screen, tabs, selection, sort (folder / whole app scope), filter chips, pinch / drag-select | `MainActivity.kt`, `Sorter.kt`, `Prefs.kt`, `Favs.kt`, `FastScroller.kt` |
| Settings screen and every option | `SettingsActivity.kt`, `Prefs.kt` (keys `o_...`), colours in `Ui.kt` (`C`), start-up in `App.kt` |
| Copy / move / rename / folders | `FileOps.kt`, `Dialogs.kt` |
| Photo viewer (icons, delete at top) | `ViewerActivity.kt`, `ZoomImageView.kt` |
| Video player (gestures, speed) | `VideoActivity.kt` |
| Trash (3 GB, 45 days per item, never empty-all) | `TrashManager.kt`, `TrashActivity.kt`, `DeleteFlow.kt` |
| Editor screen, undo/redo, save | `EditorActivity.kt`, `EditorCanvas.kt`, `History.kt` |
| Editor tools (plug-in system) | `ToolBase.kt`, `ToolList.kt`, `SpecialTools.kt`, `Fx.kt`, `Pix.kt`, `ColorOps.kt` |
| Video trimmer | `TrimActivity.kt`, `ExactTrimmer.kt` (exact), `VideoTrimmer.kt` (fast fallback), `RangeBar.kt` |
| Icons, shared UI | `Icons.kt`, `Ui.kt` |

### Editor sections
`Tools.groups()` in `ToolList.kt` lists the sections: Adjust, Crop, Filters, Doodle (Doodle, Text, Brush, Healing), Effects. A tool belongs to exactly one section.

### Adding an editor tool
1. Simple sliders + choices + one effect: add a `SimpleTool(...)` in `ToolList.kt` and an effect function in `Fx.kt`
   (slider order must match the `v(i)` numbers used in the function). Set `intensity = true` to get an Intensity slider.
2. Needs finger input or special controls: write a `Tool` subclass (see `SpecialTools.kt`).
3. Add it to the right section in `Tools.groups()` (`Tools.all()` is built from it).

### Editor tool list (29)
Looks, Tune (brightness, contrast, saturation, ambiance, highlights, shadows, warmth), Details (structure, sharpening), Curves (RGB + 3 colours),
White balance (manual + auto), Crop (free + ratios), Rotate (90, flip, straighten), Perspective, Expand, Selective (5 control points), Brush
(dodge, burn, exposure, warm, cool, saturate, desaturate), Healing, Doodle, Vignette, Text, Frames, Lens blur, Glamour glow, Tonal contrast,
HDR scape, Drama, Grunge, Grainy film, Vintage, Retrolux, Noir, Black & white, Face (skin smoothing, eye clarity, spotlight), Double exposure.
All effects are our own approximations of Snapseed's look, written without any image library.
Not built: Snapseed's "Head Pose" (needs a trained face model - the owner said model-based tools are not needed).

### Trash in short
- Own folder `Android/data/com.anygallery/files/trash` with `index.json`. Each item stores its own trashed time.
- On app start, only items whose own age is >= 45 days are removed.
- Silent moves need "All files access" (Android 11+) or the write permission (Android 6-10). Without it Android 11+ uses the system Trash with its own confirmation.
- Files over 3 GB: permanent delete after a confirmation dialog.

### Editor memory design (old phones)
Full picture limited to `MAX_EDIT_SIDE` (3072 px, in `EditorActivity`), a smaller preview (1600 px) is shown, Undo/Redo steps are stored on disk.

### Video trimmer
Exact cut re-encodes with Media3 Transformer (millisecond accurate, slower, compresses once more). If a phone/video cannot do that, it falls back to a lossless keyframe cut and tells the user.

---

## 4. Build

**Android Studio:** open this folder, let Gradle sync, press Run (JDK 17).
**GitHub Actions:** `.github/workflows/build.yml` builds a debug APK (Android Package) on every push; download it from the run's Artifacts.
No Gradle wrapper files are included (Android Studio does not need them; or run `gradle wrapper` once).

Versions: Android Gradle Plugin 8.7.3, Kotlin 2.0.21, compileSdk 35, targetSdk 35 (raise to 36 only after testing on Android 16).
Libraries: AndroidX (core-ktx, appcompat, recyclerview, viewpager2, exifinterface) and Media3 (common, transformer) 1.4.1.
The whole interface is built in Kotlin code (no layout XML); icons are drawn in code (`Icons.kt`).

---

## 5. Open questions for the owner

- Edit size: `MAX_EDIT_SIDE` is 3072 px. Higher = sharper but can crash old phones. Keep?
- Exact video cut is slower than a lossless cut. Keep exact as the only mode?
- More options to hand to the user? Current list: section 1, rule 10.
- Not built yet (owner to choose): pinch-to-zoom grid size, hidden/private folder, delete a whole album, video loop/mute, "open with Any Gallery" from other apps, light theme, doodle shapes (arrow, rectangle).

## 6. Known limits

- The first version was written without a compiler or a phone: **run a first build and test on real devices** (Android 6, 10, 13/14, 16 if possible) and log fixes in section 2.
- Formats shown depend on Android's media database and the phone's decoders (SVG and camera RAW vary by phone). Animated GIF/WebP play only on Android 9+.
- Editing a GIF or video frame uses a still picture.
- Trash clean-up runs when the app is opened (no background service).
- Face tool uses Android's small built-in face finder; it may miss faces in difficult photos.
- Google Play may reject "All files access" for gallery apps. Fine for GitHub / side-loaded APKs.
