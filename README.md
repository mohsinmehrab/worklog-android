# WorkLog (Android)

Native Kotlin work-log and income-tracking Android app with a draggable floating overlay bubble, compact mini-popup controls, 3-ring timer dial (Seconds 60s, Minutes 60m, Hours 24h), multi-job tracking, shift history, dedicated **Details & multi-break timeline editor** with second-level calendar/wheel picker, notes, scheduled local reminders, offline JSON backup/restore (manual + daily automatic), and CSV export.

Designed for Android 8.0+ (`minSdk 26`, `targetSdk 34`), tuned for **vivo Y72 5G / Funtouch OS 13 (Android 13)** using your device's system font.

## Key Features

- **Draggable Floating Bubble + Compact Mini-Popup**
  - Floats over other apps using `SYSTEM_ALERT_WINDOW` and a foreground service (`specialUse` compatible with Android 14+).
  - Shows a status ring (Blue = active, Amber = break, Grey = idle) and live compact elapsed time.
  - Snaps smoothly to left/right screen edges; drag to the bottom `×` target to hide the bubble without stopping an active shift.
  - Tap the bubble to open a compact mini-popup with `Start work` / `Take a break` / `Resume` / `End work`, live earnings, and `Open app`.
- **3-Ring Concentric Timer Dial**
  - Subtle 60-tick outer frame.
  - Coral/Orange ring: **Hours** (1 full loop = 24 hours).
  - Blue ring: **Seconds** (1 full loop = 60 seconds).
  - Amber/Yellow ring: **Minutes** (1 full loop = 60 minutes).
  - Accurate timestamp-based duration (survives app close or phone restart) with unpaid breaks excluded from worked time.
- **Shift Details & Multi-Break Timeline Editor**
  - Tap any shift in **History** to open the dedicated **Details** screen (with Trash delete, Pencil edit, start–end summary, income, live 3-ring dial, and chronological timeline).
  - Individual breaks are stored in their own SQLite `shift_breaks` table with exact start and end timestamps to the second (shown as `Started` / `Break` / `Ongoing` or `Ended` nodes with wavy break connectors and live ticking active break duration).
  - Tap the pencil icon to enter **Edit `<date>`** mode: tap **`Add a break`** on any work segment to insert a break at the midpoint, tap **`×`** beside any break to remove that break individually, tap any timestamp to adjust it with the combined **Calendar + 24h HH:MM:SS scroll-wheel picker**, edit Job / Rate / Note at the bottom, and tap **`✓`** to save atomically.
- **Work, Income & Break Insights (Zomato-style Comparison)**
  - Below the Summary grid on the Timer tab, switch between `Today so far` (vs same day last week), `This week so far` (vs same days last week), `This month so far` (vs same dates last month), `Last week`, and `Last month`.
  - Solid colored area curve tracks the current period up to now while the dashed grey curve shows the full comparison period, with crisp inline trend arrows and `%` change for **Work time**, **Income**, **Avg. income / day** (or `/ shift` on Today), **Break time**, **Break count**, and **Break cost**.
  - Toggle Break trend colors and **Line vs Bar** comparison mini-charts from the card's `⋮` menu (**Warning orange/green** vs **Neutral blue**), tap any metric row for exact totals/differences, and inspect both horizontal **Time split** (Work vs Break %) and **Income split** (Earned vs Break cost % of potential income, plus Avg/shift and Effective hourly rate) bars underneath.
- **Charts & Summary**
  - `Last 30 days` / `Last 7 days` toggleable bar chart with tap-to-inspect tooltips.
  - 2×2 Summary grid (`Today`, `This week`, `This month`, `Last month`) showing duration and calculated income.
- **Multi-Job Tracking & History**
  - Create, edit, and delete jobs with custom hourly rate and currency (default `INR`).
  - Optional toggle when changing a job's rate to apply it to past shifts too.
  - History tabs: `All`, `Week` (Mon–Sun), and `Month`, with period navigation, bar chart, Total/Income/Average summary, scrollable Week/Month headers with **Bar | Line** and **Time | Income** chart toggles and inline Income, Avg. income, Break time, Break cost, Breaks, Avg. / shift stats, and `%` deltas, empty-range state, past-year dates, 24-hour mini rings, and full-screen `+` timeline entry (`×` cancel / `✓` save).
- **Notes & Scheduled Reminders**
  - List/Grid toggle on both tabs.
  - Notes with optional job tag.
  - Local push reminders via `AlarmManager` (one-time or custom weekday repeats) with automatic rescheduling after device reboot.
- **Local Backups & CSV Export**
  - Completely offline (no accounts, no ads, no cloud dependency).
  - Manual JSON Backup & Restore via Android's document picker (v2 schema includes individual `breaks`; backwards-compatible with v1 backups).
  - Optional Daily Automatic Local Backup saved into any folder you pick (retains the latest 7 daily backup files).
  - CSV export (UTF-8 with BOM for clean Excel display of `₹`/Unicode) with Date range (`This month`, `Last month`, `All time`, `Custom`), Job filter, `Export income`, and `Export Job title` switches, break count, plus Save or Share.

## Build the APK in the Cloud (No Android Studio Needed)

1. Upload all files and folders in this ZIP to your GitHub repository (including `.github/workflows/build-apk.yml`).
2. Open the **Actions** tab, select **Build WorkLog APK**, and run the workflow (also triggers automatically on push to `main`/`master`).
3. Wait roughly 3 to 5 minutes for the green checkmark.
4. Open the completed run, scroll to **Artifacts**, and download **`app-debug.apk`** directly (with `archive: false`, no extra ZIP extraction needed).
5. Tap `app-debug.apk` on your phone, allow **Install unknown apps** if prompted, and install.

## vivo Y72 5G / Funtouch OS 13 Setup Checklist

1. **Display over other apps:** Settings → Apps → Special app access → Display over other apps → **WorkLog** → Allow.
2. **Notifications:** Allow notifications when prompted so the live timer notification and scheduled reminders work.
3. **Autostart:** Settings → Apps → **WorkLog** → Autostart (or iManager → App Manager → Autostart) → Allow.
4. **Battery optimization:** Settings → Battery → Background power consumption management → **WorkLog** → Allow background/high power usage.
5. **Lock in Recent Apps:** Open Recent Apps, open WorkLog's card menu, and tap **Lock**.

## Technical Notes

- Package: `com.worklog.tracker`
- Storage: Local SQLite (`worklog.db`, schema v2 with `shift_breaks` table and automatic v1 → v2 migration) + `SharedPreferences` (`worklog_prefs`).
- Shifts spanning midnight are attributed to their start date for daily chart buckets and period summaries.
