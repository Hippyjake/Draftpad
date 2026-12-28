<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="128" alt="Draftpad app icon" />
</p>

<h1 align="center">Draftpad</h1>

<p align="center">
  A local-first Markdown knowledge studio for Android with wiki-links, interactive checklists, templates, photo attachments, Vault backups, Syncthing folder sync, and opt-in Cloud Backup.
</p>

---

## Features

- **Markdown Studio:** Edit, split-screen, and preview modes with syntax highlighting, callout blocks (`NOTE`, `TIP`, `WARNING`, `IMPORTANT`), tables, code blocks with copy buttons, undo/redo, and find & replace.
- **Linked Thinking:** Connect notes using `[[WikiLinks]]`, browse backlinks, organize by collections and `#tags`, jump quickly with search, and explore notes in the interactive **Graph** view.
- **Tasks & Checklists:** Track `- [ ]` and `- [x]` items across your vault with progress indicators and one-tap completion inside both the note preview and the dedicated **Tasks** view.
- **Reusable Templates:** Create and manage custom Markdown templates with variable placeholders (`{{title}}`, `{{date}}`, `{{time}}`) and include them in backups and sync.
- **Photo Attachments:** Attach photos using the zero-permission Android Photo Picker, stored safely inside app storage and compressed cleanly when synced to the cloud.
- **Vault `.zip` Backups:** Export and restore Vault v2 `.zip` archives containing notes, templates, photo attachments, and a metadata manifest — with duplicate handling (`Skip`, `Keep both`, or `Replace`) and path-traversal guards.
- **Syncthing Folder Sync:** Two-way mirror with a folder you pick via Android's Storage Access Framework (`<Collection>/<Note>.md`, `_templates/`, `_attachments/`, and `draftpad_sync_manifest.json`), including `.sync-conflict-*` detection and Keep-Both conflict copies.
- **Opt-In Cloud Backup:** Optional Google Sign-In via Jetpack Credential Manager syncing notes, templates, tombstones, and chunked photo attachments to your own private per-user Cloud Firestore paths — with zero forced login for offline use.
- **Calm Editorial Design:** Material 3 with **Paper & Forest-Teal Ink** (light) and **Slate Studio** (dark) themes, system/light/dark modes, and bundled **Fraunces**, **Plus Jakarta Sans**, and **JetBrains Mono** typography.

## Privacy & Permissions

- **Local-first by default:** Notes, templates, and photos stay on your device unless you choose to export a backup, link a Syncthing folder, or sign in to Cloud Backup.
- **Least-privilege permissions:** Requests only `INTERNET` and `ACCESS_NETWORK_STATE`. No broad storage permissions are used — media selection uses the Android Photo Picker and folder sync uses Android's Storage Access Framework.
- **Zero-trust cloud rules:** Cloud Backup uses Google Sign-In (no anonymous authentication) and enforces per-user owner isolation via `firestore.rules`.

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Local Persistence:** Room (SQLite with migrations) & Jetpack DataStore
- **Sync & Auth:** Android Storage Access Framework, Firebase Authentication, Google Credential Manager, Cloud Firestore
- **Testing:** JUnit & Robolectric

## Requirements

- Android 7.0+ (`minSdk = 24`, `targetSdk = 37`)
- Android Studio (with matching JDK / Gradle toolchain)

## Build & Run Tests

```bash
# Build debug APK
./gradlew assembleDebug

# Run local unit and Robolectric tests
./gradlew :app:testDebugUnitTest
```

### Optional: Setting Up Your Own Firebase Backend

Draftpad works offline out of the box without Firebase. To enable **Cloud Backup** in your own fork:

1. Create a Firebase project and register an Android app using your own `applicationId` and SHA-1 / SHA-256 signing fingerprints.
2. Enable **Google Sign-In** under Firebase Authentication and provision a **Cloud Firestore** database.
3. Place your `google-services.json` in `app/` and configure your Firestore database ID resource (`firestore_database_id`).
4. Deploy the included `firestore.rules` to your project.

*(Do not commit private credentials, API keys, or keystores to public repositories.)*

## Web Companion (PWA)

A standalone installable Progressive Web App companion that shares Draftpad's design, offline storage, Vault `.zip` format, Cloud Backup contract, and Chromium Syncthing folder sync lives in [`draftpad-web/`](draftpad-web/README.md).
