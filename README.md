<p align="center">
  <img src="jeib-logo-rounded.png" alt="Jeib logo" width="120">
</p>

<h1 align="center">Jeib · جيب</h1>

<p align="center">A simple desktop app to track your spending, set monthly limits, and see how much you can
still spend each day. In English, Arabic, and Russian.</p>

## What it does

- **Add spending in seconds:** type `250 food lunch` and press Enter, or use the New transaction form.
- **Monthly limits** for each category and overall, with a warning at 80% and an alert at 100%.
- **Budget plans** with their own dates, expense categories, and spending totals.
- **Calendar** shows today's operations, budget start and end dates, and Month, Week, and Year views. Open a day to see or edit its transactions and notes.
- **Budget reports** for completed plans, with spending charts and transaction details exported to Excel or PDF.
- **Left per day:** how much you can still spend each day until the month ends.
- **Dashboard:** where your money went, as a chart, plus your limits at a glance.
- **Your own categories,** each with its own color.
- **Three currencies:** US dollar, Israeli shekel, and Russian ruble, with your own exchange rates.
- **Undo anything** with Ctrl+Z.
- **English, Arabic, and Russian**, with light, dark, or automatic (by time of day) theme.
- **Private:** your data stays on your computer, with an automatic backup every day.

## Download (Windows)

1. Open the [latest Windows release](https://github.com/Khalil-Pal/money_map-/releases/latest).
2. Download and run the Windows x64 installer. If it comes in a ZIP file, extract it first. The installer handles Java.
3. Starting with v0.1.2, use the jDeploy installer and leave automatic updates enabled. Jeib checks for updates when you open it from its shortcut. You can also use **Settings → App updates → Check for updates**.

If you installed an earlier version, install the jDeploy edition once under the same Windows account. It opens your existing budgets and transactions from `%APPDATA%\Jeib\jeib.db`.

For feedback or help, open **Settings → Help → Feedback & Support**.

## Build from source

You need JDK 21. Maven comes with the project.

```bash
mvnw.cmd javafx:run                                                   # run the app
mvnw.cmd test                                                         # run the tests
powershell -ExecutionPolicy Bypass -File scripts/package-windows.ps1  # build the zip
```

## Release a Windows update

1. Set the same version in `pom.xml`, `package.json`, and `AppInfo.java`. Merge the changes into `main`.
2. In [GitHub Releases](https://github.com/Khalil-Pal/money_map-/releases), publish a regular release with the matching tag, such as `v0.1.2`, targeting `main`.
3. Wait for [Publish Jeib for Windows](https://github.com/Khalil-Pal/money_map-/actions/workflows/jdeploy.yml) to finish. It runs the Maven tests, attaches the Windows x64 installer, and publishes jDeploy's update metadata. Keep the `jdeploy` release because installed copies use it as their update feed.
