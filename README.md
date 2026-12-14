# GitUploader — Professional GitHub File, Code & CI Manager for Android

A **Kotlin + Jetpack Compose (Material 3)** app that turns your phone into a full GitHub workbench:
upload, edit, search & replace, download, review commits and debug GitHub Actions — all with
detailed error reporting. APK is built automatically by **GitHub Actions**.

## Repositories & files like GitHub
- Repository list with **last commit message, author and date** for every repo (one GraphQL call per 40 repos), **sort** by last commit /
  name / stars / forks / created / size / issues, filters (favorites, public, private, forks, archived, language), pull-to-refresh, favorites.
- Every **file and folder shows its last commit message and date** (like github.com), a latest-commit bar per folder, and sorting by name / last modified / size.

## Features (v4.0 — a code workspace in your pocket)

### Editor (VS Code style)
- **Multi-tab editor** with unsaved-change dots, **syntax highlighting** for 35+ languages/file types
  (Kotlin, Java, JS/TS, Python, C/C++, C#, Go, Rust, Swift, PHP, Dart, SQL, JSON, XML/HTML, CSS, YAML, Markdown, Shell, Gradle, TOML/INI …).
- **7 themes**: Dark+, Light+, GitHub Dark/Light, Monokai, Dracula, Solarized — or follow the system.
- Line numbers (aligned even with word-wrap), current-line highlight, status bar (line/column/selection, language, indent).
- **Auto-indent, auto-close brackets/quotes**, type-over, smart backspace, **symbol bar** (Tab, brackets, arrows, undo/redo) above the keyboard.
- Line commands: duplicate, delete, move up/down, toggle comment, indent/outdent, trim whitespace, **format JSON**, go to line.
- **Find & replace** (case, regex) with live highlighting, undo/redo history, font size, tab size, word-wrap, full-screen mode.
- **Markdown preview** (tables, task lists, code blocks with colours), image preview, binary/large-file handling.
- Hardware keyboard shortcuts: Ctrl+S, Ctrl+F, Ctrl+P (quick open), Ctrl+Shift+P (commands), Ctrl+/, Ctrl+Z/Y, Tab.
- **Explorer drawer** with the full file tree, file-type icons, modified markers, long-press menu
  (new file/folder, upload here, rename/move, delete, download, history, search in folder).
- **Quick Open** (fuzzy, `file:42` jumps to a line) and a **Command Palette** with every action.
- Unsaved edits are **kept as drafts** and restored after the app restarts.

### Source control
- **Stage many operations, then ONE commit**: add/upload files and folders, move/rename, delete, edit — nothing is committed until you
  commit from the Changes tab (like `git add / mv / rm` + `git commit`). Each staged item can be unticked or undone.
- **Changes tab**: every edited/new/moved/deleted file with its diff, tick the ones you want, write one commit message and **commit them together**.
- Optionally commit to a **new branch** and open a **pull request** straight away.
- **Conflict protection**: if a file changed on GitHub after you opened it you are warned before anything is overwritten.

### GitHub, without opening github.com
- **Pull requests**: list/filter, details, conversation + reviews, changed files with diffs, commits, comment,
  **merge (merge/squash/rebase)**, close/reopen, create (draft or ready).
- **Issues**: list/filter/search, details, comments, create, close/reopen.
- **Branches**: switch, create, delete, protected flag, **compare** (ahead/behind, commits, diff), open PR.
- **Releases & tags**: list with assets, create (draft/pre-release), delete.
- **Repository info & settings**: stats, languages bar, contributors, README, star/fork, edit description/website/topics/visibility/default branch/archive, clone URLs.
- **Commits** (paged, file/folder history, diffs) and full **GitHub Actions** control (runs, jobs, logs with error summary, re-run, cancel, dispatch, artifacts).

### Files, search & downloads
- Upload queue (many files + folders in one commit), move/rename/delete, multi-select, **download** files/folders/repo as ZIP.
- **Search & replace across the whole repository** (text, regex, whole word, globs, folder scope) in a single commit; live file-name search.

### Errors & security
- Every failure keeps HTTP status, endpoint, request id, token scopes, rate-limit state, server response and a hint; share/copy the report.
- Token stored encrypted with the Android Keystore.

## What is new in 6.0
- **Multi-line search & replace** everywhere (repository search, in-editor find): the query/replacement fields accept real line breaks or `\n`,
  CRLF files are handled, "." can match newlines (regex), replacements keep each file's line endings.
- **Code review**: tap any diff line of a pull request to comment, batch comments into one review, Approve / Request changes.
- **Merge-conflict resolver** (three-way merge) that creates a real merge commit on the PR branch.
- **Revert / cherry-pick / restore file** (staged, reviewed in Changes), **Blame**, file **compare with another branch/commit**, commit-graph badges (merge, branch heads).
- **Editor**: code folding, go-to-symbol outline, snippets (Tab expands `main`, `ifelse`, `html5`, `ghw` …), word completion, matching-bracket highlight,
  split view, workflow (YAML) linter, TODO/FIXME finder, create gist from a file.
- **GitHub management**: notifications (+ background notifications), organisations, gists, labels, milestones, collaborators, Dependabot alerts, Actions secrets, branch protection.
- **Offline mode**: save a branch to the device; browse, search, edit and stage changes without internet; unsaved work and staged operations survive restarts.
- **Multiple accounts**, **app lock** (fingerprint/PIN), **home-screen widget**, **share to GitUploader**, **github.com links open in the app**.
- **Arabic UI with RTL layout** (Settings → Language); code stays left-to-right.

## Updating the app without uninstalling it
Android only installs an APK **over** an installed app when it is signed with the **same certificate** and has a **higher version code**.
GitHub runners generate a *new random debug key* on every run, so each CI build used to be rejected as "different app".

This project now fixes both parts:
- `app/keystore/gituploader.jks` — one fixed signing key used by every build (**commit this file to your repository**).
- `versionCode = 1000 + GITHUB_RUN_NUMBER` — grows with every Actions run.
- **Settings → App updates** inside the app: checks your Actions builds, downloads the APK artifact and starts Android's installer.
  The CI log also prints the signing certificate so you can confirm it never changes.

**One-time step:** the builds you installed before used a different key, so uninstall that old copy once. Every build after that updates in place.

## Build APK automatically on GitHub
1. Upload the project (including `.github/workflows/build-apk.yml`) to a GitHub repository.
2. Open the **Actions** tab — **Build Android APK** runs unit tests and builds the APK.
3. Download **`GitUploader-debug-apk`** from the run's **Artifacts**.

## Development
```
gradle testDebugUnitTest   # search/replace, diff and log-parser tests
gradle assembleDebug
```

## Development
```
gradle testDebugUnitTest   # syntax, editor operations, search/replace, diff, log parser, git hash
gradle assembleDebug
```

---

## ما الجديد في الإصدار 4.0 (بالعربية)
- **محرر أكواد احترافي** بتبويبات متعددة وألوان للكود (+35 لغة) و7 ثيمات (Dark+ وMonokai وDracula وغيرها)، أرقام أسطر، إكمال تلقائي للأقواس والمسافات البادئة، شريط رموز فوق الكيبورد، بحث/استبدال، تراجع/إعادة، معاينة Markdown.
- **مستكشف ملفات** جانبي (شجرة المستودع كاملة) + **فتح سريع** + **لوحة أوامر** مثل VS Code.
- **تبويب Changes (Source Control)**: كل العمليات (تعديل، إضافة/رفع، نقل، حذف) تتجمع هنا بدون commit، وتعمل لها كلها commit واحد، أو على فرع جديد مع فتح Pull Request مباشرة، مع حماية من التعارض.
- **Pull Requests** (عرض، دمج، إغلاق، تعليقات، ملفات متغيرة، إنشاء) و**Issues** و**Branches/Compare** و**Releases/Tags** و**إعدادات المستودع** (الوصف، الخصوصية، الفرع الافتراضي، الأرشفة، نجمة، Fork).
- حفظ تلقائي للمسودات حتى لا تضيع تعديلاتك، وكل ما في الإصدارات السابقة (رفع، تحميل، بحث واستبدال، Actions، تفاصيل الأخطاء).

## 6.1.0
- Large commits (hundreds of files): blobs upload 4 in parallel, automatic retry with backoff on transient/"malformed request" errors, file name in error messages, >95 MB guard.

## 7.0.0
- Commits: unchanged files are skipped, uploaded blobs are reused when you retry, change sets over 150 files are split into sequential commits, Cancel button.
- Secret scanner warns before committing tokens/keys.
- Stash / Pop stash for uncommitted work.
- Actions: install an APK artifact directly.
- Import a ZIP as a folder upload. HTML/SVG preview. Sort lines, tabs→spaces, final newline.
- Insights tab: languages, weekly commits, top contributors.

## 7.1.0
- Git LFS: files over 95 MB (up to 2 GB) are uploaded to LFS automatically and a pointer file is committed.

## 7.2.0
- Repo cards: favourite star and menu are pinned to the card's end.
- Editor: caret always stays visible (vertical + horizontal) when typing or when the keyboard opens; bottom bar, tab strip and status bar hide while the keyboard is up; keyboard-hide key in the symbol bar.
- Compact find & replace bar (replace row is collapsible, match centred on screen).

## 7.3.0
- Block awareness: caret on a function/class/if header or closing brace outlines the whole block.
- Select / expand selection (word → line → block → parent block → file), delete block, delete line, fold / unfold at caret, fold all / unfold all.
- Shift-select mode: caret keys and taps extend the selection; tap a line number to select the line.
- Shortcuts: Ctrl+L, Ctrl+Shift+K, Ctrl+Shift+Backspace, Ctrl+Shift+[ ], Alt+Shift+Right.

## 7.4.0
- Repository control: make public/private (from the list menu or GitHub → Manage → Repository settings), rename, archive/unarchive, transfer ownership (all behind type-the-name confirmation).
- Toggle Issues / Wiki / Projects / Discussions / GitHub Actions and the merge options (merge, squash, rebase, auto-merge, delete head branches).

## 7.5.0
- Smart upload: folders/ZIPs/files are compared with GitHub by Git blob id; only changed + new files are staged ("196 identical skipped"). "Remove unchanged" button for already staged files; changed files show M instead of A.
- Branches: rename and "Make default" from the branch list.
- Drafts autosave 1.5 s after you stop typing.
- CI: tests and APK build run in parallel, docs-only commits skip the build, Gradle build cache enabled, per-task timing report uploaded as an artifact. Template for other projects: docs/android-fast-build.yml

## 7.6.0
- GitHub → Manage → "App signing": attach your .jks + passwords; the app stages the keystore and a workflow (.github/workflows/android-signed-build.yml) that re-signs every build with it, so new APKs install as updates. Needs a token with the `workflow` scope.

## 7.6.1
- Messages (snackbars) can be dismissed: tap them, press the X, or swipe.

## 7.7.0
- Signing via GitHub Secrets: the app prepares the workflow and shows the 4 secret names/values (with Copy) to paste on github.com; nothing sensitive is committed.

## 7.8.0
- Signing via Secrets is now one step: the app encrypts (libsodium sealed box, pure Kotlin, verified against libsodium) and creates the 4 GitHub secrets itself; copy/paste remains as a fallback when the token cannot write secrets.

## v7.9
- Stable signing: no `.jks` needed. **Create a new key for me** generates a 30-year RSA-2048 PKCS12 keystore on the device with a random password, fills in alias/password, and offers **Save backup (.jks)** to Downloads/GitUploader.

## v8.0
- Editor: gutter change bars (modified/added/deleted vs the last commit), live JSON / YAML / bracket checks, **Go to definition** (open tabs, then the whole repo), pinch-to-zoom font size, a swipe key to move the caret like a trackpad, and language-specific symbol keys.
- Commit: a project check warns before a commit that would leave Gradle modules without a build file (the `core`/`feature` problem).
- Actions: a "What went wrong" summary turns hundreds of compiler errors into a diagnosis with hints.
- Signing: setting up stable signing now switches your other push/PR workflows to manual-only, so a push builds once.
- Manage: one-tap **GitHub Pages** for the current branch.

## v8.1
- Upload resume survives the app being closed: uploaded blob ids are cached on disk for 12 h, so retrying a failed commit skips the files that already reached GitHub.
- Unsaved files remember the caret position and reopen there.

## v8.2
- **Install fix:** a downloaded Actions APK is kept (validated, one file per artifact). A failed install, a cancelled prompt or the "install unknown apps" detour never needs a second download; the install resumes when you return. A build signed with a different key is detected before installing.
- Editor: Find usages, Rename symbol (review in the project search first), Format / Minify JSON, Tidy whitespace.
- Commit: "Suggest a message"; the project check can add missing `include(...)` lines to settings.gradle(.kts) in one tap.
- Manage: a ready Android build workflow can be staged in one tap.

## v8.2.1
- Downloaded APKs are deleted automatically after a day, and can be deleted at once from GitHub → Manage → "Delete downloaded APKs".

## v8.3
- **Build & install:** Actions → Run workflow → *Build & install*. The app starts the workflow, watches it, then downloads and installs the APK (using the cached-download flow from 8.2).
- **What changed since the last good build?** In a failed run's menu: commits and files between the last successful build of that workflow and the broken one.
- **History secret scan:** Manage → scans what the recent commits *added* for credentials, since deleting a file does not remove it from history.

## v8.4
- Manage: **Largest & duplicate files** (identical content found by git blob id, with the wasted space) and **APK size of recent builds** (with the change between builds).
- Editor: **Add import for name…** (Kotlin/Java): finds the declaration in the project and inserts the import in sorted position.

## v8.5 — editor, VS Code style
- **Bracket pair colorization** (3 colours by depth, unmatched closers in red), **indent guides**, **highlight of every occurrence** of the word under the caret, optional **minimap** (tap/drag to jump).
- **Breadcrumbs** (`file › class › function`, tap to jump) and a **Problems** list for JSON/YAML/bracket errors.
- **Ctrl+D** select next occurrence, **Change all occurrences…**, **Ctrl+J** join lines, surround selection with ( ) { } " ", remove surrounding pair, case conversions (UPPER, lower, Title, camel, Pascal, snake, kebab, CONSTANT).
- **Go back** (Alt+Left) after "Go to definition".
- Menu toggles for minimap / indent guides / bracket colours.

## v8.6 — editor
- **Sticky scroll:** the headers of the blocks you are inside (class / function) stay pinned at the top; tap one to jump.
- **Side-by-side changes** for the open file (menu → *Changes in this file*), with **Revert this block** per change.
- **Bookmarks** (blue dot in the gutter) with next/previous.
- **Auto-closing tags** in HTML/XML/JSX and a small **Emmet**: type `ul>li.item*3` or `div#app.box>h1+p` and press Tab.

## v8.7
- **Full screen editor:** a visible full-screen button in the editor's top bar. It hides the app bars *and* the system status/navigation bars (swipe from the edge to peek); a slim bar with Find / Commit / Exit remains. Back also exits.
- **Close errors and warnings:** every problem banner (syntax, JSON/YAML, workflow check) has a ✕; it stays closed until the problems change. Menu → *Hide errors & warnings* turns the banners off completely.
