# Riyal — context for working on this repo

Riyal is an Android expense tracker for **Oman** that builds its records from the bank
SMS already in the inbox. Kotlin + Jetpack Compose (Material 3), bilingual (English and
Arabic, RTL), light and dark. Package `com.alyaqdhan.riyal`. GitHub: Alyaqdhans/Riyal.

## Ground rules from the owner

- **Branch per version.** Work for a release goes on a branch named after it (`1.8.0`),
  cut from `master`. The owner merges it. Don't push or open PRs unless asked.
- **No attribution in commits.** No `Co-Authored-By` or similar trailers. Commit style:
  `area: a plain-English sentence` subject, and a body that explains *why*.
- **No real data in commits, changelogs or code.** The repo is public. Nothing from the
  owner's or testers' messages, exports or screenshots goes into a commit message,
  CHANGELOG.md, a comment or a test: no message text, masked names, amounts, balances,
  account digits, references or shop names. Explain with made-up data in the same shape
  ("accepted for AAAA####BBBB", "OMR 10.000", "007 ###### 00470", "at Example Cafe"). SMS
  exports and screenshots are never committed.
- **Release notes are a summary, shaped like YTDLnis's.** The GitHub release body (which
  the app's Changelog page shows) is not CHANGELOG.md: `# What's Changed`, then a `##`
  heading per headline feature with a short paragraph in plain words, then `## Other
  stuff` with one line per smaller change or fix, and last `**Full Changelog**:
  https://github.com/Alyaqdhans/Riyal/compare/<previous tag>...<new tag>` with the real
  tag names (`gh release list`; recent ones are `V1.8.1`). Anything that costs the user
  something - a wipe, a permission, an uninstall - gets the first section. A hotfix is
  `# Hotfix` and its bullets. Written to `release/Riyal-vX.Y.Z-notes.md` (gitignored).
  Then the same notes in Arabic after a `<!-- lang:ar -->` line: the update prompt,
  Updates and Changelog show the part in the app's language (`Release.notesIn`).
- **Keep release notes short.** The owner wants them read at a glance: a few headline
  sections of one or two sentences each, and Other stuff bullets of a few words. Say what
  changed for the user. What was updated underneath (Material 3, Kotlin, Gradle, a
  library) is welcome as one Other stuff bullet with the new versions; how a change was
  built stays in CHANGELOG.md and the commits.
- **Never run an emulator.** Verify with `assembleDebug` + unit tests. The owner tests on
  a real phone from Android Studio, where the debug build installs beside the real app.
- **Native components only.** Use stock Material 3 parts (`ListItem`,
  `HorizontalFloatingToolbar`, `SwipeToDismissBox`, `ModalBottomSheet`, `AlertDialog`,
  chips, `FloatingActionButton`) and real libraries (Vico for charts, Markwon for
  release notes, as YTDLnis draws its own, LazyColumnScrollbar for the scroll thumb).
  Every vertical scroll on a tab or a page sits in `ScrollThumb`
  (`ui/compose/ScrollThumb.kt`), with `bottom` set to whatever floats over its foot
  (`toolbarSpace` on a tab), and size it through the wrapper, not the list. A sheet's or
  a dialog's list has no thumb: the owner wants none on anything modal. Don't
  hand-draw widgets. Wavy progress indicators stay
  wavy components with `amplitude = 0` (`FlatWheel`/`FlatBar` in
  `ui/compose/Indicators.kt`), except `ScanBar` and `SiftBar`: the owner wants a scan's
  bar, and the bar over Needs review and Needs a category that fills as the pile is
  worked through, to keep their wave. A goal's bar (`StillWaveBar`) keeps its wave too,
  standing still (`waveSpeed = 0.dp`).
- **Pages are activities, each with its own `res/layout`.** The phone's own transition
  plays between them (the owner's MyBattery app is the reference). Never set a window
  animation or `overridePendingTransition`. The five tabs are fragments that stay built
  once made (the rest are built while the app is idle, after launch); a switch only
  slides two already-drawn views sideways in the toolbar's order
  (`MainActivity.openTab`), so the highlight and the slide start on the same frame.
- **No decorative motion.** No pop-in or bounce on content, and `MotionScheme.standard()`.
  Charts use `animationSpec = null, initialAnimationSpec = null`. The owner's exceptions: the tab
  slide, the tabs of Lists, Analysis and Transactions (a `HorizontalPager`: a tab slides to its page, a
  finger drags between them), the swipe tours (the first time Transactions or Lists is seen, one row
  opens by itself under a tooltip saying what its swipe uncovers: `SwipeTour`, shown only
  while the tab is in view, `LocalTabInView`), and every dialog's pop-in with a quick close (`ui/compose/DialogPop.kt`: put
  `Modifier.popIn(pop)` on the dialog and send every way of closing it through
  `pop.leave { … }`). Bottom sheets keep their own slide. And headline figures roll their
  digits (`MoneyText(roll = true)`: odometer wheels after firePOS's NumberFlow with its
  `continuous` plugin, places paired from the right so a figure grows leftwards): in from zero only
  on app start and when a scan or refresh lands (`Rolls`), never on a tab switch or scroll;
  and to every new value while on screen. Home's net,
  pills and budget left, Analysis totals, Accounts balances. List rows never roll.
  Analysis's category wheel fills clockwise with the same timing each time its tab is
  shown (`LocalTabShows`), on a scan or refresh, and when its slices change.
  Setup's last step: a tick that draws itself, then the app opens on its own after 2 s.
  The app opens on `LaunchSplash` (after firePOS's splash): the rial sign traced as a
  line, looping until the store has loaded (`vm.storeReady`), then filled, then lifted;
  the system splash has no icon so the two read as one. Home's figures roll as it lifts
  (`Rolls.replay`), and the launch scan and building the other tabs wait for the roll.
- **Out and in side by side, the rest under them.** A `ConnectedChoice` of kinds puts
  Expense and Income on one row and the third answer (Transfer, Not a transaction) on
  the row under them, with `perRow = 2`, in every language.
- **What is folded opens under a details row.** Anything shown only now and then (a
  merged place's names, what Review dismissed, the empty categories, the rest of a budget,
  a backlog row's records) sits in a `Disclosure` (`ui/compose/Disclosure.kt`): a list
  item with a count and a chevron that turns as the content slides down out from under
  it and back up. In a lazy list it is one item. Never a Show/Hide or Show all/less
  button beside a title.
- **Search is a button that grows into the field.** Anything searchable has
  `SearchTitle` (`ui/compose/Search.kt`) as its title, a top bar's or a sheet's: a search
  icon at its end that, tapped, stretches from where it stands across the title into
  Material's pill search field (the icon stays put, now the field's), keyboard up, with a
  close button at its start; Back closes it, but only while its tab is in view. Never a
  fade between the two, and never a text field always on the page. Searched now:
  Transactions (`Stats.search`: what a row says, or its amount), Analysis's Places, every
  Lists tab, the currency picker and the exchange rates.
- **Notices follow the theme, and the app.** Snackbars show through `NoticeHost`
  (`ui/compose/Notice.kt`), never a bare `SnackbarHost`: Material draws them in the
  inverse colours (light over a dark theme, dark over a light one), and the owner wants
  them in the theme's own, so they take its highest surface. There is one notice for
  the whole app (`Notices.state`, shown from `Notices.scope`): MainActivity hosts it
  above the toolbar and `PageActivity` over every page, so a notice raised anywhere
  shows wherever the user goes and its Undo still answers. A screen never hosts its own.
  It swipes away either way. Material 3 has no newer notice component.
- **One filter, everywhere.** Accounts and categories are chosen once for the app
  (`vm.filter`, `RecordFilter`): the same filter button (`FilterButton`) on Home,
  Transactions and Analysis opens the same `FilterSheet`, and each screen shows what it
  holds as chips to take off (`ActiveFilters`). One account chosen narrows the figures to
  it (`oneAccount`), transfers included. Home's budget and goals cards are plans for
  everything and ignore it; Transactions' kind chips are that list's own. The dates are
  one choice too (`vm.slice`): Home, Analysis and its Places show the same period.
- **Choices of dates are tiles** (`ui/compose/Presets.kt`: `PresetSheet`/`PresetGrid`),
  never a plain list of words. Each tile says what it covers, and all tiles are one size.
- **Exact versions.** `androidx.compose.material3:material3:1.5.0` with
  `@OptIn(ExperimentalMaterial3Api / ExperimentalMaterial3ExpressiveApi)`. Use its
  current APIs: `ListItem(onClick | checked/onCheckedChange, …) { headline }`,
  `rememberBottomSheetState(initialValue = SheetValue.Hidden)`,
  `SelectableDropdownMenuItem` for a menu choice, and `ToggleButtonDefaults.shapesFor` /
  `colors` instead of the deprecated forms. The owner raises it when asked; 1.5.0 is the
  stable release, on stable Compose.
- **Every string in both languages.** `res/values/strings.xml` and
  `res/values-ar/strings.xml` must keep the same names and placeholders, with Arabic
  plurals given all six forms. Never hard-code user-visible text. A label in a tight
  space (a swipe's action, a small tile) keeps its Arabic about as long as its English
  (إلغاء الأرشفة, لا مقارنة); where there is room, the clearer phrase stays, as a word cut
  to fit can lose its meaning.
- **Money shows signs, not codes.** Show amounts with `MoneyText` (one amount) or
  `MoneyAwareText` (a sentence containing `Money.format` output). These draw the
  currency's own sign; the new Omani rial sign comes from firePOS's path data.
- **Icons match the weight of their text.** An icon beside text is drawn with strokes as
  thick as the text's: `MatchedIcon(res, style)` (`ui/compose/SignGlyph.kt`), which
  measures the font's stem and thickens or thins the icon to it, as the currency signs
  are. Material Symbols are cut at one weight, so a plain `Icon` beside a Medium label
  reads thinner than the label. Older screens still draw plain `Icon`s; bring each over
  when touching it.

## Build and test

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio1\jbr'   # java on PATH is Java 8
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --console=plain
```

- AGP 9.5.3 with built-in Kotlin 2.5.0 and the Compose compiler plugin; Gradle 9.8.2;
  compileSdk and targetSdk 37, minSdk 29. AGP only asks for KGP 2.2.10; the Compose compiler plugin's
  Kotlin BOM raises it, so `kotlinComposePlugin` is the Kotlin the app compiles with.
- Libraries must be built for that Kotlin or older (2.5.x). A library on a newer Kotlin
  means raising `kotlinComposePlugin` first.
- Count the tests in `app/build/test-results` rather than trusting the exit code alone.
- The build is kept free of warnings: compiler, Gradle (`--warning-mode all`) and
  `:app:lintDebug` (0 issues). A string whose number counts nothing after it carries
  `tools:ignore="PluralsCandidate"`; a count of things takes a plural or goes after
  the words.
- A debug build is never behind a release, so its update prompt never opens by itself:
  long-press a release in Settings › Updates › Changelog to open the prompt for it.
- JitPack is a repository only for LazyColumnScrollbar, which publishes nowhere else;
  `settings.gradle.kts` keeps it to that group.
- Release steps, signing and the keystore history are in [RELEASE.md](RELEASE.md).
  Changes go in [CHANGELOG.md](CHANGELOG.md).

## Map

| Where | What |
| --- | --- |
| `core/Money.kt` | Integer minor units (baisa); `format` writes "OMR 12.500", which `MoneyAwareText` turns into signs |
| `core/Currencies.kt` | Currency registry: flag, name, sign vector, placement, rial value (pegged or editable), `convert` |
| `core/Prefs.kt` | SharedPreferences: scan range, setup state, update channel, FX overrides, excluded senders |
| `core/Verbose.kt` | In-memory log of every decision the scan makes (Settings › Activity log) |
| `data/SmsReader.kt` | The one `READ_SMS` query; scans are manual or on launch, never in the background. `sendersAfter` is the only other look: who sent what is newer than the last message read, no bodies, when the app comes to the front, so Settings says "Up to date" only when it is (`vm.newMessages`) |
| `data/SmsParser.kt` | Pure extraction: amount, currency, balance, account tail, merchant. `parse` uses word cues; `parseAs` reads a message as a known direction. **Bump `VERSION` when parsing output changes** |
| `data/Learning.kt` | `Skeleton` (message → template key), `BalanceChain` (direction proven by balance deltas), `TemplateInference`, `Tutor` (setup questions + stopping rule) |
| `data/ScanEngine.kt` | One pass: read → decide (taught label > balance proof > proven template > words > learned words) → accounts → records (with FX conversion) → transfers → store |
| `data/Store.kt` | One JSON file, written atomically. Records, accounts, rules, labels, template stats, merged places (`PlaceGroup`, keyed by `UserRule.patternOf` so rescans keep them). **Bumping `SCHEMA_VERSION` wipes user data** |
| `data/SenderLists.kt` | Whether each sender is read, as the scan's sender gate decides (Settings › Lists) |
| `data/TemplateFields.kt` | Where a kind of message keeps its amount, balance and shop (`TemplateFields`), and `FieldInference`, which finds the amount and the balance from how the balance moves |
| `data/MoneySenders.kt` | Senders the gate leaves out, judged by what they send: `SenderEvidence` (messages, ones quoting a balance, balance proofs), carried across scans in `Store.senderEvidence` |
| `data/AccountDiscovery.kt` | Banks list, accounts proposed from messages, routing a message to an account |
| `data/Goals.kt` | A goal (an amount, what was put by and since when) and `Goals.estimate`: saved is that plus what came in and stayed since; the wait is the rest at the average net of the last full months, in days, months and salaries |
| `data/Repair.kt` | Settings' Repair: the inbox read again into a copy of the store (`Store(fileName = Repair.FILE_NAME)`) seeded by `Store.repairSeed` with only what the user decided, accounts carried over by id (`Store.adoptAccounts`), compared (`Repair.compare`) and put in place (`Store.replaceWith`) only on the user's yes |
| `data/TransferMatcher.kt` | Pairs an expense and an income across your own accounts |
| `data/Updates.kt` | **All network code**: GitHub releases list + APK download. `ApkInstaller.kt` hands the file to Android via FileProvider |
| `ui/MainViewModel.kt` | One VM for every screen, owned by `RiyalApp` (`Context.riyalViewModel`): scanning, setup flow, updates, edits |
| `ui/nav/Fragments.kt` | The five tabs (`Tab` in `MainActivity.kt`): fragments, each with its `fragment_*.xml` layout; hidden ones stay laid out but `INVISIBLE` |
| `ui/nav/Pages.kt` | `PageActivity` and every page opened from a tab (onboarding, setup, review, categories, a category, a place, lists, updates, changelog), each with its `activity_*.xml` layout |
| `MainActivity.kt` | The tabs, the floating toolbar (`HorizontalFloatingToolbar` + Add FAB), global dialogs (update prompt, manual add); sends a first run to `OnboardingActivity` |
| `ui/screens/*` | Home, Transactions, Analysis (with its Places tab, `PlacesScreen.kt`: spending by shop, searched by name, each opening its records), Accounts, Settings (tabs); Setup, Review, Updates, Changelog, Categories… (pages) |
| `ui/compose/*` | Shared pieces: `MoneyText`, `CurrencySheets`, `Indicators` (`CategoryWheel`, `ScanBar`), `Presets` (date tiles), `MenuChoice`/`ChoiceMenu` (Expressive menus with icons), `ConnectedChoice` (connected button groups), `SignGlyph` (currency signs, and icons through `MatchedIcon`, at the text's measured stroke weight), `ScrollThumb` (the thumb every scrolling list carries; it can be held and dragged, and its size follows how many items are on screen), `SwipeRow` (a swipe uncovers an action - a record's Archive/Remove, a list entry's Forget/Restore - and a tap on it confirms; `SwipeTour` shows it once; on `anchoredDraggable`), `UpdateUi`, `Sheets` (record sheet, manual entry, category chips), `BudgetSection` (Home's budget card under the net, and its editor), `GoalsSection` (Home's goals card under it, and its editor) |

## How a message is read (1.8.0+)

1. Sender gate: phone numbers, senders the user excluded, and non-bank senders are
   skipped (unless approved during setup or in Lists). What the gate leaves out is still
   looked at, never recorded (`MoneySenders`): a sender whose balance moves by exactly
   its amounts, or whose messages mostly quote an amount and a balance, is asked about
   (`vm.moneySenders`: Home, the setup's senders, Lists), because a wallet named for
   itself is otherwise never read.
2. `SmsParser.parse` extracts the facts. Messages with an amount but no direction words
   still get their facts through `parseAs`.
3. `Skeleton.of(sender, body)` gives the template key: masks, amounts, numbers and names
   set aside, including the shop after "at" whatever its case (ATM, POS and the like
   kept). Labels the user taught (stored in `Store.labels`) apply to every message with
   that key, and Review's "remember for similar" dismissals (`Store.muted`) use it too.
   A label can also carry an account (`TemplateLabel.accountId`), asked in Review when the
   sender holds none of the user's accounts: its messages route there, pass the "not your
   bank" check, and found no account for their sender (their observations carry it).
   Where a kind keeps its facts (`TemplateFields`, `Store.fields`, by template key) -
   which of its amounts moved (counted in the order the message quotes them,
   `SmsParser.amountChoices`), which is the balance after it, and the shop, found from
   the word right before it up to the word right after - wins over the parser's rules
   (`parse`/`parseAs(fields)`). The user shows it (Review's "Read it differently", the
   record sheet's "Read wrong?"), or `FieldInference` works it out: the pair of amounts
   that moves the balance by exactly the amount, two times or more and no other pair as
   often, kept only where the reader takes the kind another way. What the user showed is
   never replaced; fields are in the fingerprint and travel with the labels in a backup.
4. `BalanceChain` proves directions; `TemplateInference` marks templates with two or
   more agreeing proofs and none against as *proven*, and spreads their direction. A
   short scan merges a template's proofs with what earlier scans found
   (`TemplateInference.merge`: the most each way), never replaces them.
   `WordLearner` learns which words go with money out and in from the kinds already
   settled (proven templates, and taught labels at three times the weight), and reads a
   message nothing else settles and whose words named no direction - never a dismissed
   kind - when it is nine-in-ten sure with one firm word; less sure, its reading is the
   template's guess the setup asks to confirm. Rebuilt every scan, nothing stored.
5. Accounts follow the balance, not the digits. `BalanceChain` joins each message to the
   earlier one from the same bank whose balance it continues, and the joins make lines:
   one line is one account. A number is an account only when a line mostly quotes it and
   it recurs; other digits (the other party's account, references) route by their line.
   At a bank that quotes balances, a number quoted once only in messages without one is a
   reference too and founds nothing.
   An incremental scan reads back the newest stored records (`ANCHORS_PER_SENDER`) so a
   new message still finds its line. A full scan folds accounts proven to be such
   numbers into the real one (`AccountDiscovery.foreignAccounts`), and their digits stay
   as `Account.aliases`. No reading order is guessed for a masked number:
   banks write one account several ways (Bank Nizwa: "002########001", "001 ###### 00210",
   "001######00210"). The parser reports its digit groups, and
   `AccountDiscovery.resolveMaskedTails` settles which is the account across the bank's
   messages - numbers on one balance line, or runs sharing a group that never overlap in
   time, are one account, known by the group they all share (else the one no other account
   has, else the shorter). A number whose end repeats its start (refunds:
   "00210 ###### 00210") names no account, and within one bank an account quoted by under
   the main account folds into it unless it tops a balance line the main account never
   appears on, over the same months (`minorityFolds`). The account is always the end of a masked number; the digits
   before the mask (`accountHead`, "00210" of "00210 ###### 001") are the branch, and an
   account made from them folds into the one the end names.
6. Records are converted into the account's currency when the bank charged another, and
   the original is kept on the record (`originalAmountMinor/Currency`).
7. Each scan stores `TemplateStat`s, which the setup's `Tutor` turns into questions. Only a
   wrong kind counts against the reading; a category fix does not. Answers are kept, and
   stepping back to one replays the tutor from the answers as they now stand.

The scan fingerprint includes the parser version, skeleton version, labels, excluded
senders and FX overrides, so changing any of them makes the next scan re-read
everything. It holds the app's version code too, so every update reads the inbox again:
a change to the reading does not always come with a version bump. What a full scan
keeps across it - accounts, learned fields - Settings' Repair rebuilds from scratch.

## Gotchas

- `Txn.id` is a hash of the message, which is how user edits survive rescans. Manual
  records are `man-…`, merged transfers `trf-…`.
- Store JSON fields added after schema 2 are optional (`oamt`, `ocur`, `kind`, `labels`,
  `templates`) so old files still load. Keep new fields optional rather than bumping
  the schema.
- Shell heredocs on this machine collapse doubled backslashes. Edit Kotlin regex source
  with an editor tool or a script file, not inline `sed`/heredoc replacements.
- Each tab screen leaves `toolbarSpace` at the end of its list for the floating toolbar
  drawn over it. Pages are activities and have no toolbar.
- The view model lives as long as the app, so `autoScanOnLaunch(fresh)` is told when
  `MainActivity` starts fresh, and a page restored after process death checks
  `vm.setupActive` before trusting its saved state.
- Store JSON field `alias` (account aliases) is optional like the others.
- An amount under a riyal is written ".543 OMR" or "OMR .543", and in an Arabic message
  also "543. OMR" (how ".543" looks right to left). `SmsParser.normalize` puts the point
  back ("0.543") beside a currency only; a regex that needs a digit before the point
  reads such an amount as 543 riyals.
- Bumping `Skeleton.VERSION` changes every template key. Fields (`Store.fields`) are
  keyed by it too and are dropped on a new shape: the balances place the learned ones
  again, but what the user showed would be lost, so carry them over as the labels are.
  Labels are keyed by it, so
  `Store.loadLocked` carries the previous shape's labels over (`Skeleton.carryOver`,
  through stored samples, records and Review items) and muted kinds are re-keyed from
  their sample; keep `legacyOf` producing the previous shape exactly.
- Draw category and account colours through `categoryColor(id)`, `rememberBadgeColours`
  or `legible(...)` (ui/theme/Contrast.kt), never `Color(Categories.colorFor(id))`: the raw
  palette falls under 3:1 on light cards. `ContrastTest` holds every colour to it.
- The app's type is Noto Sans with Noto Sans Arabic UI (`ui/theme/Type.kt`:
  `RiyalTypography`, and `riyalTypeface` for Android views), drawn heavier than asked:
  Arabic a step (`ARABIC_HEAVIER`), Latin half one (`LATIN_HEAVIER`). The files in `res/font` are the upstream variable fonts (notofonts,
  unhinted) with `wdth` pinned at 100, each cut with fonttools to its own script plus the
  space; a replacement must stay that way, or one script's file draws the other's digits.
  One `Typeface.CustomFallbackBuilder` holds both at weights 100-900, and each Compose
  weight asks it with `Typeface.create(base, weight, false)`: a Compose resource font is
  loaded at the file's default weight and varied through the paint, fallback font and
  all. Text drawn outside the theme takes the family itself (Vico's axis labels,
  Markwon's TextView and headings).
- A payment the bank took back counts towards nothing, as an archived record does: a
  reversal message ("...has been reversed") is skipped, but the scan keeps its amount
  (`Store.reversals`) and `Reversals.pair` matches it to the nearest payment from the same
  sender for the same amount within a week either side - banks send the two in either
  order. `countedTxns` leaves the payment out; Transactions shows it marked Reversed.
  A transfer that did not go through comes back as money in of its own ("تم إسترجاع ...
  من <name>", `Reversals.RETURN_WORDS`), read as income, and `Reversals.returned` pairs
  that record with the payment it undoes (same sender, amount and account, the same name
  first, then the nearest): neither counts, and the return is marked Money back.
- An archived record counts towards nothing: no total, chart, budget, balance or count.
  Anything that shows a figure reads `vm.countedTxns` (`Store.countedTxns`, through
  `Stats.counted`), never `vm.txns`, which also holds the archived ones and is for the
  archive's own list, a scan, the export and a backup. An account's balance is the bank's
  opening figure plus the counted records after it, so a record older than that figure
  stays inside the bank's own number.
- A held scroll thumb jumps the list each frame, and each frame builds a screen of rows.
  Long lists give their items a `contentType` (a record from a record, a day from a day),
  so the rows just left are reused, and a row makes no layer, measurer or state it does
  not need: `SignGlyph` takes an offscreen layer only while it thins a sign, and
  `SwipeRow` a tooltip state only on tour.
- Never read an animated value during composition in something that animates often.
  `DigitWheel` reads its wheel only in `drawBehind` and draws ten digits measured once;
  reading it in composition recomposed and re-laid-out text every frame for every digit,
  and the app stuttered whenever figures rolled.
