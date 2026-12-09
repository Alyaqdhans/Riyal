# Changelog

Every release of Riyal, newest first. Released versions are condensed from their
[GitHub release notes](https://github.com/Alyaqdhans/Riyal/releases); the APK for each
is attached there.

## 1.8.7 — unreleased (branch `1.8.7`)

- **Income's changes the right colour.** Under Analysis's wheel, each category says how far
  it moved since the period before; for income, a rise showed red and a fall green, as
  spending's do. More coming in is green now.
- **Oldest first is oldest first.** Transactions sorted by Oldest showed the same list as
  Newest. And changing the order often left the list in its middle; it starts from the
  top now.
- **One period for the whole app.** Home and Analysis kept dates of their own; now, like
  the filter, the period chosen on one is the period on every one, Analysis's Places
  included.
- A goal's bar is wavy, and holds still.
- **Repair, and an update reads everything again.** Records kept the reading they were made
  with, so a change to how messages are read in an update could leave older ones read the
  old way. The first scan after every update now reads the whole inbox again. And Settings
  › Repair reads every message again from a clean start - records, accounts, which payments
  the bank took back - keeping what you taught, edited, archived or added by hand, and
  shows what that would change ("12 records read differently", "Account gone: Example Bank
  · 1234") before anything does. The "Where it lives" row, which only said "this phone
  only", is gone.
- **A tidier Home.** Its title is the app's name, large and bold in the app's colour. What
  waits on you - Review, records needing a category, a sender to answer - is a bell in the
  bar with a red count, opening a tray with the same rows, instead of a card among the
  figures. And the latest records are left to the Transactions tab.
- **Money sent back no longer counts twice.** When a transfer did not go through, the bank
  sends the money back in a message of its own ("تم إسترجاع ر.ع 1.000 ... من <name>"),
  which was read as money in beside the payment still counted as spent. The two are paired
  now - same bank, amount and account, the same name first - and neither counts: the
  payment is marked Reversed and the return Money back. A return that matches no payment
  stays money in.
- The sort button is an icon - the chosen order's - coloured when it is not newest first;
  its menu names each order.
- **A smooth start.** The scan on launch waits until the app has opened and every tab is
  built, then starts as a pull would, its indicator at the top; it reads at background
  priority, and the tabs no longer redraw at every step of it.
- Settings has pull to refresh, like every tab, in place of its Scan now row.
- **Notices follow you.** A notice and its Undo - a record archived, a message answered -
  belonged to the screen that raised it and went when you left it. There is one for the
  whole app now, shown over whichever tab or page is open, still swiped away either way.
- Version 1.8.7 (versionCode 15).

## 1.8.6 — 2026-12-08

### Reading messages

- **A wallet or card with a name like no bank's is found by what it sends.** The gate
  reads only senders named like a bank, ones holding an account, and ones added by hand,
  so a wallet named for itself ("Example Pay") was never read at all - not recorded, not
  proven by its balance, not asked about. The scan now also looks at what the gate leaves
  out, recording none of it: a sender whose balance moves by exactly its amounts (twice
  or more), or most of whose messages quote an amount and a balance, is asked about on
  Home ("Example Pay looks like a bank or wallet"), first in the setup's list of senders,
  and in Lists. Read them, and it is read like a bank from then on; Not mine, and it is
  ignored. An advert or a bill quotes an amount but no balance that moves, so a telecom
  is not offered.
- **New wording is learned, not added in code.** A message whose words name no direction
  ("your card was charged ...", "تم إضافة مبلغ ...") went to Review, one question per kind,
  and the answer taught nothing about the next sender to write it the same way. Now the
  words of every kind of message already settled - by its balances, or by the user's
  answers, which count three times as much - are learned each way, and a message nothing
  else settles is read from them when it is nine-in-ten sure ("charged" proven as money
  out at one bank reads a wallet's "was charged" the same). Less sure, it is still asked,
  with the learned reading as the guess to confirm instead of a blind "money out". A kind
  the user dismissed is never read this way.
- **Where a message keeps its facts is learned too.** The reader finds the amount nearest
  the keyword, a balance behind "bal" or "رصيد", a shop after "at" or "إلى", and a kind of
  message written otherwise - "Available limit" for its balance, the fee first, the shop
  with no word in front - was read wrong in every message alike. Now each kind can keep
  its own places: which of its amounts moved, which is the balance after it, and where
  its shop sits (the word right before it, up to the word right after). The balances
  work the first two out on their own - the pair of amounts that moves the balance by
  exactly the amount, again and again - and the user can show all three: Review's
  "Read it differently" (open at once for a message whose every figure looked like a
  balance, which can now be answered instead of typed in by hand), and a record's
  "Read wrong? Show Riyal". Shown once, every message written like it is read the same
  way, and what the user showed is never second-guessed. Backed up with the kinds
  taught.
- A short scan no longer wipes what full scans proved about a kind of message: its few
  proofs are merged with the earlier ones (the most each way) instead of replacing them,
  so a proven kind stays proven after a few launches.
- **An amount under a riyal is no longer read as hundreds of riyals.** A wallet writes
  half a riyal ".500 OMR", with nothing before the point, and the reader took the digits
  after it for the whole number: 500 riyals. In an Arabic message the point can also
  come after the digits ("500. OMR" - how ".500" looks right to left, where a point at a
  number's edge goes to its other side), and either can be in Arabic digits ("٫٥٠٠").
  All of these are read as 0.500 now, but only right beside a currency, so a reference
  ("Ref.123") or a full stop before the next amount is left alone. The parser's version
  is raised, so the next scan reads the inbox again.
- Review's help no longer offers to adopt the word that confused it, which no screen did;
  it says what answering does now.
- **Ahli Islamic is read.** Ahli Bank's Islamic window texts as "ahliislamic", one word, and
  "ahli" is matched only as a whole word, so none of its messages were read. It is a bank
  of its own now, named Ahli Islamic.
- Material 3 1.5.0, the stable release, from rc01; Kotlin 2.5.0, Android Gradle Plugin
  9.5.3, lifecycle 2.11.1 and Vico 3.4.0. Kotlin 2.5 warns of a result thrown away, which
  the four places that open a link did with runCatching; they share `openLink` now, which
  says what it gives up on.
- **Car & Service and Public Transport.** Two new categories, out of "Transport & Fuel",
  which held fuel, parking, taxis and buses at once: washes, tyres, parts and garages go to
  Car & Service, and Mwasalat, buses, ferries and taxis to Public Transport. Records already
  filed by the old list are filed again on the next scan; what you chose stays yours.
- **A payment announced as "released" is not counted.** "...has been released from Example
  Bank by order of EXAMPLE TRADING" says a payment is on its way; the bank holding the
  account sends the credit in a message of its own, so recording both counted the money
  twice. Such a notice is skipped now, and not even a kind of message taught as money in
  makes it a record. The parser's version is raised, so the next scan reads the inbox again.
- **The app opens only once it is set up.** "Explore first" on the welcome let Riyal open
  with nothing read, and Back on the setup left it with nothing checked. The welcome now
  has one way on, allowing SMS; refused, it stays and says why, and after Android stops
  asking it opens Android's settings instead. The setup reads the inbox and checks the
  accounts before the app opens - its questions about messages can still be skipped -
  and the app sends anyone who has not been through it once back into it.
- **Search answers as you type, however you type.** Spaces before, after and between words
  no longer matter, digits can be typed in either script, a category is found by its
  English name as well as its name in the app's language, and what you type runs the way
  it is written - English left to right even in the Arabic app. Transactions works out
  what each record can be found by once, instead of again at every letter, so a long
  history answers at once.
- **The setup no longer offers advertisers, and finds any sender.** Its "Missing a bank?"
  list showed the first sixteen senders by name, mostly advertisers, and none of the rest.
  Senders whose names begin "AD-" - offers and draws, never an account's money, even under
  a bank's name - are not offered, read or counted as evidence now (Lists shows them as
  advertising, and one added by hand is still read). "Add a sender" opens every other
  sender that texted, with a search.
- **Undo in Review.** Answering a message there - which way its money went, or adding it by
  hand - now offers Undo, as dismissing one did and as the setup's questions can step back:
  an answer puts its kind back to what it was taught before and reads the inbox again, and
  a record added by hand goes, with its message waiting again.
- **No more accounts made from references.** At a bank that quotes balances, a transfer
  without one that quoted a reference founded an account of its own, a new one every time:
  the ghost Bank Nizwa accounts. A number has to come up twice now, as a real account's
  does and a reference never will. The next scan reads everything and folds the ghosts
  already made into the real account.
- **A payment the bank takes back no longer counts as spent.** A reversal ("your
  transaction ... has been reversed and credited") was skipped as no money moved, while
  the payment it took back stayed counted. The two are paired now - the nearest payment
  from the same bank for the same amount, within a week either way, since banks send the
  reversal before the payment as often as after - and the payment counts towards nothing.
  Transactions shows it marked Reversed, and its sheet says when the bank took it back.
- **Deleted things can be brought back.** A record removed with a swipe, an account
  deleted - by itself or with a sender said not to be a bank - and a sender ignored were
  gone for good once the notice had gone. Settings › Deleted lists them, each with
  Restore: a record comes back at once, an account comes back with its records pointing
  at it again, and the sender it was deleted with is read again.
- **One filter for the whole app, banks included.** Transactions had its filters, Analysis
  its own row of accounts, and Home neither. Now the same filter button sits on all three
  and opens the same choice of accounts and categories, and what is chosen on one holds on
  every one - a bank chosen on Home is the bank Transactions lists and Analysis adds up -
  shown on each as chips to take off one at a time. Home's budget is a plan for everything
  and stays as it is.
- **Goals.** Say what you are saving for and how much ("A car", OMR 5,000.000), and what is
  put by already, and Home shows how much of it is there and how long the rest takes at
  the rate you saved over the last three full months: in days when it is close, else in
  months and, where your salary is in the records, in salaries ("about 3 months (3
  salaries), around March 2027"). Nothing needs keeping up: what came in and did not go
  out since the goal was set is added to it. Switched on in Settings, beside Budget, and
  backed up with the budgets.
- Version 1.8.6 (versionCode 14). The parser's version is 14.

## 1.8.5 — 2026-11-09

### Reading messages

- **Thawani Pay is read.** Its sender is known as a wallet, so its Mojab card alerts are
  no longer left out: payments ("تم استخدام بطاقة ... لدفع مبلغ"), payments in dollars
  (converted, with the shop's name free of a trailing "+"), the yearly fee ("was
  charged OMR 2.000 for annual fees") as spending, and top-ups ("تم إضافة مبلغ") as money
  in, each with the balance it quotes.
- A zero charge (a card checked when it is added to a phone's wallet) is skipped rather
  than asked about in Review. Nothing moved.
- New words: "was charged" for money out, "إضافة مبلغ" for money in. The parser's version
  is raised, so the next scan reads the inbox again.

### Updates

- **Release notes in the app's language.** The update prompt, Updates and Changelog show
  a release's notes in Arabic when the app is in Arabic. A release carries both, the
  Arabic after a `<!-- lang:ar -->` line that GitHub's page hides. Releases written only
  in English still show their English.

### Around the app

- Version 1.8.5 (versionCode 13).
- Lists in sheets and dialogs - the record sheet, filters, currencies, date choices, the
  scan's log, the update prompt and the editors - no longer show a scroll thumb. Tabs and
  pages keep theirs.
- Home's Top spending See all opens Analysis on Home's period, every account and
  spending, so its wheel shows the same categories. It used to open on whatever
  Analysis was last left at.
- Settings says "Up to date" only when it is. Each time the app is opened or come back
  to, it looks - at who sent what, never at a message's text - for messages newer than
  the last one read, from the senders it reads; while there are some, the card says how
  many are waiting, scan on launch or not.
- The build has no warnings, from the compiler, Gradle or Android lint:
  - Android Gradle Plugin 9.5.1, from 9.2.1, whose own code set off Gradle's
    deprecation warnings. Targets Android 17 (API 37); none of what that changes for
    an app (local network, native code, contacts, background audio, widgets) is
    anything Riyal does.
  - Libraries to their current releases: core-ktx 1.19.1, lifecycle 2.11.0,
    appcompat 1.8.0, fragment 1.9.1, activity-compose 1.13.0, splashscreen 1.2.0,
    Vico 3.3.1 (charts now skip their opening with `initialAnimationSpec = null`).
  - Log lines that put a count before a noun ("1 kinds", in Arabic "12 أشهر") give it
    after the words instead; strings whose number counts nothing after it say so.
  - Android's own backup is off on every version, as it was meant to be: rules for
    Android 12 and later beside allowBackup's "false".
  - A tablet without SMS can install it (telephony is used, not required), and a
    bundle keeps every language, since the app switches language itself.
  - Unused strings and drawables gone; settings written through core-ktx's `edit { }`.

## 1.8.4 — 2026-11-07

### Around the app

- **See where your money went, place by place.** Analysis has a Places tab: every shop
  you paid in the period and account chosen, biggest first, with how many records and
  what they came to. Search by name, and open a place for its records and how the
  period compares with the one before. Records that name no place are added up under
  the list, so it still comes to the period's spending.
- **Merge places that are one.** A chain the bank names by branch shows as several
  places; long-press one, tap the others (or Select all after a search), and Merge them
  under a name, which starts as what their names have in common. A merged place's page
  keeps what it was made of folded under Show, separates any of them again, and renames
  it. Records keep
  the names the bank gave them, so a rescan keeps the merge, and backups carry it with
  the learned categories.
- English text is a touch heavier, closer to the Arabic beside it.
- The welcome screen opens on the app's name, without the logo above it.
- What is folded away opens under a row of its own, sliding down as its chevron turns,
  everywhere: a merged place's names, Review's dismissed messages, the empty
  categories, the rest of a budget and a backlog row's records. They used to sit behind Show, Hide or Show all
  buttons, and the empty categories opened back up among the others.
- Archived records are a tab of their own on Transactions, beside Records, and the type,
  filters and order apply to both. The archive used to be a button that swapped the list
  for it and back.
- A record left slid open on one tab no longer shows a strip of itself on the tab beside
  it.
- What a swipe uncovers - Archive, Remove, Forget, Restore - has its icon beside its word
  rather than above it.
- In Arabic, a swipe's Unarchive reads إلغاء الأرشفة and Analysis's "no baseline" لا مقارنة,
  short enough for the narrow spaces they sit in.
- Search stays out of the way. Places, Lists and the currency picker show a
  search button by their title, and tapping it stretches the button itself into a rounded
  search field across the title, its icon staying where it was; closing it draws the
  field back into the icon. The search used to be a field always on the page.
- **Search your records.** Transactions has the same search button: it finds records by
  place (a merged place by its name too), category, account, sender or amount ("12.5"
  finds OMR 12.500, in either script's digits), on Records and Archived alike and
  together with the filters. Lists' Keywords and Ignored tabs and the exchange rates
  can be searched too. A search left open on Analysis no longer catches Back on another
  tab.
- A notice with Undo goes away by itself after about ten seconds, where it used to stay
  until something replaced it, and any notice can be swiped away sideways.
- Notices follow the theme: light in the light theme and dark in the dark one. Material
  draws them the other way round, so they glared over a dark screen.
- The download is about 6 MB, from about 35 MB: the release build is shrunk (R8 and
  resource shrinking), leaving out the code and resources the app never uses.
- Material 3 1.5.0-rc01, from alpha29. It sits on stable Compose 1.12, where alpha29 had
  brought in an alpha of Compose's foundation.
- **An archived record counts towards nothing.** Home, Analysis, categories, budgets,
  account balances and the record count all leave it out, and it stays in Archived until
  you bring it back. A balance still starts from the figure the bank quoted, so a record
  older than that figure stays inside it.

## 1.8.3 — 2026-10-31

### Around the app

- **Updates without the extra taps.** Riyal looks for a new version each time it opens
  rather than once a day, and the update dialog opens on every launch until you update
  or skip that version; Later means until the next launch. On the Updates page there is
  no dialog: the top card shows the new version's notes, Update fills a bar in it, and
  Android's installer opens by itself when the download is done. The dialog installs
  the same way.
- **A font of its own, and Arabic easier to read.** Riyal is set in Noto Sans, and its
  Arabic in Noto Sans Arabic UI, a pair drawn to sit together, in place of the phone's
  fonts. Arabic is a step heavier than English at each weight: the phone's own Arabic,
  Naskh on most phones, read thin and small beside it. The charts' labels and the release
  notes are in it too.
- Settings' counts sit on one line, each a figure over its name, where the third used to
  drop under the other two. Home's "needs your attention" rows keep to a line each: the
  page they open, and how much is waiting there.
- Home's Expense and Income totals are larger than their names: each is a tile with the
  name small on top and the figure under it. The figure used to shrink to fit beside the
  name, and ended up the smaller of the two. Their arrows, and the icons on Settings'
  counts, are drawn as heavy as the text beside them.
- Adding a record, Transfer sits on the row under Expense and Income in both languages.
  It used to share their row in Arabic and drop under them in English.
- A record's "Just this one / Same category / Ask each time" choice shows every label
  whole. The three buttons were always equal thirds, which cut the longest short even
  when the row had room for all three; a longer label now gets a wider button.
- Transactions' filters take any number of accounts and categories at once, and the
  badge on the filter button counts them all. Clear is always in the sheet's header,
  smaller and greyed out until something is chosen; it used to appear only then, and
  push the sheet down as it did.
- Swiping a record in Arabic moves the row with your finger. It slid the other way, and
  uncovered the action on the side the finger was moving away from.
- Holding the scroll thumb and dragging through a long list is smoother. Each step of
  the drag jumps the list and builds a screen of new rows; they are now made from the
  rows just left behind, and an amount no longer draws on a layer of its own.

## 1.8.2 — 2026-10-31

### Around the app

- **Release notes read like YTDLnis's.** The update dialog and the Changelog page draw
  them with Markwon, the renderer YTDLnis uses: "What's Changed" and each section's
  heading are large and bold with a rule under them, a blank line parts one block from
  the next, bullets are set in, and links are in the accent colour. The "Full Changelog"
  address opens on a tap. Headings used to be barely larger than the text, and links
  larger than it.
- **Every list has a scroll thumb you can hold.** The tabs, pages, sheets and dialogs
  that scroll show a thumb at the edge while they move and for a moment after; hold it
  and drag to run down the list, and it takes the accent colour while held. It stays
  away from lists that fit on the screen, and on the tabs it stops above the floating
  toolbar. The Changelog's thumb, which could not be held, is the same one now.
- The update prompt's buttons sit on one line. Update - and after it the download,
  Install or Retry - is a filled button, and "Skip this version" is now "Skip", which
  still skips only that version; the long name used to push the buttons onto two lines.
- Update on the Updates page opens the update prompt there. It used to open behind the
  page, and showed only after going back.

## 1.8.1 — 2026-10-30

### Riyal learns from fewer answers

- **Dismissing with "Remember for similar messages" catches every message written the
  same way.** It used to compare messages names and all, so a payment to one person and
  a payment to another were different kinds of message: dismissing one left the rest in
  Review, one by one. It now uses the same fingerprint as teaching, which sets the names
  and numbers a bank fills in aside. Kinds dismissed before are matched the new way too.
- **Teaching one card purchase teaches them all.** A message's kind kept the shop's name
  whenever the shop was not written in capitals, so "at GOOGLE *Some Game" and "at
  Talabat Oman" were kinds of their own: answering Expense for one Google purchase
  answered nothing about the next, and none of them shared what the balances had proven
  about the bank's other purchases. The shop after "at" is now set aside whatever its
  case; an ATM stays an ATM. What you taught before is carried over, not lost, and the
  first scan reads everything again.
- **A bank that holds none of your accounts no longer becomes one.** Answering Income
  for a bank's notice that a payment to you was released made an account at that bank,
  though the money arrived in an account at another one. Answering Income or Expense
  for a sender that holds none of your accounts now asks which account the money moved
  in, or whether it is a new one; messages written the same way go there too, and the
  entry in Lists › Keywords says where.

### Settings

- **Settings › Lists** gathers what Riyal reads by, each list a tab and every entry one
  you can add to or take back:
  - **Keywords:** names filed under a category without asking (learned, or added
    yourself), names always asked about, and the kinds of message you taught in Review
    or the setup, each with a message it was taught on - forget one and Riyal works it
    out again. These used to be at the bottom of Categories, which now links here.
  - **Senders:** everyone who has texted you, and whether each is read: your banks, the
    ones you added, and the rest left out. Tap one to read it, leave it out or ignore
    it; ignoring a bank that holds accounts asks first, as they go too.
  - **Ignored:** the senders never read, and the kinds of message dismissed for good,
    each a tap from coming back.
- A sender you asked to be read (in the setup, or here) stays read. Every scan used to
  drop such senders when they did not look like a bank, as clean-up after an old
  version that approved senders by itself; that clean-up now runs once.
- **Backups are made of parts.** Saving one asks what goes in - records and accounts,
  categories, learned categories, lists, budgets - and whether message text does. A file
  of categories and lists can be given to someone else: importing shows what a file
  holds and brings in what you choose. Records and accounts replace yours; everything
  else is added to what you have - a category of the same name is the one you have,
  learned names you already have keep your answer, and imported rules and budgets bring
  the categories they use. Restoring used to replace everything, and kept parts of what
  was there before mixed in.
- **Delete everything starts over.** After deleting, Riyal goes back to the welcome and
  then the setup, as on the day it was installed, instead of leaving an empty app behind.
- **Lists slide.** Its three tabs lie side by side: a tab slides over to its list, and a
  finger can drag from one to the next. Each entry's Forget or Restore now waits behind
  a swipe to the left, as a record's Remove does, and only the tap on it takes the entry
  back.
- In the backup and import dialogs, the checkboxes and the message-text switch are no
  longer cut off at the corners when they are ticked or pressed.

### Around the app

- **Swipes show themselves once.** The first time Transactions is on screen, its first
  record opens to the left by itself under a bubble saying what the button there does;
  close the bubble and it opens to the right, onto Archive, with a second one. Lists does
  the same on its first entry. The line of text that used to sit over Transactions is
  gone.
- **Needs review and Needs a category show how far you have got.** A wavy bar at the top
  fills as the cards go, with how many are done and how many are left under it, and
  turns green when the pile is gone.
- **A category opened from one bank stays on that bank.** Picking a bank on Analysis and
  then tapping a category listed every bank's records in it. The category's page now
  keeps the bank, with the same account chips to change it.
- Questions whose yes takes something away - deleting a category, an account, a budget
  plan or everything, "Not my bank", ignoring a sender that holds accounts - answer with a
  filled red button instead of plain text.
- The Changelog page shows Material's scroll thumb while it scrolls, so a long list of
  releases says how far down it you are.

## 1.8.0 — 2026-10-29

### Before you install

- **New permission: install updates.** `REQUEST_INSTALL_PACKAGES` lets Riyal open
  Android's installer on an update you chose to download. Android still shows its own
  install screen and asks you to confirm.
- **The first scan after updating reads your whole inbox again.** How messages are read
  changed (parser version 11), so records are rebuilt. Your categories, rules, accounts
  and budgets are kept; nothing is wiped.
- **What you taught a test build is asked again.** Templates are recognised differently
  now (skeleton version 2), so answers given to an earlier 1.8.0 build no longer apply.

### Riyal learns how your banks write

- Messages are no longer read with fixed word lists. Each message is reduced to the
  template the bank fills in, and its direction comes from the strongest evidence
  available:
  1. what you taught Riyal about that kind of message;
  2. the account's balance moving by exactly the amount, which proves money in or out
     with no words needed;
  3. the template's balances having proven its direction before;
  4. only then the words.
- Purchases that fixed rules used to misread, like money *received* through payment
  services read as spending, or a fuel station called TWIN dropped as a prize draw, are
  now settled by arithmetic.
- **Setup.** After you allow SMS access, Riyal reads your inbox, then asks:
  - **Are these your accounts?** Banks and accounts grouped, each one editable: name,
    bank, type (current, savings, card, wallet), balance, digits and senders. "Not my
    bank" drops a sender for good, and senders it missed can be added.
  - **Is this read correctly?** Real messages, each with what Riyal made of it. Yes or
    No. No keeps money in or out as it was and asks for the right category, because
    that is what is usually wrong; the other kinds are a tap away. Every answer decides
    every message written the same way. Answering correctly ends the questions sooner,
    while getting money in or out wrong makes Riyal check its other readings of that
    bank. The back arrow at the bottom, or the back gesture, steps through earlier
    answers to change them. **Skip**, at the top, ends the questions there.
- Run the setup again any time from Settings › Teach Riyal.

### One account is one account

- **A bank's other numbers no longer become accounts.** Messages also quote the other
  party's account on a transfer, or a reference where the account usually goes, and
  each one used to become an account of its own: one Bank Nizwa account showed as
  seven. Riyal now follows the balance. Messages whose balances continue one another
  are one account, whatever digits they quote, and an account made from such a number
  is folded back into the real one on the next full read.
- Accounts masked with "#", with or without spaces ("00210 ###### 001"), read their
  real last digits, however the spaces fall and whatever invisible marks the message
  carries around them; a number whose end is hidden names no account.
- **A masked account number is settled by all of the bank's messages, not by its
  order.** Bank Nizwa writes one account "002########001", "001 ###### 00210" and
  "001######00210", so no reading order is right for all of them. Each number is taken
  as its groups of digits; numbers whose balances run on from one another are one
  account, and so are runs that share a group and never overlap in time (the account
  renumbered). The account is the group all its numbers share - and two accounts at one
  branch are told apart by their ends, never by the branch they share. A number on an
  account's balance line that shares no group with it, such as the other party's on a
  transfer, is left to itself; on test builds it stopped every scan with "Unknown
  error".
- **The majority decides.** Within one bank, the account most messages name is the main
  one. Any other is folded into it - named or not - unless it shows a balance of its own,
  never shared with the main account, over the same months: the other party's number on
  transfers, a refund repeating the branch and an old numbering of the same account all
  fold.
- **Refunds no longer make an account.** Bank Nizwa's refunds write the account as
  "00210 ###### 00210", the branch twice and the account's digits nowhere, so every
  refund said "0210" - and enough of them made it an account. A masked number whose end
  repeats its start names no account; the refund goes where its balance says.
- Merging two accounts keeps the balance quoted last, instead of adding every record
  on top of an older or missing one.
- An account made from where a masked number starts is put right on every scan, not
  only on a full read: folded into the account its number ends with, or, when it is the
  bank's only one, renumbered to that end. A bank's sender is one sender however it is
  spelled ("BANK NIZWA", "BankNizwa"). An account an earlier build made from
  where the number starts ("0210") is folded into the one its end names on the next
  full read, even if it was given a name since.
- Bank Nizwa purchases read the shop, not the date after it.
- **Same account as…** in an account's editor merges it into another account of the same
  bank. Its records move across, and its number keeps routing there.
- Review's "money out / money in" teaches the whole kind of message instead of adopting
  a keyword, and it gains "Not a transaction".
- The keyword lists and sender lists are gone from Settings; the setup replaces them.

### Currencies

- Amounts show the currency's own sign instead of its code: the **new Omani rial sign**,
  the new riyal and dirham signs, €, £, ₹, ₺ and ¥.
- The currency picker is a searchable list with flags and names in both languages.
- **Purchases abroad count in rials.** A Steam game charged "USD 9.99" counts in your
  totals and your balance, converted at the fixed peg. What the bank charged is kept on
  the record and shown under the amount. Gulf currencies convert at their pegs, and
  others at reference rates you can correct in Settings › Exchange rates.
- A message quoting both figures, like "USD 9.99 (OMR 3.912)", takes the rial one.

### Updates

- A new updater, modelled on ytdlnis's. A new version opens a dialog once, with its
  notes. **Update** downloads it with progress shown on the button, then **Install**
  hands it to Android's installer. **Skip this version** skips that version only.
- Settings › Updates has a status card, "check on start", beta releases and skipped
  versions. A check you ask for shows that it is checking for a second at least.
- **Changelog** lists every release, with its notes and its APK.

### A layout that is easy to get around

- Material 3 Expressive's floating toolbar: five tabs (Home, Transactions, Analysis,
  Accounts and Settings, named on a long press) and the Add button attached at its end.
  Tabs slide sideways into one another in the toolbar's order, starting the moment you
  tap: each tab stays built once open (the rest are built while the app is idle), so a
  switch only moves it into view, and every tab keeps its place.
  The tab you are on widens into a filled pill as you switch, and the one you left
  narrows back, instead of the highlight jumping.
- **Pages open the way your phone opens screens.** Setup, Review, categories, updates
  and the rest are screens of their own, so your phone's own transition plays going in
  and coming back.
- **Opening the app** draws the rial sign as a line, the way firePOS's splash does, for as
  long as your records are loading; then it fills in and lifts, and Home's figures roll
  in on a phone with nothing else to do. The scan on launch starts after they have, so
  the roll is smooth on a cold start.
- **Colours you can read in the light theme.** Category colours were picked on white, and
  on light cards most of them faded - amber and lime icons and bars under 1.5:1. Each is
  now darkened just enough, its hue kept, to stand 3.5:1 on the cards (and lightened in
  the dark theme where the deep ones sank), and badge icons are fitted to their own tinted
  circle. Money-in green is dark enough to read as text on cards. Ticks on colour swatches
  are black or white, whichever shows. The dark theme met the same bars already; the splash's
  name is now lightened there to read as text does.
- A new icon: the Omani rial sign. On Android 12 and later it takes the wallpaper's
  colours, as the app does; on older phones it is teal.
- **Home is a dashboard:** net for the period, large, with expense and income as pills
  under it; one "needs your attention" list; top spending; and the period's latest
  records, which change with the dates above them.
- **The budget sits under the net** (when switched on in Settings), as one card: what is
  left to spend, large, of the whole plan; a bar with a mark where spending should be by
  now, and whether it is on pace, with the days left; then the categories closest to
  their caps, laid out like top spending, the rest a tap away. A period without one
  offers last period's caps in one tap. Its editor sets every cap at once: tap the
  categories to cap, type what each may spend, with what went on it the period before as
  a guide, and Save; deleting the plan is at the end of the form. Tapping a category
  leaves the keyboard closed, and the keyboard's Next steps down the amounts, Done on
  the last.
- **Dates are tiles.** Every period choice - Home, Analysis, How far back, the welcome
  screen - is a sheet of equal tiles, each with an icon and the dates it covers.
- Records are standard list rows with circular category icons. Swipe one open and tap
  the action it shows: Archive one way, with undo, Remove the other.
- Settings is grouped rows with icons. Switches no longer fill their row in when on.
- The currency picker's signs sit in matching round slots.
- The welcome screen shows the app's mark instead of the coin face, and its buttons,
  like setup's, float over the page.
- Dialogs pop in, and leave quickly.
- Headline figures - Home's net and its pills, the budget left, Analysis totals, account balances - roll
  like an odometer, the way firePOS's figures do: in from zero when the app starts and
  when a scan or a refresh lands, and to each new value while you watch. A tab switch or
  a scroll shows them as they are. Each digit turns through the
  ones between, and a figure that gains digits grows leftwards from its decimals. The digits
  are drawn, not rebuilt, as they turn, so a screen of rolling figures stays smooth.
- Analysis's category wheel fills in clockwise, slice by slice, each time you open the
  tab, when a scan or a refresh lands, and when you change the period.
- Pull to refresh shows Material 3 Expressive's loading indicator, a shape that morphs
  while the scan runs, instead of a spinning arc.
- **Needs a category** opens one name at a time, sliding open in place with its
  categories right under the name. A tap picks a category and **Save** files the records,
  so nothing disappears on a stray tap. The records are behind "Choose records" (five at
  first, then all), and saving a whole name opens the next one. "Always ask for this name"
  is a switch.
- **Review**'s cards: the message quoted in a box that slides open, "Remember for
  similar messages" as a switch, and Add manually as the filled answer. A message that
  only lacked its direction offers Expense and Income in Home's colours and arrows, with
  Not a transaction on its own row under them, and **Save** sends the answer, rather than the first tap. A proposed transfer shows its two
  sides with Home's arrows. Answered cards slide out, and the rest close up.
- Settings opens on a status card: up to date, reading, or what went wrong, when it last
  read, and what it holds.
- Category choices are every category in three level rows that scroll sideways, Other
  last, instead of a handful and "More". The rows sit close, so the Add form fits
  without scrolling. Tapping a category keeps the rows still; only a
  category already chosen when they open is scrolled to.
- The Add form names its kinds as Home does - Expense, Income, Transfer - on Material 3
  Expressive's connected buttons, in Home's colours and arrows, and writes the amount
  large. Currency fields and Settings show the currency's sign instead of its flag.
- A record's sheet asks one question about the name's other records - just this one,
  same category, or ask each time - instead of a switch and a button that overlapped.
  An account's "closed" is a plain switch row. Delete in the account and category
  editors is a red button at the end of the form, no longer beside Cancel.
- Save is a filled button in every dialog that has one - Add, accounts, categories,
  keywords, exchange rates - instead of a word.
- Buttons answer a press: Material 3 Expressive's shapes, whose corners square off
  under the finger and spring back - every button, and the toolbar's tabs. Add account,
  New category and Add keyword are its taller buttons, with a + icon.
- Currency signs are drawn as heavy as the text beside them, whatever font the phone
  uses: the font's strokes and the sign's are measured, and the sign thinned or
  thickened to match. Home's net is bold.
- Expense, Income and Transfer are named the same everywhere - the Transactions filter
  (with Home's arrows and colours), Review, setup, keywords - instead of "Out", "Money
  out" and the like. The Add form's kinds wrap to two rows on a narrow phone.
- The new-category and keyword dialogs choose Expense or Income on the same connected
  buttons as the Add form, instead of the older segmented row.
- The category editor shows the category as it will look beside its name, and picks
  its icon and colour on Material 3 Expressive toggle buttons: the one picked fills with
  the colour and turns from a circle into a rounded square. Icons sit in three rows that
  scroll sideways.
- Transactions' bar is a filter icon that counts the filters on, without the export
  button (export is in Settings). The filter sheet shows accounts with their icons and
  categories in the same level rows as everywhere else.
- Analysis puts net, expense and income on one compact card - each tinted, each with a
  pill comparing it to the period before - so the category wheel leads the screen. What
  moved between your own accounts has a line of its own, marked "not counted". Its switches are Material 3 Expressive's connected
  buttons.
- Menus - sorting, accounts in the Add form, "Same account as…", bank names - are
  Material 3 Expressive's menus, each choice with its icon and the current one ticked.
- Setup ends on a tick that draws itself, and the app opens two seconds later; there is
  no button to press.
- An account a merge left under the digits its messages never end with (merging "001"
  into "0210") takes the digits they do end with on the next full read.
- **No more motion for its own sake.** Cards no longer pop in, buttons no longer
  bounce, charts draw in place, and the coin mascot no longer blinks. What moves is
  movement between places - tabs, pages - dialogs, and figures that change. The category wheel is back
  on Material's own wavy indicator, held flat; the bar a scan shows keeps its wave.

## 1.7.1 — 2026-10-27

### Fixed

- Purchases at a fuel station whose name ends in "TWIN" were never recorded. The advert
  filter matched "win" inside the name and threw every purchase there away, which in one
  real inbox was 49 purchases. English advert words now have to start a word. The first
  scan after updating re-reads your messages, so the missing purchases come back.

### Added

- When a new release is out, a popup on Home says so, once.

## 1.7.0 — 2026-10-01

### Riyal speaks Arabic

- Arabic throughout: every screen, the help, the scan log and the parser's trace.
- Choose the language in Settings, or follow the phone.
- Right-to-left layout on every screen.
- Dates, times and month names in the app's language. Numbers stay 1234567890, matching
  what banks write.
- Omani bank names in Arabic, and amounts typed on an Arabic keyboard are understood.

### Backup

- Save everything Riyal knows to a file you choose, with or without the bank message
  text. Restore from a backup, behind a confirmation. A backup from a different version
  is refused rather than half read.

### Fixed

- Pull to refresh works on every screen that shows scanned data.

## 1.6.1 — 2026-09-17

### Much faster

- Scanning reads only what is new. On a 50,000-message inbox that went from 35 seconds
  on every launch to under a quarter of a second. "Rescan everything" still reads it all.

### New

- Messages with an amount but no keyword reach Review: one question, money out or in.
- Home says when a new version is out, and has the same date picker as other screens.
- The update check says how it went, and the changelog is behind the (i).

### Fixed

- One message could become two records.
- Every launch rediscovered accounts it already had.
- The startup log's claim about permissions.
- A stale scan summary popping up later.

## 1.6.0 — 2026-09-05

### Before you install

- New permission: internet, only to check GitHub for a new version and download it.

### New

- Update checking, with the APK downloaded to Downloads for you to install.
- Filing grouped by shop: one decision covers all of a shop's records.
- Read the bank message behind any record.
- "Leave under Other" for records you don't want to decide now.

### Better and fixed

- The same shop written in Arabic and English is one shop.
- Swiping a record shows Remove or Archive and waits for a tap.
- Less text; explanations moved behind (i).
- Fixes for duplicate accounts from one bank spelled two ways, an empty screen after
  un-archiving, the undo bar's position, Analysis forgetting the month, and rotation.

## 1.5 — 2026-09-01

**Upgrading from 1.1 cleared saved data.** Accounts, transfers and dated budgets changed
the shape of every stored record.

- **Accounts and transfers.** Accounts worked out from the inbox with running balances.
  Moves between your own accounts are detected and counted as neither spending nor
  income.
- **Budgets** for any period, with progress on Home.
- **Categories:** a screen of their own, twelve more built-ins, custom icons, learned
  keywords, filing a whole merchant at once, "ask me every time".
- **Analysis** rebuilt around income and net, compared with the previous period.
- **Home** became one hero card; rows are swiped to act.
- Fixes: income counted as spending, rules crossing sides of the ledger, Arabic
  merchants, non-bank senders spending your money.
- Speed: a full scan about 30% faster; logging no longer mirrored to logcat in release.
- Build: release signing from `local.properties`, versionCode that rises, Gradle caches.

## 1.1 — 2026-07-05

- Follow-up fixes to 1.0, released the same day.

## 1.0 — 2026-07-05

- First release. Reads bank SMS on demand (`READ_SMS` only), with a keyword gate, a
  verbose log of every decision, and a Review list for what it can't read. OMR-first
  with three-decimal amounts, Omani merchant categories, custom categories and
  per-category budgets.
