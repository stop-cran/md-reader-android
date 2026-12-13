# MD Reader — requirements

Single source of the owner's requirements for later sessions. Copied verbatim from the Stage 1 roadmap #1 and the AI-first setup item #2. Change only with owner approval, and keep the issue in sync.

## Product requirements (Stage 1, verbatim)

- Open markdown from URLs including GitHub and files.
- Share link or open in feature support - to open md file from browser.
- For URLs - cache the whole file once opened, making it available offline, e.g. in the airplane.
- Always save latest scroll position and recover it on app restart or reopening the same file or URL.
- For URLs with specified MD section set the scroll for that section.
- Make clickable MD link, open other MD files right in the app.
- Navigate back to the previous file by back button or gesture.
- Support GitHub relative links.
- For text paragraphs make fill indentation - so text occupies the whole width, which is more convenient to read by human eye.
- Full screen reading area - show only system UI bar at the top. *Owner-approved deviation ([#7 decision](https://github.com/stop-cran/md-reader-android/issues/7#issuecomment-7655975959)): in gesture-navigation mode the thin gesture indicator stays visible, because hiding it disables system edge-swipe Back; the navigation bar is hidden only in 3-button/2-button modes.* I wonder to have app menu expandable by sliding it out of left edge (distiguished from left-slide back gesture, usual on many devices).
- MD table of contents in the app menu.
- Dark or light or follow-the-system themes in the app menu. The latter is default.
- List of recently opened URLs and files in the app menu.
- Copy the link by a long tap.
- Text selection by a long tap only. Make scrolling possible by moving after a short tap.
- Show explicit scroll position slide bar and explicit editable number (e.g. in text lines?) from the app menu for alternative go-to navigation option.
- Open last file including internal URL navigation history on app restart. Always remember it on any related actions.
- Close file by back button/gesture if navigation stack is empty and nowhere to navigate back.
- Also support GitHub folder URLs - render them as MD files internally, make all listed MD files clickable and openable, other files openable normally in a browser or other default link handler.

## Agreed refinements (from the initial assessment, #1)

- **Stack:** Kotlin + Jetpack Compose + Material 3, pure Kotlin/JVM `:core` module plus Android `:app`, Room for durable state, reusing the development outfit of `stop-cran/kanji-cards-android` (build/test/lint/Detekt/CI, Windows emulator workflow, release-APK delivery). Reuse architecture and tooling, **not** its domain-specific Markdown parser; prefer an established CommonMark/GFM parser.
- **Browser entry:** Share-to-app is the dependable route; also Open with / VIEW intents for files, a document picker and pasted URLs. Automatic interception of arbitrary `github.com` links cannot be guaranteed (unverified web links go to the browser on Android 12+).
- **Offline:** opened documents are stored in persistent app storage (not the disposable cache dir); a failed refresh never replaces a good saved copy. Linked documents are cached when opened, not by recursive repository download. Embedded images are a separate, explicit offline step with reported incompleteness.
- **Local files:** relative links from a single opened file may need folder access via the document picker; persisted permissions where providers allow; explain when they cannot.
- **"Fill indentation"** is interpreted as **justified paragraphs** (headings, lists, tables and code keep their alignment), with modest margins and an optional left-aligned setting.
- **Drawer vs Back:** a defined left-edge handle/region opens the drawer (gesture exclusion, limited height), the rest of both edges stays Back; plus an accessible menu action. Requires physical-phone tuning.
- **Reading state is the foundation:** document identity (original vs download URL, GitHub blob/raw equivalence without merging branches), position as a source anchor + offset with percentage fallback (not pixels), per-visit positions in the back stack, durable session persisted on every navigation and checkpointed during scrolling, explicit `#section` overrides saved position, Back restores the previous visit, Back at root closes the document (persisted).
- **Go-to number:** source line number plus percentage, sharing one source-position mapping with the slider.
- **GitHub:** dedicated resolver (blob/raw/tree URLs, relative and root-relative links, `../`, encoded names, fragments, duplicate headings, branches containing slashes). Folder listings render as generated Markdown; Markdown files and folders open internally, other files via external handlers. Public GitHub first; private repos are out of scope for Stage 1.
- **Touch:** tap link = follow; long-press link = copy; long-press text = select; a drag before the long-press threshold scrolls, even when it starts on a link.
- **Screen orientation** (#76, owner request): a reader-menu setting System (default, follows the device as before) / Portrait / Landscape, persisted across restarts. Android 16+ ignores the restriction on large screens (smallest width ≥ 600 dp); phones honor it.

## Development process (owner request from #2, verbatim)

> We're going to keep this project as AI-first development. Write Copilot instructions, review, skills and agent prompts as necessary - we intend to keep using GHCP Desktop app as main development tool, so consider using automatic instructions or skills or agent prompts loading features whenever useful (check GHCP app docs if needed). Check https://github.com/romanko-ms/ai-knowledge/tree/main/skills/skill-methodology - maybe you find some useful tips for instructions, skills, review and agent prompts.
>
> As for methodology - let's keep any work scoped to repo work items and submit via PRs. Prefer having separate session (maybe nested or sibling one) for new PR. Use coordinator session for long work, such as this first stage, where multiple work items and PRs are expected. Also prefer using nested sessions for independent review. Always aim at eventually merging the work to main. Flag or warn if there is undone or unmerged work in the session. Do not leave memory-heavy Android enumators opened and running if no longer used, housekeep and close once no longer needed. Always expect multiple parallel work on the repo. Use worktrees. Put repo instructions as necessary.
>
> Use only stop-cran for commit, push, work item authoring, comments and other actions.
