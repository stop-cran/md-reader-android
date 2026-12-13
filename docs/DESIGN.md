# MD Reader — design decisions and invariants

Living record of decisions and invariants. Update it in the same PR that introduces or changes one. Requirements: [REQUIREMENTS.md](REQUIREMENTS.md).

Entry format: **D-NNN Title** — Decision. Why. Invariants it creates (testable). Issue/PR.

## Decisions

**D-001 AI-first repository setup** — Development is driven by GitHub Copilot (desktop app) sessions. Always-loaded rules in `.github/copilot-instructions.md`, path-scoped rules in `.github/instructions/`, procedures in `.github/skills/`, read-only review profiles in `.github/agents/`. One issue → worktree → PR → independent nested review → merge to `main`; stop-cran identity only. (#2)

**D-002 Android scaffold and build gates** — `:core` is Kotlin/JVM with a JDK 17 toolchain and no Android dependencies or imports; `:app` owns Android and Compose integration. `-PcoreOnly` excludes app configuration so core checks work with no SDK. The app targets/compiles SDK 36 with min SDK 26 and follows system light/dark using Material 3 and edge-to-edge safe insets. AGP built-in Kotlin avoids the legacy Android Kotlin plugin. Release shrinking is enabled, signing is optional and local-only, and build metadata records version and git SHA. CI runs separate SDK-free core and full Android build gates with pinned actions. These boundaries let subsequent roadmap items add independent domain and Android behavior without needing a device for core tests. (#3)

**D-003 CommonMark parser and source mapping** — Use `commonmark-java` 0.33.0
with the optional GFM tables, strikethrough, autolink and task-list extensions.
The maintained upstream documents a dependency-free core, block/inline source
spans and Android API 24+ support on a best-effort basis; its API compiles on our
JDK 17/min SDK 26 baseline. JetBrains `markdown` was also considered: its GFM
flavour and offset AST are suitable, but its documented LF normalization would
require another original-source offset map for CRLF documents. Commonmark's
original-input spans and explicit extension set are the simpler fit here.
Neither HTML rendering nor the parser's default heading-anchor renderer is used.
GitHub-style slugs come from visible heading text (raw HTML and image alt text excluded) with locale-independent
lowercasing, punctuation removal, Unicode letters/numbers/marks, spaces replaced
by hyphens, and document-wide duplicate/suffix collision handling. (#4)

Parser AST classes remain private to the implementation. `MarkdownDocument`
exposes flattened renderable blocks, inline styles/link targets/image
placeholders, heading-to-block indices and `SourceRange`. Lines are **one-based**;
offsets are **UTF-16 indices in the unchanged input**, with an exclusive end.
Ranges cover parser-reported spans, not a regenerated Markdown string. A leading
U+FEFF is skipped before parsing; offsets still index the original input.
Quotes and lists retain depth and every marker starting on that block (outermost
first, so `- - a` keeps two bullets) while their leaf blocks are
separate lazy items. `blockAtLine` maps blank lines to the preceding block,
clamps to document bounds, and returns null for documents without renderable
blocks. `blockForAnchor(fragment)` takes a fragment without `#`, percent-decodes
it once as UTF-8 (`+` stays literal), and matches generated slugs exactly;
empty, decoded-empty or malformed fragments match nothing, so an emoji-only
heading's empty slug is unreachable by anchor. Keys are deterministic
for unchanged source, not edit-stable IDs. These are the shared mapping boundary
for #6/#7, not persisted reading state.

The defaulted reader `initialFragment` parameter (#5) uses this same anchor
contract: raw fragment without `#`, percent-decoded once, exact slug matching,
and no match for empty or malformed input. It does not strip `user-content-`
prefixes. The already-parsed heading map supplies the initial index without
another parse.
The defaulted opaque `openingToken` identifies a successful explicit open, so
opening the same fragment again reapplies its target. Refresh and pending or
failed navigation retain the token and never trigger a new initial jump.

Dependencies are BSD-2-Clause (commonmark and extensions) and MIT (transitive
autolink-java); notices ship in `assets/markdown-licenses.txt`. A pre-final R8
measurement was 1,190,129 bytes for the unsigned reader APK versus 774,171 bytes
for scaffold `846644b`: this is the **whole renderer plus parser** increment,
not an isolated parser size. No comparative R8 build of JetBrains markdown was
performed; final artifact size and validation belong in the PR evidence.
Upstream references: [commonmark README](https://github.com/commonmark/commonmark-java),
[JetBrains README](https://github.com/JetBrains/markdown).

**D-004 Compose-native reader and interaction boundary** — Use a `LazyColumn`
of source-mapped blocks, with independent selection containers. The owner
confirmed block-local selection is sufficient for #4 during Desktop planning;
cross-block selection is not promised. Compose's selectable text and a
pointer handler observing the Initial pass meet this boundary without a WebView.
Links consume their down/up and long-press actions, but never pre-threshold
drag moves; ordinary text remains available to native selection and parent
scrolling. Selection uses long-press only, with quick double-tap selection
disabled locally. Long-press links copy the caller-supplied text for the target
(by default the original target; the app copies the URL a tap opens, D-010) with a snackbar,
and accessible per-link open/copy actions provide an alternative to touch; the
copy action is labelled with the same text it copies.
Native-graphics Robolectric tests are required for real glyph hit boxes;
legacy graphics reported zero-width glyphs and are not gesture evidence. The
selection-handle test runs on API 27 because the API 28+ platform `Magnifier`
crashes on Robolectric's failed PixelCopy. Robolectric layout bounds ignore
platform justification, so tests assert the applied `TextAlign` and the visual
justification is checked on the emulator. (#4)

`MarkdownReader(markdown, sourceIdentity, onLink, modifier, justifyParagraphs,
listState, initialFragment, openingToken, initialPosition, onInitialTarget,
onPositionChange)` is standalone and has no #5 repository/storage types. It parses
off the main thread, shows loading/failure states, and discards prior parsed
content when input/identity changes. Its callback forwards the opaque source
identity and original target; it never resolves or launches a URL.
Paragraphs default to justified alignment (list text remains normally aligned);
the hoisted Boolean is the setting hook for #7. Tables and code scroll
horizontally; raw HTML is inert literal text, never HTML. Images default to
placeholders; the caller can supply a defaulted `imageContent` composable hook
(D-011). The standalone reader never fetches. The launcher sample is thin replaceable wiring.
Source opening, persistence/history, chrome, links and real images are implemented by #5–#9 (D-006 to D-011).

Long-document parsing is eager on a background dispatcher. UI composition is lazy
**per block** only: a single paragraph, code block or whole table is composed,
measured and laid out whole as soon as any part of it is visible. Finer laziness
and the large single-block emulator check are tracked in #21. A 1,071,000-byte repeated-block fixture produces 34,000 blocks; the core
test initially parsed it in 662 ms on the development host. The debug-only
`ReaderProbeActivity` provides that fixture and a large single paragraph for
reproducible emulator checks. The initial shared-host run measured 53.45% jank
(174 frames) under RAM pressure: **smooth-scrolling acceptance is not established
by that run**, and Pixel 9/physical-device performance remains unverified.
An unpressured 1 MB smooth-scrolling measurement is deferred to #20 (owner decision:
https://github.com/stop-cran/md-reader-android/issues/20#issuecomment-7648072062).

**D-005 Practice-grounded guidance track** — Guidance improvements come from real-use evidence (in-task lessons, reviews and task-specific post-merge reflection) and run on a track separate from product delivery. Why: preserve real-use evidence without delaying product PRs or growing always-loaded context. Rules live in one place each: [lesson policy](skill-lessons.md#triage-and-follow-up), [review contract](review-agents.md#substantive-guidance-changes), [coordinator skill](../.github/skills/coordinator/SKILL.md). (#19)

**D-006 Source identity and durable offline documents** — Pure core logic classifies sources and separates identity, download URL and initial fragment. Public GitHub blob/raw forms share owner/repository/ref/path identity; owner/repository are case-insensitive, ref/path are not. Slash refs require a unique verified ref-and-file split from GitHub's API, not a guessed prefix: every legal split is checked through a Contents request with an explicit ref, and exactly one must return a file. That response verifies both the ref and file without a separate commit request (#43). GitHub percent-encoded path segments decode once as strict UTF-8; malformed sequences are rejected before alias lookup. Other web identities retain raw escapes, including legacy non-UTF-8 paths, without collapsing distinct URLs. Encoded separators are allowed within verified refs but rejected within GitHub document path segments, rather than collapsed into directories; explicitly encoded refs do not create unchecked ambiguous aliases. Room persists source aliases so a previously resolved source can reopen without the API. Bytes live in `filesDir/documents`, with UUID filenames and metadata in Room; fully validated bytes are written and synced before a transaction changes the metadata pointer. An application-scoped repository serializes publication and recent-history operations, not network waits or refresh decoding: replacement bytes are decoded once outside the lock, with validation failures applied only after checking that the response is still current. A refresh cannot replace a newer published version or revive cleared history. Obsolete/unpublished files are cleaned on initialization. This preserves the previous document on download, validation or transaction failure. (#5)

**D-007 Entry and refresh policy** — URL entry, text/plain Share, VIEW, document picker and optional folder picker converge on source loading off the main thread. Saved documents open first; online refresh uses ETag/Last-Modified. Only a valid, decoded-nonempty 200 replaces bytes; 304 retains bytes and advances freshness. HTTP requests use identity encoding and reject bodies shorter or longer than a declared Content-Length. Errors remain visible alongside a dated offline-copy notice. Streamed input is bounded to 10 MiB, decoded as strict UTF-8 with optional UTF-8 BOM, and rejects HTML MIME/pages (including pages after leading comments), malformed encoding and binary controls. A filename fallback never discards explicit provider MIME. HTTP is intentionally supported alongside HTTPS; redirects cannot downgrade HTTPS. Provider permission is persisted only when offered and otherwise produces an explicit warning while the imported copy remains offline-readable. Removing/clearing recents removes history, not stored bytes. Folder permissions are remembered now; local relative navigation and local relative images remain later items (GitHub links and folder listings: D-010; remote images: D-011). (#5)

The source screen hosts `MarkdownReader` without a toolbar or header (#7, D-009);
source controls, full error details and recent history remain in a scrollable Sources
sheet while reading, so they cannot exhaust a short or large-font viewport.
Operation status is pinned above the scrollable source/history list. A 48 dp
attention action overlays the reader only while loading or reporting an error/permission
warning; it opens full details. The dated offline notice wraps in the drawer
rather than being ellipsized. The sheet
requires a loaded document and resets on a successful new opening, not refresh.
It passes the stable document identity so refresh
does not create a new reader identity. Absolute HTTP(S) `.md`/`.markdown` links
return to source loading; other web targets use explicit external browsable
handlers, excluding this package even if selected as the default. Multiple
handlers use an explicit chooser, never an implicit self-resolving fallback.
Exported web VIEW filters accept Markdown MIME, GitHub blob/raw document
candidates and raw.githubusercontent.com, not GitHub issue/tree pages or every
text/plain URL. GitHub candidates are validated as text even if the filename
has no Markdown extension; binary/HTML responses remain rejected. Generic
untyped or text/plain paths use API-26-compatible simple-glob alternatives for
`.md`/`.markdown` and their uppercase forms, with up to four dots in the path.
Longer or mixed-case generic paths still work through URL entry, Share or
Markdown MIME; broader legacy VIEW matching needs follow-up rather than
capturing every web URL. External-handler visibility queries include wildcard
hosts so host-specific app-link handlers are eligible.
Local/unsafe schemes are not launched from untrusted Markdown, and
relative links are resolved only as D-010 defines; unsupported targets and missing handlers are reported
without discarding the displayed copy. A new opening retains the displayed
document until replacement succeeds, and cancelled operations cannot report
late failures into newer openings. Source URL fragments remain separate
initial-target metadata, percent-decoded once by the reader. The initial heading
target is applied once per successful-opening token/identity/target, not again
on refresh or failed replacement. Reading position, in-document
navigation and history: [D-008](#d-008).

<a id="d-008"></a>

**D-008 Reading position and navigation history** — A reading position is
pixel-free: the first visible block's source start offset and line, the fraction
(0..1) of that block's rendered height scrolled past the top, the source-line
fraction of the document, `String.hashCode` fingerprints of the block's
source text and of the whole text, and the anchor's duplicate ordinal among the
blocks with the same fingerprint plus their count. `:core` `ReadingPositions` maps it back:
unchanged text resolves by exact source offset (so duplicate blocks stay
distinct). Changed text (refresh) with the same number of same-text blocks
resolves to the copy with the saved ordinal. That is the copy that was read
whenever only other text changed around it (appends, prepends, length-changing
edits before the anchor, or another copy landing on the saved offset). If
same-text copies were both added and removed in equal numbers, the count alone
cannot tell which copy is which: the saved ordinal is still used, which can be a
different copy (deterministic, not identity-preserving). If the count changed,
the case is ambiguous: the copy nearest the projected source line (the
saved source-line fraction applied to the new text) is chosen, which can be a
different copy than the one read. With no same-text block left, the source-line
percentage is used. The same source-line
fraction and `atFraction`/`lineOf`/`atLine` are the one mapping for #7's slider
and go-to number. Rotation, font scale and width changes keep the anchor block
because the reader re-resolves its last anchor after recreation; the offset
within that block is re-applied as a fraction of its new height and is
approximate (emulator: the block stayed first across landscape and 1.5x font).
Fingerprints only detect change; they are not identities.

`NavigationSession` (pure `:core`, exposed in `SourcesState.session` for #7)
holds visits oldest first; the last one is displayed and empty means closed.
Each visit stores its URL, identity, fragment, whether that fragment is still
pending, and its own position, so the same document can appear twice with
different positions. Explicit openings (URL entry, recents, picker, VIEW/Share)
start a new root (owner decision); the previous document keeps its per-document
position. In-app Markdown links and in-document `#anchor` links push a visit.
Back (button and predictive gesture, through a `SourcesScreen` back callback
that forwards Back it does not handle) restores the previous
visit's own position, never its original fragment; Back at the root closes the
document once the closed state is persisted, so a restart shows the home screen.
Before navigation, a completed Back clears an active block-local text selection
and its toolbar by clearing selection focus; a cancelled predictive Back leaves
both untouched. The drawer still handles Back first (D-009). Selection is checked
through the snapshot-aware Copy item of the reader's read-only text context menu,
not focus alone: focus can remain after a tap or Copy has already cleared the
selection. The observer retains the data provider while the toolbar is temporarily
hidden, so dragging a selection handle does not enable document navigation.
LazyList keeps the focused block composed while it is offscreen, so a selection
would outlive scrolling it away. The list item holding it is recorded once per
selection, when its toolbar is first shown (a later re-show may carry stale
on-screen bounds), and selection focus is cleared once that item leaves the
visible items; the next Back then navigates. This is a deliberate trade-off:
scrolling the block back does not restore the selection. Clearing waits while the
toolbar is hidden, so a selection-handle drag (or auto-scroll during it) that
moves the block out of view does not clear the selection mid-drag. Because a
scroll may also hide the toolbar first, Back checks the recorded item itself: a
selection whose block is out of view is cleared and the same Back navigates, so
an invisible selection never takes an extra Back.
`TextContextMenuProvider`, its composition local and `TextContextMenuKeys` are
public, non-experimental APIs in the pinned Compose Foundation 1.11.4; only reader
text is wrapped, leaving drawer and source-entry text fields unchanged. The
composition local is null at app level in production: foundation installs its
platform toolbar provider inside each `SelectionContainer` through internal API.
When no ancestor provides one, the reader hosts it with an outer
`SelectionContainer { DisableSelection { … } }` and wraps that, so the platform
toolbar (Copy, Select all, text processing) is unchanged. Tests must cover this
production path without injecting a provider. No
navigation/checkpoint writes occur for selection dismissal. (#36)
Back while a load or in-document link push is pending (including an initial load
from home) cancels it instead of popping and re-persists the displayed stack; a
new navigation that replaces a pending one does the same before it starts, so a
replaced push or close whose write already landed is overwritten. The displayed
stack is re-persisted only once a stack was shown (or the restore found none):
a cancelled or replaced start-up restore, including loads replacing each other
before anything is shown, keeps the persisted stack. (If such a load had already
written its own new-root stack before it was itself replaced or cancelled, that
explicitly opened stack stays persisted.) Back during a start-up restore cancels
the restore and stays in the app on the home screen (owner decision); the next
Back leaves the app. A pending root close, or a
pending return to an earlier visit of the same document, is not cancelled by a
repeated Back, so pressing Back twice to leave stays closed. Back
that reaches the home screen (a predictive gesture started while a start-up
restore was loading is still delivered after the handler is disabled) is not
consumed: it is forwarded, on the next main-loop turn, to the next Back handler,
normally the system default, so the gesture leaves the app as on any home screen.
The forward is skipped if the callback was removed, its owner is below STARTED
or the last composed `enabled` value is true again (a document was shown
meanwhile); the callback then restores its own enabled flag from that last
composed value rather than waiting for the next recomposition.
In-document link pushes, returns to an earlier visit of the same document and
closes keep the displayed document's attention and permission notices and show
no progress indicator. The stack is
capped at 100 visits, dropping the oldest. App restart rebuilds the whole
persisted stack (not a new root) with each visit's position.

A new visit starts from the document's saved per-document position. An explicit
`#fragment` overrides it once; when it matches nothing, the saved position or the
top is used and a short snackbar notice names the missing section. Either way
the fragment is then marked applied and never re-applied to that visit.

Durability: Room schema v2 adds `navigation_visits` (the stack ordered by
`ordinal`, positions in nullable `position_*` columns) and `reading_positions`
(latest position per document identity) through the explicit `MIGRATION_1_2`;
#5's tables are unchanged and there is no destructive fallback. Every
navigation action writes the whole stack before it is displayed. Scroll
positions update the visit and its document at most every 400 ms while
scrolling, immediately when scrolling stops, and on lifecycle stop. All
reading-state writes, and per-document position reads, go through one ordered
writer, so an earlier write never lands after a later navigation and a reopening
never reads a position older than a queued checkpoint. Removing/clearing recents keeps saved positions.

The reader's defaulted `initialPosition`, `onInitialTarget` and
`onPositionChange` parameters (owner-approved) apply a found fragment, else the
saved position, else keep the top, once per opening token, and report the
outcome. Positions are emitted only afterwards, so loading never overwrites a
saved position with the top; callbacks are captured per token, so a stale
document cannot report into a newer visit. New text for the same token
(refresh) re-resolves the last position against the new text. (#6)

**D-009 Reader chrome and system navigation** — Reading has no app toolbar or
document header. The status bar remains visible with theme-appropriate icons;
safe drawing insets protect text and controls. Navigation-bar handling depends
on the Android navigation mode (owner-approved deviation from "only the top bar",
[#7 owner decision](https://github.com/stop-cran/md-reader-android/issues/7#issuecomment-7655975959)):
- **Button navigation (3-button/2-button)**, detected by a non-zero tappable-element
  inset ignoring visibility on any side: while a document is open, request
  navigation-bar hiding with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`; a system swipe
  reveals the bar transiently, and Back works from the revealed bar.
- **Gesture navigation** (no tappable inset): keep the thin gesture indicator
  visible. Hiding it puts the window in immersive mode, where SystemUI disables
  edge-swipe Back (`isBackGestureDisabled`) until bars are revealed; emulator
  evidence in #7.

On home, the navigation bar is always shown. The mode is re-read from insets, so
switching mode while the app is open takes effect. Android controls whether/when
a bar is actually hidden. Do not promise permanent hiding or disable system navigation.

The only drawer-opening swipe region is a 48 dp-wide, 96 dp-tall handle centered
on the physical left edge of the safe reading viewport in both LTR and RTL
layouts. The marker, drawer side and system gesture exclusion stay on that
same physical edge; reader and drawer contents retain their layout direction
(#39). A rightward swipe that starts
inside it, passes touch slop with horizontal dominance before the long-press
timeout, opens the drawer; only that claimed swipe is consumed. The detector
observes the Initial pass without consuming, so taps (including links),
long-press/selection and vertical scrolls starting in the handle reach the
reader. The visual marker is 4 by 48 dp. Only this bounded region requests system gesture
exclusion, below Android's 200 dp vertical exclusion budget; the rest of both
edges retains Back. The handle has no touch target; it exposes an accessibility
click action named "Open reader menu"; the drawer provides a 48 dp minimum Close
menu icon button (Material close icon, content description "Close menu", #75). Material's drawer gestures are disabled while closed (no
full-width opening swipe) and enabled while it is open or opening, so scrim taps
and swipes dismiss. Back closes the drawer, including during its opening
animation, before the source screen's existing navigation handler can pop/close
a visit. The open drawer survives recreation; only a new opening token or
document identity closes it. The drawer and its scrim span the whole window;
only the reading viewport (and so the handle) keeps to the safe-drawing area,
so a closed drawer is fully off-screen in every orientation and never peeks
into a start-side cutout or bar inset (#78). The sheet is 90% of the window
width, at most Material's 360 dp drawer width, and pads its content by the
system-bar and cutout insets of its left and vertical edges only; its right edge
lies inside the window, so a right-side cutout or navigation bar never narrows it. Physical-phone sizing/tuning remains #10.

The scrollable drawer contains heading levels/TOC, slider, editable source line
and percentage, System/Light/Dark theme, justified/left paragraph alignment,
System/Portrait/Landscape screen orientation (#76), recents and URL/file
actions. Drawer styling follows Material 3 (#75): section headers use Title
small in on-surface-variant with heading semantics; Theme, Paragraph alignment
and Screen orientation are radio groups of 56 dp rows whose whole row is the
selectable radio target (the reusable `ChoiceRow` in `DrawerItems.kt`). The
current section is the last heading at or above the reader's first visible block
(`MarkdownDocument.headingIndexAt`). At the end of a scrolled document the final
headings can never reach the top, so there the latest drawer jump target (Contents
or Go to) counts while it is still visible, and otherwise the last visible block
does. A user scroll of the reader clears that jump target, so the highlight then
follows the reader again (#78): a drag, even one that cannot move the list at the
end, or any other scroll in progress (TalkBack, keyboard, mouse wheel) not started
by the jump. The reader's own instant repositioning (restoring its position after
recreation or a refresh, a relayout) keeps it, so a jumped end-of-document
section stays highlighted across rotation. Its contents entry gets a navigation-drawer-item style
secondary-container indicator and, when not fully visible on opening, is
scrolled to a third of the drawer height. That scroll may move the drawer header
(title, Close icon, status) out of view; scrim tap, swipe and Back still close the
drawer, and scrolling up restores it (accepted tradeoff, PR #77 review). The
reveal runs once per opening (and per new text while open); after activity
recreation (rotation, orientation setting) the drawer's saved scroll position
wins instead, and is applied once the contents are parsed again so the shorter
unparsed list cannot clamp it (#78). Contents entries are a custom surface
with a 56 dp minimum height that grows with wrapped titles at large font scales;
deeper heading levels indent the label, not the indicator. All drawer rows share
one leading inset (#78): list items sit 12 dp from the sheet (Material's drawer
item padding) and their content starts 16 dp further in, so section headers,
notes, Contents labels, radio buttons, list-item icons, Go to fields and
dividers line up. Sources, Open URL / manage recents, File and each recent
document are Material 3 list items with a leading icon; a recent shows its web
address, or "On this device", as a single left-to-right supporting line (also in
RTL): an `http://` marker for HTTP, the authority with any port, then the path
and query. The address is shown in its ASCII form, so bidi and other format
characters are percent-escaped and cannot reorder it. The marker and authority
are measured first; an authority too long on its own loses its start, so the
registrable end of the host stays visible; only the path is shortened in the
middle.
Go to line and Go to percentage are tonal buttons beside their fields, centered
on the outline, and wrap below the field (end-aligned) when the field would be
narrower than 120 dp times the font scale, so the floating label stays on one
line at large text (#78 emulator pass); the keyboard's Go action does the same jump, and range
errors show below both. Drawer metadata is parsed off the main thread on
first drawer use and cached per document text, so reopening does not re-parse;
a text change cancels the pending parse coroutine. The parser itself is not
interruptible: superseded parses run to completion on the background dispatcher
(several may overlap after rapid refreshes) and their results are discarded.
Parse failures are logged and shown. TOC jumps to the heading block
directly (including empty slugs); go-to uses `ReadingPositions.atLine` or
`atFraction`, displays `lineOf`/`fractionOf`, and reuses the reader's internal
`scrollToBlock` helper with its measured intra-block fraction. `scrollToBlock`
rounds the pixel offset up (less a 0.01 px float tolerance) and the drawer reads
the offset with a 0.02 px lift, so a line jump inside a multi-line block reads
back as the same line. No new reading
state or navigation stack is introduced: the hoisted list reports checkpoints
through #6's existing per-visit callbacks. TOC/go-to changes position within the
current visit; recents and URL/file actions remain explicit new roots.
Reject out-of-range/malformed line/percentage input visibly, without navigation.

System theme, justified paragraphs and System orientation are defaults. Settings use application
preferences, read synchronously on the main thread when the settings owner is
created (three small keys), so the first frame and its Back handlers use the saved
theme with no loading gap; unknown or wrongly typed values fall back to
defaults. Writes are ordered in the background and published only after a
successful commit; write failure is logged and reported through source operation
details. All settings survive activity/process recreation. Theme follows the
system only when System is selected. Orientation maps to the activity's
requested orientation: System → `UNSPECIFIED` (the behavior before #76),
Portrait → `SENSOR_PORTRAIT`, Landscape → `SENSOR_LANDSCAPE`; the sensor
variants allow both sides of the forced orientation. It is applied in
`onCreate` before the first frame, so a saved choice does not rotate the content
after it appears, and again whenever the setting changes; both come from one
lifecycle-scoped collector on `Main.immediate`, outside composition, so a change
does not wait for a Compose frame. A change can recreate
the activity, which keeps the reading position and navigation state like any
rotation (D-008). With target SDK 36, Android 16+ ignores orientation requests
on large screens (smallest width ≥ 600 dp); phones honor them. (#76)
ViewModels are created with the activity's own Application, taken from its
creation extras (`MainActivity.defaultViewModelProviderFactory`), never from
the process-wide `AndroidViewModelFactory.getInstance` singleton, which keeps
the first Application it saw. Production has one Application per process, but
JVM tests create one per test, and a stale one binds settings and sources to an
earlier test's preferences and database. (#76)
Source details and recents management
remain in the existing Sources sheet; normal reading has no persistent source
notice, while loading/error/permission attention stays discoverable. (#7)

**D-010 GitHub link resolution and folder listings** — Pure `:core`
`core.github` resolves every link of the displayed document against its
identity into exactly one of: same-document anchor, in-app URL, external URL, or
an unresolvable reason that is shown (never silently dropped).
- GitHub documents and folders resolve like GitHub's renderer within the same
  repository and ref: relative to the document's folder (a folder listing,
  including its embedded README, resolves relative to the folder itself),
  root-relative `/x` from the repository root, `.`/`..` segments, query
  dropped, fragment kept raw. Each segment is percent-decoded once as strict
  UTF-8 (raw spaces and non-ASCII accepted); malformed escapes, encoded dot
  segments or separators, control characters, backslashes and `..` above the
  repository root are unresolvable. `.md`/`.markdown` targets open in-app as
  blob URLs, targets ending in `/`, `.`/`..` or without an extension are folder
  candidates (tree URLs), other files open externally as github.com blob pages.
  In-app URLs carry the ref as one encoded segment (`feature%2Fx`), so they
  re-resolve to the same identity; external URLs keep GitHub's unencoded form.
- Absolute HTTP(S) links: GitHub tree URLs and repository roots (two path
  segments, excluding reserved github.com pages such as `features` or `orgs`)
  open in-app as folders; Markdown paths open in-app (D-007); other pages,
  including non-Markdown GitHub blobs, open externally. `//host` links are
  HTTPS. Credentials and other schemes (`javascript:`, `file:`, `content:`,
  `mailto:` …) are unresolvable. Web documents resolve relative links with
  RFC 3986 against their URL; local documents do not resolve relative links yet.
- Long-press copies the URL a tap opens: the in-app or external URL, the
  document's URL plus the fragment for a same-document link, or the raw target
  when it is unresolvable.
- Folder identity is `github-tree:<owner>/<repo>/<encoded ref>/<encoded path>`
  (empty path at the root; owner/repository lowercased, ref/path case kept),
  alongside #5's `github:` document identity. Like D-006, a folder needs exactly
  one ref/path split confirmed by the contents API (each split is one
  unauthenticated request that also returns the listing); a repository root
  uses its default branch, and its root URL becomes an alias. The root alias
  keeps the default branch of its first opening, and refresh revalidates that
  branch; a later default-branch change is not followed (branch tree URLs are
  unaffected). A root URL that the
  API does not know as a repository (an unlisted github.com page) opens
  externally. When the only
  match is a file, it is opened externally instead (a one-shot request in
  `SourcesState.externalLink`, checked for cancellation so a replaced or
  cancelled load never opens it), with no navigation change. Ambiguous or missing
  splits are errors. A trailing-slash folder URL reopens its slash-less saved
  copy offline, and opening a saved folder through a new alias publishes the
  listing just fetched rather than requesting it again, unless that would
  replace a complete saved copy with an incomplete one (then the saved copy
  opens and refreshes).
- The listing is generated Markdown: a bold (non-heading) title, so the README
  keeps GitHub's anchor slugs, repository/ref/path line, `../`
  for subfolders, folders first then files (case-insensitive name order), a
  notice for omitted entries, a notice when GitHub's 1,000-entry contents limit
  may have truncated it, then a rule and the first Markdown README
  (`README.md` preferred) fetched from raw GitHub, or a notice when it is not
  valid Markdown text, fails to download or would exceed 10 MiB. Entry names are
  untrusted: empty, `.`/`..`, `/`-containing, control- or format-character
  (bidi, zero-width; classified by code point, so supplementary ones such as
  U+E0001 count), duplicate or
  path-mismatched entries are omitted, and every ASCII punctuation character in
  displayed text is backslash-escaped. The folder title (also the saved
  document title), repository, ref and path cannot be omitted, so their control
  and format characters are shown as U+FFFD; links still use the location.
  All listing links are absolute github.com
  URLs built from validated names; the listing has no images.
- Folders are stored like documents (no Room change): the generated bytes are
  published with the listing response's ETag, so offline reopen, recents and the
  failed-refresh-keeps-copy rule (D-006/D-007) apply unchanged. `downloadUrl`
  is the raw directory base ending in `/`, so the README's relative resources
  resolve where it lives; refresh instead requests the contents API derived
  from the identity, with `If-None-Match`. A README that fails temporarily
  (network or HTTP error) makes the listing incomplete: it is saved without
  validators on first open, so the next refresh fetches it in full, and on
  refresh it never replaces a complete saved copy (the refresh reports the
  failure). Permanent README outcomes (not text, too large) are complete.
  Completeness is not stored separately: a saved listing without validators
  counts as incomplete. The contents API sends an ETag with every listing, so
  this only misjudges a complete listing served without validators; such a copy
  is refetched in full and may be replaced by an incomplete listing until the
  README downloads again. An explicit flag would need a Room migration for that
  self-healing case, so it is deliberately not added (#48).
- HTTP 429 from the GitHub API reports the request-limit message (60 per hour
  unauthenticated); 403 reports a refusal that is usually that limit. Both keep
  saved copies. Each GitHub document or folder link that is not saved costs one
  Contents API request per legal ref/path split; documents no longer make
  separate commit requests (#43). No session ref cache or base-ref shortcut
  skips candidates, so previously seen refs do not change split uniqueness.
  Repository-root branch discovery and raw document/README downloads are
  unchanged. (#8)
- Folder opening and refresh are cancellable. Branch discovery, Contents
  candidates and README downloads use the transport's cancellable request, so
  cancelling the load (for example by navigating away) closes the in-flight
  request, issues no further request and publishes nothing; a cancelled README
  transfer is not reported as an unavailable README. The transport's
  cancellation limits in D-011 also apply: a request can still wait for DNS or
  an in-progress connection, and a stalled body read on Android may last until
  the read timeout. Any failure of a cancelled request is reported as
  cancellation. Ordinary document downloads are unchanged. (#60)

**D-011 Bounded offline raster images** — Image preparation is a separate,
cancellable job after document display, never awaited by navigation or position
restoration. Parse CommonMark image targets, including tables and nested
containers; do not fetch raw HTML images. Resolve against the source's verified
download URL with standard URI resolution (including a trailing-slash folder
base), without changing document identity or interpreting GitHub refs again.
Only HTTP(S), without credentials or invalid ports, is supported. HTTPS bases
cannot embed HTTP images; redirects share the document transport's five-hop,
no-downgrade, safe-scheme/authority checks and exact declared-length validation.
Local relative images, SVG, GIF and animation are not supported; alt text remains
visible for unsupported, missing or failed images. Absolute remote raster images
in local documents are supported. (#9)

The first 32 distinct original image targets are eligible (duplicates share a
slot); the completeness denominator includes all distinct targets, including
unsupported and over-limit ones. Automatic opening fills missing copies only;
Sources shows "N of M images offline", individual errors, the count-limit notice,
and Retry / refresh images. Retry refreshes eligible targets but keeps existing
copies on any network, type, decode, size or publication failure. For unchanged
Markdown and image base, retry preserves the displayed count, copies and errors
while loading, keeping the same Retry control in place as results arrive. All
saved copies are exposed before network attempts, so one missing image cannot hide
later offline copies. Targets resolving to the same URL (for example `a.png` and
`./a.png`) are fetched and published once and updated together, so a refresh never
leaves one alias pointing at a removed predecessor. A new document, changed text
or changed image base cancels old preparation. Cancellation disconnects the active image
connection and is checked after connecting, before waiting for response headers.
It can still wait for DNS or an in-progress connection/handshake. Disconnect is
verified to unblock a stalled body read only for a close-delimited body on the
host JDK; for Content-Length or chunked bodies there, and on Android's
`HttpURLConnection`, it is unverified and a stalled read may last until the 15 s
read timeout. Each image request has a 60 s transfer deadline, measured from
the start of the request and shared across redirects, but checked only before
each body read. An in-flight read is not interrupted when the deadline expires.
It can overrun the deadline while waiting for the 15 s socket inactivity timeout.
That timeout does not bound a complete body read: TLS record or chunked framing
can require multiple socket reads within one body read, each with its own
inactivity timeout. No hard total transfer-duration bound is claimed.
DNS, connection/handshake, response headers and redirects are not interrupted
by the body-read deadline check. (#62)
A late response is checked for cancellation before publication and cannot update
a newer UI. (#49)

Each response is streamed to at most 2 MiB, and must have both an allowed MIME
type and matching decoder-detected PNG, JPEG or WebP type. Bounds are checked
before decoding: each side at most 16,384 pixels and at most 32 megapixels.
Power-of-two sampling bounds the decoded bitmap to 512 by 512 (at most 1 MiB
ARGB); decoding and file reads run off the UI thread. Only visible lazy-block
images are decoded for display. Decoding is serialized and decoded bitmaps are
shared by stored file (immutable names) through a 48 MiB LRU cache, so repeated
occurrences of one image retain a single bitmap. Every inline image reserves a fixed 120 by 80 sp
slot before decoding; neither success nor failure changes block geometry, so
image arrival cannot invalidate a restored block fraction. Large font sizes
scale the slot as they do surrounding text; original intrinsic dimensions are
not used for layout.

Persistence is independent of Room: `filesDir/images` contains immutable UUID
byte files and SHA-256-URL-keyed per-image manifests. Bytes are written and synced
before rename, and the image directory is fsynced after that rename so a pointer
never becomes durable before its bytes' name. The manifest is then written and
synced to a `.new` file and moved over the old one with an atomic replace; the
image directory is fsynced again before readback and deletion of superseded
bytes (#44). Use Android `Os.open` with `O_RDONLY`, `Os.fsync`, and `Os.close`
in `finally` (a close error after a sync error is attached as suppressed): these
public APIs are available since API 21, below our min SDK 26. This explicitly
syncs a directory on Android/Linux rather than relying on host-specific
`FileChannel` directory behavior. A directory open, sync or close failure during
publication is reported as an I/O error, with no best-effort fallback. Before
the manifest move, the failure deletes the unpublished bytes and keeps the old
pointer. After the move, there is no rollback of the already-live manifest: both
the new pointed-to bytes and the predecessor are retained, and the reader reports
the refresh error but switches to the live new copy, because a later publication
may remove the now-unreferenced predecessor. Later cache reads use the live new
pointer. Unreferenced images are deleted only after a successful
directory sync, at startup and at the start of each publication; if that sync
fails, the store logs it, keeps the orphans and still opens, so a persistently
failing sync never hides saved copies. Orphans then count against the byte budget
until a later sync succeeds. Cleanup follows whichever manifest survived. Tests
inject directory sync on the Windows host to verify sync/move/sync/delete
ordering and failure handling, plus shadow `Os` on API 26 and 35 to check errno
conversion and descriptor closure. These do not establish device-filesystem
behavior or survival of actual power loss. Startup recovers legacy atomic backups and removes
orphan/temporary files. Disk operations are serialized; network waits are not.
Per-document accepted bytes are capped at 16 MiB. The whole store, including
metadata and in-flight publication, is capped at 64 MiB and 512 entries, evicting
oldest-published unpinned copies first; all eligible URLs of the current
preparation are pinned. A replacement needs room for old and new copies together,
otherwise it fails and retains the old one. Eviction can make older documents
incomplete; their next open recomputes completeness and refills missing images
when online. Removing recents does not remove image bytes. (#9)

## Invariants

- `:core:check` rejects Android dependencies/imports and succeeds with SDK variables pointing at a nonexistent directory.
- CI **Build** runs `detekt :core:test testDebugUnitTest assembleDebug lintDebug assembleRelease`; **Core (SDK-free)** runs `-PcoreOnly :core:check`. Android lint errors fail and the Detekt baseline starts empty.
- Release uses R8/resource shrinking; absent `keystore.properties` yields unsigned output. An invalid supplied signing configuration or failed git revision lookup fails visibly.
- Parsing, anchor IDs and source mapping remain pure JVM; no Compose or Android
  types cross into the Markdown domain model.
- Raw HTML and image/link targets never execute or initiate network access in the
  reader. Routing belongs to its caller.
- A pre-long-press drag on a link scrolls without following or copying; a link
  tap follows its callback once, and long-press copies rather than follows.
- Selection is block-local and begins on long-press, not quick double-tap.
- Reading positions are source anchors with fractions, never pixels; changed text
  resolves to the saved duplicate ordinal when the copy count is unchanged (the
  same copy unless copies were added and removed in equal numbers), else the copy
  nearest the projected line, then falls back to the source-line percentage.
- Each back-stack visit has its own position; Back at the root closes the
  document and the closed state is persisted. Every navigation action is
  persisted before display; scroll checkpoints lose at most 400 ms.
- Room migrations are explicit and the schema is exported; no destructive fallback.
- Every reader link resolves to an anchor, in-app URL, external URL or a shown
  reason; relative GitHub links never leave their repository and ref.
- Generated folder listings contain only escaped names and absolute github.com
  links built from validated names.

<!-- Filled by later items. Planned areas, from REQUIREMENTS.md agreed refinements: -->
