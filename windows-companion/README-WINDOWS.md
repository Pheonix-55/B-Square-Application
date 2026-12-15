# B Square and Associates — Windows Desktop App

Real-time two-way synced Windows desktop application for **B Square and Associates — Tax & Management Services**. Works natively on **Windows 10 and Windows 11 with zero extra installations required** (uses Node.js automatically if installed, or built-in Windows PowerShell `.NET` server otherwise).

## Quick Install (Recommended — 2 Steps)
1. Download **`windows-app/BSquare-Windows-App.zip`** and extract it to any folder on your Windows laptop.
2. Double-click **`Install-BSquare-Windows.bat`**.
   - Installs cleanly into `%LOCALAPPDATA%\BSquareBilling` (no Administrator password required).
   - Creates a **B Square Billing** icon on your **Desktop** and in the **Windows Start Menu**.
   - Launches **B Square Billing** in a standalone desktop window with live cloud sync.
3. Sign in with the **same Google account** you use on your B Square Android app.

## First-Time Login Setup (`auth/unauthorized-domain`)
If you see **`Firebase: Error (auth/unauthorized-domain)`** when signing in on Windows:
1. Open **Firebase Console** → select your project (`direct-pixel-167607`) → **Authentication** → **Settings** → **Authorized domains**.
2. Click **Add domain**, type `localhost`, and click **Add** (you may also add `127.0.0.1`).
3. Return to the B Square Windows app and click **Sign in with Google Account** again — no reinstall required.

## Automatic One-Touch Updates (Synced with Android Releases)
Every project update automatically bumps `app-release.json` and rebuilds `windows-app/BSquare-Windows-App.zip` + `windows-app/release-manifest.json` (with SHA-256 verification) alongside the Android app.

1. Open the Windows app → **Firm & Backup** → **App Version & Automatic Updates**.
2. Paste your **GitHub repository URL** (after pushing from AI Studio, e.g. `https://github.com/yourname/bsquare`) **or** a synced OneDrive / Google Drive folder path containing `windows-app/release-manifest.json`.
3. Keep **Automatically download & install verified updates on app launch** checked and click **Save & Check Now**.
4. Whenever a new update is pushed, B Square automatically verifies the SHA-256 checksum, upgrades `%LOCALAPPDATA%\BSquareBilling` while preserving all local backups and settings, and relaunches itself—or you can click **Install Update Now (1-Click)** in the app or run **Update B Square Billing** from the Start Menu.

## Portable Run (Without Installing)
- Double-click **`Start-BSquare-Windows.bat`** directly from the extracted folder.

## Features Synced Live with Android
- **Invoices & Partial Payments**: Create/edit invoices, record partial payments & TDS u/s 194J, issue drafts, cancel bills.
- **A4 Branded Printing & PDF**: Print or Save-as-PDF branded Tax Invoices, Payment Receipts, and Client Ledger Statements.
- **Excel CSV Exports**: One-click Financial Year or full-practice Revenue CSV & Client Account Statement CSV.
- **WhatsApp Web & Email**: Instant client reminders and invoice sharing straight from your laptop.
- **Expenses & Admin Approvals**: Submit expenses and approve/reject pending staff claims.
- **Recurring Retainers**: Batch-generate monthly, quarterly, half-yearly, or yearly retainer invoices.
- **Local Laptop Backups**: Save timestamped JSON snapshots into `%LOCALAPPDATA%\BSquareBilling\backups\` (or `backups/` in portable mode).

## Uninstall
Run **`Uninstall-BSquare-Windows.bat`** anytime. Your cloud billing data remains untouched.
