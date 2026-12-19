# Any Gallery

A simple Android gallery app written **100% in Kotlin** (no Java files). It shows photos and videos,
has a photo editor, a basic video trimmer and its own Trash.
Works on **Android 6 (API 23) up to Android 16 and above**.
(API = Application Programming Interface level, the number Android uses for each version.)

---

## 1. OWNER'S RULES - KEEP THESE STRICTLY

These are the owner's instructions. **Do not change or remove a rule without the owner's approval.**
If the owner gives a new instruction, add it to this list (see section 2).

1. **Name:** "Any Gallery".
2. **Language and versions:** 100% Kotlin. Must work on Android 6 to 16 and above.
3. **Keep it simple.** Show all known kinds of graphic files (photos, GIF, WebP, HEIC and so on, plus video).
4. **Editor:** usability at the level of Snapseed.
5. **Free crop:**
   - The **4 corners** can be placed anywhere. The output image becomes a rectangle of suitable size.
   - The **4 sides** can be grabbed and dragged to move around.
   - If the free crop gives a weird (stretched) rectangle, there must be a **height reducing** control
     to fix the aspect ratio (shape), and a similar **width control** too.
6. **Video trimmer:** basic only. The user picks a selection and can either **keep** it or **discard** it. Nothing more.
7. **Delete = Trash:**
   - Deleting an item moves it to Trash, **without asking by default**, for files **up to 3 GB**.
   - There is an **option to ask first**.
   - **Never delete for good at once.**
8. **Trash auto-delete:** only items that are **older than 45 days**, each by its own age.
   It must **not** wipe everything every 45 days of app use.
9. **Inspiration:** Goodwy's Right Gallery, **but** it gives the user too much functionality. Do **not** hand
   many options to the user. Ask the owner what to hand over and what to keep as a default.
10. **Repository zip:** the app code is at the top level of the zip (no extra folder around it).
11. **README + comments:** this README keeps the owner's rules strictly. Code blocks carry comments that
    explain **why** and **what** the code does for the app.
12. **Future developers:** add your contribution to the log in section 2, keep this section, and update it
    when more things come up.

---

## 2. FOR FUTURE DEVELOPERS - READ, THEN ADD YOUR CONTRIBUTION

Please do all of these:

- Keep section 1 true. If the owner adds or changes a rule, update section 1 in the same commit.
- Comment new code with **why** and **what** (same style as the existing files).
- Spell out abbreviations the first time you use them (for example EXIF = Exchangeable Image File Format).
- Add one row to the contribution log below for every change. Keep this section for the next developer.
- If something new comes up (a decision, a limit, a bug that needs the owner), write it in
  "Open questions for the owner" (section 5) or "Known limits" (section 6).

### Contribution log

| Date | Who | What changed | Why |
|------|-----|--------------|-----|
| 2026-12-19 | First version (built in a Claude chat) | Whole app: gallery grid + albums, viewer, editor (Tune, Filters, free 4-corner Crop, Rotate), video trimmer (keep/discard), Trash (45 days per item), one setting | Owner's request, section 1 |
|  |  |  |  |

---

## 3. How the owner's rules are built (where to look)

| Rule | Where in the code |
|------|-------------------|
| Delete goes to Trash silently, optional "ask first" | `DeleteFlow.kt`, setting in `Prefs.kt` and `MainActivity.showSettings()` |
| 3 GB limit, 45 days, per-item clean-up | `TrashManager.kt` (`MAX_BYTES`, `RETENTION_DAYS`, `purgeExpired`) |
| Never delete for good at once | `DeleteFlow.kt` only moves. Only `TrashActivity.kt` can delete forever, one item, after a confirm. There is no "empty trash" button |
| Free 4-corner crop, side dragging | `EditorCanvas.kt` (touch), `ColorOps.kt` (`QuadWarp` = the stretch maths) |
| Width / Height fix | `EditorActivity.kt` crop panel (Width % and Height % sliders, live preview) |
| Keep / Discard trimmer | `TrimActivity.kt`, `VideoTrimmer.kt`, `RangeBar.kt` |
| Android 6 to 16 | `app/build.gradle.kts` (`minSdk 23`), version checks in `Perms.kt`, `MediaSaver.kt`, `ImageIO.kt` |

### How Trash works (important)
- Android normally asks for confirmation on every delete and keeps a system Trash for only 30 days.
  The owner wants silent + 45 days, so the app keeps **its own Trash folder**
  (`Android/data/com.anygallery/files/trash`) with an `index.json` list.
- Silent moves need **direct file access**: "All files access" on Android 11+, the write permission on Android 6-10.
  The app explains this once. If the user says no, Android 11+ falls back to the **system Trash** (with Android's confirmation).
- Each item stores its own trashed time. On app start, items with age >= 45 days are removed; others are untouched.
- Files over 3 GB are **not** deleted at all (they cannot go to Trash). The user is told.

### How the editor works
- Tune (brightness, contrast, saturation, warmth, vignette) and Filters are live and lossless until Save.
- Crop and Rotate change the picture itself. Undo remembers the last 2 steps (`UNDO_DEPTH`).
- Save writes a **new copy** into `Pictures/AnyGallery`. The original is never changed.
- Big photos are shown from a smaller preview (`PREVIEW_SIDE`) so old phones do not crash.
  The edited picture is limited to `MAX_EDIT_SIDE` = 4096 px on the long side.

### How the trimmer works
- It copies the video without re-encoding (fast, no quality loss, no extra library).
- Because of that, cuts snap to keyframes (full pictures): Keep mode may include a little extra at the start;
  Discard mode may remove a little extra after the selection. Frame-exact cutting would need re-encoding
  (for example Media3 Transformer) - ask the owner first.
- Saves a new file into `Movies/AnyGallery`.

---

## 4. Build

**Android Studio:** open this folder, let Gradle sync, press Run. (JDK 17.)

**GitHub Actions:** `.github/workflows/build.yml` builds a debug APK (Android Package) on every push.
Download it from the run's **Artifacts**.

No Gradle wrapper files are included. Android Studio does not need them; on the command line use an
installed Gradle 8.9+ (`gradle assembleDebug`) or run `gradle wrapper` once.

Versions: Android Gradle Plugin 8.7.3, Kotlin 2.0.21, compileSdk 35, targetSdk 35.
Raise `targetSdk` to 36 only after testing on Android 16.

Libraries (only AndroidX): core-ktx, appcompat, recyclerview, viewpager2, exifinterface.
The whole interface is built in Kotlin code, so there are no layout XML files.

---

## 5. Open questions for the owner (decisions needed)

Rule 9 says: ask what to hand to the user and what to keep as a default.
Right now the **only** user option is "Ask before moving to Trash" (default: off).

| Topic | Current default (not user-changeable) | Hand to user? |
|-------|----------------------------------------|---------------|
| Delete asks first | Off (user can turn on) | Already user option |
| Trash days | 45 | ? |
| Trash size limit | 3 GB per file | ? |
| Edit save | New copy, original kept | ? (overwrite option) |
| Edit JPEG quality | 95 | ? |
| Sort order | Newest first | ? |
| Grid size | Automatic from screen width | ? |
| Theme | Dark only | ? (light / system) |
| Files over 3 GB | Not deleted, user told | ? (ask to delete for good) |
| Delete forever in Trash | One item at a time, confirm | ? |

Added beyond the owner's list (owner to confirm or remove): multi-select (long-press), Share button,
Trash screen with Restore, the one-time "All files access" explanation, and "Allow silent Trash" in Settings.

## 6. Known limits

- Built without a compiler in the authoring environment: **run a first build and test on a real phone**
  (Android 6, 10, 13/14 and 16 if possible) and log fixes in section 2.
- Formats shown are the ones Android's media database and the phone's decoders support
  (SVG and camera RAW depend on the phone). Animated GIF/WebP play in the viewer on Android 9+ only.
- Editing a GIF or a video frame uses the first frame / still picture only.
- Trash clean-up runs when the app is opened (no background service).
- Opening a photo from another app ("Open with Any Gallery") is not built yet.
- Google Play may reject "All files access" for gallery apps. It is fine for GitHub / side-loaded APKs.
