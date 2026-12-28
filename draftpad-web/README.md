# Draftpad Web Companion (PWA)

An installable Progressive Web App companion for **Draftpad Android** that runs on Windows, macOS, Linux, ChromeOS, and tablets with full offline editing, **Cloud Backup parity**, and browser-safe **Syncthing / Vault `.zip`** support.

## Quick Start

1. Register a Web app inside your existing Firebase project (`gen-lang-client-0449444101`):
   - Open Firebase Console → **Project Settings** → **General** → **Your apps** → **Web (`</>`)**.
   - Under **Authentication → Settings → Authorized domains**, make sure your local/hosting domain (`localhost`, plus your deployed domain) is listed.
2. Copy `.env.example` to `.env.local` and paste your Firebase Web app values (keeping `VITE_FIREBASE_DATABASE_ID` set to `ai-studio-android-draftpad-8563ab37-0ed9-474b-89ed-7839d6dd06e8`).
3. Install dependencies and start the dev server:

```bash
cd draftpad-web
npm install
npm run dev
```

## Deploy to Firebase Hosting

```bash
npm run build
firebase deploy --only hosting --project gen-lang-client-0449444101
```

Once deployed on HTTPS, click the **Install Draftpad** button in Chrome/Edge (or *Add to Dock* / *Install* in your browser) to use Draftpad in its own standalone window with offline support.

## Browser Support for Syncthing Folder Sync

- **Chrome, Edge, Brave, Opera:** Direct two-way Syncthing folder sync using the File System Access API (`showDirectoryPicker`), sharing the exact same `<Collection>/<Note>.md`, `_templates/`, `_attachments/`, and `draftpad_sync_manifest.json` layout as Draftpad Android.
- **Firefox & Safari:** These browsers block writable local folder handles, so Draftpad Web displays a clear note and offers full **Cloud Backup** plus one-click **Vault `.zip` import/export** instead.

## Keyboard Shortcuts

- `Ctrl/Cmd + K` — Quick Switcher
- `Ctrl/Cmd + N` — New note
- `Ctrl/Cmd + Shift + F` — Full-text search
- `Ctrl/Cmd + P` — Cycle editor layout (Edit / Split / Preview)
- `Ctrl/Cmd + S` — Save & trigger sync
- `Ctrl/Cmd + B` / `I` — Bold / Italic selection
