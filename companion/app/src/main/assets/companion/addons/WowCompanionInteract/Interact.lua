-- WowCompanionInteract / Interact.lua
-- The INTERACTION OVERLAY feed: whatever NPC window is open -- a gossip list, a quest being offered
-- or turned in, a vendor -- sent to the Thor's bottom screen, which shows it as a pop-up over every
-- room until the window closes.
--
-- WHY A SEPARATE ADDON FOLDER: same reason as WowCompanionQuests. Parallel sessions push their own
-- files to the Thor; living in its own folder means this never touches the shared .toc or Core.lua,
-- and a push of it can never overwrite anyone else's file. ## Dependencies guarantees load order.
--
-- THREE SLOTS, NOT ONE "CURRENT DIALOG". The game hands one window to the next in an order we do not
-- control: picking a quest from a gossip list opens the quest frame, and GOSSIP_CLOSED can land AFTER
-- QUEST_DETAIL. A single current-dialog variable would then close the overlay on the quest it had just
-- opened. So gossip, quest and merchant are tracked separately, every document carries all three, and
-- the app shows the most specific one that is open (quest > merchant > gossip). It closes when all
-- three are empty.
--
-- OPEN IS DECIDED AT EMIT TIME, one frame after the events. Show/close events only mark a slot and
-- queue an emit. When the emit runs, the Blizzard frame's IsShown() is the truth -- but only once that
-- frame has been SEEN shown for that slot, so a frame name that is wrong on this build (or a UI that
-- uses a different frame) can never hide a real dialog; until then the later of show/close wins. When
-- the two disagree, one re-check 0.3 s later settles it (a late show, or a close event that never came).
--
-- WHAT IT COSTS: an emit only when the open windows' content changes, plus the core 15 s heartbeat (a
-- snapshot post-hook, as in Quests), which is how the app recovers after the log rotates and how a
-- missed close heals. With no NPC window open that is one ~60-byte line per heartbeat.
--
-- ACTIONS arrive on the SHARED TAP PAD (TapPad.lua, user ruling 2026-09-27): one touch in the app =
-- one tap on one invisible cell = one game call. A cell's KEY is the command itself ("accept 60",
-- "opt 95316", "buy 3 2512"), so the pad and the /wci slash command (kept for testing by hand) run
-- the same code. Every document publishes the column of every action it offers (`slot`, `act`) and
-- the pad's geometry (`pad`). Every action first checks that the window it answers is still the one
-- open (same quest id, option still offered, same item in that vendor or bag slot) and reports back
-- with an {"type":"interactack"} line, so a stale tap is refused instead of answering a different
-- dialog. Nothing here chains, times or reacts: the user decides every call.
--
-- FIVE PAD ROWS: `ipick` (gossip options and quest lists), `iact` (accept / decline / continue /
-- reward / close / repair / junk / buyback), `ibuy` (vendor items), `isell` (bag stacks), `iqty`
-- (how many to buy). A row has 40 columns and a freed column rests for 30 s, which is why lists and
-- answers do not share one.
--
-- HOW MANY TO BUY. A tap carries no number, so a purchase of more than one is TWO taps from ONE
-- touch on Buy: the `iqty` cell in column k-1 says "k purchases", then the item's `ibuy` cell buys.
-- The first tap changes nothing in the game: it sets a number in this file that the NEXT buy uses
-- once, within QTY_SECONDS. The purchase itself is still one game call, BuyMerchantItem(index, n),
-- exactly what the game's own split-stack box makes. If the first tap is lost, one is bought; if
-- the second is lost, nothing is. The reply always says how many were bought (`n`).
--
-- THE CONTROLLER (user rulings 2026-09-27 / 28). While a window is open and the companion is in
-- charge (`mode`), the D-pad and the four face buttons are taken from the game with priority
-- override bindings that click a button of ours, the way the game's own controller UI takes a key.
-- MEASURED on the Thor 2026-09-28: a binding of ours, set after the game's, wins on the same key,
-- and clearing ours uncovers the game's untouched. The sticks are never taken.
--   * THE HIGHLIGHT LIVES HERE, not in the app: the addon receives the press, moves `nav.cur` and
--     acts on A by itself. So what A does is always what this file has highlighted, and the
--     controller needs no tap at all. The app draws `nav` when it arrives.
--   * D-pad moves. A acts on the highlighted thing. At a vendor A on an item only PICKS it and
--     moves to the Buy / Sell button; there left / right change the quantity and A does it; B steps
--     back to the list. At a quest OFFER A is Accept and B is Decline, whatever is highlighted
--     (user, 2026-09-28). Everywhere else B closes the window.
--   * TWO WAYS IN, the first one wins. (1) A frame of ours that receives controller buttons
--     DIRECTLY (EnableGamePadButton + OnGamePadButtonDown / Up), the way the game's own radial
--     menus do: a frame hears a button before any binding is looked up, so the game setting its
--     bindings again cannot take the button away. (2) The override bindings, as before, for a
--     build where (1) does not deliver. `nav.via` says which one brought the last press.
--   * NOTHING IS HIDDEN UNTIL (1) IS PROVEN in this session: a press has arrived through the
--     frame. MEASURED 2026-09-28: at the vendor the game takes A's binding back after every
--     take-back of ours, so with the bindings alone A reaches the game's own window. A window
--     that might still receive A must stay VISIBLE. So every window is taken at once, by both
--     ways, and the game's copy stays on the top screen until the first press has come through
--     the frame; from then on it is hidden. (i7 left the first vendor of a session to the game
--     instead; the user found the controller "back on the top screen" and could not tell why.)
--   * HIDING (user, 2026-09-28: "Yes, tied to NPC windows setting"). While we hold the buttons
--     the game's own window is made INVISIBLE: SetAlpha(0), never Hide() or SetParent, on the
--     frames the frame probe found (the window, the bags a vendor opens, the hint panel, the
--     controller cursor's own pieces). The moment we let go, every alpha is put back.
--   * THE GAME TAKES KEYS BACK. Its own controller UI sets its bindings again whenever its window
--     changes, and a binding set later wins. So ours are CHECKED every time a document is built
--     and on UPDATE_BINDINGS, and set again when the game has taken one (`nav.lost` counts that).
--     `nav.last` is the last key that reached this file, so a recording shows what arrived.
--   * The buttons go back to the game the moment no window is open, when combat starts
--     (PLAYER_REGEN_DISABLED fires before the lockdown), and when the companion says it is no
--     longer in charge. `mode` is off until the companion asks for it, through the hub's layout
--     tap (element "dialogs"); with no companion the game is untouched.
--
-- Every value goes through S() (the T* / P* wrappers below), so nothing raw is ever concatenated, and
-- secrecy on this build cannot silently kill the whole line.

local ADDON = ...
local WC = _G.WowCompanion
-- i153 (#183): how far this file ran, for Chat.lua's login probe ("ours"): nil = never ran (the game could not read it, or a copy
-- older than i153), "top" = stopped at the guard below, "guard" = stopped before the capture, "cap" = stopped after it, "end" = ran
-- to its last line. In memory only, nothing saved.
if type(WC) == "table" then WC.interactStage = "top" end
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
WC.interactStage = "guard"
local S, CALL = WC.S, WC.CALL

-- i150 (int/1429): combat-nav i144-i148 (combat-proof input, the leave cells, pop-ups with the pad) + accept-space i144-i145
-- (Make Space only when the quest gives an item, QuestieDB first)
local IV = "i212"     -- bump on every change; i212 THE BANK'S ITEM DESCRIPTIONS (issue 781): the slot the cursor or a finger is on shows its tooltip (the look key "bkslot <bag> <slot>"), as the other windows' items; ONE ITEM'S MAIL (issue 782): Y on a letter shows only the letters holding that item (MAIL.only), Open All then takes those alone, Y or B shows all again; i211 THE AUCTION HOUSE'S LIST AFTER A BUY (issue 772, a player on 1.0.68): the price tiers by price (AH.tiers), asked for again after a purchase (AH.bought), and every tap has a cell right after the mailbox (AH.CMDS: two shared cells); i210 BUYING MANY AT THE AUCTION HOUSE (issue 772): X / Y held step a commodity's quantity by ten, then by a hundred (AH.qtyKey), and a finger on a price tier takes all there is up to that price (ACT.ahlist, AH.upTo); i209 EVERY ITEM THAT CAN BE MAILED OR TRADED HAS A TAP (issue 763): greyed items take no cell, the ones past the ibuy row go to a second row (bagCell: xr / xc), and Left / Right in a grid step over greyed cells; i208 HOLD X TO COMPARE, THE LEFT HAND SCROLLS (issue 759): while X is held on a comparable item the left stick scrolls the comparison and the character stands (onStick), and the D-pad's steps go out as nav.td; i207 THE VENDOR'S CURSOR AFTER REPAIR ALL / SELL JUNK (issue 756): the button under it goes with its work done, and the kept place put the cursor on the other one - a second A sold the junk or paid the repair; now it stands on the open tab (X and Y there are the two buttons); i207 READ QUESTS (Settings > Add-ons > Spoken): Spoken's own Read Automatically said (doc.spoken.read) and set (ACT.spkread); and READ ALOUD on the NPC's quest page (q.spk, Y = ACT.spkpage); and OPEN COMPENDIUM on the Spoken card (doc.spoken.book, ACT.spkbook); i206 THE BUTTON LEGEND IS NOT PUT BACK OVER THE PLAYER'S HIDE (ActionBar lg1, WC.legend: its one keeper; this file only says when a room or window holds); i205 the two i204 together; i204 THE GOODBYE (Safety dr2; at the hub element below): the controller let go, every window seen, no take until the next hello; i204 ONE VENDOR TAB FOR A FINGER AND THE CONTROLLER (issue 748, a player: "when you switch the merchants tab with tactile controls and then use the arrow to navigate, it switches back to the previous tab"): a finger's Buy / Sell / Buyback changed the app's tab only, so the next press moved the cursor on the old tab and the app followed it back. Now the finger's tab has a cell (ACT.mertab), the cursor stands on it and nav.tt counts it; and the auction house's Sell / Auctions close the Filter list (the cursor stayed in it, unseen); i203 THE FIRST ROOM AFTER A LOGIN STAYS OFF THE TOP SCREEN (the user, 2026-12-18: "Why is tapping on rooms also opening it up top?", "It seems to open it up top on the first tap?"; 2026-12-22: "did you fix the top menus opening when touching the bottom buttons bug?"): see N.proofKeep; i202 review of i202 (before release): the deferral sets N.holding false at once (only N.relPend says the keys are still bound), so the rest of the fight enters pop-ups, loot windows and rooms as before (kept true it refused every ENTER until the fight's end), and N.relDone clears whatever is pending and binds the keys of a hold made meanwhile again; i202 (issue 734, the owner's pick 12-20 "Add it to 1688 (Recommended)": "wait until combat ends, the way other paths already do"): N.release in combat lockdown no longer calls ClearOverrideBindings(padOwner) - the game blocks it (734's one ADDON_ACTION_BLOCKED, WowCompanionInteract ClearOverrideBindings, when a pop-up held by Dialogs closed in a battleground fight). The release is marked PENDING (N.relPend): the frame route is off at once, the controller counts as nobody's, presses on our still-bound keys do nothing, and the bindings are cleared at PLAYER_REGEN_ENABLED (or the first thing out of the lockdown: a take, a hold, a document, a re-bind check), once; a take meanwhile queues and wins after the clear. One "cap" probe "relpend" at the deferral and at the clear, doc.relp counts them. And the path that most likely made it (a battleground with loot rolls): Dialogs' rolls hold (noFight) re-took in its own PLAYER_REGEN_DISABLED handler, after this file let go before the lockdown, and was let go IN the lockdown at its next look - a noFight take within N.FIGHT_START_S (1 s) of PLAYER_REGEN_DISABLED, before PLAYER_REGEN_ENABLED, is now refused "combat"; i201 (issue 733, the owner's pick 12-19 "Quick bugs"; the player: "doesnt show components bag"): the mail attachment chooser (MAIL.bags) and the vendor's sell list (and ACT.sell's guard) walk CARRIED.list() = the backpack, bags 1-4 and the reagent bag when Enum.BagIndex.ReagentBag is a number above 4 (Bags.lua's PLAYER_BAGS rule), so reagents can be mailed and sold; the chooser's cursor zone is 8 a row as the app draws it (was 6: Up / Down went sideways); no new game calls; i200 (issue 713, receiver-side trade logging, the owner's pick 12-18 "Leftover small fixes"; logging only, no new game calls): the WCINT trade lines now carry what the RECEIVER sees - each StaticPopup shown while a trade is open, by its name only (ask: a constant such as TRADE_POTENTIAL_BIND_ENCHANT, never its text), the game's TRADE_POTENTIAL_BIND_ENCHANT / TRADE_POTENTIAL_REMOVE_TRANSMOG / TRADE_REPLACE_ENCHANT as listen-only events (game: c = bind / xmog / replace, on = a flag argument only, never a link or an enchant name), the slot chosen by tradepick (k), and while the slot-7 list is open how long the room took to build (collect: ms, rounded; len = the list's size; first, then only a new worst by 20 ms); i199 (issue 713, the owner's pick 12-17: "713 enchant the other player's slot"): while a spell waits for its target in a trade, the partner's "Will not be traded" slot is a cursor stop whose A is a secure click of the game's own slot button (the new named WowCompanionTradeEnchant, bound through PAD1 like the trade's Trade / Cancel; the touch cell itrain col 3); B stops the pick (the app taps Bags' /stopspelltarget cell), never the trade; WCINT trade lines (cap probe "trade": show / closed / accept / act / tgt / ench7after, no names); i198 (review of i197 / Dialogs d41, the user's picks 12-16: "loot rolls must never fire by accident", "Keep A/B/X while rolls wait"): CAPTURE v26 - a yielding take (the rolls hold) never pre-empts Home's bar cursor (it queues behind the bar: before, the bar flapped open / closed at every Dialogs poll); capture.rolls(on): while a loot roll is open out of a fight no holder's pass leaves A / B / X to the game's roll frame (Character's and Professions' passed B is a click on the room's own close when it closes the window, else the room's sink; the "game asks" A / B the sink), state().pass names only the keys really left; i197 (review of Dialogs d40, the user's pick "Keep A/B/X while rolls wait"): CAPTURE v25 spec.yield - a holder that YIELDS (the dialogs' rolls hold) is pre-empted by any room's take, as the bar cursor always was (told lost("taken")), so a room opened while rolls wait (Bags from the app) gets its keys at once; a yielding take that finds a waiter queued never displaces it (refused "busy": it asks again at its next document); state().pass = the keys the holder leaves to the game (Dialogs keeps the game's roll frame dimmed only while nobody leaves it A / B / X); i196 (the roll cursor, the user 2026-12-16: "Same cursor everywhere"): two iact cells for the app, `rollpad on` / `rollpad off` (asked for after `stay`, so no column above moves): the app's FULL roll window shows out of a fight or not - Dialogs d39's rolls hold (WC.dialogs.rollPad), which sinks the eight keys so the game's own roll frame never answers a press the app's cursor answers; a no-action tap, never acked (as alive); i195 (issue 709: a player hit errors on the loot roll window and could not Need / Greed): each press of our roll cell (ACT.roll) is one short line for the app (WC.dialogs.rollLog, Dialogs d38: the roll id, the roll asked for, who held A / X - one of our holders or the game - and what came of it), never an item or a character name; i194 LOOT-TRADE ITEMS IN THE TRADE BAGS + CURRENCY PURCHASES (fix/trade-currency; the player: "when I tried to trade a loot piece that was looted from a dungeon that is eligible to trade but is soul bound the trade ui doesn't let you select the item", and "Unable to spend undermine reals in booty bay"): the trade's bag list (i139: no soulbound items) keeps a bound item whose tooltip carries the game's BIND_TRADE_TIME_REMAINING line (matched round its %s, any client language; read only for bound items, kept per bag / slot / item id until BAG_UPDATE_DELAYED or 60 s; the row says the time left: `lt`); a vendor item with an extended cost is no longer refused: the doc row carries its costs (icon, amount, name, currency / item id, what the player has), the buy checks every cost and the money, then goes through the game's own MerchantFrame_ConfirmExtendedItemCost (the game buys or shows ITS question - CONFIRM_PURCHASE_TOKEN_ITEM ... - which the player answers; never pressed here; ack why "asks"); CURRENCY_DISPLAY_UPDATE refreshes an open vendor; i193 i193 MAKE SPACE DELETES ON A's KEY-UP (fix/bags-hold-delete; the user on test 1636: "I'm trying to hold to delete but I keeps saying the game kept thay item"; the device: "WCPROBE FILL fired-at-fill ... (A still held)" then "WowCompanion blocked: DeleteCursorItem()"): i189's fire-at-fill ran DeleteCursorItem from the hold's C_Timer, no hardware event, and this client BLOCKS it there; now the fill makes no game call and the hold's release (A's key-up, a hardware event: the path test 1610 deleted through) runs the one delete, blue / purple open their Yes / No on it (its Yes the next press); the test build's switch (LOOT.FILL.on) only logs ("held-to-fill", "fired-at-release ... (A key-up)", then "destroyed" / "refused"); a delete the game kept says why: "the game blocked the delete (ADDON_ACTION_BLOCKED)" when the game said so, else "the game kept that item" (LOOT.lastBlock); i192 THE BANK TAB IS BOUGHT BY THE GAME (issue 667, the player on 1.0.46: "Cannot Purchase Bank Slot"; their log: "WowCompanionInteract forbidden: PurchaseBankTab()"): C_Bank.PurchaseBankTab is the game's own (ADDON_ACTION_FORBIDDEN from any add-on), so our box's Yes could never buy. Purchase is now ONE secure click of the game's own Purchase button (BankFrame.BankPanel.PurchaseButton: its OnClick shows the game's CONFIRM_BUY_BANK_TAB, which Dialogs mirrors on the bottom screen); the player's Yes there is the game's own button and its OnAccept buys. Touch: itrain col 2; X: a binding click of WowCompanionBankBuy. Armed only out of a fight, with the bank open, the game's panel on the tab we show, a tab to buy and the money for it (doc bank.buy); our own box and bkbuy never call the game any more. i191 TEST 1611 MERGE: fix/de-loot-once's i190 and feat/tooltip-scroll's i190, both kept (notes below).
--   i190 THE TOOLTIP'S STICK HOLD (feat/tooltip-scroll; the user, 2026-12-08: "contextual, hold the camera if the tooltip calls for it"): WC.tipStickHold, the right stick kept from the camera while a room's cut tooltip scrolls (Book b107's code 39; a lease). i189 MAKE SPACE FIRE-AT-FILL, TEST BUILDS ONLY (fix/hold-delete-anim; the user on test 1610: "on the deleting Items though it like charges the bar and then it looks like nothing happens and then does it deleting after like a second of nothing"; their pick: "Test fire-at-fill on the Thor"): LOOT.FILL.on (off; in memory only) is turned on only by the screen's "lootfill" cell, which only the app's TEST build taps (MakeSpaceFill.kt); on, Make Space's controller hold deletes the moment the bar fills, A still held (LOOT.msPad: the press's own C_Timer, no second click), the release then does nothing; blue / purple still ask their Yes / No (at the fill); "WCPROBE FILL" lines say fired-at-fill, then destroyed or refused (the game's ADDON_ACTION_BLOCKED / _FORBIDDEN words), and a refused item left on the cursor is cleared back into its slot; off = the release, as before; i188 FIRE WHEN FULL (fix/hold-delete-anim; the user on test 1610, asked "fire when the bar fills or on the release?": "Fire when full"): Quest log full's controller hold abandons the moment A has been held HOLD_SECONDS, still held (LOOT.qfPad: the press's own hold, its C_Timer at the fill; AbandonQuest and its two setters are not protected and need no hardware event), the release then does nothing; let go sooner = the hint, as before; Make Space's item delete is unchanged (on the release: the delete is a cursor pick-up + DeleteCursorItem, kept inside the press's own hardware event); i187 THE 1610 TEST BUILD MERGE: fix/ah-cursor-after-buy's i186 (the AH cursor held after a buy) next to fix/professions-1610's i186 (capture v24 preHide); both kept, their notes below
--   i190 NO LOOT WINDOW WHILE THE GAME CLOSES ITS OWN (fix/de-loot-once; the user on test 1610: "the loot window still flashes twice when disenchanting, once to show the loot and another blank window after including the loot all button on it."): the game hides its LootFrame only when its fade-out has run (0.1 s after LOOT_CLOSED) and isOpen trusts the frame, so the document built in that gap carried a loot window - with N.lootPassAt (the Disenchant grid's own loot) already cleared by LOOT_CLOSED, and nothing left in it: the app opened a second, empty window with its Loot All. Once LOOT_CLOSED is heard (and no LOOT_OPENED after it) the document carries no loot window (LOOT.closed); the hold lets go as ever (N.unhide keeps the fading window dark) (older notes as above)
--   i186 (fix/professions-1610, the user on test 1609 2026-12-08: "The leather working button works but it opens it on the top screen for like 3 seconds first"): capture v24 preHide - a game window a room is about to take is dark (alpha 0, shielded) from its first frame, inside its opening event, until the room's take holds it; back after a few seconds without the take, at the room's cancel, or with the proof gone (N.preHide). i185 (feat/text-input, the user 2026-12-07: "when looking at certain gear peices you cant see the actual stats on that gear until you go in and look at the prices. thats turbo shit, let me see the stats please."): A GEAR RESULT'S OWN STATS IN THE BROWSE LIST. A result row's tooltip was the game's item-key tooltip (C_TooltipInfo.GetItemKey: the base item; a piece whose stats come with the listing - a random suffix, bonus stats - shows none there), while the listings page reads each listing's own link. Now a gear result under the cursor (or the finger) whose listings the game holds shows its first listing's own link (C_TooltipInfo.GetHyperlink, the compare as before); the game holds none yet: they are asked for once per item key, after the cursor rests N.AH_PEEK_S s and the throttle is ready (C_AuctionHouse.SendSearchQuery), and the tooltip comes with ITEM_SEARCH_RESULTS_UPDATED. Not for commodities, nothing else changes. i184 (feat/text-input, the user 2026-12-07: "when buying something on the AH sometimes I think someone else buys the same thing so it just kinda sits there and looks like you buy something when you dont. I want it to drop that entry or refresh the list where your cursor is currently at so that you can keep going as normal"): A LISTING SOMEONE ELSE BOUGHT. After the game's PlaceBid (press 2, the player's own) AH.placed waits for the game's answer: AUCTION_HOUSE_PURCHASE_COMPLETED = "Bought"; the game's ItemNotFound (AUCTION_HOUSE_SHOW_ERROR, or its red "Item not found." text) = "Already sold" and that listing is dropped from the list at once; no answer in AH.BUY_WAIT s = "No answer from the game". Every ending asks the game for the listings again (SendSearchQuery, after the throttle when it is busy); the cursor keeps its place in the list (N.curAt). Nothing is ever bought again by itself: one press, one PlaceBid. A commodity the game refused (COMMODITY_PURCHASE_FAILED) says so and asks again too. i183 (feat/text-input, the user 2026-12-07: "we whould move the search bar in the AH to be above the reset, its so awkward to get to right now"): the auction house's search bar is its own row under the tabs, its box over Reset; Down from the tabs lands on the search box, Up from Reset comes back to it (the results' top: to Search), Down from the bar goes to Reset (or the results under Search). i182 (feat/professions-pass, the user 2026-12-07: "when inventory is full it breaks the menu a bit, we need to make a smare inventory management for if I go to craft and there isnt enough space ton then prompt the make inventory space screen and then go on to craft after the space it made" and "I want to make an optional button at the top of it to swap to disenchant if its available on the charactor"): capture v23, MAKE SPACE FOR A CRAFT. capture.space(id, req): the room that holds (Professions) asks for Make Space before its craft; it is suspended under it (the v21 suspension, no game window) and resumes when Make Space ends, told spec.resumed("craft", res): "room" (a slot made: the room shows its recipe with Create ready - the craft is NEVER cast from here, the player presses A again: one hardware press per protected cast), "back" (B), "de" (the Disenchant button: Make Space's optional top button, only when the character knows Disenchant; the room goes to the Disenchant grid and asks again when it comes back), "fight". doc.craft = { space, name, icon, de }; ACT.lootde; i181 i181 (feat/disenchant-rework, the user 2026-12-06: "make it only take up the left half, and the loot pop up on the right. so that its not flashing through a ton of screens"): capture v22, a holder may keep ANY loot window it shows itself (spec.lootPass() "own": the Disenchant grid's own result, no pop-up of ours, no late hand-over) and hand it to the ordinary pop-up with capture.lootPop(id) (bags full); a watchdog hands it over when that holder goes. i180 (the user's pick after i179: "Yes, fix the letters"): THE LETTERS ON TWO SHARED CELLS. Each letter had its own ibuy cell: right after a busy AH every ibuy column rested (its 40 results), so a finger's Open drew grey, and letters 41-50 never had one (40 columns). Now "mailrow lo" (letters 1..40) and "mailrow hi" (41..80) on isell, kept for the session; a press names its letter by the iqty cell first (ACT.qty -> MAIL.rowPick, ACT.mailrow), the i174 AH listings' way (tools/interact_tests/t_mailrows.lua); i179 (the user 12-02: "The mailbox open all button stays gray" ... "I think it happens when I buy a ton off of the AH"): THE MAILBOX'S CHROME IS RESERVED. Right after a busy AH visit every iact column was taken or resting (TapPad's 30 s quarantine), so the mailbox's tabs and Open All got none and the app drew them grey (tools/interact_tests/t_mailopenall.lua). Both tabs and Open All are now asked at the top for the whole session, on isell (no always-on user there; InteractRows maps "mailtab" / "mailopenall" there), and the window's Close on iact likewise. And (the user: "on the AH I want the Y glyph to be tied to the search bar instead of the reset button") Y on the AH's Buy tab opens the search box (ahedit text), no longer Reset; i178 (issue 606's feature, the owner's picks 2026-12-01: "Accented letters: hold a letter ..." and "To suggestions: friends, guild and recent mail names as tappable chips"): THE TO BOX'S NAMES. While the To box is typed, doc.mail.send.names lists the names a letter went to this session, the inbox's answerable senders (canReply, never the auction house or an NPC), the friends and the guild (online first), from the game's plain lists (a secret name left out; C_GuildInfo.GuildRoster out of a fight once a minute at most; nothing written); a name of the player's realm without "-Realm" (Ambiguate "mail"); a sent letter says to whom (sentTo / sentN / ck) so the app keeps its recent names. The accents need nothing here: Chat.lua chat43's UTF-8 byte cells already fill the borrowed field; i177 (issue 606, a player 11-30: "when I type in a characters name, it disappears when I move to the subject line"): SEND MAIL KEEPS A BOX'S TYPED WORDS. The typed words reach MAIL.form only through the keyboard's Done; a finger on another box (or Send, a tab) opened that box over the typed one and the words were dropped (the auction house's red Search got the same fix in i167). The app now hands the open box's words over first (the keyboard's own Done) and opens the next box after; here: mailedit on the box already open keeps its typed words (no re-open that put the old value back into Chat's field), and mailsend refuses while a mail box is still open (a letter never goes without the words on the screen, e.g. to the name committed before); i176 (the user's pick for the quest log full screen: "Confirm like delete-item"): the abandon is A HELD 1 s on the quest (Make Space's hold), a short A only hints; the arm / confirm box (qfask / qfyes / qfno) is gone, a row's cell is qfdel (a finger's 1 s hold); i175 (the user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new screen that pops up similar to our delete Item screen that basically let's me choose a quest to abandon to make space, sorted by the quests that are low level"): QUEST LOG FULL (LOOT.QF, doc.qfull): our Accept counts the log first, the game's refusal opens it too; grey / low level first; a pick only arms, the box's Abandon is the game's own abandon; then the offer accepted again; i174 (the user, 2026-11-26: "When buying stuff on the AH for some reason the buttons are just staying gray", then "I was in dual screen, its just how its been working. It still works but visually its gray"): an item's listings no longer take ibuy cells of their own beside the browse results' (up to 60 on a 40-column row whose freed columns rest 30 s: opening an item from a long list left its listings no cell, so the app drew Buy Now and the confirm's Buy Now grey while the controller's A still bought); a finger's listing is ONE iact cell, "ahlist", asked whenever the AH is open, with the row's number through the iqty cell just before (AH.pick, as the favourite star's); ACT.ahlist runs ACT.ahrow on that row (press 1 arms, press 2 on the same row within AH_ARM buys: the player's own two presses, as before); no number or an old one is refused; the browse results keep their cells while an item is open, so Back finds them at once; i173 (issue 590, the AH Sell grid: items the game refuses no longer vanish): AH.sellBags also lists the bags' items C_AuctionHouse.IsSellItemValid refuses, in sell.no (no tap cell, no cursor stop), each with the game's own reason as a word - "bound" (the slot's isBound), "quest" (GetContainerItemQuestInfo), "damaged" (GetContainerItemDurability below its most), else "no"; a bag header counts them (x) and a bag with only refused items still gets its header; the report's auction line carries sx (their count) beside sb; i172 (THE 11-19 TEST BUILD MERGE, code 1504: feat/ah-favorites, built on i169 and tagged i172 / i172b, merged on top of i171; i172 = the AH favorites; every i171 change (L / R over the three tabs, Reset on every tab, the Sell form's 14 cells on isell for the whole visit, Y less / X more, Start = Post on Sell) and every i172 / i172b change kept. The cell budget: isell asks the form's 14 cells then "ahfav" (15 fixed cells, the Sell tab's bag items after them); ipick asks "ahcat fav" before the categories, the Filter list and the bag headers; Select is held on the Buy tab only, Start on Sell with an item only, L / R on every tab); i172b (the user's two calls, 2026-11-19): the star is on SELECT, not RT (held the trainer's way, npcExtra PADBACK: the bar's Select listener stands aside while an NPC window holds, and its sink refuses a press while the window keeps Select), RT the game's again; the window OPENS on Favorites when HasFavorites() (the game's QueryAll(AllFavorites) on show; a busy throttle asks again on AUCTION_HOUSE_THROTTLED_SYSTEM_READY); i172 (feat/ah-favorites, the user 2026-11-19: "I should be able to see my favorites list to star in the AH, and also be able to set favorites on things"): the Browse list gets Favorites under Reset (the game's C_AuctionHouse.SearchForFavorites, its results as the browse results; A again folds it, B goes back), and Select (i172b; RT in i172) / a finger on a row's star toggles the item's favourite (C_AuctionHouse.SetFavoriteItem(itemKey, not IsFavoriteItem): NOT restricted, no HasRestrictions, called like SendBrowseQuery through run()); a finger names the row through the iqty cell (k-1 = row k) then the isell "ahfav" cell; both new cells (isell "ahfav", ipick "ahcat fav") stay claimed on every tab while the window is open, so a tab change never frees them into quarantine; i171 (fix/ah-tabs-lr, the user 2026-11-19 on 1502): L / R visit the AH's three tabs in the game's order (Buy, Sell, Auctions; AH.tabStep, no wrap; Sell was skipped); the AH's cell budget - Reset asked on every tab, the Sell form's 14 cells on isell for the whole visit (Duration / Buyout only / Post had no iact column, so the confirm's Post drew grey and Reset lost its cell after a tab change); the quantity is Y less / X more (the user's ruling: Y is the left button on the Nintendo layout); i170 (THE 11-19 TEST BUILD MERGE, code 1502: fix/pet-trainer, built on i165 and tagged i170, merged on top of i169; i170 = the pet trainer; every i169 change (the AH grid, Start Post, Reset, Open All, tooltips, the stay cell) and every i170 / i170b change kept); i170b (same tag, the coordinator 2026-11-19: everything from the bottom screen): a service off the game's visible page is SCROLLED into it first - the add-on asks the app (doc.trainer.pts / ptsn: up or down, rows, the arrow / track / list boxes, the click point) for a real click on the game's own scroll arrow (one row) or track (one page), the shield passing the mouse meanwhile; it looks again every 0.15 s, at most 8 clicks, then "Couldn't reach it in the game's list"; i170 (fix/pet-trainer; the user, 2026-11-19: "the pet training in general is super inconsistent, it opens and doesnt work halfd the time or shows stuff thats already know for the pet regardless of the filter"): every trainer command names its service by identity (name + rank, TRN.key: "train <i> <k>", the slot keyed so too) and the index is looked up again at press time; the list honours the game's three filters by kind, and at a PET trainer a service the pet's own book already has at that rank or higher is known ("used", pk); the pet press is a checked chain (N.petTrain: the game's row looked up again after every list rebuild, the Train cell armed only after the game took OUR selection, disarmed after one Train / a timeout / any doubt; a service off the game's visible page, a tainted window or a press while one is on its way is refused with its reason, never the old select-then-Train that bought the window's own selection); TRAINER_DESCRIPTION_UPDATE / TRAINER_SERVICE_INFO_NAME_UPDATE / UNIT_PET_TRAINING_POINTS / SPELLS_CHANGED refresh an open trainer and TRAINER_SHOW looks again at 0.5 s; i165 THE 11-16 TEST BUILD MERGE, part 3: feat/big-voice tagged i161 as well (= i161v here, voice on the mail and auction boxes), kept on top of i164; i161v (voice1, the user 2026-11-16: voice to text in the message box and ALL search boxes, "A opens the keyboard, X opens our own voice prompt"; the pick: "Every box that takes words ... auction search, mail subject and letter ... Not numbers, mail 'To' names"): X on Send Mail's Subject and letter and on the auction house's search box opens the SAME field as A (ACT.mailedit / ACT.ahedit, the keyboard's field from Chat.lua) with a voice flag, and doc.kbd says v = 1 so the app's keyboard opens on its voice page; the words are copied into the field by the app as typed ones are. Mail's To, the money and the level boxes keep X as before; no game call is added; i164 THE 11-16 TEST BUILD MERGE, part 2: feat/big-disenchant tagged i161 as well (= i161d here, the Disenchant grid's capture spec.lootPass), kept with i161c's spec.lootUnder / resumed: capture v21 carries both; i161d (review of i161d, before release: the auto-loot flag is LOOT.autoOn - as LOOT.auto it overwrote Make Space's auto-loot function of that name at the first LOOT_OPENED, so its delete-then-loot threw; a take made in a fight keeps spec.lootPass too); i161d (bags-de1, the Disenchant grid; the user's list 2026-11-16: "It stays open after each one; B closes it", and their pick 3a: "With your Auto Loot on, the mats go straight to your bags and a small strip shows what you got. With it off, our loot pop-up comes up ... then the grid comes back"): capture v21 spec.lootPass - a holder that asks (the Bags room's Disenchant grid) KEEPS the pad through an AUTO loot window (LOOT_OPENED's autoLoot): no guestLost, no pop-up in the document (the game's window stays dimmed while Auto Loot takes the mats); a loot window still open LOOT.PASS_S after it opened (full bags) takes the ordinary path (the pop-up, Make Space). A loot that is not auto, or any holder that did not ask, is unchanged; nothing written, no Blizzard call; i163 THE 11-16 TEST BUILD MERGE: the 1.0.33 merge (i162m) and feat/loot-popups (i162p) both tagged i162, both kept; i162p (loot-pop, the user 2026-11-16: "I have also noticed that the loot roll window is delayed and buggy, sometimes making me press the button twice to move on or even just taking like 2 second after accepting an input to move on"): a NEW roll's cells are in its very FIRST dialogs document (WC.rollCells gives a roll without cells its cells at once, LOOT.rollCellsFor: START_LOOT_ROLL looked at the dialogs a frame before this file's own document gave the roll its cells, so a touch in that gap found "no tap cell" and had to be made again); the cells skip a roll the player answered (Dialogs d34's WC.dialogs.rolled) as Dialogs' list does, so the two count the same four; ACT.roll refuses a roll already answered ("already rolled": a second press never calls RollOnLoot again); i162m THE 1.0.33 TEST BUILD MERGE (code 1475): feat/wk-containers and fix/wk-bufftips both tagged i161, both kept (capture v21, a loot window over its own room = i161c; the tooltip-hold counts for Trail tt4 = i161t); i161c (wk-containers; the user, 2026-11-16: "opening containers from my bags is a little cluncky, there is not a button although weirdly x does work to open them, it opens the loot menu back in the home room, it should just open the loot menu inside of the bags and then keep the player inside of the bag room."): CAPTURE v21, A LOOT WINDOW OVER ITS OWN ROOM. A room whose spec says the loot is its own (spec.lootUnder(), Bags: a bag item of its own opened a moment ago) is SUSPENDED under the loot window instead of lost: its windows stay hidden, its keys are the loot window's (our sink, its extra keys back to the game), the document says under = the room, and when the loot window closes (looted, B, walked away) the room RESUMES exactly as it was (rel by "resume", spec.resumed("loot"); never "B", so the app stays in the room). Out of a fight only: a fight that starts while it is suspended lets the room go as before (lost "npc"), and a loot window opening in a fight is today's; a waiting take waits on behind the resumed room (an overlay goes over it); the room letting go meanwhile keeps the loot window hidden. Nothing new is called in the game. Review of i161 (the user's words above: "keep the player inside of the bag room"): (1) a take waiting at the resume no longer WINS it (the room told lost "taken", the app sent Home): N.wait does not say when it queued, so a pop-up already waiting behind Bags before the box was opened sent the player Home after every loot - it now waits on behind the resumed room, as v20's resume leaves it; (2) THE DOUBLE B: the loot window's B is our secure close acting on the PRESS (ActionButtonUseKeyDown), so a resume before that B's release handed the release to the room as its own B (Bags left, Home): N.release marks it (N.resumeEat) and the frame / the binding route hand that one release on as its press went (N.resumeEaten), never to the room; nothing else changed; i161t (Trail tt4; the user, 2026-11-16: "tooltips for buffs are still popping up on the top screen even though they are off"): proof.tipc.st = WC.tips.stats(), the counts of what each tooltip hold caught (adopted frames, type hooks on, catches at show / every frame / layout / fillers / type hooks, hover shields up, the last frame a per-frame hold caught) - read only, nothing else changed; i160 (issue #233, a player at a vendor: "I cannot compare whether an item is stronger or weaker than the one I have equipped, or see its sell value"; the user, 2026-11-13: "yes on the triage things"): THE SELL PRICE. The game draws an item's "Sell Price:" as coins from its own tooltip line (C_TooltipInfo line type SellPrice: the copper in `price`, no text of its own - TooltipDataRules.SellPrice -> GameTooltip_OnTooltipAddMoney), and linesOf kept only lines with a left text, so every tooltip we sent (vendors, the Bags room, loot, chat links) lost it. Now that line is kept as { t = the game's SELL_PRICE word + ":", m = the copper } and the app draws the coins (TipStack -> UiKit.TipLine.money); read-only, nothing else changed. Review of i160: a WORN piece's tooltip (the compare entries' lines) leaves it out, as the game's own shopping tooltip does (TooltipDataRules.SellPrice: only when not tooltip.isShopping); i159 (bags-nocmp1, the user 2026-11-13: "the bag items are still showing currently equipped, I dont want to see that, but I do want to see the stat changes at the bottom of that weapon if I equip it"): N.tipOf(key, opt) - opt.nw (the Bags room only, through WC.tipOf) leaves the WORN pieces' tooltips unread: each compare entry carries only the game's stat-change lines (the blank, the header, the changes; dn as before) and nw = true, and the app takes a worn piece's own text from the bags document's equipped rows (read once per gear change) for the Compare sheet; every other caller (vendors, loot rolls, chat links) is unchanged; i158 (bags-act2, review of i157; the user's pick 2026-11-13: "a two-hander compares vs main hand + off hand together"): a build that ignores the paired GetItemComparisonDelta's extra arguments answers the main hand's changes alone - the same lines as the plain form are taken as "not given", so the app counts against both hands instead of labelling the main hand's as the pair's; nothing else changed; i157 (bags-act1, the user's pick 2026-11-13: "a two-hander compares vs main hand + off hand together; empty slot shows all gains"): N.tipOf's compare - a two-hander shows BOTH worn hands, its stat changes against the pair (the game's paired GetItemComparisonDelta; the off hand's entry pair = 16, the main hand's with = 17), an off-hand piece while a two-hander is worn compares with that two-hander, and each compare entry says how many of its last lines are the game's changes (dn) so the app counts its own only where the game gave none; nothing else changed; i156 (bags-tip1, the user 2026-11-13: "the tool tip shows one thing for a half second and has to load the rest"): N.tipOf reads an item's tooltip ONCE - the compare's item (its guid / link) comes from that same read, it was read a second time for it (bags_design_1113.md fix 3); nothing else changed; i155 (issue #88, 1.0.21: "Unable to post items on auctionhouse. button is gray on ever item i try to post"): DIAGNOSTICS ONLY - the cause is not in the report (its summary keeps numbers one level deep, so the Sell form was invisible); the auction document now carries the Sell form in numbers (tn the tab, sb sellable stacks, sw what stops Post: AH.sellWhy's code, sst the post status, sp / sq / sbo / sauto), no behaviour change; i154 (issue #50, 1.0.16: "the ingame mailbox interface itemselection has a problem whn you try to put multiple items into a single mail its very dificult to select the items"): SEND MAIL'S BAG LIST STAYS UP for the next attachment, as the game's own bags do (each right-click attaches one more): after an item goes onto the letter the list closes only when the letter is full; the cursor moves on to the next item that can still go (the one just attached is locked in its slot); when the list closes (B, Close, full) the cursor is on the letter's attachments ("+" or the last one), not back on the tab row; i153 (#183, 1.0.25: "Not able to send messages in chat/guild/whisper/party/etc"; its log had no Interact document and every hold "no controller capture"): WC.interactStage marks how far this file ran (top / guard / cap / end) and WC.interactIV its version, so Chat.lua's login probe can tell "never ran" from "stopped halfway" (nothing else changed); i152 (router-heal): THE ROUTER NEVER STAYS IN ROOM MODE OUT OF A FIGHT (the user, 2026-11-12: "I died and then my jump input just stopped working", "its not just a, inputs work like I can see the button pushing but its not actually doing anything in game"): the player died in a fight, the app's ENTER for the DEATH pop-up landed just AFTER PLAYER_REGEN_ENABLED, its FLIP set wc-mode "room" on all 8 router buttons and N.fightEntered (out of combat) left it - every routed press went to our empty sink until the next fight's end. Now an ENTER out of a fight (N.fight nil: the pull's pre-lockdown window keeps its room mode) clears it at once, and N.modeHeal clears any out-of-fight room mode at every document, PLAYER_REGEN_ENABLED, PLAYER_DEAD / ALIVE / UNGHOST / ENTERING_WORLD and a 1 s watchdog (doc.modeFix counts them); the document always reports doc.routerMode, doc.routerLeave (no fight, no holder) and doc.dead, so the app's reconciler taps LEAVE itself and never ENTERs for a dead player's DEATH pop-up alone; i151 (b-home): B GOES HOME FROM EVERY ROOM IN A FIGHT (the user, 2026-11-12: "ALL ROOMS SHOULD ALWAYS GO HOME WITH B EVEN IN COMBAT"; on 1429 B in the Bags room did nothing after the pull): a room whose own B at its top level lets go through capture.release(id, "B") (Bags, Character, the Spellbook / Talents / Controller book, Calendar, Group Finder, Social, Quests) was answered "tap leave" in a fight and nobody told the app, so Bags stayed on screen holding the pad; now that release asks the app to go Home (doc.fightHome = { n, who }; nothing written, the room still holds until the app's LEAVE tap, which closes its window as before); i150: int/1429, both above; i145 (accept-space): (the user, 2026-11-11, i144 follow-up) QuestieDB is asked BEFORE the starter shortcut: the server checks room for the item a quest hands out before it uses up the starter, so an item-begun quest that hands out ANOTHER item still opens Make Space first with full bags (LOOT.acceptNeedsRoom); i144 (accept-space): ACCEPT WITH FULL BAGS ASKS FOR SPACE ONLY WHEN THE QUEST GIVES AN ITEM (the user, 2026-11-11: "Accepting that quest with a full bag asked me to delete an Item but I didn't actually need more space"; [Ripped Missive] started it): a quest begun from a bag item frees that item's slot, so it is accepted at once; otherwise QuestieDB (when installed) says whether the quest hands out an item (its sourceItemId); unknown = Make Space first as before (LOOT.acceptNeedsRoom); i148 (combat-nav): COMBAT NAV REVIEW FIXES (the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything like normal"): a stray ENTER's "app" holder ends with the fight (released at PLAYER_REGEN_ENABLED, never re-bound); Step 5a's "left behind" looks only at the held window's own frames, counts a fading loot window as closed and looks again every half second of the fight (N.behindCheck), the shields of what closed go at once; a fight that began in the game menu stays the game's to its end (no ENTER, doc.gmFight); while the app shows a pop-up as its box in a fight, A and B are the app's alone (Dialogs d28 WC.dialogs.mirrored); i147: COMBAT NAV STEP 5 (combat_nav_design.md; the user, 2026-11-11: "If I am looting ... my dpad should not stop working"): 5a the fight's leave never unhides a window it could not close (hidden by alpha, the shields kept, N.release waits) until PLAYER_REGEN_ENABLED, when the out-of-combat path takes it back (an NPC window held again, anything else released); 5c a pre-aimed leave per game window (WowCompanionRoomLeave1..7 on Dialogs d27's cells: loot, map, gossip, quest, merchant, trainer, bank; aimed out of combat at each window's own close) and doc.fightLeave names the held window's own one (an npc hold, a room taken mid-fight) - the pull's generic leave stays with the holder it was aimed for (N.fcFor); i146: COMBAT NAV STEP 4 (combat_nav_design.md; the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything like normal"): B in room mode goes to our sink as PAD2 like every other key (wc-room-dest), so the app's own B chain decides; LT + RT + B is the secure escape (wc-esc = the leave button, PadMap m135); B at a held window's top level in a fight never runs the game's close from our code - it steps doc.fightBack and the app taps the LEAVE; doc.npcLeft says a window left with B wants the pad no more; i145: COMBAT NAV STEP 3 (combat_nav_design.md; the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything like normal"): the document reports who has the pad in a fight (fightMode "room" / "game", read back from the router's wc-mode) and the ENTER cell always (fightEnter) for the app's reconciler (PadOwnerSync); room to room in a fight is an IN-PLACE SWAP for every guest holder (the old one lost "taken", nothing written, its window kept hidden by alpha); a stray ENTER holds as the guest "app" (keys swallowed, never the orphan-NPC leave); i144: COMBAT NAV STEP 2 (combat_nav_design.md; the user, 2026-11-11: "everything on the bottom screen breaks in combat"): every pull keeps what holds - a room whatever the Hub's NPC-windows bit, an "npc" hold with it - and ONLY the game menu open at the pull lets go (its lock: doc.gmLock while it shows); the fight hold is built (F.make) and armed (N.armIdle) out of combat at every document, so a /reload in a fight blocks nothing and arms at its end; loot in a fight is the bottom screen's whatever the loot-on-top switch (LOOT.top reads off in the lockdown) and the NPC-windows bit (N.fightLoot); the fight's end gives an "npc" holder its bindings and the grab back (N.check); i143: A QUEST WINDOW ANOTHER ADD-ON CLOSED NEVER STICKS (the user, 2026-11-11: "polestar forced me into accepting a quest ... now my bottom screen is stuck with a blank quest page that wont close"; the log: quest stage "detail", id 0, title "" every 15 s): Polestar accepts INSIDE the game's QUEST_DETAIL, its nested QUEST_FINISHED reached us before our own QUEST_DETAIL, so the window read open forever with nothing in it, and B (Decline: "no quest id") could not close it. Now the game's own quest state decides: no quest (id 0, no title; a greeting with nothing offered) = closed, whatever the order of the events (LOOT.questGone), the open events skip a window already gone, and B on such a window just closes it; i142: PET TRAINING SELECTS THROUGH THE GAME'S OWN ROW (the user, 2026-11-10: "its not doing anything when I train my pet"; the log 17:40: five selects counted, five itrain taps sent, nothing learned - the game's window never took the selection, so its Train button stayed off): the skill's row in the game's trainer list is clicked by a secure "click" cell (itrain col 1) before the Train button (col 0), and a pet skill's cost is checked against the pet's TRAINING POINTS; i141: PET TRAINING by the game's own Train button (issue 90: "Pet training causes an addon error and requires a restart": BuyTrainerService from our code is FORBIDDEN at a pet trainer) - "train <i>" only selects there, the secure row "itrain" clicks ClassTrainerTrainButton; i140: B on an NPC window is a SECURE click of the window's own close button (N.closeAim; ACT.close's CloseMail / CloseLoot ... from our code tainted the controller: the loot-close SetPreferredGamepadInteractTarget error); i139: the trade's bags without soulbound items; the seventh slot opens your soulbound items (equipped first) to be enchanted; the app shows it, so a stale addon is visible. i138: the trade window's controller (the user on test15): X = Trade, Y = the gold, B = Cancel, the left stick moves the cursor, the right stick scrolls the bags; no Trade / Cancel stops; i137: THE TRADE WINDOW (N.trd); i169 (THE 11-19 TEST BUILD MERGE, code 1501: fix/stream-cursor and feat/ah-post-grid BOTH tagged i167; here = i167s, the stay cell, and i167a, the AH grid, with i168 on top of i167a; all kept; i166 stays retired); i168 (the user's rulings on i167, 2026-11-19: "keep x as the stack quantity use a different button for post", then "Start / Menu"): X / Y are the Sell tab's quantity again (- / +, A on it = Max) and Left from its row goes to the grid as before; Post is START (PADFORWARD, kept from the game while an item is in the Sell form, as the trainer keeps Select): press 1 the confirm, Start again (or A) posts; Open All goes on while the next item fits anywhere (a free slot of a bag whose family takes it - profession and reagent bags too - or room on a stack of it) and stops only when it fits nowhere; i167a (ah-post-grid, the user 2026-11-19: "We need to seriously improve the ah experience"): THE SELL TAB is a grid with a folding header per bag (AH.SCOLS a row; A or a touch on a header folds it, ahsfold); picking an item puts the cursor on Post; X is Post (A stays for the fields; the quantity steps with D-pad Left / Right on its row); after a post the form clears at once as the game's own ClearPost and the cursor goes back to the grid cell it came from (or the nearest left), the scroll kept; the throttle ("One moment") is looked at again every half second while it greys Post (the ready event can be missed); a B that closed the keyboard never also steps back (N.kbdB eats its release); a second tap on the selected category goes up a level (collapse / deselect); Reset (ahreset, Y) clears the word, the category and the filters; the item rows' tooltips come from the row's own link and the item key asks with its required level, again when the item data arrives; the mailbox's Open All (mailopenall, X on the inbox) takes every letter's money and items one paced call at a time, never a COD letter, stopping when the bags are full; i167s (fix/stream-cursor; i166 was bags-take4's, taken out, so not reused, the user 2026-11-19 streaming: "the cursor keeps randomly showing on the game"): the iact cell "stay" (ACT.stay -> Dialogs d35's WC.dialogs.stay), the stream's ONE sign of life per newly drawn set of dialogs instead of a click every 5 s; nothing else changed; i165 THE 11-16 TEST BUILD MERGE, part 3: feat/big-voice tagged i161 as well (= i161v here, voice on the mail and auction boxes), kept on top of i164; i161v (voice1, the user 2026-11-16: voice to text in the message box and ALL search boxes, "A opens the keyboard, X opens our own voice prompt"; the pick: "Every box that takes words ... auction search, mail subject and letter ... Not numbers, mail 'To' names"): X on Send Mail's Subject and letter and on the auction house's search box opens the SAME field as A (ACT.mailedit / ACT.ahedit, the keyboard's field from Chat.lua) with a voice flag, and doc.kbd says v = 1 so the app's keyboard opens on its voice page; the words are copied into the field by the app as typed ones are. Mail's To, the money and the level boxes keep X as before; no game call is added; i164 THE 11-16 TEST BUILD MERGE, part 2: feat/big-disenchant tagged i161 as well (= i161d here, the Disenchant grid's capture spec.lootPass), kept with i161c's spec.lootUnder / resumed: capture v21 carries both; i161d (review of i161d, before release: the auto-loot flag is LOOT.autoOn - as LOOT.auto it overwrote Make Space's auto-loot function of that name at the first LOOT_OPENED, so its delete-then-loot threw; a take made in a fight keeps spec.lootPass too); i161d (bags-de1, the Disenchant grid; the user's list 2026-11-16: "It stays open after each one; B closes it", and their pick 3a: "With your Auto Loot on, the mats go straight to your bags and a small strip shows what you got. With it off, our loot pop-up comes up ... then the grid comes back"): capture v21 spec.lootPass - a holder that asks (the Bags room's Disenchant grid) KEEPS the pad through an AUTO loot window (LOOT_OPENED's autoLoot): no guestLost, no pop-up in the document (the game's window stays dimmed while Auto Loot takes the mats); a loot window still open LOOT.PASS_S after it opened (full bags) takes the ordinary path (the pop-up, Make Space). A loot that is not auto, or any holder that did not ask, is unchanged; nothing written, no Blizzard call; i163 THE 11-16 TEST BUILD MERGE: the 1.0.33 merge (i162m) and feat/loot-popups (i162p) both tagged i162, both kept; i162p (loot-pop, the user 2026-11-16: "I have also noticed that the loot roll window is delayed and buggy, sometimes making me press the button twice to move on or even just taking like 2 second after accepting an input to move on"): a NEW roll's cells are in its very FIRST dialogs document (WC.rollCells gives a roll without cells its cells at once, LOOT.rollCellsFor: START_LOOT_ROLL looked at the dialogs a frame before this file's own document gave the roll its cells, so a touch in that gap found "no tap cell" and had to be made again); the cells skip a roll the player answered (Dialogs d34's WC.dialogs.rolled) as Dialogs' list does, so the two count the same four; ACT.roll refuses a roll already answered ("already rolled": a second press never calls RollOnLoot again); i162m THE 1.0.33 TEST BUILD MERGE (code 1475): feat/wk-containers and fix/wk-bufftips both tagged i161, both kept (capture v21, a loot window over its own room = i161c; the tooltip-hold counts for Trail tt4 = i161t); i161c (wk-containers; the user, 2026-11-16: "opening containers from my bags is a little cluncky, there is not a button although weirdly x does work to open them, it opens the loot menu back in the home room, it should just open the loot menu inside of the bags and then keep the player inside of the bag room."): CAPTURE v21, A LOOT WINDOW OVER ITS OWN ROOM. A room whose spec says the loot is its own (spec.lootUnder(), Bags: a bag item of its own opened a moment ago) is SUSPENDED under the loot window instead of lost: its windows stay hidden, its keys are the loot window's (our sink, its extra keys back to the game), the document says under = the room, and when the loot window closes (looted, B, walked away) the room RESUMES exactly as it was (rel by "resume", spec.resumed("loot"); never "B", so the app stays in the room). Out of a fight only: a fight that starts while it is suspended lets the room go as before (lost "npc"), and a loot window opening in a fight is today's; a waiting take waits on behind the resumed room (an overlay goes over it); the room letting go meanwhile keeps the loot window hidden. Nothing new is called in the game. Review of i161 (the user's words above: "keep the player inside of the bag room"): (1) a take waiting at the resume no longer WINS it (the room told lost "taken", the app sent Home): N.wait does not say when it queued, so a pop-up already waiting behind Bags before the box was opened sent the player Home after every loot - it now waits on behind the resumed room, as v20's resume leaves it; (2) THE DOUBLE B: the loot window's B is our secure close acting on the PRESS (ActionButtonUseKeyDown), so a resume before that B's release handed the release to the room as its own B (Bags left, Home): N.release marks it (N.resumeEat) and the frame / the binding route hand that one release on as its press went (N.resumeEaten), never to the room; nothing else changed; i161t (Trail tt4; the user, 2026-11-16: "tooltips for buffs are still popping up on the top screen even though they are off"): proof.tipc.st = WC.tips.stats(), the counts of what each tooltip hold caught (adopted frames, type hooks on, catches at show / every frame / layout / fillers / type hooks, hover shields up, the last frame a per-frame hold caught) - read only, nothing else changed; i160 (issue #233, a player at a vendor: "I cannot compare whether an item is stronger or weaker than the one I have equipped, or see its sell value"; the user, 2026-11-13: "yes on the triage things"): THE SELL PRICE. The game draws an item's "Sell Price:" as coins from its own tooltip line (C_TooltipInfo line type SellPrice: the copper in `price`, no text of its own - TooltipDataRules.SellPrice -> GameTooltip_OnTooltipAddMoney), and linesOf kept only lines with a left text, so every tooltip we sent (vendors, the Bags room, loot, chat links) lost it. Now that line is kept as { t = the game's SELL_PRICE word + ":", m = the copper } and the app draws the coins (TipStack -> UiKit.TipLine.money); read-only, nothing else changed. Review of i160: a WORN piece's tooltip (the compare entries' lines) leaves it out, as the game's own shopping tooltip does (TooltipDataRules.SellPrice: only when not tooltip.isShopping); i159 (bags-nocmp1, the user 2026-11-13: "the bag items are still showing currently equipped, I dont want to see that, but I do want to see the stat changes at the bottom of that weapon if I equip it"): N.tipOf(key, opt) - opt.nw (the Bags room only, through WC.tipOf) leaves the WORN pieces' tooltips unread: each compare entry carries only the game's stat-change lines (the blank, the header, the changes; dn as before) and nw = true, and the app takes a worn piece's own text from the bags document's equipped rows (read once per gear change) for the Compare sheet; every other caller (vendors, loot rolls, chat links) is unchanged; i158 (bags-act2, review of i157; the user's pick 2026-11-13: "a two-hander compares vs main hand + off hand together"): a build that ignores the paired GetItemComparisonDelta's extra arguments answers the main hand's changes alone - the same lines as the plain form are taken as "not given", so the app counts against both hands instead of labelling the main hand's as the pair's; nothing else changed; i157 (bags-act1, the user's pick 2026-11-13: "a two-hander compares vs main hand + off hand together; empty slot shows all gains"): N.tipOf's compare - a two-hander shows BOTH worn hands, its stat changes against the pair (the game's paired GetItemComparisonDelta; the off hand's entry pair = 16, the main hand's with = 17), an off-hand piece while a two-hander is worn compares with that two-hander, and each compare entry says how many of its last lines are the game's changes (dn) so the app counts its own only where the game gave none; nothing else changed; i156 (bags-tip1, the user 2026-11-13: "the tool tip shows one thing for a half second and has to load the rest"): N.tipOf reads an item's tooltip ONCE - the compare's item (its guid / link) comes from that same read, it was read a second time for it (bags_design_1113.md fix 3); nothing else changed; i155 (issue #88, 1.0.21: "Unable to post items on auctionhouse. button is gray on ever item i try to post"): DIAGNOSTICS ONLY - the cause is not in the report (its summary keeps numbers one level deep, so the Sell form was invisible); the auction document now carries the Sell form in numbers (tn the tab, sb sellable stacks, sw what stops Post: AH.sellWhy's code, sst the post status, sp / sq / sbo / sauto), no behaviour change; i154 (issue #50, 1.0.16: "the ingame mailbox interface itemselection has a problem whn you try to put multiple items into a single mail its very dificult to select the items"): SEND MAIL'S BAG LIST STAYS UP for the next attachment, as the game's own bags do (each right-click attaches one more): after an item goes onto the letter the list closes only when the letter is full; the cursor moves on to the next item that can still go (the one just attached is locked in its slot); when the list closes (B, Close, full) the cursor is on the letter's attachments ("+" or the last one), not back on the tab row; i153 (#183, 1.0.25: "Not able to send messages in chat/guild/whisper/party/etc"; its log had no Interact document and every hold "no controller capture"): WC.interactStage marks how far this file ran (top / guard / cap / end) and WC.interactIV its version, so Chat.lua's login probe can tell "never ran" from "stopped halfway" (nothing else changed); i152 (router-heal): THE ROUTER NEVER STAYS IN ROOM MODE OUT OF A FIGHT (the user, 2026-11-12: "I died and then my jump input just stopped working", "its not just a, inputs work like I can see the button pushing but its not actually doing anything in game"): the player died in a fight, the app's ENTER for the DEATH pop-up landed just AFTER PLAYER_REGEN_ENABLED, its FLIP set wc-mode "room" on all 8 router buttons and N.fightEntered (out of combat) left it - every routed press went to our empty sink until the next fight's end. Now an ENTER out of a fight (N.fight nil: the pull's pre-lockdown window keeps its room mode) clears it at once, and N.modeHeal clears any out-of-fight room mode at every document, PLAYER_REGEN_ENABLED, PLAYER_DEAD / ALIVE / UNGHOST / ENTERING_WORLD and a 1 s watchdog (doc.modeFix counts them); the document always reports doc.routerMode, doc.routerLeave (no fight, no holder) and doc.dead, so the app's reconciler taps LEAVE itself and never ENTERs for a dead player's DEATH pop-up alone; i151 (b-home): B GOES HOME FROM EVERY ROOM IN A FIGHT (the user, 2026-11-12: "ALL ROOMS SHOULD ALWAYS GO HOME WITH B EVEN IN COMBAT"; on 1429 B in the Bags room did nothing after the pull): a room whose own B at its top level lets go through capture.release(id, "B") (Bags, Character, the Spellbook / Talents / Controller book, Calendar, Group Finder, Social, Quests) was answered "tap leave" in a fight and nobody told the app, so Bags stayed on screen holding the pad; now that release asks the app to go Home (doc.fightHome = { n, who }; nothing written, the room still holds until the app's LEAVE tap, which closes its window as before); i150: int/1429, both above; i145 (accept-space): (the user, 2026-11-11, i144 follow-up) QuestieDB is asked BEFORE the starter shortcut: the server checks room for the item a quest hands out before it uses up the starter, so an item-begun quest that hands out ANOTHER item still opens Make Space first with full bags (LOOT.acceptNeedsRoom); i144 (accept-space): ACCEPT WITH FULL BAGS ASKS FOR SPACE ONLY WHEN THE QUEST GIVES AN ITEM (the user, 2026-11-11: "Accepting that quest with a full bag asked me to delete an Item but I didn't actually need more space"; [Ripped Missive] started it): a quest begun from a bag item frees that item's slot, so it is accepted at once; otherwise QuestieDB (when installed) says whether the quest hands out an item (its sourceItemId); unknown = Make Space first as before (LOOT.acceptNeedsRoom); i148 (combat-nav): COMBAT NAV REVIEW FIXES (the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything like normal"): a stray ENTER's "app" holder ends with the fight (released at PLAYER_REGEN_ENABLED, never re-bound); Step 5a's "left behind" looks only at the held window's own frames, counts a fading loot window as closed and looks again every half second of the fight (N.behindCheck), the shields of what closed go at once; a fight that began in the game menu stays the game's to its end (no ENTER, doc.gmFight); while the app shows a pop-up as its box in a fight, A and B are the app's alone (Dialogs d28 WC.dialogs.mirrored); i147: COMBAT NAV STEP 5 (combat_nav_design.md; the user, 2026-11-11: "If I am looting ... my dpad should not stop working"): 5a the fight's leave never unhides a window it could not close (hidden by alpha, the shields kept, N.release waits) until PLAYER_REGEN_ENABLED, when the out-of-combat path takes it back (an NPC window held again, anything else released); 5c a pre-aimed leave per game window (WowCompanionRoomLeave1..7 on Dialogs d27's cells: loot, map, gossip, quest, merchant, trainer, bank; aimed out of combat at each window's own close) and doc.fightLeave names the held window's own one (an npc hold, a room taken mid-fight) - the pull's generic leave stays with the holder it was aimed for (N.fcFor); i146: COMBAT NAV STEP 4 (combat_nav_design.md; the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything like normal"): B in room mode goes to our sink as PAD2 like every other key (wc-room-dest), so the app's own B chain decides; LT + RT + B is the secure escape (wc-esc = the leave button, PadMap m135); B at a held window's top level in a fight never runs the game's close from our code - it steps doc.fightBack and the app taps the LEAVE; doc.npcLeft says a window left with B wants the pad no more; i145: COMBAT NAV STEP 3 (combat_nav_design.md; the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything like normal"): the document reports who has the pad in a fight (fightMode "room" / "game", read back from the router's wc-mode) and the ENTER cell always (fightEnter) for the app's reconciler (PadOwnerSync); room to room in a fight is an IN-PLACE SWAP for every guest holder (the old one lost "taken", nothing written, its window kept hidden by alpha); a stray ENTER holds as the guest "app" (keys swallowed, never the orphan-NPC leave); i144: COMBAT NAV STEP 2 (combat_nav_design.md; the user, 2026-11-11: "everything on the bottom screen breaks in combat"): every pull keeps what holds - a room whatever the Hub's NPC-windows bit, an "npc" hold with it - and ONLY the game menu open at the pull lets go (its lock: doc.gmLock while it shows); the fight hold is built (F.make) and armed (N.armIdle) out of combat at every document, so a /reload in a fight blocks nothing and arms at its end; loot in a fight is the bottom screen's whatever the loot-on-top switch (LOOT.top reads off in the lockdown) and the NPC-windows bit (N.fightLoot); the fight's end gives an "npc" holder its bindings and the grab back (N.check); i143: A QUEST WINDOW ANOTHER ADD-ON CLOSED NEVER STICKS (the user, 2026-11-11: "polestar forced me into accepting a quest ... now my bottom screen is stuck with a blank quest page that wont close"; the log: quest stage "detail", id 0, title "" every 15 s): Polestar accepts INSIDE the game's QUEST_DETAIL, its nested QUEST_FINISHED reached us before our own QUEST_DETAIL, so the window read open forever with nothing in it, and B (Decline: "no quest id") could not close it. Now the game's own quest state decides: no quest (id 0, no title; a greeting with nothing offered) = closed, whatever the order of the events (LOOT.questGone), the open events skip a window already gone, and B on such a window just closes it; i142: PET TRAINING SELECTS THROUGH THE GAME'S OWN ROW (the user, 2026-11-10: "its not doing anything when I train my pet"; the log 17:40: five selects counted, five itrain taps sent, nothing learned - the game's window never took the selection, so its Train button stayed off): the skill's row in the game's trainer list is clicked by a secure "click" cell (itrain col 1) before the Train button (col 0), and a pet skill's cost is checked against the pet's TRAINING POINTS; i141: PET TRAINING by the game's own Train button (issue 90: "Pet training causes an addon error and requires a restart": BuyTrainerService from our code is FORBIDDEN at a pet trainer) - "train <i>" only selects there, the secure row "itrain" clicks ClassTrainerTrainButton; i140: B on an NPC window is a SECURE click of the window's own close button (N.closeAim; ACT.close's CloseMail / CloseLoot ... from our code tainted the controller: the loot-close SetPreferredGamepadInteractTarget error); i139: the trade's bags without soulbound items; the seventh slot opens your soulbound items (equipped first) to be enchanted; the app shows it, so a stale addon is visible. i138: the trade window's controller (the user on test15): X = Trade, Y = the gold, B = Cancel, the left stick moves the cursor, the right stick scrolls the bags; no Trade / Cancel stops; i137: THE TRADE WINDOW (N.trd)
--   i186 (fix/ah-cursor-after-buy, the user 2026-12-08: "After buying something on the AH the cursor is defaulting to the favorites bar on the left. That shits mega annoying. If it needs to refresh please just hold the cursor until an item repopulated."): THE CURSOR HELD IN THE AH LIST. A buy asks for the listings again and the game's list is empty until they come; the keep-place then took the window's first stop (the category browsed: Favorites). Now AH.hold keeps the cursor's place in the results / listings while the list is empty (no jump anywhere) and lands it as rows come: the same listing / item if still there, else the row at its place, else the last. Set by every buy (confirm and answer, items and commodities), by any refresh that empties the list under the cursor, by an item opened and by B back to the results; gone on the player's own move or press. (older notes as above)

local function say(s)
    if DEFAULT_CHAT_FRAME then DEFAULT_CHAT_FRAME:AddMessage("|cffffd100WowCompanion|r " .. s) end
end

local function real(v)
    return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW
end

-- S() that also counts sentinel hits, so a shift in the secrecy map under a patch shows up on the
-- wire (`sec`) instead of as a quietly emptier pop-up. ABSENT is not counted: nil is a legitimate
-- answer for most of these.
local tally = { secret = 0, threw = 0 }
local function T(fn)
    local v = S(fn)
    if v == WC.SECRET then tally.secret = tally.secret + 1
    elseif v == WC.THREW then tally.threw = tally.threw + 1 end
    return v
end
local function TS(fn) local v = T(fn); if type(v) == "string" and real(v) then return v end end
local function TN(fn) local v = T(fn); if type(v) == "number" then return v end end
local function TB(fn) local v = T(fn); if type(v) == "boolean" then return v end end
-- the same checks for a value a multi-return call already handed us
local function PS(v) return TS(function() return v end) end
local function PN(v) return TN(function() return v end) end
local function PB(v) return TB(function() return v end) end

-- Multi-return read that keeps nil holes. CALL() unpacks through #, and # is undefined on a table
-- with a nil in the middle, so a nil texture could silently drop every value after it.
local function R(fn)
    local function pack(ok, ...) return ok, select("#", ...), { ... } end
    local ok, n, r = pack(pcall(fn))
    if not ok then tally.threw = tally.threw + 1; return nil end
    r.n = n
    return r
end

local function creatureId(guid)
    if type(guid) ~= "string" then return nil end
    -- "Creature-0-6782-1-279-30-0000ABCDEF": the 6th dash-separated field is the creature id
    local n = 0
    for p in guid:gmatch("[^-]+") do
        n = n + 1
        if n == 6 then return tonumber(p) end
    end
end

local function linkID(link)
    if type(link) ~= "string" then return nil end
    local s = link:match("item:(%d+)")
    return s and tonumber(s)
end

local function npc()
    return {
        name = TS(function() return UnitName("npc") end),
        id = creatureId(TS(function() return UnitGUID("npc") end)),
    }
end

-- ---------------------------------------------------------------- quest frame

local questStage = nil      -- "greeting" | "detail" | "progress" | "complete"

-- GetQuestItemInfo(kind, i) -> name, texture, count, quality, isUsable, itemID
local function questItems(kind, n)
    local out = {}
    for i = 1, n or 0 do
        local r = R(function() return GetQuestItemInfo(kind, i) end)
        if r then
            out[#out + 1] = {
                i = i,
                name = PS(r[1]), icon = PN(r[2]), n = PN(r[3]), q = PN(r[4]),
                usable = PB(r[5]),
                id = PN(r[6]) or linkID(TS(function() return GetQuestItemLink(kind, i) end)),
            }
        end
    end
    return out
end

local function rewards()
    return {
        money = TN(function() return GetRewardMoney() end),
        xp = TN(function() return GetRewardXP() end),
        items = questItems("reward", TN(function() return GetNumQuestRewards() end)),
        choices = questItems("choice", TN(function() return GetNumQuestChoices() end)),
    }
end

local function collectQuest()
    local q = { stage = questStage, npc = npc() }
    if questStage == "greeting" then
        -- an old-style quest giver: a plain list, no gossip options
        q.text = TS(function() return GetGreetingText() end)
        q.available, q.active = {}, {}
        for i = 1, TN(function() return GetNumAvailableQuests() end) or 0 do
            q.available[#q.available + 1] = {
                i = i,
                title = TS(function() return GetAvailableTitle(i) end),
                level = TN(function() return GetAvailableLevel(i) end),
            }
        end
        for i = 1, TN(function() return GetNumActiveQuests() end) or 0 do
            local id = TN(function() return GetActiveQuestID(i) end)
            local r = R(function() return GetActiveTitle(i) end)
            local done = r and PB(r[2])
            if done == nil and id then done = TB(function() return C_QuestLog.IsComplete(id) end) end
            q.active[#q.active + 1] = {
                i = i,
                id = id,
                title = TS(function() return GetActiveTitle(i) end),
                level = TN(function() return GetActiveLevel(i) end),
                done = done == true,        -- b-npc-quest-icons: always sent; only true earns the gold ?
            }
        end
        return q
    end
    q.id = TN(function() return GetQuestID() end)
    q.title = TS(function() return GetTitleText() end)
    if questStage == "detail" then
        q.text = TS(function() return GetQuestText() end)
        q.objectives = TS(function() return GetObjectiveText() end)
        q.rewards = rewards()
        q.auto = TB(function() return QuestGetAutoAccept() end) or nil
        q.group = TN(function() return GetSuggestedGroupSize() end)
    elseif questStage == "progress" then
        q.text = TS(function() return GetProgressText() end)
        q.completable = TB(function() return IsQuestCompletable() end)
        q.required = questItems("required", TN(function() return GetNumQuestItems() end))
        q.money = TN(function() return GetQuestMoneyToGet() end)
    elseif questStage == "complete" then
        q.text = TS(function() return GetRewardText() end)
        q.rewards = rewards()
    end
    return q
end

-- ---------------------------------------------------------------- gossip

-- C_GossipInfo.GetAvailableQuests / GetActiveQuests entries
local function questList(list)
    local out = {}
    if type(list) ~= "table" then return out end
    for _, e in ipairs(list) do
        out[#out + 1] = {
            id = TN(function() return e.questID end),
            title = TS(function() return e.title end),
            level = TN(function() return e.questLevel end),
            trivial = TB(function() return e.isTrivial end) or nil,
            done = TB(function() return e.isComplete end) == true,     -- always sent: the app's gold ? only on true
            repeatable = TB(function() return e.repeatable end) or nil,
            important = TB(function() return e.isImportant end) or nil,
        }
    end
    return out
end

local function collectGossip()
    local g = { npc = npc(), options = {} }
    g.text = TS(function() return C_GossipInfo.GetText() end)
    local ok, opts = CALL(function() return C_GossipInfo.GetOptions() end)
    if ok and type(opts) == "table" then
        for k, o in ipairs(opts) do
            g.options[#g.options + 1] = {
                id = TN(function() return o.gossipOptionID end),
                name = TS(function() return o.name end),
                icon = TN(function() return o.icon end),
                -- Enum.GossipOptionStatus: 0 available, 1 unavailable, 2 locked, 3 already complete
                status = TN(function() return o.status end),
                order = TN(function() return o.orderIndex end) or k,
                k = k,
            }
        end
        table.sort(g.options, function(a, b)
            if a.order ~= b.order then return a.order < b.order end
            return a.k < b.k
        end)
        for _, o in ipairs(g.options) do o.k = nil end
    end
    local oka, av = CALL(function() return C_GossipInfo.GetAvailableQuests() end)
    g.available = questList(oka and av)
    local okc, ac = CALL(function() return C_GossipInfo.GetActiveQuests() end)
    g.active = questList(okc and ac)
    return g
end

-- ---------------------------------------------------------------- merchant

-- Only the player's own bags. 5..10 is the bank range on this Classic-numbered build.
-- i201 (issue 733, the owner's pick 12-19 "Quick bugs"; the player: "doesnt show components bag"): the bags the player CARRIES are
-- the backpack, bags 1-4 and, where this client defines it, the retail reagent bag (Enum.BagIndex.ReagentBag; 5 on this client).
-- The same rule as Bags.lua's PLAYER_BAGS and the bank page's own bag list: the enum must say a number above 4, else (a build
-- without it, where 5+ is the bank) only 0-4. Read at each use (one read of the enum, no game call); the mail chooser, the vendor's
-- sell list and ACT.sell's guard all go by it. ONE table, not new locals: this file's main chunk is at Lua's 200-locals limit.
local CARRIED = { LAST = 4 }
function CARRIED.list()
    local out = { 0, 1, 2, 3, 4 }
    local rb = TN(function() return Enum.BagIndex.ReagentBag end)
    if rb and rb > CARRIED.LAST then out[#out + 1] = rb end
    return out
end
function CARRIED.has(bag)
    for _, b in ipairs(CARRIED.list()) do if b == bag then return true end end
    return false
end
local requested = {}

local function sellList()
    local out, junk, junkValue = {}, 0, 0
    for _, bag in ipairs(CARRIED.list()) do
        for slot = 1, TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0 do
            local ok, info = CALL(function() return C_Container.GetContainerItemInfo(bag, slot) end)
            if ok and type(info) == "table" then
                local id = TN(function() return info.itemID end)
                local noValue = TB(function() return info.hasNoValue end)
                if id and not noValue then
                    -- C_Item.GetItemInfo: 1 name ... 11 sellPrice. nil until the client has it cached.
                    local r = R(function() return C_Item.GetItemInfo(id) end)
                    local price = r and PN(r[11])
                    if not (r and r[1]) and not requested[id] then
                        requested[id] = true
                        CALL(function() C_Item.RequestLoadItemDataByID(id) end)
                    end
                    if price and price > 0 then
                        local n = TN(function() return info.stackCount end) or 1
                        local q = TN(function() return info.quality end)
                        out[#out + 1] = {
                            bag = bag, s = slot, id = id, n = n, q = q, price = price,
                            name = r and PS(r[1]),
                            icon = TN(function() return info.iconFileID end),
                            locked = TB(function() return info.isLocked end) or nil,
                        }
                        if q == 0 then junk = junk + 1; junkValue = junkValue + price * n end
                    end
                end
            end
        end
    end
    return out, junk, junkValue
end

-- i194 (fix/trade-currency; the player: "Unable to spend undermine reals in booty bay"): A VENDOR ITEM THAT COSTS MORE THAN MONEY (a
-- currency, or items: the game's "extended cost"). Its costs as the game's own MerchantFrame reads them (GetMerchantItemCostInfo = how
-- many, GetMerchantItemCostItem(i, k) = texture, amount, link, currency name), each with what the player has of it (a currency: the
-- game's C_CurrencyInfo quantity; an item: C_Item.GetItemCount, bags and banks the game counts at a vendor) - all read only.
-- row.costs = { { icon, n, name, cur = currency id | id = item id, have } }, amounts for ONE purchase (the vendor's stack).
local MERCH = { MAX = 5 }
function MERCH.curID(link)
    if type(link) ~= "string" then return nil end
    return tonumber(link:match("currency:(%d+)"))
end
function MERCH.have(c, link, isCur)
    if isCur or c.cur then
        local ok, ci
        if c.cur then ok, ci = CALL(function() return C_CurrencyInfo.GetCurrencyInfo(c.cur) end) end
        if not (ok and type(ci) == "table") and link then
            ok, ci = CALL(function() return C_CurrencyInfo.GetCurrencyInfoFromLink(link) end)
        end
        if ok and type(ci) == "table" then return TN(function() return ci.quantity end) end
        return nil
    end
    if c.id then
        return TN(function() return C_Item.GetItemCount(c.id, true, false, true, true) end)
            or TN(function() return GetItemCount(c.id, true) end)
    end
end
function MERCH.costs(i)
    local n = TN(function() return GetMerchantItemCostInfo(i) end) or 0
    if n <= 0 then return nil end
    local out = {}
    for k = 1, math.min(n, MERCH.MAX) do
        local r = R(function() return GetMerchantItemCostItem(i, k) end)
        local amount = r and PN(r[2])
        if amount and amount > 0 then
            local link, cname = PS(r[3]), PS(r[4])
            local c = { icon = PN(r[1]), n = amount, name = cname }
            if cname then c.cur = MERCH.curID(link)
            else
                c.id = linkID(link)
                c.name = link and link:match("%[(.-)%]") or nil
                if not c.id then c.cur = MERCH.curID(link) end
            end
            c.have = MERCH.have(c, link, cname ~= nil)
            out[#out + 1] = c
        end
    end
    return #out > 0 and out or nil
end
-- the first cost the player is short of for [k] purchases (its name, or "that"), nil = every one is covered. A cost whose "have" the
-- game did not give is not refused here (the game itself refuses a purchase it cannot pay)
function MERCH.short(costs, k)
    for _, c in ipairs(costs or {}) do
        if c.have and c.have < c.n * (k or 1) then return c.name or "that" end
    end
    return nil
end

-- (collectMerchant hangs on MERCH: the main chunk is at Lua's 200-local limit)
function MERCH.collect()
    local m = { npc = npc(), items = {}, buyback = {} }
    m.money = TN(function() return GetMoney() end)
    m.canRepair = TB(function() return CanMerchantRepair() end)
    if m.canRepair then
        local r = R(function() return GetRepairAllCost() end)
        if r then m.repairCost = PN(r[1]); m.needsRepair = PB(r[2]) end
    end
    for i = 1, TN(function() return GetMerchantNumItems() end) or 0 do
        local row = { i = i }
        local ok, info = CALL(function() return C_MerchantFrame.GetItemInfo(i) end)
        if ok and type(info) == "table" then
            row.name = TS(function() return info.name end)
            row.icon = TN(function() return info.texture end)
            row.price = TN(function() return info.price end)
            row.stack = TN(function() return info.stackCount end)
            row.avail = TN(function() return info.numAvailable end)     -- -1 = unlimited
            row.buyable = TB(function() return info.isPurchasable end)
            row.usable = TB(function() return info.isUsable end)
            row.ext = TB(function() return info.hasExtendedCost end) or nil
            if row.ext then row.costs = MERCH.costs(i) end           -- i194: what it costs besides money
        end
        row.id = TN(function() return GetMerchantItemID(i) end)
                 or linkID(TS(function() return GetMerchantItemLink(i) end))
        row.max = TN(function() return GetMerchantItemMaxStack(i) end)
        if row.id then row.q = TN(function() return C_Item.GetItemQualityByID(row.id) end) end
        m.items[#m.items + 1] = row
    end
    -- GetBuybackItemInfo(i) -> name, icon, price, quantity, numAvailable, isUsable, isBound
    for i = 1, TN(function() return GetNumBuybackItems() end) or 0 do
        local r = R(function() return GetBuybackItemInfo(i) end)
        if r then
            local id = linkID(TS(function() return GetBuybackItemLink(i) end))
            m.buyback[#m.buyback + 1] = {
                i = i, id = id, name = PS(r[1]), icon = PN(r[2]), price = PN(r[3]), n = PN(r[4]),
                q = id and TN(function() return C_Item.GetItemQualityByID(id) end) or nil,
            }
        end
    end
    m.sell, m.junk, m.junkValue = sellList()
    return m
end

-- ---------------------------------------------------------------- the windows switched on
-- A window is taken over (hidden on top, the controller taken, its document sent) only once its app half
-- ships: an addon on the Thor ahead of its app must never hide a window with nothing on the bottom screen.
-- Switch one on in the same build as its app view.
local WINDOWS = { trainer = true, stable = true, mail = true, auction = true, taxi = true, bank = true, loot = true, petition = true, book = true, trade = true }
WC.interactWindows = WINDOWS     -- the harness switches a dormant window on (never the game)
WC.interactWindows = WINDOWS      -- the harness switches them on

-- ---------------------------------------------------------------- trainer
-- THE TRAINER (user, 2026-09-30: "we are still missing some NPC windows, like trainers"; first of the
-- order Trainer, Stable, Mail, Auction house). Class and profession trainers share the game's
-- ClassTrainerFrame (Forever's camelot cut, blizzard_trainerui). Read only: name, sub text, icon, the
-- game's category ("available" / "unavailable" / "used"; "header" rows are the game's groups), required
-- level, cost, required skill. The spell's own words come as the tooltip (doc.tip, "look train <i>").
-- i170 (the user, 2026-11-19: "the pet training in general is super inconsistent, it opens and doesnt work halfd the time or shows stuff
-- thats already know for the pet regardless of the filter"): the trainer's helpers live in this ONE table (the file is at Lua's
-- 200-local limit; N is declared further down). MAX = the services read (was TRAINER_MAX).
local TRN = { MAX = 80 }
-- A SERVICE'S IDENTITY: its name and rank text, hashed to one word (a command is split on spaces). The game's index of a service
-- moves whenever its list changes (a buy drops a learned rank out of the list while "used" is filtered off, a filter or the
-- categories re-sort it), so every command names the identity too ("train <i> <k>") and the index is looked up again at press time.
function TRN.key(name, sub)
    local s = tostring(name or "") .. "|" .. tostring(sub or "")
    local h = 5381
    for k = 1, #s do h = (h * 33 + s:byte(k)) % 16777213 end
    return string.format("%x", h)
end
-- the service with identity k NOW: its index and GetTrainerServiceInfo's answer (packed), the index i tried first; no k = the old
-- "train <i>" (the index as given). nil when it is no longer in the game's list.
function TRN.resolve(i, k)
    local function at(j)
        local r = R(function() return GetTrainerServiceInfo(j) end)
        if r and real(r[1]) and PS(r[2]) ~= "header" then return TRN.key(PS(r[1]), PS(r[5])), r end
    end
    local ki, ri = nil, nil
    if i then ki, ri = at(i) end
    if not k then return ri and i or nil, ri end
    if ki == k then return i, ri end
    local n = TN(function() return GetNumTrainerServices() end) or 0
    for j = 1, math.min(n, TRN.MAX) do
        local kj, rj = at(j)
        if kj == k then return j, rj end
    end
end
-- THE PET'S OWN BOOK (the game's Pet tab: C_SpellBook, bank Enum.SpellBookSpellBank.Pet): what the pet already knows, name -> its
-- highest rank number (0 = a book entry without a rank). A pet trainer's "known" is the PET's, and this client's list does not
-- always say "used" for it (the user's report above), so a pet trainer's service the book already has at that rank or higher is
-- shown as known ("used", pk) - and so hidden while the game's "used" filter is off.
function TRN.petKnown()
    local out = {}
    local n = TN(function() return (C_SpellBook.HasPetSpells()) end) or 0
    local bank = TN(function() return Enum.SpellBookSpellBank.Pet end) or 1
    for slot = 1, math.min(n, 60) do
        local info = T(function() return C_SpellBook.GetSpellBookItemInfo(slot, bank) end)
        local nm = type(info) == "table" and PS(info.name) or nil
        if nm then
            local sub = PS(info.subName)
            if not sub and PN(info.spellID) then sub = TS(function() return C_Spell.GetSpellSubtext(info.spellID) end) end
            local rk = tonumber(sub and sub:match("(%d+)") or "") or 0
            if (out[nm] or -1) < rk then out[nm] = rk end
        end
    end
    return out
end
-- a service's command and cursor id: "train <i> <k>" (i170: the identity rides along)
function TRN.cmd(sv) return "train " .. tostring(sv.i) .. (sv.k and (" " .. sv.k) or "") end
-- does the pet's book (TRN.petKnown) hold this service? A ranked service needs that rank or higher; a book entry without a rank
-- only answers a service without one (unsure = not known: a row is never hidden on a guess)
function TRN.petHas(book, name, sub)
    local have = name and book[name]
    if not have then return false end
    local want = tonumber(sub and sub:match("(%d+)") or "")
    if not want then return true end
    return have > 0 and have >= want
end
-- a PROFESSION trainer (the game's rank bar has a maximum): no Spellbook there (the user, 2026-09-30: "Profession
-- trainer ... should not work like the class trainer. The spellboook should not be there.")
-- What decides it holds WITHOUT the skill too (user bug 2026-09-30: a Blacksmith showed the Spellbook to a player with no
-- Blacksmithing: no rank bar there): the game's IsTradeskillTrainer(), or any service the game prices as a profession
-- (GetTrainerServiceCost's isProfession), or a rank bar.
local function trProfession()
    if TB(function() return IsTradeskillTrainer() end) then return true end
    local n = TN(function() return GetNumTrainerServices() end) or 0
    for i = 1, math.min(n, 40) do
        local c = R(function() return GetTrainerServiceCost(i) end)
        if c and PB(c[2]) then return true end
    end
    local rv = R(function() return GetTrainerTradeskillRankValues() end)
    return (rv and real(rv[1]) and (PN(rv[3]) or 0) > 0) and true or false
end
-- i141 A PET TRAINER (the player's report 2026-11-10, issue 90: "Pet training causes an addon error and requires a restart after use"; the
-- log: "WowCompanionInteract forbidden: BuyTrainerService()"): there the purchase is the game's to make. Class and profession trainers
-- keep their direct buy (it works: the user trains their characters with it)
-- (inline below: this file is at Lua's 200-local limit)
local function collectTrainer()
    local t = { npc = npc(), services = {} }
    t.pet = TB(function() return C_Trainer.GetTrainerType() == Enum.TrainerType.Pet end) or nil                   -- i141: the app's Train is a select, then the secure "itrain" cell
    if t.pet then    -- i142: the pet's training points left (a pet skill's cost is in them)
        local tp = R(function() return C_PetInfo.GetPetTrainingPoints() end)
        if tp and PN(tp[1]) and PN(tp[2]) then t.tp = PN(tp[1]) - PN(tp[2]) end
    end
    t.money = TN(function() return GetMoney() end)
    t.greeting = TS(function() return GetTrainerGreetingText() end)
    t.kind = TN(function() return C_Trainer.GetTrainerType() end)
    t.prof = trProfession() or nil                -- a profession trainer, with or without the skill: no Spellbook
    t.filters = {}
    for _, k in ipairs({ "available", "unavailable", "used" }) do
        t.filters[k] = TB(function() return GetTrainerServiceTypeFilter(k) end)
    end
    local n = TN(function() return GetNumTrainerServices() end) or 0
    local book = nil                              -- i170: the pet's book, read once (pet trainers only)
    for i = 1, math.min(n, TRN.MAX) do
        local r = R(function() return GetTrainerServiceInfo(i) end)
        if r and real(r[1]) then
            local sv = { i = i, name = PS(r[1]), cat = PS(r[2]), icon = PN(r[3]), lvl = PN(r[4]), sub = PS(r[5]) }
            if sv.cat ~= "header" then
                sv.k = TRN.key(sv.name, sv.sub)          -- i170: the identity the commands carry
                local c = R(function() return GetTrainerServiceCost(i) end)
                if c then sv.cost = PN(c[1]); sv.prof = PB(c[2]) end
                local k = R(function() return GetTrainerServiceSkillReq(i) end)
                if k and real(k[1]) then sv.skill = PS(k[1]); sv.rank = PN(k[2]); sv.skillOk = PB(k[3]) end
            end
            -- i170: a pet trainer's service the PET already knows is known, whatever the list says (TRN.petKnown)
            if t.pet and sv.cat ~= "header" and sv.cat ~= "used" then
                book = book or TRN.petKnown()
                if TRN.petHas(book, sv.name, sv.sub) then sv.cat, sv.pk = "used", true end
            end
            -- i170: THE LIST HONOURS THE GAME'S FILTERS: a service whose kind the game's filter has off is left out, as the game's own
            -- list leaves it out (its "used" = already known); the game's index stays on every row that is kept
            if sv.cat ~= "header" and t.filters[sv.cat] == false then
                t.hid = (t.hid or 0) + 1
            else
                t.services[#t.services + 1] = sv
            end
        end
    end
    if n > TRN.MAX then t.more = n - TRN.MAX end
    -- UI Art's TRAINER_SPEC section 8: the profession's rank bar, the next rank drawn first, the player's level,
    -- which profession it teaches, and ability requirements
    local rv = R(function() return GetTrainerTradeskillRankValues() end)
    if rv and real(rv[1]) then t.skillName = PS(rv[1]); t.rank = PN(rv[2]); t.maxRank = PN(rv[3]); t.rankMod = PN(rv[4]) end
    t.step = TN(function() return GetTrainerServiceStepIndex() end)
    if t.step and t.step < 1 then t.step = nil end
    t.level = TN(function() return UnitLevel("player") end)
    t.class = TS(function() local _, c = UnitClass("player"); return c end)
    for _, sv in ipairs(t.services) do
        if sv.cat ~= "header" then
            if not t.line then t.line = TS(function() return GetTrainerServiceSkillLine(sv.i) end) end
            local na = TN(function() return GetTrainerServiceNumAbilityReq(sv.i) end) or 0
            for j = 1, math.min(na, 3) do
                local ar = R(function() return GetTrainerServiceAbilityReq(sv.i, j) end)
                if ar and real(ar[1]) then
                    sv.abil = sv.abil or {}
                    sv.abil[#sv.abil + 1] = { n = PS(ar[1]), ok = PB(ar[2]) }
                end
            end
        end
    end
    t.categorize = TB(function() return C_Trainer.GetCategorizeTrainerUI() end)
    return t
end

-- ---------------------------------------------------------------- stable master (hunters)
-- THE STABLE (user's order, second: Trainer, Stable, Mail, Auction house). Forever's camelot cut,
-- PetStableFrame (blizzard_stableui/camelot): slot 1 = the pet that is out, slots 2.. = the stable.
-- Read only through C_StableInfo; a MOVE is C_StableInfo.SetPetSlot(from, to) (the game's own swap);
-- a new slot is C_StableInfo.BuyStableSlot() (what the game's confirmation calls), armed by one press and
-- bought by a second within ARM_SECONDS, because it costs money and the game asks first too.
local STABLE_MAX = 12
local function collectStable()
    local st = { npc = npc(), pets = {} }
    st.money = TN(function() return GetMoney() end)
    st.slots = TN(function() return C_StableInfo.GetNumStableSlots() end)
    st.cost = TN(function() return C_StableInfo.GetNextStableSlotCost() end)
    st.maxSlots = TN(function() return Constants.PetConsts.MAX_STABLE_SLOTS end)
    local total = TN(function() return Constants.PetConsts.NUM_PET_SLOTS_HUNTER end) or ((st.slots or 0) + 1)
    for i = 1, math.min(total, STABLE_MAX) do
        local ok, info = CALL(function() return C_StableInfo.GetStablePetInfo(i) end)
        local row = { i = i, open = (i == 1) or ((i - 2) < (st.slots or 0)) }
        if ok and type(info) == "table" then
            row.name = TS(function() return info.name end)
            row.family = TS(function() return info.familyName end)
            row.level = TN(function() return info.level end)
            row.icon = TN(function() return info.icon end)
            row.loyalty = TS(function() return info.loyaltyName end)
            row.loyaltyLevel = TN(function() return info.loyaltyLevel end)
            row.xp = TN(function() return info.experience end)
            row.xpNeed = TN(function() return info.experienceNeeded end)
            row.spec = TS(function() return info.specialization end) or TS(function() return info.specializationName end)
        end
        st.pets[#st.pets + 1] = row
    end
    return st
end

-- ---------------------------------------------------------------- mailbox
-- THE MAILBOX (user's order, third). First step: the INBOX. The list (sender, subject, money, COD, days
-- left, attachments, read), one letter opened (its text and attachments). Taking is the game's own C calls
-- (TakeInboxItem, TakeInboxMoney, AutoLootMailItem). NOT in this step: a letter with a COD charge (it costs
-- money: the game asks first; refused here), returning, deleting, sending (needs a keyboard).
local MAIL_MAX, ATTACH_MAX = 50, 16
local MAIL = { open = nil }       -- the letter opened on the bottom screen
-- f-inbox-send (1.0.8): THE GAME'S SEND MAIL TAB (Blizzard_MailFrame's SendMailFrame, read from the client): To, Subject, the letter,
-- Send Money or C.O.D. (gold / silver / copper), up to ATTACHMENTS_MAX_SEND items, the postage, Send. The text is typed with the
-- Chat keyboard into a field borrowed from Chat.lua (WC.chatField, chat22); the rest is the game's own calls (SetSendMailMoney,
-- SetSendMailCOD, ClickSendMailItemButton with the item picked up from the bag, SendMail), each inside the press. Nothing of the
-- game's own frame is touched or shown. MAIL.form lives for the session (a letter half-written survives the mailbox closing).
-- (Send Mail's pieces hang on MAIL: the file's main chunk is at Lua's 200-local limit)
MAIL.MAX = 12                                   -- the game's ATTACHMENTS_MAX_SEND
MAIL.COD_GOLD = 10000                            -- the game's MAX_COD_AMOUNT
MAIL.FIELD = { to = 48, subject = 64, body = 255, gold = 7, silver = 2, copper = 2 }
function MAIL.blank() return { to = "", subject = "", body = "", gold = "", silver = "", copper = "", cod = false } end
MAIL.tab = "inbox"
MAIL.form = MAIL.blank()
MAIL.pick = false                 -- the bag list is up (an attachment is being chosen)
MAIL.status = nil                 -- "sending" | "sent" | "failed" | "confirm" (the game's own stranger check, on the top screen)
MAIL.err = nil                    -- the game's reason when it refused the letter
MAIL.CONFIRM_S = 60               -- the stranger check unanswered this long: the bottom screen takes over again
function MAIL.copper(f)
    local g, sv, c = tonumber(f.gold) or 0, tonumber(f.silver) or 0, tonumber(f.copper) or 0
    return g * 10000 + sv * 100 + c
end
-- the attachments as the game holds them (GetSendMailItem: name, itemID, texture, count, quality)
function MAIL.attached()
    local out = {}
    for k = 1, MAIL.MAX do
        if TB(function() return HasSendMailItem(k) end) then
            local r = R(function() return GetSendMailItem(k) end)
            if r then out[#out + 1] = { k = k, name = PS(r[1]), id = PN(r[2]), icon = PN(r[3]), count = PN(r[4]), q = PN(r[5]) } end
        end
    end
    return out
end
-- the game's own subject when none is typed: the first attachment's name, "(n)" for a stack (SendMailFrame_Update)
function MAIL.autoSubject(items)
    local it = items[1]
    if not (it and it.name) then return nil end
    if (it.count or 1) > 1 then return it.name .. " (" .. it.count .. ")" end
    return it.name
end
-- what stops the letter, in the game's own order (SendMailFrame_CanSend, then the money): nil = it can go
function MAIL.whyNot(f, items)
    if f.to == "" then return "Type who it is to" end
    if f.subject == "" and not MAIL.autoSubject(items) then return "Type a subject" end
    local copper = MAIL.copper(f)
    if f.cod then
        if #items == 0 then return "C.O.D. needs an attachment" end
        if copper <= 0 then return "Type the C.O.D. amount" end
        if copper > MAIL.COD_GOLD * 10000 then return "C.O.D. must be less than 10000 gold" end
    end
    local price = TN(function() return GetSendMailPrice() end) or 0
    local purse = TN(function() return GetMoney() end) or 0
    if price + ((not f.cod) and copper or 0) > purse then return "Not enough money" end
    return nil
end
-- the bags, for an attachment (the game's own rule: a soulbound item cannot be mailed)
function MAIL.bags()
    local out = {}
    -- i201 (issue 733): the reagent bag too, after bag 4 (CARRIED.list: the Bags room's order); ACT.mailattach takes any bag
    for _, bag in ipairs(CARRIED.list()) do
        for sl = 1, TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0 do
            local ok, info = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
            if ok and type(info) == "table" then
                local id = TN(function() return info.itemID end)
                if id then
                    local link = TS(function() return info.hyperlink end)
                    out[#out + 1] = { bag = bag, s = sl, id = id, icon = TN(function() return info.iconFileID end),
                        n = TN(function() return info.stackCount end) or 1, q = TN(function() return info.quality end),
                        name = link and link:match("%[(.-)%]") or nil,
                        bound = TB(function() return info.isBound end) or nil, locked = TB(function() return info.isLocked end) or nil }
                end
            end
        end
    end
    return out
end
function MAIL.collect()
    local f = MAIL.form
    local items = MAIL.attached()
    local snd = { to = f.to, subject = f.subject, body = f.body, gold = f.gold, silver = f.silver, copper = f.copper,
                  cod = f.cod or nil, money = MAIL.copper(f), items = items, max = MAIL.MAX,
                  autoSubject = (f.subject == "") and MAIL.autoSubject(items) or nil,
                  price = TN(function() return GetSendMailPrice() end), status = MAIL.status, err = MAIL.err }
    snd.why = MAIL.whyNot(f, items)
    if MAIL.pick then snd.bags = MAIL.bags() end
    -- i178: the letter that just went says to whom (sentN counts the letters), so the app can keep it among its recent names
    if MAIL.status == "sent" and MAIL.lastTo then snd.sentTo, snd.sentN, snd.ck = MAIL.lastTo, MAIL.sentN, MAIL.me() end
    return snd
end

-- ---- i178 (issue 606's feature, the owner's pick 2026-12-01: "To suggestions: friends, guild and recent mail names as tappable
-- chips"): THE NAMES THE TO BOX OFFERS, sent only while the To box is typed (doc.mail.send.names; the app filters them by what is
-- typed and spells the one picked into the box). Read with the game's own plain lists, nothing written, nothing asked of the server
-- but the guild roster's usual refresh (C_GuildInfo.GuildRoster, out of a fight, once a minute at most): the names a letter went to
-- this session (s "r"), the inbox's senders that can be answered (players: the game's canReply, never the auction house or an
-- NPC; "r"), the friends (online first; "f"), the guild (online first; "g"). A name the game keeps secret (chat lockdown) is left
-- out. The player's own name never; a name of the player's own realm without its "-Realm" (the game's Ambiguate for mail).
MAIL.NAMES_MAX = 150
MAIL.NAMES_TTL = 10                -- seconds a built list is reused (an emit per keystroke must not walk the roster again)
MAIL.ROSTER_GAP = 60
MAIL.SENT_MAX = 10
MAIL.sent = {}                     -- names a letter went to this session, newest first
MAIL.sentN = 0
function MAIL.me()
    if type(WC.charKey) ~= "function" then return nil end
    local ok, k = pcall(WC.charKey)
    return ok and type(k) == "string" and k ~= "" and k or nil
end
function MAIL.short(n)
    if type(n) ~= "string" or n == "" or not real(n) then return nil end
    local amb = rawget(_G, "Ambiguate")
    if type(amb) == "function" then
        local s = TS(function() return amb(n, "mail") end)
        if s and s ~= "" then return s end
    end
    local realm = TS(function() return GetNormalizedRealmName() end)
    if realm and realm ~= "" and #n > #realm + 1 and n:sub(-(#realm + 1)) == "-" .. realm then return n:sub(1, #n - #realm - 1) end
    return n
end
function MAIL.remember(to)
    if type(to) ~= "string" or to == "" then return end
    local keep = { to }
    for _, n in ipairs(MAIL.sent) do
        if #keep >= MAIL.SENT_MAX then break end
        if n:lower() ~= to:lower() then keep[#keep + 1] = n end
    end
    MAIL.sent = keep
    MAIL.lastTo = to
    MAIL.sentN = MAIL.sentN + 1
    MAIL.namesAt = nil                 -- the next list has it first
end
function MAIL.names()
    local now = TN(function() return GetTime() end) or 0
    if MAIL.namesCache and MAIL.namesAt and now - MAIL.namesAt < MAIL.NAMES_TTL then return MAIL.namesCache end
    local out, seen = {}, {}
    local me = TS(function() return UnitName("player") end)
    if me then seen[me:lower()] = true end
    local function add(n, s)
        n = MAIL.short(n)
        if not n or #out >= MAIL.NAMES_MAX then return end
        local k = n:lower()
        if seen[k] then return end
        seen[k] = true
        out[#out + 1] = { n = n, s = s }
    end
    for _, n in ipairs(MAIL.sent) do add(n, "r") end
    for i = 1, math.min(TN(function() return GetInboxNumItems() end) or 0, MAIL_MAX) do
        local r = R(function() return GetInboxHeaderInfo(i) end)
        if r and PB(r[12]) == true and PB(r[13]) ~= true then add(PS(r[3]), "r") end
    end
    local function both(on, off, s) for _, n in ipairs(on) do add(n, s) end; for _, n in ipairs(off) do add(n, s) end end
    local fon, foff = {}, {}
    for i = 1, math.min(TN(function() return C_FriendList.GetNumFriends() end) or 0, 100) do
        local info = T(function() return C_FriendList.GetFriendInfoByIndex(i) end)
        if type(info) == "table" and real(info) then
            local n = TS(function() return info.name end)
            if n then if TB(function() return info.connected end) then fon[#fon + 1] = n else foff[#foff + 1] = n end end
        end
    end
    both(fon, foff, "f")
    if TB(function() return IsInGuild() end) then
        if TB(function() return InCombatLockdown() end) ~= true and now - (MAIL.rosterAt or -1e9) >= MAIL.ROSTER_GAP then
            MAIL.rosterAt = now
            CALL(function() if C_GuildInfo and C_GuildInfo.GuildRoster then C_GuildInfo.GuildRoster() else GuildRoster() end end)
        end
        local gon, goff = {}, {}
        for i = 1, math.min(TN(function() return GetNumGuildMembers() end) or 0, 1000) do
            local r = R(function() return GetGuildRosterInfo(i) end)
            local n = r and PS(r[1])
            if n then if PB(r[9]) then gon[#gon + 1] = n else goff[#goff + 1] = n end end
        end
        both(gon, goff, "g")
    end
    MAIL.namesCache, MAIL.namesAt = out, now
    return out
end
-- i212 ONE ITEM'S MAIL (issue 782, a player: "When bulk purchasing many items it's easier to open all mail from 1 certain item"): the first
-- item of letter [i] ({ id, name, icon }), or whether it holds item [id]. MAIL.only = the item whose letters alone are listed
function MAIL.itemOf(i, id)
    for x = 1, ATTACH_MAX do
        local it = R(function() return GetInboxItem(i, x) end)
        local got = it and PN(it[2])
        if got and (id == nil or got == id) then return { id = got, n = PS(it[1]), icon = PN(it[3]) } end
    end
end
local function collectMail()
    local ml = { mails = {}, tab = MAIL.tab }
    ml.money = TN(function() return GetMoney() end)
    if MAIL.tab == "send" then ml.send = MAIL.collect() end
    local n = TN(function() return GetInboxNumItems() end) or 0
    -- i212: the item's letters all taken: every letter shows again
    if MAIL.only then
        local any = false
        for i = 1, math.min(n, MAIL_MAX) do if MAIL.itemOf(i, MAIL.only.id) then any = true; break end end
        if not any then MAIL.only = nil end
    end
    for i = 1, math.min(n, MAIL_MAX) do
        local r = R(function() return GetInboxHeaderInfo(i) end)
        if r and (not MAIL.only or i == MAIL.open or MAIL.itemOf(i, MAIL.only.id)) then
            ml.mails[#ml.mails + 1] = { i = i, icon = PN(r[1]), sender = PS(r[3]), subject = PS(r[4]), money = PN(r[5]),
                                        cod = PN(r[6]), days = PN(r[7]), items = PN(r[8]), read = PB(r[9]),
                                        returned = PB(r[10]), gm = PB(r[13]), qty1 = PN(r[14]) }
        end
    end
    ml.more = n > MAIL_MAX and (n - MAIL_MAX) or nil
    if MAIL.only then ml.only = { id = MAIL.only.id, n = MAIL.only.n, icon = MAIL.only.icon } end
    -- i167: Open All running (its steps), or its last word for 4 s (the bags full)
    if MAIL.all then ml.all = { on = true, n = MAIL.all.steps } end
    local am = MAIL.allMsg
    if am and (TN(function() return GetTime() end) or 0) - am.t <= 4 then ml.allMsg = { ok = am.ok or nil, words = am.words } end
    local o = MAIL.open
    if o and o <= n then
        local open = { i = o, items = {} }
        local tx = R(function() return GetInboxText(o) end)
        if tx then open.body = PS(tx[1]); open.invoice = PB(tx[5]) end
        for a = 1, ATTACH_MAX do
            local it = R(function() return GetInboxItem(o, a) end)
            if it and real(it[1]) then
                open.items[#open.items + 1] = { a = a, name = PS(it[1]), id = PN(it[2]), icon = PN(it[3]), count = PN(it[4]), q = PN(it[5]) }
            end
        end
        ml.open = open
    elseif o then
        MAIL.open = nil
    end
    return ml
end

-- ---------------------------------------------------------------- auction house
-- THE AUCTION HOUSE, step 1 (user, 2026-09-30: "Browse and buy": "The game's category tree (no typing),
-- results with prices, buying a single item or a stack in a quantity you pick on two presses (first shows
-- the total, second buys), plus a read-only list of your auctions. Selling and typed search come next").
-- Forever runs the MODERN auction house (C_AuctionHouse; its own camelot category data, AuctionCategories,
-- which is READ, never written). Answers come as events; this file keeps what it asked for and what came.
-- PURCHASES: StartCommoditiesPurchase and PlaceBid are RESTRICTED calls, made inside the press itself (the
-- controller's own button event, or a tap's click). A commodity: press 1 = StartCommoditiesPurchase -> the
-- game's COMMODITY_PRICE_UPDATED total; press 2 (within AH_ARM s) = ConfirmCommoditiesPurchase. An item:
-- press 1 = arm with its buyout; press 2 = PlaceBid(auctionID, buyout). Anything else cancels.
local AH_ARM, AH_ROWS, AH_RESULTS = 10, 40, 60
local AH = { path = {}, results = nil, key = nil, qty = 1, buy = nil, owned = nil, tab = "browse", asked = nil }
-- i184: the buy sent and its answer (AH.placed = { auction, row, at }); the listings the game said are gone (by auction ID, until the
-- window closes); the last answer's words for the strip (AH.buyMsg, BUY_MSG_S s)
AH.gone, AH.placed, AH.buyMsg = {}, nil, nil
AH.BUY_WAIT, AH.BUY_MSG_S = 4, 4
-- f-auction-house (1.0.8): THE GAME'S SEARCH BAR, FILTERS AND SORTED COLUMNS (Blizzard_AuctionHouseUI, read from the client; Forever
-- runs the modern auction house): a search word (typed with the Chat keyboard, WC.chatField), the Filter list (a level range and
-- the game's own checkboxes from C_AuctionHouse.GetFilterGroups, its defaults AUCTION_HOUSE_DEFAULT_FILTERS), and every sortable
-- column header of the game: the results by Price / Name / (the category's level column), an item's listings by Buyout / Bid, your
-- auctions by Name / Bid / Buyout / Time Left. A header pressed becomes the first sort, pressed again it turns round; two sorts at
-- most (the game's AddSortType). All kept for the session here; the game's own saved filters and sorts are never written.
AH.search = { text = "", min = "", max = "", filters = nil }      -- filters: Enum.AuctionHouseFilter -> on (nil until first read)
AH.filtersOpen = false
-- i172: FAVORITES (Blizzard_AuctionHouseUI: AuctionHouseFavoritesSearchButtonMixin, AuctionHouseFavoriteButtonBaseMixin). AH.fav = the
-- favourites list is the browse shown (the game's AuctionHouseSearchContext.AllFavorites); AH.pick = a finger's row number (the iqty
-- cell k-1 = row k), used once by the "ahfav" that follows within AH.PICK_S
AH.fav, AH.pick, AH.PICK_S = nil, nil, 3
AH.FIELD = { text = 64, min = 3, max = 3 }
function AH.sortEnum(name) return TN(function() return Enum.AuctionHouseSortOrder[name] end) end
AH.sorts = {
    browse = { { o = "Price", r = false }, { o = "Name", r = false } },
    item = { { o = "Buyout", r = false }, { o = "Bid", r = false } },
    owned = { { o = "Name", r = false }, { o = "Price", r = false } },
}
AH.SORTABLE = { browse = { Price = true, Name = true, Level = true }, item = { Buyout = true, Bid = true },
                owned = { Name = true, Bid = true, Buyout = true, TimeRemaining = true } }
function AH.sortList(ctx)
    local out = {}
    for _, st in ipairs(AH.sorts[ctx] or {}) do
        local e = AH.sortEnum(st.o)
        if e then out[#out + 1] = { sortOrder = e, reverseSort = st.r } end
    end
    return out
end
-- the game's AddSortType: the header pressed goes first; pressed while first it turns round; two at most
function AH.addSort(ctx, name)
    local list = AH.sorts[ctx]
    local new = { o = name, r = false }
    for i, st in ipairs(list) do
        if st.o == name then
            if i == 1 and st.r == new.r then new.r = not new.r end
            table.remove(list, i)
            break
        end
    end
    table.insert(list, 1, new)
    while #list > 2 do list[#list] = nil end
end
function AH.filterDefaults()
    local out = {}
    local def = AUCTION_HOUSE_DEFAULT_FILTERS
    if type(def) == "table" then
        for k, v in pairs(def) do if type(k) == "number" then out[k] = v and true or false end end
        return out
    end
    for _, name in ipairs({ "PoorQuality", "CommonQuality", "UncommonQuality", "RareQuality", "EpicQuality", "LegendaryQuality", "ArtifactQuality" }) do
        local e = TN(function() return Enum.AuctionHouseFilter[name] end)
        if e then out[e] = true end
    end
    return out
end
function AH.filters()
    if not AH.search.filters then AH.search.filters = AH.filterDefaults() end
    return AH.search.filters
end
-- a filter's words as the game shows them (its own strings; a quality's name without the colour code: the app colours it)
function AH.filterName(f)
    local q
    for name, k in pairs({ PoorQuality = 0, CommonQuality = 1, UncommonQuality = 2, RareQuality = 3, EpicQuality = 4,
                           LegendaryQuality = 5, ArtifactQuality = 6 }) do
        if TN(function() return Enum.AuctionHouseFilter[name] end) == f then q = k end
    end
    if q then return TS(function() return _G["ITEM_QUALITY" .. q .. "_DESC"] end), q end
    local t = type(AUCTION_HOUSE_FILTER_STRINGS) == "table" and AUCTION_HOUSE_FILTER_STRINGS[f]
    if type(t) == "string" then return (t:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", "")), nil end
    return nil, nil
end
function AH.filterGroups()
    local out = {}
    local on = AH.filters()
    local ok, groups = CALL(function() return C_AuctionHouse.GetFilterGroups() end)
    if not (ok and type(groups) == "table") then return out end
    local catWords = { [1] = "AUCTION_HOUSE_FILTER_CATEGORY_EQUIPMENT", [2] = "AUCTION_HOUSE_FILTER_CATEGORY_RARITY" }
    for _, g in ipairs(groups) do
        local cat = TN(function() return g.category end)
        local grp = { name = cat and catWords[cat] and TS(function() return _G[catWords[cat]] end) or nil, filters = {} }
        for _, f in ipairs(type(g.filters) == "table" and g.filters or {}) do
            f = TN(function() return f end)
            if f then
                local name, q = AH.filterName(f)
                if name then grp.filters[#grp.filters + 1] = { f = f, name = name, q = q, on = on[f] and true or false } end
            end
        end
        if #grp.filters > 0 then out[#out + 1] = grp end
    end
    return out
end
-- the filters differ from the game's defaults, or a level range is set (the game's red Clear button)
function AH.filtersDirty()
    local def = AH.filterDefaults()
    for k, v in pairs(AH.filters()) do if (def[k] or false) ~= (v or false) then return true end end
    return AH.search.min ~= "" or AH.search.max ~= ""
end
-- the category browsed, and its level column's word (the game's GetDetailColumnStringUnsafe: weapons and armour say Item Level)
function AH.detailColumn(path)
    local list, word = AuctionCategories, nil
    for _, i in ipairs(path or {}) do
        local c = type(list) == "table" and list[i]
        if type(c) ~= "table" then break end
        if type(c.detailColumnString) == "string" then word = c.detailColumnString end
        list = c.subCategories
    end
    return word
end
local function ahCategory(path)
    local list = AuctionCategories
    local cat
    for _, i in ipairs(path) do
        if type(list) ~= "table" then return nil end
        cat = list[i]
        if type(cat) ~= "table" then return nil end
        list = cat.subCategories
    end
    return cat, list
end
local function ahKeyInfo(itemKey)
    local ok, info = CALL(function() return C_AuctionHouse.GetItemKeyInfo(itemKey) end)
    if ok and type(info) == "table" then return info end
end
-- i172: is this item one of the player's favourites (the game's own star)
function AH.isFav(itemKey)
    if type(itemKey) ~= "table" then return nil end
    return TB(function() return C_AuctionHouse.IsFavoriteItem(itemKey) end) == true or nil
end
-- ---------------------------------------------------------------- the flight master
-- THE FLIGHT MASTER (user, 2026-09-30: "1, the game's view: the whole continent"; UI Art's FLIGHT_SPEC 2). Forever's
-- window is the modern FlightMapFrame: the taxi map's uiMap ID (GetTaxiMapID) and its nodes from the game's own
-- C_TaxiMap.GetAllTaxiNodes (position 0..1 on that uiMap, state Current / Reachable / Unreachable, slotIndex). Every
-- reachable node carries its route (the hops' slots, GetNumRoutes + TaxiGetNodeSlot), so the app draws the chosen
-- route at once, the finger's choice too. TAXI.pos keeps where each node is, for the D-pad's "nearest that way".
local TAXI_MAX = 60
local TAXI = { pos = {} }
local function collectTaxi()
    local t = { money = TN(function() return GetMoney() end), npc = { name = TS(function() return UnitName("npc") end) }, nodes = {} }
    t.map = TN(function() return GetTaxiMapID() end)
    TAXI.pos = {}
    local list
    if t.map and C_TaxiMap and C_TaxiMap.GetAllTaxiNodes then
        local ok, l = CALL(function() return C_TaxiMap.GetAllTaxiNodes(t.map) end)
        if ok and type(l) == "table" then list = l end
    end
    for _, n in ipairs(list or {}) do
        local i = TN(function() return n.slotIndex end)
        local x, y = TN(function() return n.position.x end), TN(function() return n.position.y end)
        local st = TN(function() return n.state end)            -- Enum.FlightPathState: 0 Current, 1 Reachable, 2 Unreachable
        -- the game HIDES an unreachable point (not discovered), unless it is a map-layer transition
        -- (fm_flightpathdataprovider.lua; user, 2026-09-30: "it shows a bunch of flight paths that I have not discovered")
        local shown = st ~= 2 or TB(function() return n.isMapLayerTransition end) == true
        if i and x and y and shown and #t.nodes < TAXI_MAX then
            local node = { i = i, name = TS(function() return n.name end), x = x, y = y,
                           state = (st == 0 and "current") or (st == 1 and "reachable") or "unreachable" }
            if node.state == "reachable" then
                node.cost = TN(function() return TaxiNodeCost(i) end)
                local hops = TN(function() return GetNumRoutes(i) end) or 0
                if hops > 0 then
                    node.hops = {}
                    for h = 1, math.min(hops, 12) do
                        node.hops[#node.hops + 1] = TN(function() return TaxiGetNodeSlot(i, h, true) end)
                    end
                end
            end
            if node.state == "current" then t.cur = i end
            TAXI.pos[i] = { x, y }
            t.nodes[#t.nodes + 1] = node
        end
    end
    return t
end

-- ---------------------------------------------------------------- the bank
-- THE BANK (user, 2026-09-30: "We are missing the bank" / "Yes, build it"; UI Art's BANK_SPEC). Forever's bank (camelot
-- bankframe.lua): two named tabs, "Bank" and the account bank (ACCOUNT_BANK_PANEL_TITLE, only while C_Bank.CanViewBank
-- says so); the bank is its purchased TABS (C_Bank.FetchPurchasedBankTabData: each .ID a container, the first the main
-- bank), more tabs bought one by one (FetchNextPurchasableBankTabData, C_Bank.PurchaseBankTab). Here: one page per bought
-- tab, its slots; the player's bags beside it in Bags' order. Every MOVE is Bags' own (WC.bagsMove / WC.bagsFirstEmpty,
-- Bags.lua: the guards, the game's pick-up + put-down); nothing here picks an item up.
local BANK_SLOTS_MAX = 40
local BANK = { acct = false, page = 1, hand = nil, box = false }
local function bankTypeNow()
    if BANK.acct then return TN(function() return Enum.BankType.Account end) end
    return TN(function() return Enum.BankType.Character end)
end
local function bankItem(bag, slot)
    local ok, it = CALL(function() return C_Container.GetContainerItemInfo(bag, slot) end)
    if not (ok and type(it) == "table") then return nil end
    local id = TN(function() return it.itemID end)
    if not id then return nil end
    return { bag = bag, slot = slot, id = id, icon = TN(function() return it.iconFileID end),
             count = TN(function() return it.stackCount end), quality = TN(function() return it.quality end),
             locked = TB(function() return it.isLocked end) or nil }
end
local function bankTabs(ty)
    local out = {}
    local ok, tabs = CALL(function() return C_Bank.FetchPurchasedBankTabData(ty) end)
    if ok and type(tabs) == "table" then
        for _, t in ipairs(tabs) do
            local id = TN(function() return t.ID end)
            if id then out[#out + 1] = { id = id, icon = TN(function() return t.icon end), name = TS(function() return t.name end) } end
        end
    end
    return out
end
local function collectBank()
    local b = { money = TN(function() return GetMoney() end), npc = { name = TS(function() return UnitName("npc") end) } }
    local acctT = TN(function() return Enum.BankType.Account end)
    b.account = (acctT and TB(function() return C_Bank.CanViewBank(acctT) end)) or nil
    if not b.account then BANK.acct = false end
    b.acct = BANK.acct or nil
    local ty = bankTypeNow()
    b.tabs = ty and bankTabs(ty) or {}
    b.maxTabs = ty and TN(function() return C_Bank.FetchMaxNumBankTabs(ty) end) or nil
    if ty then
        local okN, nx = CALL(function() return C_Bank.FetchNextPurchasableBankTabData(ty) end)
        if okN and type(nx) == "table" then b.cost = TN(function() return nx.tabCost end) end
    end
    b.pages = math.max(1, #b.tabs)
    if BANK.page > b.pages then BANK.page = 1 end
    b.page = BANK.page
    local cur = b.tabs[BANK.page]
    b.slots = {}
    if cur then
        b.bag = cur.id
        b.n = math.min(TN(function() return C_Container.GetContainerNumSlots(cur.id) end) or 0, BANK_SLOTS_MAX)
        for sl = 1, b.n do local it = bankItem(cur.id, sl); if it then b.slots[#b.slots + 1] = it end end
    end
    -- the player's bags, in the Bags room's order (backpack, bags 1-4, then the reagent bag when there is one), with
    -- their shape for the grid
    b.bags = {}
    local lastBag = TN(function() return Enum.BagIndex.ReagentBag end) or 4
    for bag = 0, lastBag do
        local n = math.min(TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0, BANK_SLOTS_MAX)
        if n > 0 then
            local e = { bag = bag, slots = n, items = {} }
            for sl = 1, n do local it = bankItem(bag, sl); if it then e.items[#e.items + 1] = it end end
            b.bags[#b.bags + 1] = e
        end
    end
    if BANK.hand then b.hand = { bag = BANK.hand[1], slot = BANK.hand[2] } end
    b.box = BANK.box or nil
    b.buy = (b.cost and BANK.arm and BANK.arm()) or nil       -- i192: Purchase is the game's own button now (itrain col 2 / X)
    return b
end
local function isBankBag(bag)
    for _, k in ipairs({ "Character", "Account" }) do
        local ty = TN(function() return Enum.BankType[k] end)
        for _, t in ipairs(ty and bankTabs(ty) or {}) do if t.id == bag then return true end end
    end
    return false
end

-- ---------------------------------------------------------------- the loot window
-- LOOTING (user, 2026-10-01: "we need to add a pop up for Looting"; "Every loot window"). The game's LootFrame
-- (mainline/lootframe.lua): LOOT_OPENED / LOOT_CLOSED, GetNumLootItems / GetLootSlotInfo, LootSlot(i) = ONE game action.
-- No "Loot All" (many actions for one press: the game's own auto-loot does that). The game's "Inventory is full" while
-- the window is open (UI_ERROR_MESSAGE == ERR_INV_FULL, the same thing its own frame listens for) marks `full`: the
-- make-space screen (its delete waits for the proof that an addon may delete on this client).
-- an item's name by its id: C_Item.GetItemNameByID, else the first return of C_Item.GetItemInfo (never a blank line)
local function itemName(id)
    local n = TS(function() return C_Item.GetItemNameByID(id) end)
    if n then return n end
    return TS(function() return (C_Item.GetItemInfo(id)) end)
end
local LOOT_MAX = 20
local LOOT = { full = false, bind = false, running = false, hold = nil, rare = nil,
               try = nil,       -- the loot slot of the last LootSlot of ours
               want = nil,      -- the slot that did not fit ("Inventory is full" right after trying it): Make Space's goal
               landN = 0, landing = nil }   -- LOOTWIN_SPEC 7: the item looted into the freed tile (the app flies it there)
-- MAKE SPACE's delete (user: "Our confirm, A held 1 s"; on the button's own glyph; blue / purple one plain Yes / No after it).
-- ON since Bags' grey-junk test PROVED on the Thor (2026-10-01 08:57: Ruined Pelt and Large Bear Tooth destroyed by the same
-- PickupContainerItem + DeleteCursorItem pair WC.bagsDestroy runs; 0 forbidden / blocked lines) and the user chose this delete.
local DELETE_ON = true
local HOLD_SECONDS = 1.0
WC.interactDeleteForTest = function(on) DELETE_ON = on and true or false end   -- the harness only; the build flips DELETE_ON
-- i189 MAKE SPACE'S PROBE SWITCH, TEST BUILDS ONLY (LOOT.msPad). OFF here; in memory only (never saved); its one way in is the
-- screen's "lootfill" cell, which only the app's TEST build taps (MakeSpaceFill.kt; a release app never does). i193: it only LOGS now
-- (the delete is the release's in every build: a fire at the fill was blocked on the Thor)
LOOT.FILL = { on = false }
local LOOT_STEP = 0.15      -- Loot All: one slot, then the next this much later (the game's own pace for its auto-loot)
-- MAKE SPACE FOR A QUEST (the user, 2026-10-05: "a quest giver that is giving me an item but my inventory is full" -> "Same
-- Make Space flow as looting"). The same screen and state (LOOT.full / hold / rare) with LOOT.ms = "quest": the game said
-- "Inventory is full" right after OUR accept or reward on an open quest window; after the delete that action is retried once
-- (the user's exception, as the loot's: one hold = the delete + the retry).
LOOT.ms = nil           -- "quest" while Make Space serves the quest window (else the loot window)
LOOT.GONE_S = 2         -- f-loot-feedback: how long a cleared slot stays in doc.lootGone
LOOT.retry = nil        -- the quest action to run again after the delete: { cmd, a, c, name, icon, q }
-- r-loot-on-top (a player's request, 2026-10-13): Home > Settings "Loot window: Top screen". The game's own loot window then stays
-- the game's: this file never collects it, never takes the controller for it and never touches LootFrame's alpha (isOpen("loot")
-- answers false, so every loot path here is off). Kept in WowCompanionDB.lootTop, which the app keeps across updates (SvKeep,
-- PadMap m51). Default (nil / false) = the bottom screen's pop-up, as before.
-- i144 (the user's decision 2, 2026-11-11: loot "always mirrored on the bottom screen in fights whatever the 'loot on top' switch says"):
-- in the lockdown the switch reads off, so a fight's loot is the bottom screen's with the D-pad; out of combat it keeps its meaning
function LOOT.top()
    if pcall(InCombatLockdown) and InCombatLockdown() then return false end
    return type(WowCompanionDB) == "table" and WowCompanionDB.lootTop == true
end
-- is Make Space up, for whichever window it serves
function LOOT.on()
    if not LOOT.full then return false end
    local open = LOOT.isOpen         -- isOpen is declared further down (set there)
    if not open then return false end
    if LOOT.ms == "quest" then return open("quest") end
    if LOOT.ms == "craft" then return LOOT.CS.on == true end      -- i182: the craft's Make Space has no game window
    return open("loot")
end
-- the free slots in the general bags (what a quest's items can go into)
function LOOT.freeGeneral()
    local n = 0
    for bag = 0, 4 do
        local okF, free, fam = CALL(function() return C_Container.GetContainerNumFreeSlots(bag) end)
        if okF and type(free) == "number" and (fam == nil or (type(fam) == "number" and fam == 0)) then n = n + free end
    end
    return n
end
-- MAKE SPACE BEFORE the game is asked (2026-10-05, measured: the game hides its quest window the moment the action runs, so a
-- refusal that comes after it can no longer be answered): opens Make Space over the still-open quest window
-- LOOTWIN 9: the slots free for the quest's rewards now. A tile deleted for it (list `freed`) that still holds its item counts
-- as free too: the game empties it a moment later (each counted once: only while it is still occupied)
function LOOT.roomNow(freed)
    local pending = 0
    for _, fa in ipairs(freed or {}) do
        local okI, it = CALL(function() return C_Container.GetContainerItemInfo(fa.bag, fa.slot) end)
        if okI and type(it) == "table" and TN(function() return it.itemID end) then pending = pending + 1 end
    end
    return LOOT.freeGeneral() + pending
end

-- i144 (the user, 2026-11-11: "Accepting that quest with a full bag asked me to delete an Item but I didn't actually need more space";
-- the quest came from a bag item, [Ripped Missive]): does accepting quest `id` need a free slot? Read only.
-- QuestieDB (optional, the data-only add-on Quests reads) is asked FIRST: the server checks room for the item a quest hands out
-- (its sourceItemId) BEFORE it uses up the starter, so a full bag refuses such an accept even when the quest began from a bag item.
-- 1. QuestieDB knows the quest and it hands out an item other than the starter: true, Make Space first;
-- 2. begun from an item (QUEST_DETAIL's questStartItemID, kept in LOOT.qStart) as a single item (not a stack) in a general bag:
--    false, the starter is used up and frees its slot (QuestieDB missing, not knowing the quest, or saying nothing / the starter);
-- 3. QuestieDB knows the quest and it hands out nothing: false;
-- 4. else (no QuestieDB, a quest it does not know): unknown = true, Make Space first as before.
function LOOT.acceptNeedsRoom(id)
    local sid = LOOT.qStart
    if type(sid) ~= "number" then sid = 0 end
    local known, give = false, nil         -- give: QuestieDB's sourceItemId (0 = none), when it knows the quest
    local L = _G.LibQuestieDB
    if type(L) == "table" and type(L.RequireContract) == "function" then
        local okC, okR = pcall(L.RequireContract, 1)
        local Q = (okC and okR == true) and (type(L.QuestDB) == "table" and L.QuestDB or _G.QuestDB) or nil
        if type(Q) == "table" and type(Q.name) == "function" and type(Q.sourceItemId) == "function" then
            local okN, name = pcall(Q.name, id)
            if okN and type(name) == "string" and name ~= "" then
                local okS, item = pcall(Q.sourceItemId, id)
                if okS and (item == nil or type(item) == "number") then known, give = true, item or 0 end
            end
        end
    end
    if known and give ~= 0 and give ~= sid then return true end
    if sid > 0 then
        for bag = 0, 4 do
            local okF, _, fam = CALL(function() return C_Container.GetContainerNumFreeSlots(bag) end)
            if okF and (fam == nil or (type(fam) == "number" and fam == 0)) then
                for sl = 1, math.min(TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0, 40) do
                    local okI, it = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
                    if okI and type(it) == "table" and TN(function() return it.itemID end) == sid
                       and (TN(function() return it.stackCount end) or 1) <= 1 then return false end
                end
            end
        end
    end
    if known and give == 0 then return false end
    return true
end

function LOOT.questFirst(rt)
    LOOT.full, LOOT.ms, LOOT.retry, LOOT.hold, LOOT.rare = true, "quest", rt, nil, nil
    if LOOT.poke then LOOT.poke() end      -- N and emitSoon are declared further down (LOOT.poke is set there)
    return true
end

-- the general bags and their items (what Make Space shows), for the quest
function LOOT.buildSpace()
    local space = { bags = {}, skipped = {} }
    for bag = 0, 4 do
        local okF, _, fam = CALL(function() return C_Container.GetContainerNumFreeSlots(bag) end)
        local general = (fam == nil or (type(fam) == "number" and fam == 0))
        local n = math.min(TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0, 40)
        if n > 0 then
            local name = TS(function() return C_Container.GetBagName(bag) end)
            if general then
                local e = { bag = bag, name = name, slots = n, items = {} }
                for sl = 1, n do
                    local ok2, it = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
                    local id = ok2 and type(it) == "table" and TN(function() return it.itemID end)
                    if id then
                        e.items[#e.items + 1] = { bag = bag, slot = sl, id = id, icon = TN(function() return it.iconFileID end),
                            count = TN(function() return it.stackCount end), quality = TN(function() return it.quality end),
                            name = itemName(id) }
                    end
                end
                space.bags[#space.bags + 1] = e
            elseif name then
                space.skipped[#space.skipped + 1] = name
            end
        end
    end
    space.delete = DELETE_ON or nil
    space.fill = LOOT.FILL.on or nil                 -- i189: the test build's fire-at-fill is on
    if LOOT.hold then space.hold = { id = LOOT.hold.id } end
    if LOOT.rare then space.rare = LOOT.rare end
    local rt = LOOT.retry
    if rt then space.want = { cmd = rt.cmd, name = rt.name, icon = rt.icon, q = rt.q, count = rt.count, title = rt.title,
                              anyway = rt.anyway or nil, items = rt.items, need = rt.need,
                              free = rt.need and math.min(LOOT.roomNow(rt.freed), rt.need) or nil, freed = rt.freed } end
    return space
end

-- ---------------------------------------------------------------- QUEST LOG FULL (i175)
-- The user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new screen that pops up similar to our delete
-- Item screen that basically let's me choose a quest to abandon to make space, sorted by the quests that are low level".
-- TWO WAYS IN. (1) OUR Accept (ACT.accept, a finger or A): the log is counted BEFORE the game is asked (the game closes its quest
-- window the moment AcceptQuest runs, Make Space's measurement), so the screen opens over the still-open offer. (2) The GAME's Accept
-- (its own button on the top screen): the game's "Your quest log is full." (UI_ERROR_MESSAGE == ERR_QUEST_LOG_FULL) opens it, the
-- quest remembered from its QUEST_DETAIL; the giver's window is usually gone by then.
-- THE LIST: every quest the game says can be abandoned (C_QuestLog.CanAbandonQuest), grey / trivial first, then by its level against
-- the player's (lowest first), then by name. Each row: its name, level, zone, the game's trivial word and a small progress hint.
-- i176 THE ABANDON IS A HOLD, as Make Space's delete (the user's pick 2026-11-29: "Confirm like delete-item"): A HELD HOLD_SECONDS on a
-- quest abandons THAT quest (the one the hold began and finished on); a shorter A abandons nothing and only shows the hint "Hold A to
-- abandon" (hintN); a finger's hold of 1 s on a row (or on Hold to abandon) is the app's, ending in the row's qfdel cell. Never in a fight
-- (refused), the game's own calls (C_QuestLog.SetSelectedQuest + SetAbandonQuest + AbandonQuest, none protected;
-- the abandon slot checked to hold exactly the armed quest first). Once the server has taken it out of the log (QUEST_REMOVED, or
-- the 3 s look), the offer is accepted again (ACT.accept: the user's exception, as Make Space's retry) if the giver's window still
-- shows that quest; if it closed, the screen says so ("talk to them again"). B: the screen goes (the offer stays).
LOOT.QF = { on = false, n = 0 }
LOOT.QF_LATEST = 3            -- how long an abandon waits for the server's answer (QUEST_REMOVED answers sooner)
LOOT.QF_MAX = 40              -- rows sent (the log holds 35 at most on retail, 20 on Classic)
LOOT.QF_FULLMSG = "Your quest log is full."      -- the game's own words (ERR_QUEST_LOG_FULL) when that string cannot be read
-- the quest log's entries that count against the game's limit: not headers, hidden, task or bounty entries
function LOOT.qfEntries(each)
    local okN, nE = CALL(function() return C_QuestLog.GetNumQuestLogEntries() end)
    if not (okN and type(nE) == "number") then return end
    local zone
    for i = 1, math.min(nE, 200) do
        local ok, info = CALL(function() return C_QuestLog.GetInfo(i) end)
        if ok and type(info) == "table" then
            if TB(function() return info.isHeader end) then
                zone = TS(function() return info.title end)
            elseif not TB(function() return info.isHidden end) and not TB(function() return info.isTask end)
                   and not TB(function() return info.isBounty end) then
                local qid = TN(function() return info.questID end)
                if qid then each(qid, info, zone) end
            end
        end
    end
end
-- how many quests are in the log and the game's limit (nil when it cannot be read)
function LOOT.qfCount()
    local n = 0
    LOOT.qfEntries(function() n = n + 1 end)
    return n, TN(function() return C_QuestLog.GetMaxNumQuestsCanAccept() end)
end
function LOOT.qfLogFull()
    local n, max = LOOT.qfCount()
    return type(max) == "number" and max > 0 and n >= max
end
function LOOT.qfInLog(id)
    return id ~= nil and TN(function() return C_QuestLog.GetLogIndexForQuestID(id) end) ~= nil
end
-- the sort: trivial (grey) first, then the level against the player's, lowest first (no level: last), then the name, then the id
function LOOT.qfSort(list, plv)
    table.sort(list, function(a, b)
        local ta, tb = a.triv and 0 or 1, b.triv and 0 or 1
        if ta ~= tb then return ta < tb end
        local da, db = (a.lv or 9999) - (plv or 0), (b.lv or 9999) - (plv or 0)
        if da ~= db then return da < db end
        if (a.title or "") ~= (b.title or "") then return (a.title or "") < (b.title or "") end
        return a.id < b.id
    end)
    return list
end
-- the rows (read only): the quests the game lets the player abandon, sorted; and how many it does not
function LOOT.qfList()
    local plv = TN(function() return UnitLevel("player") end)
    local range = TN(function() return UnitQuestTrivialLevelRange("player") end)
    local list, kept = {}, 0
    LOOT.qfEntries(function(qid, info, zone)
        if TB(function() return C_QuestLog.CanAbandonQuest(qid) end) ~= true then kept = kept + 1; return end
        local lv = TN(function() return C_QuestLog.GetQuestDifficultyLevel(qid) end) or TN(function() return info.level end)
        local triv = TB(function() return C_QuestLog.IsQuestTrivial(qid) end) == true
        if not triv and lv and plv and range and plv - lv > range then triv = true end    -- the game's grey rule
        local e = { id = qid, lv = lv, zone = zone, triv = triv or nil,
                    title = TS(function() return info.title end) or TS(function() return C_QuestLog.GetTitleForQuestID(qid) end) }
        if TB(function() return C_QuestLog.ReadyForTurnIn(qid) end) or TB(function() return C_QuestLog.IsComplete(qid) end) then
            e.ready = true
        elseif TB(function() return C_QuestLog.IsFailed(qid) end) then
            e.failed = true
        end
        -- the hint: the first objective not done yet, as the game words it, with done / all
        local okO, objs = CALL(function() return C_QuestLog.GetQuestObjectives(qid) end)
        if okO and type(objs) == "table" then
            local done, all = 0, 0
            for _, o in ipairs(objs) do
                if type(o) == "table" then
                    all = all + 1
                    if TB(function() return o.finished end) then done = done + 1
                    elseif not e.step then e.step = TS(function() return o.text end) end
                end
            end
            if all > 0 then e.ob = { done, all } end
        end
        list[#list + 1] = e
    end)
    LOOT.qfSort(list, plv)
    while #list > LOOT.QF_MAX do list[#list] = nil end
    return list, kept, plv
end
-- the giver's window still offers the quest the screen is for
function LOOT.qfWindow()
    local Q = LOOT.QF
    return Q.qid ~= nil and LOOT.isOpen("quest") and questStage == "detail" and TN(function() return GetQuestID() end) == Q.qid
end
function LOOT.qfOpen(via, qid, title, who)
    local Q = LOOT.QF
    Q.on, Q.via, Q.qid, Q.title, Q.npc = true, via, qid, title, who
    Q.hold, Q.wait, Q.said = nil, nil, nil
    Q.n = Q.n + 1
    if LOOT.poke then LOOT.poke() end
    return true
end
function LOOT.qfClose()
    local Q = LOOT.QF
    Q.on, Q.via, Q.qid, Q.title, Q.npc, Q.hold, Q.wait, Q.said = false, nil, nil, nil, nil, nil, nil, nil
    if LOOT.poke then LOOT.poke() end
    return true
end
-- the document's part (read only)
function LOOT.qfDoc()
    local Q = LOOT.QF
    local list, kept, plv = LOOT.qfList()
    local n, max = LOOT.qfCount()
    local d = { quest = { id = Q.qid, title = Q.title }, npc = Q.npc, via = Q.via, list = list, n = n, max = max, plv = plv,
                kept = kept > 0 and kept or nil, open = LOOT.qfWindow() or nil, k = Q.n,
                trivRange = TN(function() return UnitQuestTrivialLevelRange("player") end),
                combat = TB(function() return InCombatLockdown() end) or nil }
    if Q.hold then d.hold = { id = Q.hold.id } end         -- i176: A held on that row (the app fills it)
    if (Q.hintN or 0) > 0 then d.hint = Q.hintN end         -- i176: short A presses (the app shows "Hold A to abandon")
    if Q.wait then d.wait = { id = Q.wait.id, title = Q.wait.title } end
    if Q.said then d.said = { k = Q.said.k, title = Q.said.title } end
    return d
end
-- i176: the abandon at the end of a full hold: ONLY quest [id] (the one the hold finished on), never in a fight
function LOOT.qfAbandon(id)
    local Q = LOOT.QF
    if not Q.on then return false, "the quest log screen is not open" end
    if not id then return false, "no quest named" end
    if TB(function() return InCombatLockdown() end) then return false, "in a fight: abandon it after the fight" end
    if Q.wait then return false, "still abandoning " .. tostring(Q.wait.title or "a quest") end
    if not LOOT.qfInLog(id) then return false, "that quest is not in the log" end
    if TB(function() return C_QuestLog.CanAbandonQuest(id) end) ~= true then return false, "the game says it cannot be abandoned" end
    local a = { id = id, title = TS(function() return C_QuestLog.GetTitleForQuestID(id) end) }
    CALL(function() C_QuestLog.SetSelectedQuest(a.id) end)
    CALL(function() C_QuestLog.SetAbandonQuest() end)
    -- the game abandons whatever its abandon slot holds: exactly the armed quest, or nothing
    local pending = TN(function() return C_QuestLog.GetAbandonQuest() end)
    if pending ~= a.id then return false, "the game's abandon slot holds another quest" end
    LOOT.ranGame = true
    CALL(function() C_QuestLog.AbandonQuest() end)
    Q.hold = nil
    Q.said = nil
    local w = { id = a.id, title = a.title, at = TN(function() return GetTime() end) or 0 }
    Q.wait = w
    pcall(C_Timer.After, LOOT.QF_LATEST, function() if LOOT.QF.wait == w then LOOT.qfLanded(false) end end)
    if LOOT.poke then LOOT.poke() end
    return true
end
-- i188 FIRE WHEN FULL (fix/hold-delete-anim; the user: "Fire when full"): A on a quest row, from the PAD1 edges ([cur] = the controller's cursor
-- now, [run] = navRun). The press starts the hold; the moment A has been held HOLD_SECONDS on the same row, still held, the abandon runs
-- (the same press: no second click, nothing pressed for the player; AbandonQuest, SetAbandonQuest and SetSelectedQuest are not protected and
-- need no hardware event) and the release does nothing more; let go sooner = no abandon, only the hint (hintN). A timer that never came
-- (a stalled client): the release still counts, as before.
function LOOT.qfPad(down, cur, run)
    local Q = LOOT.QF
    local t = TN(function() return GetTime() end) or 0
    if down then
        Q.fired = nil
        if not Q.wait and tostring(cur() or ""):match("^qfdel %d+$") then
            local h = { id = cur(), at = t }
            Q.hold = h
            pcall(C_Timer.After, HOLD_SECONDS, function()
                if Q.hold ~= h or not Q.on or Q.wait or cur() ~= h.id then return end    -- let go, moved, closed, or one under way
                Q.hold, Q.fired = nil, h.id
                run(h.id)
            end)
        end
        return
    end
    local h, fired = Q.hold, Q.fired
    Q.hold, Q.fired = nil, nil
    if fired then return end                                  -- the abandon went at the fill: the release is only its end
    if h and h.id == cur() and t - h.at >= HOLD_SECONDS then run(h.id)
    elseif not Q.wait then Q.hintN = (Q.hintN or 0) + 1 end
end

-- the server's answer: the quest gone from the log -> the offer accepted again (its window still open) or the words that it closed
function LOOT.qfLanded(fromEvent)
    local Q = LOOT.QF
    local w = Q.wait
    if not w then return end
    if LOOT.qfInLog(w.id) then
        if fromEvent then return end
        Q.wait, Q.said = nil, { k = "still", title = w.title }
        if LOOT.poke then LOOT.poke() end
        return
    end
    Q.wait = nil
    if LOOT.qfWindow() and LOOT.retryAccept then
        local qid = Q.qid
        LOOT.qfClose()
        LOOT.retryAccept(qid)
        return
    end
    Q.said = { k = (Q.qid and not LOOT.qfLogFull()) and "gone" or "done", title = w.title }
    if LOOT.poke then LOOT.poke() end
end

local function collectLoot()
    local l = { items = {}, full = LOOT.full or nil, running = LOOT.running or nil }
    local n = TN(function() return GetNumLootItems() end) or 0
    for i = 1, math.min(n, LOOT_MAX) do
        local r = R(function() return GetLootSlotInfo(i) end)
        if r and (real(r[2]) or PB(r[10])) then
            l.items[#l.items + 1] = { i = i, icon = PN(r[1]), name = PS(r[2]), count = PN(r[3]), q = PN(r[5]),
                locked = PB(r[6]) or nil, quest = PB(r[7]) or nil, coin = PB(r[10]) or nil,
                id = TN(function() local link = GetLootSlotLink(i); return link and (C_Item.GetItemInfoInstant(link)) end) }
        end
    end
    l.free = 0
    local space = (LOOT.full and LOOT.ms ~= "quest") and { bags = {}, skipped = {} } or nil
    for bag = 0, 4 do
        local okF, free, fam = CALL(function() return C_Container.GetContainerNumFreeSlots(bag) end)
        local general = (fam == nil or (type(fam) == "number" and fam == 0))
        if okF and type(free) == "number" and general then l.free = l.free + free end
        local n = math.min(TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0, 40)
        if space and n > 0 then
            local name = TS(function() return C_Container.GetBagName(bag) end)
            if general then
                local e = { bag = bag, name = name, slots = n, items = {} }
                for sl = 1, n do
                    local ok2, it = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
                    local id = ok2 and type(it) == "table" and TN(function() return it.itemID end)
                    if id then
                        e.items[#e.items + 1] = { bag = bag, slot = sl, id = id, icon = TN(function() return it.iconFileID end),
                            count = TN(function() return it.stackCount end), quality = TN(function() return it.quality end),
                            name = itemName(id) }
                    end
                end
                space.bags[#space.bags + 1] = e
            elseif name then
                space.skipped[#space.skipped + 1] = name     -- "Not shown: your quiver ..." (they cannot hold this loot)
            end
        end
    end
    if space then
        space.delete = DELETE_ON or nil
        space.fill = LOOT.FILL.on or nil
        if LOOT.hold then space.hold = { id = LOOT.hold.id } end
        if LOOT.rare then space.rare = LOOT.rare end
        l.space = space
    end
    return l
end

local function collectAuction()
    local ah = { money = TN(function() return GetMoney() end), tab = AH.tab, path = AH.path, qty = AH.qty,
                 npc = { name = TS(function() return UnitName("npc") end) } }
    ah.ready = TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end)
    -- the categories as the game shows them (UI Art's AUCTION_SPEC 3): the top level, and the path browsed open in
    -- place, each level one deeper. `i` is the path ("5.1"); only the category browsed is `sel`, its parents are `open`.
    local cat = ahCategory(AH.path)
    ah.cats = {}
    local function walk(list, prefix, lv)
        if type(list) ~= "table" or lv > 2 then return end
        for i, c in ipairs(list) do
            if type(c) == "table" then
                local p = {}
                for k = 1, #prefix do p[k] = prefix[k] end
                p[#p + 1] = i
                local onPath = #p <= #AH.path
                for k = 1, #p do if AH.path[k] ~= p[k] then onPath = false; break end end
                ah.cats[#ah.cats + 1] = { i = table.concat(p, "."), name = TS(function() return c.name end), lv = lv,
                    sub = (type(c.subCategories) == "table" and #c.subCategories > 0) or nil,
                    sel = (onPath and #p == #AH.path) or nil, open = (onPath and #p < #AH.path) or nil }
                if onPath then walk(c.subCategories, p, lv + 1) end
            end
        end
    end
    walk(AuctionCategories, {}, 0)
    -- 1.0.8: the search bar, the Filter list (its groups only while it is up), the sorts and the level column
    ah.search = { text = AH.search.text, min = AH.search.min, max = AH.search.max, open = AH.filtersOpen or nil,
                  dirty = AH.filtersDirty() or nil }
    if AH.filtersOpen then ah.search.groups = AH.filterGroups() end
    ah.sorts = {}
    for ctx, list in pairs(AH.sorts) do
        ah.sorts[ctx] = {}
        for _, st in ipairs(list) do ah.sorts[ctx][#ah.sorts[ctx] + 1] = { o = st.o, r = st.r or nil } end
    end
    ah.levelWord = AH.detailColumn(AH.path)
    ah.nOwned = TN(function() return C_AuctionHouse.GetNumOwnedAuctions() end)
    ah.catName = cat and TS(function() return cat.name end) or nil
    -- i172: the favourites list shown, and whether there is one (the game greys its star button without)
    ah.fav = AH.fav or nil
    ah.hasFav = TB(function() return C_AuctionHouse.HasFavorites() end) == true or nil
    -- the browse results of the last category asked for
    if AH.results then
        ah.results = {}
        local ok, rs = CALL(function() return C_AuctionHouse.GetBrowseResults() end)
        if ok and type(rs) == "table" then
            for i = 1, math.min(#rs, AH_RESULTS) do
                local r = rs[i]
                local key = r and r.itemKey
                local info = key and ahKeyInfo(key)
                ah.results[#ah.results + 1] = { i = i, id = key and TN(function() return key.itemID end),
                    name = info and TS(function() return info.itemName end), icon = info and TN(function() return info.iconFileID end),
                    q = info and TN(function() return info.quality end), price = TN(function() return r.minPrice end),
                    count = TN(function() return r.totalQuantity end), commodity = info and TB(function() return info.isCommodity end),
                    lvl = TN(function() return key.itemLevel end), fav = AH.isFav(key) }
            end
            AH.rs = rs
        end
    end
    -- one item opened: its listings (an item) or its price tiers (a commodity)
    if AH.key then
        local key = AH.key
        local info = ahKeyInfo(key)
        local it = { id = TN(function() return key.itemID end), name = info and TS(function() return info.itemName end),
                     icon = info and TN(function() return info.iconFileID end), q = info and TN(function() return info.quality end),
                     commodity = info and TB(function() return info.isCommodity end), rows = {}, fav = AH.isFav(key) }
        if it.commodity and it.id then
            local avail = 0
            for i, r in ipairs(AH.tiers(it.id)) do                -- i211: by price
                if i > AH_ROWS then break end
                avail = avail + r.count
                it.rows[i] = { i = i, price = r.price, count = r.count, mine = r.mine }
            end
            it.avail, it.tier = avail, 1          -- i210: tier = a finger on a tier sets the quantity (the app asks for it only then)
        else
            local n = TN(function() return C_AuctionHouse.GetNumItemSearchResults(key) end) or 0
            for i = 1, math.min(n, AH_ROWS) do
                local ok, r = CALL(function() return C_AuctionHouse.GetItemSearchResultInfo(key, i) end)
                local gone = ok and type(r) == "table" and AH.gone[TN(function() return r.auctionID end) or -1]     -- i184: sold to someone else
                if ok and type(r) == "table" and not gone then
                    it.rows[#it.rows + 1] = { i = i, auction = TN(function() return r.auctionID end), price = TN(function() return r.buyoutAmount end),
                        bid = TN(function() return r.bidAmount end), count = TN(function() return r.quantity end),
                        mine = TB(function() return r.containsOwnerItem end), left = TN(function() return r.timeLeft end) }
                end
            end
        end
        ah.item = it
    end
    if AH.tab == "sell" then ah.sell = AH.sellCollect() end          -- 1.0.9: the Sell tab
    -- i155 (issue #88, 1.0.21: "Unable to post items on auctionhouse. button is gray on ever item i try to post"): the report keeps
    -- numbers only, one level deep, so the Sell form's state rides on the auction document itself: tn the tab (1 browse, 2 sell,
    -- 3 owned), sb the bags' sellable stacks, sw what stops the Post (-1 no item chosen, 0 nothing, else AH.sellWhy's number),
    -- sst the post's status (1 posting, 2 the game's warning, 3 failed), sp a price set (1), sq the quantity, sauto the game's
    -- auto price (ShouldAutoPopulatePrice), sbo Buyout only. Nothing else changes.
    ah.tn = ({ browse = 1, sell = 2, owned = 3 })[AH.tab or ""] or 0
    if ah.sell then
        local s2 = ah.sell
        ah.sb = #(s2.bags or {})
        ah.sx = #(s2.no or {})                                          -- i173 (issue 590): the stacks the game refuses
        ah.sw = s2.item and (s2.wn or 0) or -1
        ah.sst = ({ posting = 1, warn = 2, failed = 3 })[s2.status or ""]
        if s2.item then
            ah.sp, ah.sq, ah.sbo = ((s2.unit or 0) > 0) and 1 or 0, s2.qty, (not s2.bidOn) and 1 or 0
            ah.sauto = (TB(function() return C_AuctionHouse.ShouldAutoPopulatePrice() end) == false) and 0 or 1
        end
    end
    if AH.tab == "owned" then ah.cancel = AH.cancelDoc() end         -- 1.0.9: a Cancel armed
    -- i184: the last buy's answer, a moment (the strip's line); a buy waiting for its answer
    do
        local t = TN(function() return GetTime() end) or 0
        if AH.buyMsg and t - AH.buyMsg.t <= AH.BUY_MSG_S then ah.buyMsg = { ok = AH.buyMsg.ok, words = AH.buyMsg.words } else AH.buyMsg = nil end
        if AH.placed then ah.placing = AH.placed.row end
    end
    if AH.buy then ah.buy = { kind = AH.buy.kind, total = AH.buy.total, unit = AH.buy.unit, qty = AH.buy.qty, row = AH.buy.row,
                              waiting = AH.buy.waiting or nil, armed = AH.buy.armedAt and true or nil } end
    -- your auctions, read only
    if AH.tab == "owned" then
        ah.owned = {}
        local n = TN(function() return C_AuctionHouse.GetNumOwnedAuctions() end) or 0
        for i = 1, math.min(n, AH_ROWS) do
            local ok, r = CALL(function() return C_AuctionHouse.GetOwnedAuctionInfo(i) end)
            if ok and type(r) == "table" then
                local info = r.itemKey and ahKeyInfo(r.itemKey)
                ah.owned[#ah.owned + 1] = { i = i, name = info and TS(function() return info.itemName end), icon = info and TN(function() return info.iconFileID end),
                    count = TN(function() return r.quantity end), price = TN(function() return r.buyoutAmount end), bid = TN(function() return r.bidAmount end),
                    left = TN(function() return r.timeLeft end), status = TN(function() return r.status end),
                    q = info and TN(function() return info.quality end), id = TN(function() return r.auctionID end) }
                local o = ah.owned[#ah.owned]
                -- 1.0.9: Cancel, the game's rule (a sold one cannot be; CanCancelAuction says the rest)
                o.can = (o.id and o.status ~= 1 and TB(function() return C_AuctionHouse.CanCancelAuction(o.id) end) ~= false) or nil
            end
        end
    end
    return ah
end
local function ahCancelBuy()
    if AH.buy and AH.buy.kind == "commodity" and AH.buy.started then
        CALL(function() C_AuctionHouse.CancelCommoditiesPurchase() end)
    end
    AH.buy = nil
end

-- ---------------------------------------------------------------- which windows are open

local FRAME = { gossip = "GossipFrame", quest = "QuestFrame", merchant = "MerchantFrame", trainer = "ClassTrainerFrame",
                stable = "PetStableFrame", mail = "MailFrame", auction = "AuctionHouseFrame", taxi = "FlightMapFrame",
                bank = "BankFrame", loot = "LootFrame", petition = "PetitionFrame", book = "ItemTextFrame" }
local ev = 0
local shownAt = { gossip = 0, quest = 0, merchant = 0, trainer = 0, stable = 0, mail = 0, auction = 0, taxi = 0, bank = 0, loot = 0, petition = 0, book = 0 }
local hiddenAt = { gossip = 0, quest = 0, merchant = 0, trainer = 0, stable = 0, mail = 0, auction = 0, taxi = 0, bank = 0, loot = 0, petition = 0, book = 0 }
-- 1.0.9: QuestTrail's setup assistant and its Shared Trail intro (N.qt below): windows like the game's, opened by hooks on their frames
FRAME.qtsetup, FRAME.qtintro = "QuestTrailSetup", "QuestTrailSharedIntro"
FRAME.trade, shownAt.trade, hiddenAt.trade = "TradeFrame", 0, 0           -- i137: the trade window
shownAt.qtsetup, shownAt.qtintro, hiddenAt.qtsetup, hiddenAt.qtintro = 0, 0, 0, 0
local frameSeen = {}        -- slot -> true once its Blizzard frame has been seen shown
local disagreed = false

local function frameShown(slot)
    local fr = _G[FRAME[slot]]
    if type(fr) ~= "table" or type(fr.IsShown) ~= "function" then return nil end
    local ok, v = pcall(fr.IsShown, fr)
    if ok and type(v) == "boolean" then return v end
end

-- i143: the game has no quest window's content now (read only): a detail / progress / complete with no quest id and no title, a greeting
-- that offers nothing and says nothing. Then the window is closed, whatever order the events came in (another add-on - Polestar - accepts
-- inside the game's QUEST_DETAIL, and its nested QUEST_FINISHED reaches us BEFORE our own QUEST_DETAIL).
LOOT.questGone = function()
    if questStage == "greeting" then
        local n = (TN(function() return GetNumAvailableQuests() end) or 0) + (TN(function() return GetNumActiveQuests() end) or 0)
        return n == 0 and (TS(function() return GetGreetingText() end) or "") == ""          -- ("" is true in Lua: compared, not negated)
    end
    return (TN(function() return GetQuestID() end) or 0) == 0 and (TS(function() return GetTitleText() end) or "") == ""
end

local function isOpen(slot)
    if slot == "loot" and LOOT.top() then return false end      -- r-loot-on-top: the game keeps its loot window
    if slot == "quest" and shownAt.quest > hiddenAt.quest and frameShown("quest") ~= true and LOOT.questGone() then
        ev = ev + 1; hiddenAt.quest = ev; questStage = nil          -- i143: nothing there: closed (the hold goes with it)
        if LOOT.ms == "quest" then LOOT.full, LOOT.ms, LOOT.retry, LOOT.hold, LOOT.rare = false, nil, nil, nil, nil end
    end
    local byEvent = shownAt[slot] > hiddenAt[slot]
    local vis = frameShown(slot)
    if vis and byEvent then frameSeen[slot] = true end
    if frameSeen[slot] and vis ~= nil then
        if vis ~= byEvent then disagreed = true end
        return vis
    end
    return byEvent
end
LOOT.isOpen = isOpen               -- for LOOT.on (declared above this)
-- i190: the game said LOOT_CLOSED after its last LOOT_OPENED (its LootFrame may still be shown for the fade-out): the window is closing
function LOOT.closed() return hiddenAt.loot > shownAt.loot and shownAt.loot > 0 end

local function anyOpenByEvent()
    for slot in pairs(FRAME) do
        if shownAt[slot] > hiddenAt[slot] then return true end
    end
    return false
end

-- ---------------------------------------------------------------- emit

local lastJson = nil
local queued = false
local recheckEv = -1

-- Give every action the document offers its column on the tap pad. A key keeps its column for as
-- long as it is offered; pad.retain() frees the rest (TapPad quarantines a freed column).
local NS = { "ipick", "iact", "ibuy", "isell" }
-- The REMEMBERED PROOF (user, 2026-09-28: "Remember the proof"). SavedVariables did not read back on
-- this client then, so the APP keeps it: "on game build GB, capture code CAPV, the frame heard the
-- controller". After every load the app taps the `trust` cell once, and the game's windows are
-- hidden from then on. i203: our own saved table keeps it too (N.proofKeep below), good from this session's hello on.
-- CAPV: bump whenever the way the controller is captured changes.
local CAPV = 1
local GB = TS(function() local v, b = GetBuildInfo(); return tostring(v) .. "." .. tostring(b) end)
local BOOT = TN(function() return time() end) or 0
local padNow                -- the pad's geometry, for a document with no window in it
local QTY_MAX = 40          -- one `iqty` column per count
local GUARD = 0.5           -- seconds: no vendor action this soon after the window opened or the last one

local ROLL_MAX = 4
local HEAL = {}                 -- the self-heal cell's column (assignSlots sits above `local N`)
local ROLLCELLS = {}            -- rollID -> { need, greed, pass, de, transmog } cells (Dialogs.lua: WC.rollCells)
-- i162 (loot-pop): one roll's cells ([slot] = assignSlots' own, which marks them present; none = the pad's own slotFor, for a roll the
-- dialogs read before this file's next document); nil when the game no longer offers the roll
function LOOT.rollCellsFor(id, slot)
    slot = slot or function(ns, key)
        local ok, col = pcall(WC.pad.slotFor, ns, key)
        if ok then return col end
    end
    local r = R(function() return GetLootRollItemInfo(id) end)
    if not (r and real(r[2])) then return nil end
    local c = { pass = slot("isell", "roll " .. id .. " pass") }
    if PB(r[6]) then c.need = slot("isell", "roll " .. id .. " need") end
    if PB(r[7]) then c.greed = slot("isell", "roll " .. id .. " greed") end
    if PB(r[8]) then c.de = slot("isell", "roll " .. id .. " de") end
    if PB(r[13]) then c.transmog = slot("isell", "roll " .. id .. " transmog") end
    ROLLCELLS[id] = c
    return c
end
-- i162: the rolls that carry cells: the first ROLL_MAX the player has not answered (Dialogs d34 lists the same ones)
function LOOT.openRolls()
    local out = {}
    local okIds, ids = CALL(function() return GetActiveLootRollIDs() end)
    if not (okIds and type(ids) == "table") then return out end
    local rolled = type(WC.dialogs) == "table" and type(WC.dialogs.rolled) == "function" and WC.dialogs.rolled or nil
    for _, id in ipairs(ids) do
        id = TN(function() return id end)
        if id and not (rolled and rolled(id)) then
            out[#out + 1] = id
            if #out >= ROLL_MAX then break end
        end
    end
    return out
end
-- THE GUILD CHARTER (the user, 2026-10-09: "Yes, next"): the game's PetitionFrame, on PETITION_SHOW. What its own window shows
-- (read from the client's petitionframe.lua): the charter's title, the guild master, the instructions, the signatures up to the
-- minimum ("Not yet signed" after them); Sign (not the originator), Request Signature + Rename (the originator). Its buttons are
-- the GAME'S, pressed by secure clicks (Dialogs d18: touch cells and A as a binding click), so its own confirm / rename boxes come
-- from its own code; Close = ClosePetition, as the other windows close.
-- A BOOK (the user, test41: "I just picked up a book and it opened it on the top screen"): the game's ItemTextFrame (books, letters,
-- plaques), on ITEM_TEXT_BEGIN / READY / CLOSED. What its own window shows (itemtextframe.lua): the item's name as the title, the
-- page's text (plain, or the game's simple HTML: its tags made plain lines here), the page number, Prev / Next while there is one,
-- the writer of a player's letter, its material (parchment, stone, ...). Paging and closing are the game's C calls the frame's
-- own buttons make (ItemTextPrevPage / ItemTextNextPage / CloseItemText); nothing of the frame is pressed or written.
function LOOT.bookText(t)
    if type(t) ~= "string" then return "" end
    t = t:gsub("\r", "")
    if t:sub(1, 6):upper() == "<HTML>" then
        t = t:gsub("<[Bb][Rr]%s*/?>", "\n"):gsub("</[Pp]>", "\n"):gsub("</[Hh]%d>", "\n"):gsub("<[^>]+>", "")
        t = t:gsub("&lt;", "<"):gsub("&gt;", ">"):gsub("&quot;", '"'):gsub("&nbsp;", " "):gsub("&amp;", "&")
    end
    t = t:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", ""):gsub("\n\n\n+", "\n\n")
    return (t:gsub("^%s+", ""):gsub("%s+$", ""))
end
function LOOT.collectBook()
    local b = { title = TS(function() return ItemTextGetItem() end) or "",
                text = LOOT.bookText(TS(function() return ItemTextGetText() end)),
                page = TN(function() return ItemTextGetPage() end) or 1,
                by = TS(function() return ItemTextGetCreator() end),
                material = TS(function() return ItemTextGetMaterial() end) }
    b.more = TB(function() return ItemTextHasNextPage() end) == true
    b.prev = b.page > 1
    return b
end

function LOOT.collectPetition()
    local p = { npc = { name = TS(function() return UnitName("npc") end) } }
    local r = R(function() return GetPetitionInfo() end)
    if r then
        p.kind, p.title, p.body, p.max, p.master, p.mine, p.min = PS(r[1]), PS(r[2]), PS(r[3]), PN(r[4]), PS(r[5]), PB(r[6]) or nil, PN(r[7])
    end
    local n = TN(function() return GetNumPetitionNames() end) or 0
    p.signed = n
    p.names = {}
    for i = 1, math.min(math.max(p.min or 0, n), 20) do
        p.names[#p.names + 1] = (i <= n) and (TS(function() return (GetPetitionNameInfo(i)) end) or "?") or ""
    end
    p.instructions = TS(function() return PetitionFrameInstructions:GetText() end)
    local function st(name)
        local b = _G[name]
        if type(b) ~= "table" or TB(function() return b:IsShown() end) ~= true then return nil end
        return TB(function() return b:IsEnabled() end) ~= false
    end
    p.btn = { sign = st("PetitionFrameSignButton"), offer = st("PetitionFrameRequestButton"), rename = st("PetitionFrameRenameButton") }
    if type(WC.dialogs) == "table" and type(WC.dialogs.petCells) == "function" then
        local ok, c = pcall(WC.dialogs.petCells)
        if ok and type(c) == "table" then p.cells = c end
    end
    return p
end

local function assignSlots(doc)
    local pad = WC.pad
    if not (pad and pad.slotFor and pad.retain and pad.describe) then return end
    local present = { ipick = {}, iact = {}, ibuy = {}, isell = {} }
    local function slot(ns, key)
        present[ns][key] = true
        local ok, col = pcall(pad.slotFor, ns, key)
        if ok then return col end
    end
    -- i209 (issue 763): a bag item's cell in the mail's and the trade's bag lists. A row has 40 columns and every item took one, the greyed
    -- ones too, so with full bags the last items had none. Now a greyed item asks for none, and an item the ibuy row has no column for
    -- (40 in use, or resting after a busy auction house) goes to ipick, then isell: `xr` / `xc` say the row and the column. They are
    -- fields of their own, never `slot`: an app that does not know them must not press that column on the ibuy row (another item). The
    -- key is the item's own bag, slot and id on every row, so a press can never name another item
    local function bagCell(b, off, key)
        if off then return end
        b.slot = slot("ibuy", key)
        if b.slot then return end
        present.ibuy[key] = nil
        for _, ns in ipairs({ "ipick", "isell" }) do
            local c = slot(ns, key)
            if c then b.xr, b.xc = ns, c; return end
            present[ns][key] = nil
        end
    end
    local bagsLater = {}         -- asked for last (below): the window's own buttons take their columns first
    local any = false
    local g, q, m = doc.gossip, doc.quest, doc.merchant
    -- asked for first and kept for the whole session: its column never goes to anything else
    local trustCol = slot("iact", "trust")
    slot("iact", "alive")       -- the app's sign of life for hidden dialogs (Dialogs.lua reads its column)
    -- the app's no-action self-heal for a stuck "npc" hold (Home, 2026-09-30: one rule for every room)
    HEAL.col = slot("iact", "release npc")
    -- i179 (the user 12-02: "The mailbox open all button stays gray" ... "I think it happens when I buy a ton off of the AH"): a window
    -- opened right after a busy one found every column of its row taken or resting (TapPad's 30 s quarantine): an AH visit holds ~15
    -- iact columns beside the ~23 always-on ones, and all of them rest once it closes, so the mailbox next to it got none for its tabs
    -- and Open All (asked last) and the app drew them grey. So the mailbox's chrome (both tabs, Open All) is asked HERE, for the whole
    -- session, on isell (no always-on user there; the vendor's sell list and the AH's Sell bags have 37 / 21 left), and the window's
    -- Close on iact (asked for whenever a window is open anyway): neither ever goes into the rest between two windows. Each refuses
    -- with no mailbox open (ACT.mailtab / ACT.mailopenall); the app taps them only from a mailbox document
    MAIL.cells = { tabInbox = slot("isell", "mailtab inbox"), tabSend = slot("isell", "mailtab send"), openall = slot("isell", "mailopenall") }
    -- i180 (the user's pick: "Yes, fix the letters"): the letters had their own ibuy cells, all resting right after a busy AH (its 40
    -- results) and none at all past the 40th letter; now two cells for every letter, kept the same way: "mailrow lo" = letters 1..40,
    -- "mailrow hi" = 41..80, the letter's number by the iqty cell just before (ACT.qty -> MAIL.rowPick; the i174 AH listings' way)
    MAIL.cells.rowLo, MAIL.cells.rowHi = slot("isell", "mailrow lo"), slot("isell", "mailrow hi")
    MAIL.cells.only = slot("isell", "mailonly pick")                 -- i212: one item's mail (the letter's number first, as above)
    -- issue 748: the vendor's three tabs, kept too (a vendor just closed leaves every ipick column resting: its look cells), but not at the
    -- auction house, whose categories and filters fill that row
    MERCH.tabs = not doc.auction and { buy = slot("ipick", "mertab buy"), sell = slot("ipick", "mertab sell"), back = slot("ipick", "mertab back") } or nil
    -- i211 (issue 772: "tapping (touch input) in the AH stops responding ... 'the game gave this no tap cell'"): the auction house right
    -- after a mailbox or a vendor (or with the aggro picks up before it) found the columns of its rows taken or resting, for 30 s: no
    -- result, no Search. Two cells of its own, kept the same way: "ahdo" = one of AH.CMDS, "ahpick" = a row of the list on screen, each
    -- by the number of the iqty cell just before. Used only where a command's own cell is not to be had
    AH.cells = { cmd = slot("isell", "ahdo"), row = slot("isell", "ahpick") }
    local closeCol = slot("iact", "close")
    -- LOOT ROLLS: one cell per roll the game allows, on isell (the vendor's sell list and a roll seldom meet)
    ROLLCELLS = {}
    for _, id in ipairs(LOOT.openRolls()) do LOOT.rollCellsFor(id, slot) end     -- i162: the rolls not answered yet
    -- capture v5: the bar's Select listener, switched on / off by the app (Home's bar selector)
    local selOn, selOff = slot("iact", "sel on"), slot("iact", "sel off")
    -- r-loot-on-top: Home > Settings' switch (HomeLootSwitch); `top` is the add-on's word, the row shows it
    local ltOn, ltOff = slot("iact", "loottop on"), slot("iact", "loottop off")
    -- the compass bar (Trail.lua, WC.compass): Settings > Top screen's "Compass bar" switch (CompassSwitch); `on` is the add-on's word
    local cpOn, cpOff = slot("iact", "compass on"), slot("iact", "compass off")
    local ccOn, ccOff = slot("iact", "compass camon"), slot("iact", "compass camoff")     -- cp7: follow the camera (experiment)
    -- tt1: Settings > Top screen's "Hide game tooltips" (Trail.lua's WC.tips); `hide` is the add-on's word
    local tpOn, tpOff = slot("iact", "tips on"), slot("iact", "tips off")
    -- ar1: Settings > Top screen's "Aggro rings" (Trail.lua's WC.rings); `show` is the add-on's word
    local arOn, arOff = slot("iact", "rings on"), slot("iact", "rings off")
    if GB and trustCol then
        doc.proof = { gb = GB, cv = CAPV, boot = BOOT, col = trustCol }
        if selOn and selOff then doc.proof.selc = { on = selOn, off = selOff } end
        if ltOn and ltOff then doc.proof.lootc = { on = ltOn, off = ltOff, top = LOOT.top() } end
        if arOn and arOff and type(WC.rings) == "table" then doc.proof.ringc = { on = arOn, off = arOff, show = WC.rings.wanted() and true or false } end
        if tpOn and tpOff and type(WC.tips) == "table" then
            doc.proof.tipc = { on = tpOn, off = tpOff, hide = WC.tips.on and true or false }
            -- i161 (Trail tt4): what each tooltip hold caught, so a device run says which path a tooltip came back on
            if type(WC.tips.stats) == "function" then
                local okS, st = pcall(WC.tips.stats)
                if okS and type(st) == "table" then doc.proof.tipc.st = st end
            end
        end
        if cpOn and cpOff and type(WC.compass) == "table" then
            doc.proof.compc = { on = cpOn, off = cpOff, show = WC.compass.wanted() and true or false, why = WC.compass.why, v = WC.compass.V }
            if ccOn and ccOff and WC.compass.camWanted then
                doc.proof.compc.camOn, doc.proof.compc.camOff = ccOn, ccOff
                doc.proof.compc.cam = WC.compass.camWanted() and true or false
            end
        end
    end
    if g then
        any = true
        for _, o in ipairs(g.options) do if o.id then o.slot = slot("ipick", "opt " .. o.id) end end
        for _, e in ipairs(g.available) do if e.id then e.slot = slot("ipick", "take " .. e.id) end end
        for _, e in ipairs(g.active) do if e.id then e.slot = slot("ipick", "turnin " .. e.id) end end
    end
    if q then
        any = true
        if q.stage == "greeting" then
            for _, e in ipairs(q.available) do e.slot = slot("ipick", "pick avail " .. e.i) end
            for _, e in ipairs(q.active) do e.slot = slot("ipick", "pick active " .. e.i) end
        elseif q.id then
            q.act = {}
            if q.stage == "detail" then
                q.act.accept = slot("iact", "accept " .. q.id)
                q.act.decline = slot("iact", "decline " .. q.id)
            elseif q.stage == "progress" then
                q.act.continue = slot("iact", "continue " .. q.id)
            elseif q.stage == "complete" then
                local choices = q.rewards and q.rewards.choices or {}
                if #choices == 0 then
                    q.act.reward = slot("iact", "reward " .. q.id)
                else
                    for _, c in ipairs(choices) do c.slot = slot("iact", "reward " .. q.id .. " " .. c.i) end
                end
            end
            -- every reward item can be LOOKED at (its tooltip), on any page that shows it
            if type(q.rewards) == "table" then
                for _, kind in ipairs({ "choices", "items" }) do
                    for _, c in ipairs(q.rewards[kind] or {}) do
                        if c.i then c.look = slot("ipick", "look qitem " .. (kind == "choices" and "choice" or "reward") .. " " .. c.i) end
                    end
                end
            end
        end
    end
    if m then
        any = true
        -- LOOK cells (a finger's selection asks for the tooltip; nothing happens in the game) live on the
        -- `ipick` row: the pad is full (38/38, 2026-09-30), and the vendor uses no other ipick cell. Handed
        -- out buy list first, then buyback, then the bags: an item past the row's 40 columns has none.
        m.act = { repair = slot("iact", "repair"), junk = slot("iact", "junk"), tabs = MERCH.tabs }
        -- the app reads this to know that the quantity row exists (column = count - 1)
        if pad.rows and pad.rows.iqty then m.qtyMax = QTY_MAX end
        for _, it in ipairs(m.items) do
            if it.id then
                it.slot = slot("ibuy", "buy " .. it.i .. " " .. it.id)
                it.look = slot("ipick", "look buy " .. it.i .. " " .. it.id)
            end
        end
        for _, it in ipairs(m.buyback) do
            if it.id then
                it.slot = slot("iact", "back " .. it.i .. " " .. it.id)
                it.look = slot("ipick", "look back " .. it.i .. " " .. it.id)
            end
        end
        for _, it in ipairs(m.sell) do
            it.slot = slot("isell", "sell " .. it.bag .. " " .. it.s .. " " .. it.id)
            it.look = slot("ipick", "look sell " .. it.bag .. " " .. it.s .. " " .. it.id)
        end
    end
    local au = doc.auction
    if au then
        any = true
        local function own(ns, key) return slot(ns, key) or AH.cmdNo(key) end          -- i211: its own cell, else its number (AH.NUM + n)
        au.act = { browse = own("iact", "ahtab browse"), owned = own("iact", "ahtab owned"), back = own("iact", "ahback"),
                   buy = own("iact", "ahbuy"), less = own("iact", "ahqty less"), more = own("iact", "ahqty more"),
                   sell = own("iact", "ahtab sell"), doCell = AH.cells.cmd, rowCell = AH.cells.row }
        -- i174: an item's listing pressed by a finger: this one cell, the row's number by the iqty cell first (ACT.ahlist)
        au.act.list = slot("iact", "ahlist")
        -- i171 THE AH'S CELL BUDGET (the user on 1502: the Sell confirm's Post "is staying grayed out", Reset "graying out for some
        -- reason"): iact has 40 columns and a freed one sits out 30 s (TapPad's quarantine). With the always-on cells (15), the AH's own,
        -- the search's and the sorts, a Sell form's 14 cells went over: Duration, Buyout only and Post (asked last) got none - the
        -- confirm's Post drew grey (no cell) - and a tab change freed cells into the quarantine, so Reset back on Buy had none either.
        -- Now (1) Reset is asked on EVERY tab, right after the tabs, so it is never freed while the AH is open; (2) the Sell form's 14
        -- cells live on isell (idle on the AH's other tabs), asked FIRST there and kept for the whole AH visit, so a tab change never
        -- frees them. A tap on a form cell with no item answers "choose an item to sell" (the ACT's own refusal)
        au.act.reset = own("iact", "ahreset")
        do
            local a2 = au.act
            for _, k in ipairs({ "less", "more", "max" }) do a2["sq_" .. k] = slot("isell", "ahsqty " .. k) end
            for _, k in ipairs({ "pg", "ps", "pc", "bg", "bs", "bc" }) do a2["se_" .. k] = slot("isell", "ahsedit " .. k) end
            for d = 1, 3 do a2["sd_" .. d] = slot("isell", "ahsdur " .. d) end
            a2.sbo, a2.spost = slot("isell", "ahsbo"), slot("isell", "ahspost")
        end
        -- i172: the favourite star (isell, the row a Browse leaves empty) and the Favorites list (ipick, with the categories); asked on
        -- EVERY tab while the window is open, so a tab change never frees them into the pad's 30 s rest. i172 merged on i171: asked
        -- right after the Sell form's 14 cells (isell's 15th fixed cell, before the Sell tab's bag items) and before the categories, the
        -- Filter list and the bag headers on ipick (its 1st), so neither can lose its cell to a long list on any tab
        au.act.fav, au.act.favs = slot("isell", "ahfav"), own("ipick", "ahcat fav")
        -- 1.0.9: the Sell tab's cells (touch = the controller's A on them), your auctions' Cancel
        if au.sell then
            local sl = au.sell
            for _, b in ipairs(sl.bags or {}) do
                local key = "ahsitem " .. b.bag .. " " .. b.s .. " " .. b.id
                b.slot = slot("isell", key)
                if not b.slot then                            -- i211: isell full (its fixed cells and a big bag): a second row, as i209's
                    present.isell[key] = nil
                    b.xc = slot("ipick", key)
                    if b.xc then b.xr = "ipick" else present.ipick[key] = nil end
                end
            end
            for _, g in ipairs(sl.groups or {}) do g.slot = slot("ipick", "ahsfold " .. g.bag) end       -- i167: a bag's header folds it
        end
        for _, o in ipairs(au.owned or {}) do if o.can then o.slot = slot("ibuy", "ahcancel " .. o.i) end end
        if au.tab ~= "owned" and au.tab ~= "sell" then
            for _, c in ipairs(au.cats) do c.slot = own("ipick", "ahcat " .. c.i) end
        end
        -- 1.0.8: the search bar, the Filter list and the column headers (touch = the controller's A on them)
        local a = au.act
        a.search, a.edit_text = own("iact", "ahsearch"), own("iact", "ahedit text")
        -- i167: Reset over the categories (i171: its cell asked above, on every tab)
        a.filters_on, a.filters_off = own("iact", "ahfilters on"), own("iact", "ahfilters off")
        if au.search and au.search.open then
            a.edit_min, a.edit_max, a.fclear = own("iact", "ahedit min"), own("iact", "ahedit max"), own("iact", "ahfclear")
            for _, g in ipairs(au.search.groups or {}) do
                for _, f in ipairs(g.filters) do f.slot = slot("ipick", "ahfilter " .. f.f) end
            end
        end
        a.sort = {}
        local ctx = (au.tab == "owned") and "owned" or (au.item and not au.item.commodity) and "item" or (not au.item) and "browse" or nil
        if ctx then
            for name in pairs(AH.SORTABLE[ctx]) do
                if name ~= "Level" or au.levelWord then a.sort[name] = own("iact", "ahsort " .. ctx .. " " .. name) end
            end
            a.sortCtx = ctx
        end
        -- i174: the listings take no ibuy cells (the "ahlist" cell above); the results keep theirs while an item is open (Back)
        if au.results then
            for _, r in ipairs(au.results) do r.slot = slot("ibuy", "ahres " .. r.i) end
        end
    end
    local lt = doc.loot
    if lt then
        any = true
        for _, it in ipairs(lt.items) do it.slot = slot("ibuy", "loot " .. it.i); it.look = slot("ipick", "look loot " .. it.i) end
        lt.act = { all = slot("iact", "lootall"), back = slot("iact", "lootback"), no = slot("iact", "lootno") }
        if lt.space then
            lt.space.cells = {}
            if not LOOT.FILL.on then lt.space.fillCell = slot("isell", "lootfill") end     -- i189: a test build taps it
            for _, e in ipairs(lt.space.bags) do
                lt.space.cells[tostring(e.bag)] = { del = slot("isell", "lootdelc " .. e.bag), rare = slot("isell", "lootdelr " .. e.bag),
                                                    look = slot("ipick", "lookbag " .. e.bag) }
            end
        end
    end
    local qs = doc.quest and doc.quest.space
    if qs then
        any = true
        qs.cells = {}
        if not LOOT.FILL.on then qs.fillCell = slot("isell", "lootfill") end
        for _, e in ipairs(qs.bags) do
            qs.cells[tostring(e.bag)] = { del = slot("isell", "lootdelc " .. e.bag), rare = slot("isell", "lootdelr " .. e.bag),
                                          look = slot("ipick", "lookbag " .. e.bag) }
        end
        qs.act = { back = slot("iact", "lootback"), no = slot("iact", "lootno") }
    end
    -- i182: the craft's Make Space: the same cells as the quest's, and the Disenchant button's (only when it shows)
    local cs = doc.craft and doc.craft.space
    if cs then
        any = true
        cs.cells = {}
        if not LOOT.FILL.on then cs.fillCell = slot("isell", "lootfill") end
        for _, e in ipairs(cs.bags) do
            cs.cells[tostring(e.bag)] = { del = slot("isell", "lootdelc " .. e.bag), rare = slot("isell", "lootdelr " .. e.bag),
                                          look = slot("ipick", "lookbag " .. e.bag) }
        end
        cs.act = { back = slot("iact", "lootback"), no = slot("iact", "lootno"), de = doc.craft.de and slot("iact", "lootde") or nil }
    end
    local qf = doc.qfull
    if qf then
        -- i176: a row's abandon (ipick: the app taps it only at the end of a finger's 1 s hold) and the screen's Back (iact)
        any = true
        for _, e in ipairs(qf.list) do e.slot = slot("ipick", "qfdel " .. e.id) end
        qf.act = { back = slot("iact", "qfback") }
    end
    local bk = doc.bank
    if bk then
        any = true
        -- a finger: the slot travels as the count (`qty`, the vendor's cell) right before ONE container cell
        bk.act = { buy = slot("iact", "bkbuy"), box = slot("iact", "bkbox"), cancel = slot("iact", "bkcancel"),
                   char = slot("iact", "bktab char"), acct = bk.account and slot("iact", "bktab acct") or nil }
        bk.cells = {}
        local function cont(bag)
            bk.cells[tostring(bag)] = { go = slot("ibuy", "bkdo " .. bag), pick = slot("isell", "bkpick " .. bag),
                                        put = slot("isell", "bkput " .. bag), look = slot("ipick", "bklook " .. bag) }
        end
        if bk.bag then cont(bk.bag) end
        for _, e in ipairs(bk.bags) do cont(e.bag) end
        bk.pageCells = {}
        for pg = 1, bk.pages do bk.pageCells[pg] = slot("iact", "bkpage " .. pg) end
    end
    local tx = doc.taxi
    if tx then
        any = true
        for _, n in ipairs(tx.nodes) do if n.state == "reachable" then n.slot = slot("ibuy", "taxi " .. n.i) end end
    end
    local ml = doc.mail
    if ml then
        any = true
        -- the tabs' cells are tabInbox / tabSend (a.send below is the Send button: one key each, never shared)
        ml.act = { tabInbox = MAIL.cells.tabInbox, tabSend = MAIL.cells.tabSend,                        -- i179: reserved above (isell)
                   rowLo = MAIL.cells.rowLo, rowHi = MAIL.cells.rowHi }                                -- i180: the letters' two cells
        if not ml.send then ml.act.openall = MAIL.cells.openall end                                     -- i167: Open All (i179: isell)
        -- i212: letters 41-50 by a second cell, only while there are any (the inbox has no other use of this row)
        if not ml.send then
            ml.act.only = MAIL.cells.only
            local last = ml.mails[#ml.mails]
            if last and last.i > QTY_MAX then ml.act.onlyHi = slot("ipick", "mailonly hi") end
        end
        local sd = ml.send
        if sd then
            -- the Send Mail tab: every field and button is one cell (touch = the controller's A on it)
            local a = ml.act
            for _, f in ipairs({ "to", "subject", "body", "gold", "silver", "copper" }) do a["edit_" .. f] = slot("iact", "mailedit " .. f) end
            a.money, a.cod = slot("iact", "mailcod off"), slot("iact", "mailcod on")
            a.pick, a.unpick = slot("iact", "mailpick on"), slot("iact", "mailpick off")
            a.send, a.clear = slot("iact", "mailsend"), slot("iact", "mailclear")
            if sd.status == "confirm" then a.resume = slot("iact", "mailresume") end
            for _, it in ipairs(sd.items) do it.slot = slot("isell", "maildetach " .. it.k) end
            for _, b in ipairs(sd.bags or {}) do bagsLater[#bagsLater + 1] = { b, b.bound or b.locked, "mailattach " .. b.bag .. " " .. b.s .. " " .. b.id } end
        end
        -- i180: no cell per letter (ml.act.rowLo / rowHi above press any of them)
        if ml.open then
            local o = ml.open
            o.act = { all = slot("isell", "mailall " .. o.i), money = slot("isell", "mailmoney " .. o.i), back = slot("iact", "mailback") }
            for _, it in ipairs(o.items) do it.slot = slot("isell", "mailtake " .. o.i .. " " .. it.a) end
        end
    end
    if doc.petition then any = true end
    local td = doc.trade
    if td then
        -- i137: every slot, bag item and the stepper's parts are one cell (touch = the controller's A on them); Trade / Cancel are the
        -- dialogs' secure cells (td.cells)
        any = true
        for _, it in ipairs(td.mine) do it.slot = slot("isell", it.name and ("tradeout " .. it.i) or ("tradepick " .. it.i)) end
        for _, b in ipairs(td.bags) do bagsLater[#bagsLater + 1] = { b, b.locked, "tradein " .. b.bag .. " " .. b.s .. " " .. b.id } end
        td.act = { edit = slot("iact", "trademoney edit"), set = slot("iact", "trademoney set"), off = slot("iact", "trademoney off") }
        for _, cn in ipairs({ "g", "s", "c" }) do         -- (N is declared below this function: nothing of N.trd here)
            td.act[cn .. "+"] = slot("iact", "tradeadj " .. cn .. " 1"); td.act[cn .. "-"] = slot("iact", "tradeadj " .. cn .. " -1")
            td.act[cn .. "++"] = slot("iact", "tradeadj " .. cn .. " 10"); td.act[cn .. "--"] = slot("iact", "tradeadj " .. cn .. " -10")
        end
        for k = 1, td.slots or 7 do
            if td.theirs[k] and td.theirs[k].name then td.theirs[k].slot = slot("ipick", "look tslot t " .. k) end
        end
        if td.enchant then
            for _, e in ipairs(td.enchant) do
                e.slot = slot("ibuy", (e.src == "inv") and ("tradeench inv " .. e.slot .. " " .. e.id) or ("tradeench bag " .. e.bag .. " " .. e.s .. " " .. e.id))
            end
            td.act.encoff = slot("iact", "tradeench off")
        end
    end
    if doc.book then
        any = true
        doc.book.act = { prev = slot("iact", "bookprev"), ["next"] = slot("iact", "booknext") }
    end
    -- 1.0.8: the keyboard's field (Send Mail, the auction-house search): its close cell
    if doc.kbd then doc.kbd.off = slot("iact", "kbd off") end
    local st = doc.stable
    if st then
        any = true
        for _, pt in ipairs(st.pets) do pt.slot = slot("ibuy", "pet " .. pt.i) end
        st.act = { box = slot("iact", "stablebox"), buy = slot("iact", "stableslot") }
    end
    local tr = doc.trainer
    if tr then
        any = true
        tr.act = { spell = (not trProfession()) and slot("iact", "trspell") or nil, menu = slot("iact", "trmenu"), available = slot("iact", "trf available"), unavailable = slot("iact", "trf unavailable"),
                   used = slot("iact", "trf used"), categorize = slot("iact", "trf categorize") }
        for _, sv in ipairs(tr.services) do
            if sv.cat == "header" then sv.slot = slot("ipick", "trhead " .. sv.i) end
            if sv.cat ~= "header" then
                sv.slot = slot("ibuy", TRN.cmd(sv))           -- i170: keyed by the identity too: a stale tap never lands on another service
                sv.look = slot("ipick", "look " .. TRN.cmd(sv))
            end
        end
    end
    -- 1.0.9 QuestTrail's setup: every control a cell (a slider's - and + their own), its strip's buttons on iact
    local qt = doc.qtsetup
    if qt then
        any = true
        qt.act = { back = slot("iact", "qtgo back"), next = slot("iact", "qtgo next"), finish = slot("iact", "qtfinish"),
                   reset = slot("iact", "qtreset"), top = slot("iact", "qttop"), close = slot("iact", "qtclose") }
        for _, it in ipairs(qt.items or {}) do
            if it.k == "slider" or it.k == "num" then
                it.minus, it.plus = slot("ibuy", "qt " .. it.id .. " -"), slot("ibuy", "qt " .. it.id .. " +")
            elseif it.k ~= "text" and it.k ~= "color" and (it.k ~= "head" or it.on ~= nil) then
                it.slot = slot("ipick", "qt " .. it.id)
            end
        end
        if qt.menu then for _, it in ipairs(qt.menu.items or {}) do it.slot = slot("isell", "qt " .. it.id) end end
        for _, c in ipairs(qt.cats or {}) do c.slot = slot("isell", "qtcat " .. c.i) end
    end
    if any then doc.act = { close = closeCol } end                    -- i179: asked at the top, for the whole session
    -- the live aggro layer's pull picks (Trail.lua WC.live, contract taps v2): 12 iact keys, only while the layer is on and no NPC
    -- window is open (the tap pad has no row to spare)
    if not any and type(WC.live) == "table" and type(WC.live.tapsWanted) == "function" and WC.live.tapsWanted() then
        local c = { p1 = slot("iact", "ag p1"), p2 = slot("iact", "ag p2"), clr = slot("iact", "ag clr"), qm = slot("iact", "ag qm") }
        for d = 0, 7 do c["d" .. d] = slot("iact", "ag " .. d) end
        doc.aggro = { v = 2, cells = c }
    end
    -- 1.0.9 Add-ons > "QuestTrail settings": its cell while QuestTrail is loaded (the app taps it; QuestTrail's own pages open here)
    -- test61: ALL of our QuestTrail handling only while the app says its mode is on (WC.qtMode, ACT.qtmode); the two cells always
    if type(SlashCmdList) == "table" and type(SlashCmdList.QUESTTRAIL) == "function" then
        local qon = type(WC) == "table" and WC.qtMode == true      -- (N.qt.on(); N is declared further down)
        doc.questtrail = { on = qon, cells = { on = slot("iact", "qtmode on"), off = slot("iact", "qtmode off") },
                           open = qon and slot("iact", "qtopen") or nil }
    end
    -- 1.0.9 Spoken's two stop options (Settings > Add-ons): a cell for each value; the app taps the one its setting says
    -- i207 READ ALOUD: the page's cell is Quests' pfocus column (no column of ours: an NPC's pages come and go, each would rest 30 s)
    if q and q.spk and q.act then q.act.spkpage = WC.pmenu.SPK.page end
    if doc.spoken then
        doc.spoken.cells = { closeOn = slot("iact", "spkopt close on"), closeOff = slot("iact", "spkopt close off"),
                             acceptOn = slot("iact", "spkopt accept on"), acceptOff = slot("iact", "spkopt accept off") }
        -- i207: Read quests, on isell: an AH visit already holds 39 of iact's 40 columns
        if doc.spoken.read ~= nil then
            doc.spoken.readCells = { on = slot("isell", "spkread on"), off = slot("isell", "spkread off") }
        end
    end
    -- i167: the stream's one sign of life per drawn set (Dialogs d35 reads its column); asked for last, so no column above moves
    slot("iact", "stay")
    -- i196: the rolls hold's two cells (Dialogs d39 reads their columns); asked for after stay, so no column above moves
    slot("iact", "rollpad on")
    slot("iact", "rollpad off")
    local ok, d = pcall(pad.describe)
    padNow = ok and d or nil
    if any or doc.spoken or doc.questtrail then doc.pad = padNow end
    for _, e in ipairs(bagsLater) do bagCell(e[1], e[2], e[3]) end                   -- i209
    for _, ns in ipairs(NS) do pcall(pad.retain, ns, present[ns]) end
end

-- ---------------------------------------------------------------- controller: what can be highlighted

-- N holds the whole controller state. `zones` is rebuilt from every document: an ordered list of
-- grids, each { name, cols, items = { { id =, ok = } ... } }. An id is the command a tap would
-- send, or a name for the things that are not commands ("tab buy", "go", "complete").
local N = { mode = false, holding = false, n = 0, sig = nil, zones = {},
            cur = nil, tab = "buy", sel = nil, qty = 1, most = 1, pick = nil, scroll = 0,
            offer = nil, last = nil, lost = 0, lostKey = nil, lostTo = nil, lostBy = {},
            via = nil, frameSeen = false, hid = 0,
            trusted = false,        -- the app handed the remembered proof back (ACT.trust)
            heard = {}, heardN = 0, -- buttons that are not ours, as the frame heard them (read-only)
            rel = nil,              -- the last time the controller was handed back: { n, by, who }
            relN = 0, backAt = nil, -- how often since the load; when B last asked for a close
            distrust = nil }        -- the watchdog's reason; set once, it stands until the next load
N.mer = MERCH               -- i194: the vendor's extended costs (read by the off-device tests through N)

-- i203 THE FIRST ROOM AFTER A LOGIN. Every room opens the game's own window behind it, and the capture makes that window invisible only
-- once the proof is there. After a load it was not: the app's `trust` tap answers a document of ours and came 15 - 30 s after the login
-- (100 at worst; October's logs of the user's Thor). A room opened before it put the game's window on the top screen, and the trust then
-- hid nothing that was open already: only the next room. Now
--   (1) the proof is an entry of our own saved table too: WowCompanionDB.capProof = "<game build>|<CAPV>", written when a press has come
--       through the frame and when the app vouches for it. It counts from this session's HELLO on (Safety dr1: the app is here, about a
--       second after the loading screen) - never in a plain PC session, where nobody shows the room and a hidden window would be lost.
--       After the watchdog's distrust it is "-", never nil: the app's fold keeps what only the game's file has (SvKeep.fold), so a
--       removed entry would come back at the next start;
--   (2) the trust, whichever way it comes, hides the holding room's windows at once (ACT.trust, N.helloProof);
--   (3) a window the game makes only at its first open (the capture found no frame of that name at the take) is hidden as the game loads
--       it, before its first draw (ADDON_LOADED, at guestHide). Alpha and our own shields only, as ever; nothing is shown, closed or bound;
--   (4) the watchdog judges a press as it goes down, never a release (padPress): a button held while a fight ended dropped the proof,
--       here and in the app, for this session and the next login.
-- THE REST OF IT (the review of i203, the same day: nine rooms, every way in and out, under the stubbed game):
--   (5) OUR TAPS OPEN A GAME WINDOW ONLY WHEN IT CAN BE HIDDEN: the rooms arm their secure open cells by WC.roomWindowOk - not before the
--       hello, not without the proof (a new game build, the watchdog's word), not in a fight (the take there is only pending: the window
--       stood on the top screen until the app's ENTER tap, and again after the fight, as the fight's leave cannot close a window opened
--       in it). The room works without the game's window, as it did in fights before. WC.roomArms = what re-arms them when that changes;
--   (6) A ROOM'S WINDOW STAYS DARK AFTER ITS ROOM (N.left): the room lost the controller with its window still open - another room took
--       it, a loot or NPC window opened over it, its close tap was lost - and every one of these lit the window up. It stays dark while
--       ours hold, and N.LEFT_S after nobody does, so the app can close it: doc.left names it with a secure cell of ITS OWN (itrain, from
--       N.SWEEP_COL on), aimed at its own close button (only ever at such a window; nothing else arms them). Closed = its alpha back. Not
--       closed in that time (the app gone) = visible again: a window that may get the controller's presses must be seen;
--   (7) the shield over a window that shows after the room took (Quests, Group Finder), and the room suspended under the pause wheel.
-- AND THE LAST OF IT (two more readers, the same day):
--   (8) ONE CELL PER LEFT WINDOW, and a cell that carried one rests N.SWEEP_QUIET s before it carries another: with one cell for all, a
--       second try that came late (a stream) closed the next window in line - the bags the player had just opened. Five separate bags are
--       closed together now. N.LEFT_S 4 -> 20: a stream's answer takes longer than 4 s, and the window was given back for good;
--   (9) no room cell opens a window while an NPC or loot window holds (WC.roomWindowOk): nothing could hide it then;
--  (10) a window the player opens with the game's OWN key at an NPC window is seen, as ever (N.queue hid every waiting room's window: no
--       map at a vendor, no spellbook beside the trainer): only what our own tap opened is dark (N.ownTap, preHide's [own]) - and that one
--       is named to the app when its room never took it;
--  (11) a room suspended under the pause wheel when a fight's LEAVE comes goes with it (its window stood on the top screen from then on,
--       and the room believed it still held); a room touched just before Start: its window opens dark under the wheel;
--  (12) whether a room takes the controller again after a loot or NPC window is the APP's word (RoomBack.kt): only it knows the room on
--       screen. The Spellbook did it by itself and came back over Home, over Bags, and threw the Controller room out.
N.PROOF = GB and (GB .. "|" .. CAPV) or nil
function N.proofKeep(ok)
    if not N.PROOF then return end
    if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end      -- the table is everyone's: only the one key is ours
    local v = ok and N.PROOF or "-"
    if WowCompanionDB.capProof ~= v then WowCompanionDB.capProof = v end
end
function N.proofKept()
    return N.PROOF ~= nil and type(WowCompanionDB) == "table" and WowCompanionDB.capProof == N.PROOF
end
-- may a game window behind a room be made invisible now? The proof, and the app here (dr1's hello): in a plain PC session a press heard in
-- the Character window hid it - and every later one - with nobody showing the room
function N.canHide() return (WC.driven ~= false and (N.frameSeen or N.trusted)) and true or false end
N.left, N.LEFT_S, N.SWEEP_COL, N.SWEEP_N, N.SWEEP_QUIET = {}, 20, 4, 6, 5
N.swCells, N.swFor, N.swGone = {}, {}, {}       -- the closing cells by column; the window each one closes now; when it last lost one
-- was a cell of ours touched just now (TapPad's stamp: the press, before the release that runs a secure action)? Else it is the game's key
function N.ownTap()
    local p = type(WC.pad) == "table" and WC.pad.pressT or nil
    if type(p) ~= "number" then return false end
    local t = TN(type(GetTimePreciseSec) == "function" and GetTimePreciseSec or GetTime)
    return t ~= nil and t - p >= 0 and t - p < 0.6
end

local function navZone(name, cols) return { name = name, cols = cols, items = {} } end
N.MS_COLS = 6               -- Make Space's tiles per row: the app draws exactly this many (InteractView.MS_COLS)
local function navAdd(z, id, ok) z.items[#z.items + 1] = { id = id, ok = ok ~= false } end

-- where an id sits: zone index, item index
local function navFind(id)
    if not id then return nil end
    for zi, z in ipairs(N.zones) do
        for ii, it in ipairs(z.items) do
            if it.id == id then return zi, ii end
        end
    end
end

local function navZoneNamed(name)
    for zi, z in ipairs(N.zones) do if z.name == name then return z, zi end end
end

local function navFirst(z)
    if not z then return nil end
    for _, it in ipairs(z.items) do if it.ok then return it.id end end
end

-- i186 (fix/ah-cursor-after-buy, the user 2026-12-08: "After buying something on the AH the cursor is defaulting to the favorites bar on
-- the left. That shits mega annoying. If it needs to refresh please just hold the cursor until an item repopulated."). WHY it fell: a buy
-- asks the game for the listings again, and the game's list is empty until they come; the keep-place below found the cursor's zone
-- (ahright) empty and took the window's `first` - the category browsed (N.ahSel), which is "ahcat fav" on the Favorites list. Its place
-- was then on the categories (N.curAt), so the listings coming back never took it home. Now AH.hold: the cursor's place in the results /
-- listings (its index there, what the row was, the window's signature). While that list is empty the cursor is HELD (its id kept, no
-- highlight, nothing else chosen); rows back: the same listing / item if it is still there, else the row now at its place (the next one),
-- the last when the list got shorter. Set by every buy (the confirm, and again at its answer), by a list emptied under the cursor, by
-- an item opened (its listings on their way) and by B back to the results. Gone when the player moves or presses, or AH.HOLD_S after the
-- list came back. Never moves the cursor anywhere the player did not.
AH.HOLD_S = 10
function AH.now() return TN(function() return GetTime() end) or 0 end      -- (no new local: the main chunk is at its 200)
function AH.holdHere()
    local at = N.curAt
    if not (at and at.zone == "ahright" and at.idx and N.cur and N.sig == at.sig) then return end
    AH.hold = { sig = at.sig, idx = at.idx, id = N.cur, key = AH.navIdent and AH.navIdent[N.cur], t = AH.now() }
end
function AH.holdKeep()
    if AH.hold then AH.hold.t = AH.now() else AH.holdHere() end
end
function AH.holdApply(sig, fresh)
    local zr = navZoneNamed("ahright")
    local h = AH.hold
    if h and h.sig ~= sig then AH.hold, h = nil, nil end
    -- the cursor put somewhere else since (a finger's pick, a press): the player's, not held any more (a new window's first stop is not theirs)
    if h and not fresh and N.cur ~= h.id and N.cur ~= h.last then AH.hold, h = nil, nil end
    if not zr or not (sig:find("^ah|item|") or sig:find("^ah|b|")) then return false end
    local t = AH.now()
    if not h then
        -- the list emptied under a cursor that was in it (any refresh): held the same way
        local at = N.curAt
        if #zr.items > 0 or navFind(N.cur) or not (at and at.sig == sig and at.zone == "ahright" and N.cur) then return false end
        h = { sig = sig, idx = at.idx, id = N.cur, key = AH.navIdent and AH.navIdent[N.cur], t = t }
        AH.hold = h
    end
    if #zr.items == 0 then h.t = t; N.cur = h.id; return true end
    if t - h.t > AH.HOLD_S then AH.hold = nil; return false end
    local k
    if h.key then for j, it in ipairs(zr.items) do if it.ok and AH.navIdent[it.id] == h.key then k = j; break end end end
    if not k then
        local j = math.min(h.idx, #zr.items)
        k = j
        while k <= #zr.items and not zr.items[k].ok do k = k + 1 end
        if k > #zr.items then k = j; while k > 1 and not zr.items[k].ok do k = k - 1 end end
    end
    N.cur = zr.items[k].id
    h.last = N.cur
    return false
end
-- a move from a held cursor (the list still empty): from its place in the list, as a move from its rows would go
function AH.moveHeld(dir)
    local zr = navZoneNamed("ahright")
    if not zr or #zr.items > 0 then return false end
    if dir == "left" then N.cur = N.ahSel or navFirst(navZoneNamed("ahcats")) or N.cur
    elseif dir == "up" then N.cur = (navFind("ahsearch") and "ahsearch") or navFirst(navZoneNamed("ahbar")) or ("ahtab " .. AH.tab) end
    return true
end

-- how many purchases the quantity may reach: the limits of the game's own split-stack box
local function navMost(m, id)
    for _, it in ipairs(m.items) do
        if it.id and ("buy " .. it.i .. " " .. it.id) == id then
            if it.ext then return 1 end
            local stack = (it.stack and it.stack > 0) and it.stack or 1
            local most = math.max(1, math.floor((it.max or stack) / stack))
            if it.price and it.price > 0 and m.money then
                most = math.min(most, math.max(1, math.floor(m.money / it.price)))
            end
            if it.avail and it.avail > 0 then most = math.min(most, it.avail) end
            return math.min(most, QTY_MAX)
        end
    end
    return 1
end

-- Make Space's tiles, with where each one is drawn ({ c, r }: its column and its row, a bag starting a new row)
function N.msZone(sp)
    local z = navZone("msgrid", N.MS_COLS)
    N.msPos = {}
    local row = 0
    for _, e in ipairs(sp.bags or {}) do
        local ids = {}
        for _, it in ipairs(e.items) do ids[it.slot] = it.id end
        for sl = 1, e.slots do
            local id = "bag " .. e.bag .. " " .. sl .. " " .. (ids[sl] or 0)
            navAdd(z, id)
            N.msPos[id] = { c = (sl - 1) % N.MS_COLS, r = row + math.floor((sl - 1) / N.MS_COLS) }
        end
        row = row + math.ceil(e.slots / N.MS_COLS)
    end
    return z
end


-- ---------------------------------------------------------------- the TRADE window (i137)
-- THE GAME'S TRADE WINDOW, MIRRORED (the user, 2026-11-07: "We really need to make a good trade window"; picked layout A - the game's
-- window with the bags beside it -, a gold / silver / copper stepper, and Trade from the player menus). The game's TradeFrame: your
-- six slots and the partner's six, the seventh "Will not be traded" slot each (an enchant goes there), the money on each side, the
-- green of a side that has accepted, Trade and Cancel. Everything is the game's own call, inside the press: an item goes in with
-- C_Container.PickupContainerItem + ClickTradeButton (the game's right-click), comes back with ClickTradeButton + ClearCursor (the
-- game's click on its slot), the money with C_TradeInfo.SetTradeMoney. TRADE and CANCEL are SECURE CLICKS of the game's own two
-- buttons (Dialogs d23: WowCompanionTradeAccept / -Cancel, and their touch cells): the game's code accepts or closes, never ours (a
-- close called from a press tainted the controller code once - the lesson of 2026-09-28 in the guest contract below). B is a
-- binding click of that Cancel too. Hidden by alpha on the top screen like every window (HIDE.trade).
N.trd = { acc = 0, tacc = 0, edit = nil, dest = nil }
N.trd.SLOTS = 7          -- the game's MAX_TRADE_ITEMS: six traded, the seventh "Will not be traded"
N.trd.BAG_COLS = 5       -- the bag grid beside the window: the app draws exactly this many (InteractView.TRADE_BAG_COLS)
N.trd.COINS = { "g", "s", "c" }
function N.trd.item(side, k)
    local r = R(function() if side == "p" then return GetTradePlayerItemInfo(k) end return GetTradeTargetItemInfo(k) end)
    local it = { i = k }
    local name = r and PS(r[1])
    if name then
        it.name, it.icon, it.count, it.q = name, PN(r[2]), PN(r[3]), PN(r[4])
        local link = TS(function() if side == "p" then return GetTradePlayerItemLink(k) end return GetTradeTargetItemLink(k) end)
        if link then it.id = TN(function() return (C_Item.GetItemInfoInstant(link)) end) end
    end
    return it
end
-- the first of your six traded slots that is empty (the seventh is only ever chosen: "tradepick 7")
function N.trd.free()
    for k = 1, N.trd.SLOTS - 1 do
        local r = R(function() return GetTradePlayerItemInfo(k) end)
        if not (r and PS(r[1])) then return k end
    end
end
function N.trd.split(v)
    v = math.max(0, math.floor(tonumber(v) or 0))
    return math.floor(v / 10000), math.floor(v / 100) % 100, v % 100
end
function N.trd.copper(e) return (e.g or 0) * 10000 + (e.s or 0) * 100 + (e.c or 0) end
function N.trd.editStart()
    local g, s, c = N.trd.split(TN(function() return GetPlayerTradeMoney() end) or 0)
    N.trd.edit = { g = g, s = s, c = c, sel = 1 }
end
-- one step of the stepper: silver and copper 0..99, gold from 0, the whole never past the purse (it stops at the purse)
function N.trd.adj(coin, d)
    if not N.trd.edit then N.trd.editStart() end
    local e = N.trd.edit
    e[coin] = math.max(0, (e[coin] or 0) + d)
    if coin ~= "g" then e[coin] = math.min(99, e[coin]) end
    local purse = TN(function() return GetMoney() end) or 0
    if N.trd.copper(e) > purse then e.g, e.s, e.c = N.trd.split(purse) end
end
-- i194: THE LOOT-TRADE WINDOW of a bound item (the game lets a soulbound dungeon drop be traded, for a few hours, to the players who could
-- loot it too). Only the game's own words say so: its tooltip line BIND_TRADE_TIME_REMAINING ("You may trade this item with players that
-- were also eligible to loot this item for the next %s."), matched by the global's text round its %s, so every client language works.
-- Read with C_TooltipInfo.GetBagItem (the tooltip the game shows the player; nothing hidden), only for BOUND items, and kept per bag /
-- slot / item id until the bags change (BAG_UPDATE_DELAYED: N.trd.ltClear) or LT_TTL s pass (the time left moves; the window ends).
-- Returns the time-left words the line carries ("1 hr 52 min"), "" when the line has none readable, nil = not tradeable / no line.
N.trd.LT_TTL = 60
N.trd.LT_LINES = 40
N.trd.lt = {}
function N.trd.ltClear() N.trd.lt = {} end
-- the global's text round its %s (or %1$s): head, tail; nil when the client has no such global
function N.trd.ltParts()
    local f = TS(function() return BIND_TRADE_TIME_REMAINING end)
    if not f then return nil end
    local a, b = f:find("%%%d?%$?s")
    if not a then return f, "" end
    return f:sub(1, a - 1), f:sub(b + 1)
end
-- the time left in one tooltip line [text], or nil when it is not the game's loot-trade line
function N.trd.ltMatch(text, head, tail)
    if type(text) ~= "string" or not head then return nil end
    text = text:match("^%s*(.-)%s*$")
    local hl, tl = #head, #tail
    if hl + tl < 8 or #text < hl + tl then return nil end               -- too short to tell (a client without the words)
    if text:sub(1, hl) ~= head then return nil end
    if tl > 0 and text:sub(-tl) ~= tail then return nil end
    return (text:sub(hl + 1, #text - tl):match("^%s*(.-)%s*$")) or ""
end
function N.trd.lootTrade(bag, sl, id)
    if type(bag) ~= "number" or type(sl) ~= "number" then return nil end
    local key = bag .. ":" .. sl
    local now = TN(function() return GetTime() end) or 0
    local c = N.trd.lt[key]
    if c and c.id == id and now - c.at < N.trd.LT_TTL then return c.left end
    local left
    local head, tail = N.trd.ltParts()
    if head and C_TooltipInfo and C_TooltipInfo.GetBagItem then
        local ok, data = CALL(function() return C_TooltipInfo.GetBagItem(bag, sl) end)
        local lines = ok and type(data) == "table" and data.lines
        if type(lines) == "table" then
            for i = 1, math.min(#lines, N.trd.LT_LINES) do
                local ln = lines[i]
                local t = type(ln) == "table" and TS(function() return ln.leftText end) or nil
                left = N.trd.ltMatch(t, head, tail)
                if left then break end
            end
        end
    end
    N.trd.lt[key] = { id = id, at = now, left = left }
    return left
end
function N.trd.collect()
    local t0 = N.trd.pick7 and TN(function() return debugprofilestop() end) or nil      -- i200 (issue 713): the slot-7 list's cost
    local t ={ who = TS(function() return (UnitName("NPC")) end), mine = {}, theirs = {}, slots = N.trd.SLOTS, cols = N.trd.BAG_COLS }
    t.lvl = TN(function() return UnitLevel("NPC") end)
    t.cls = TS(function() return select(2, UnitClass("NPC")) end)
    for k = 1, N.trd.SLOTS do t.mine[k] = N.trd.item("p", k); t.theirs[k] = N.trd.item("t", k) end
    t.money = TN(function() return GetPlayerTradeMoney() end) or 0
    t.tmoney = TN(function() return GetTargetTradeMoney() end) or 0
    t.purse = TN(function() return GetMoney() end)
    t.acc = (N.trd.acc == 1) or nil
    t.tacc = (N.trd.tacc == 1) or nil
    t.dest = N.trd.dest
    -- i139 (the user on test16: "The trade screen should exclude soulbound Items"): the bags beside the trade, the tradeable ones only
    -- i194 (fix/trade-currency; the player: "when I tried to trade a loot piece that was looted from a dungeon that is eligible to trade
    -- but is soul bound the trade ui doesn't let you select the item"): a bound item still inside its LOOT-TRADE window (its tooltip
    -- carries the game's BIND_TRADE_TIME_REMAINING line) is tradeable, so it stays; `lt` = the time the game's line says is left
    t.bags = {}
    for _, b in ipairs(MAIL.bags()) do
        if not b.bound then t.bags[#t.bags + 1] = b
        else
            local left = N.trd.lootTrade(b.bag, b.s, b.id)
            if left then b.bound = nil; b.lt = left; t.bags[#t.bags + 1] = b end
        end
    end
    if N.trd.pick7 then t.enchant = N.trd.enchantList() end
    if not N.trd.pick7 then N.trd.collWorst = nil end
    local e = N.trd.edit
    if e then t.edit = { g = e.g, s = e.s, c = e.c, sel = e.sel } end
    if type(WC.dialogs) == "table" and type(WC.dialogs.tradeCells) == "function" then
        local ok, c = pcall(WC.dialogs.tradeCells)
        if ok and type(c) == "table" then t.cells = c end
    end
    -- i199 (issue 713): a spell waiting for its target (tgt "ench" / "use"), the partner's seventh slot armed for it (e7), B's stops
    t.tgt = N.trd.tgtNow() and N.trd.tgtKind() or nil
    t.stop = N.trd.stopSeq
    local armed = N.trd.e7Arm()
    t.e7 = (t.tgt and armed) or nil
    local r7 = R(function() return GetTradeTargetItemInfo(N.trd.SLOTS) end)
    if r7 and PS(r7[6]) and t.theirs[N.trd.SLOTS] then t.theirs[N.trd.SLOTS].enc = true end      -- an enchant waits there
    if (t.tgt ~= nil) ~= (N.trd.tgtLogWas == true) then
        N.trd.tgtLogWas = t.tgt ~= nil
        N.trd.log("tgt", { on = t.tgt ~= nil, t7 = N.trd.t7(), armed = armed })
    end
    if t0 and t.enchant then pcall(N.trd.collectLog, t0, #t.enchant) end
    return t
end
-- i200 (issue 713, receiver-side logging): while the slot-7 list is open, how long the room took to build (ms, rounded) and how many
-- items the list holds (len). Logged at the list's first document and again only for a new worst by N.trd.COLL_STEP ms or more, so a
-- list left open never fills the trade's 80 lines.
N.trd.COLL_STEP = 20
function N.trd.collectLog(t0, len)
    local t1 = TN(function() return debugprofilestop() end)
    if not t1 then return end
    local ms = math.floor(t1 - t0 + 0.5)
    if ms < 0 then ms = 0 end
    local w = N.trd.collWorst
    if w ~= nil and ms < w + N.trd.COLL_STEP then return end
    N.trd.collWorst = ms
    N.trd.log("collect", { ms = ms, len = len, first = (w == nil) or nil })
end
-- i200 (issue 713): a game dialog shown while the trade is open, by its NAME only (a constant such as TRADE_POTENTIAL_BIND_ENCHANT),
-- never its text; called from the census's StaticPopup_Show post-hook
function N.trd.askLog(which)
    if type(which) ~= "string" or not which:match("^[%u%d_]+$") or #which > N.trd.LOG_WORD then return end
    if not isOpen("trade") then return end
    N.trd.log("ask", { ask = which })
end
-- i200 (issue 713): the game's trade warnings, listen-only (ON: never answered, nothing called). c = a short tag; on = the event's
-- first argument only when it is a flag (TRADE_POTENTIAL_REMOVE_TRANSMOG's first argument is an item link and TRADE_REPLACE_ENCHANT's
-- are enchant names: never logged)
function N.trd.gameLog(tag, a1)
    N.trd.log("game", { c = tag, on = (type(a1) == "boolean") and a1 or nil })
end
-- the controller in the window: the slots (yours left, theirs right, seven rows), the money under them, Trade / Cancel under that;
-- the bags to the right. In the money stepper (N.trd.edit): Left / Right pick the coin, Up / Down change it, A sets it, B leaves it
-- i139 (the user on test16: "Make the not to be traded box into a button that opens soul bound items organized by currently equipped to
-- allow for them to be enchanted"): the seventh slot opens a list of YOUR SOULBOUND ITEMS - what you wear first, in the character
-- sheet's order, then the soulbound items in your bags - and the one chosen goes into that slot (the game's own pickup and click)
function N.trd.enchantList()
    local out = {}
    for s = 1, 19 do
        local id = TN(function() return GetInventoryItemID("player", s) end)
        if id then
            local link = TS(function() return GetInventoryItemLink("player", s) end)
            out[#out + 1] = { src = "inv", slot = s, id = id, icon = TN(function() return GetInventoryItemTexture("player", s) end),
                              q = TN(function() return GetInventoryItemQuality("player", s) end), name = link and link:match("%[(.-)%]") or nil,
                              worn = true }
        end
    end
    for _, b in ipairs(MAIL.bags()) do
        if b.bound then out[#out + 1] = { src = "bag", bag = b.bag, s = b.s, id = b.id, icon = b.icon, q = b.q, name = b.name, n = b.n } end
    end
    return out
end
function N.trd.enchantCmd(e)
    if e.src == "inv" then return "tradeench inv " .. e.slot .. " " .. e.id end
    return "tradeench bag " .. e.bag .. " " .. e.s .. " " .. e.id
end
-- i199 (issue 713; the owner's pick 12-17: "713 enchant the other player's slot"): THE PARTNER'S "WILL NOT BE TRADED" SLOT AS THE TARGET
-- of a spell that waits for an item (an enchant cast from Professions, a kit, any item-target spell). The game takes that target with a
-- click on its own slot button (TradeRecipientItem7ItemButton); our code never calls the game's click for it. A is a SECURE CLICK of
-- that button through one new named button (WowCompanionTradeEnchant, bound through PAD1 like the trade's Trade / Cancel); a finger is
-- the secure cell itrain col 3 (E7_COL), aimed the same way. Both are aimed only while a spell waits, the trade is open and the partner
-- has an item there; never in a fight. While a spell waits, B stops the pick (the app taps Bags' /stopspelltarget cell: stopSeq), and
-- your own slots and bags refuse A / taps ("Stop the spell first"), so the spell never lands on your own item by mistake.
-- Diagnostics (N.trd.log): WCINT lines in the app's log (cap probe "trade"), numbers / flags / short words only: never an item's or a
-- player's name, never an item id. Everything hangs on N.trd (the main chunk is at Lua's 200-local limit).
N.trd.E7_COL = 3
-- a pick for an ITEM only (as Bags' KIT.on): a ground-target or unit-target spell also makes SpellIsTargeting true, never this
function N.trd.tgtNow()
    if TB(function() return SpellIsTargeting() end) ~= true then return false end
    return TB(function() return SpellCanTargetItem() end) == true or TB(function() return SpellCanTargetItemID() end) == true
end
function N.trd.tgtKind() return TB(function() return C_Spell.TargetSpellIsEnchanting() end) == true and "ench" or "use" end
function N.trd.t7()
    local r = R(function() return GetTradeTargetItemInfo(N.trd.SLOTS) end)
    return (r and PS(r[1])) ~= nil
end
function N.trd.e7Target()
    if not (isOpen("trade") and N.trd.tgtNow() and N.trd.t7()) then return nil end
    local b = rawget(_G, "TradeRecipientItem" .. N.trd.SLOTS .. "ItemButton")
    return type(b) == "table" and b or nil
end
-- aim (or clear: [off]) the named button and the touch cell at the game's slot button; a fight leaves them as they are
function N.trd.e7Arm(off)
    if TB(function() return InCombatLockdown() end) == true then return N.trd.e7Armed end
    local t = (not off) and N.trd.e7Target() or nil
    if t and not rawget(_G, "WowCompanionTradeEnchant") then
        pcall(function()
            local b = CreateFrame("Button", "WowCompanionTradeEnchant", UIParent, "SecureActionButtonTemplate")
            b:RegisterForClicks("AnyDown", "AnyUp")      -- a binding click fires a secure button only when it takes the press too (d25)
            b:HookScript("PostClick", function(_, _, down) if down ~= false then pcall(N.trd.e7Clicked, "a") end end)
        end)
    end
    for _, b in ipairs({ rawget(_G, "WowCompanionTradeEnchant") or false, N.trd.e7Cell or false }) do
        if type(b) == "table" then
            pcall(function() b:SetAttribute("clickbutton", t); b:SetAttribute("type", t and "click" or nil) end)
        end
    end
    N.trd.e7Armed = (t ~= nil and N.trd.e7Cell ~= nil) or nil
    return N.trd.e7Armed == true
end
function N.trd.e7Clicked(via)
    N.trd.log("act", { c = "ench7", via = via })
    N.trd.e7Done = true
    if N.trd.soon then N.trd.soon() end
    if C_Timer and C_Timer.After then pcall(C_Timer.After, 0.5, function() pcall(N.trd.e7After) end) end
end
-- half a second after the click: did the pick end, which game question came (its dialog's name only), is an enchant waiting there now
function N.trd.e7After()
    local ask
    for i = 1, 4 do
        local f = rawget(_G, "StaticPopup" .. i)
        if type(f) == "table" and TB(function() return f:IsShown() end) == true then ask = TS(function() return f.which end); break end
    end
    local r = R(function() return GetTradeTargetItemInfo(N.trd.SLOTS) end)
    N.trd.log("ench7after", { still = N.trd.tgtNow(), ask = ask, enc = (r and PS(r[6])) ~= nil,
        click = TB(function() return rawget(_G, "TradeRecipientItem" .. N.trd.SLOTS .. "ItemButton"):GetScript("OnClick") ~= nil end) })
end
N.trd.stopSeq = 0
N.trd.LOG_CAP = 80       -- lines per trade window (TRADE_SHOW starts the count again)
N.trd.logN = 0
N.trd.LOG_WORD = 40      -- a word longer than this is never logged
function N.trd.log(ev, f)
    if N.trd.logN >= N.trd.LOG_CAP then return end
    N.trd.logN = N.trd.logN + 1
    local t = { ev = ev, n = N.trd.logN, tgt = N.trd.tgtNow() or nil }
    for k, v in pairs(f or {}) do
        local ty = type(v)
        if type(k) == "string" and (ty == "number" or ty == "boolean" or (ty == "string" and #v <= N.trd.LOG_WORD)) then t[k] = v end
    end
    pcall(function() WC.send(WC.encode({ type = "cap", probe = "trade", v = IV, t = t })); WC.push() end)
end
WC.tradeLog = function(ev, f) return N.trd.log(ev, f) end
-- for Bags' "Choose an item" list: the partner's slot as a row while it is armed (its A / tap = the same secure click), else nil
WC.tradeEnch7 = function()
    if not N.trd.e7Armed then return nil end
    local r = R(function() return GetTradeTargetItemInfo(N.trd.SLOTS) end)
    if not (r and PS(r[1])) then return nil end
    return { sec = "itrain", col = N.trd.E7_COL, name = PS(r[1]), icon = PN(r[2]), q = PN(r[4]) }
end
function N.trd.zones(td)
    if td.enchant then
        local ze = navZone("tench", 1)
        for _, e in ipairs(td.enchant) do navAdd(ze, N.trd.enchantCmd(e)) end
        return { ze }
    end
    local zs = navZone("tslots", 2)
    for k = 1, N.trd.SLOTS do
        navAdd(zs, "tslot p " .. k)
        navAdd(zs, "tslot t " .. k, td.theirs[k] and td.theirs[k].name ~= nil)
    end
    local zm = navZone("tmoney", 1)
    navAdd(zm, "tmoney")
    local zg = navZone("tbags", N.trd.BAG_COLS)
    for _, b in ipairs(td.bags or {}) do navAdd(zg, "tradein " .. b.bag .. " " .. b.s .. " " .. b.id, not b.locked) end
    -- i138 (the user on test15: the Cancel button "is redundant with the X"; "Make a button accept the trade like x with the
    -- glyph"): Trade and Cancel are no stops of the cursor; X and B press them (the secure buttons, through their bindings)
    return { zs, zm, zg }
end
function N.trd.move(z, ii, dir)
    local name = z.name
    if name == "tench" then
        local j = ii + ((dir == "up") and -1 or ((dir == "down") and 1 or 0))
        if z.items[j] and j ~= ii then N.cur = z.items[j].id end
        return true
    end
    if N.trd.edit then
        local e = N.trd.edit
        if dir == "left" then e.sel = math.max(1, e.sel - 1)
        elseif dir == "right" then e.sel = math.min(3, e.sel + 1)
        else N.trd.adj(N.trd.COINS[e.sel], dir == "up" and 1 or -1) end
        return true
    end
    if name == "tslots" then
        local col = (ii - 1) % 2
        local row = math.floor((ii - 1) / 2)
        if dir == "left" and col == 1 then N.cur = z.items[ii - 1].id
        elseif dir == "right" and col == 0 then
            if z.items[ii + 1] and z.items[ii + 1].ok then N.cur = z.items[ii + 1].id
            else local zg = navZoneNamed("tbags"); N.cur = (zg and navFirst(zg)) or N.cur end
        elseif dir == "right" then
            local zg = navZoneNamed("tbags"); N.cur = (zg and navFirst(zg)) or N.cur
        elseif dir == "up" then
            local j = ii - 2
            while z.items[j] and not z.items[j].ok do j = j - 2 end
            if z.items[j] then N.cur = z.items[j].id end
        elseif dir == "down" then
            local j = ii + 2
            while z.items[j] and not z.items[j].ok do j = j + 2 end
            if z.items[j] then N.cur = z.items[j].id else N.cur = "tmoney" end
        end
        return true
    end
    if name == "tmoney" then
        if dir == "up" then local zs = navZoneNamed("tslots"); if zs then N.cur = zs.items[#zs.items - 1].id end
        elseif dir == "right" then local zg = navZoneNamed("tbags"); N.cur = (zg and navFirst(zg)) or N.cur end
        return true
    end
    if name == "tbags" then
        local c = z.cols
        local col = (ii - 1) % c
        if dir == "left" and col == 0 then
            N.cur = N.trd.dest == 7 and "tslot p 7" or ("tslot p " .. (N.trd.free() or 1))
            return true
        end
        return false            -- the rest of the grid: the vendor's grid moves
    end
    return false
end

function N.build(doc)
    local g, q, m = doc.gossip, doc.quest, doc.merchant
    local tr = doc.trainer
    local sig, first
    N.zones = {}
    N.offer = nil
    if doc.qfull then
        -- i175: the quest log full screen: one column of quests, lowest first (A held = the abandon: padPress; B = N.back)
        sig = "qf|" .. tostring(doc.qfull.quest and doc.qfull.quest.id) .. "|" .. tostring(doc.qfull.k)
        local z = navZone("qflist", 1)
        for _, e in ipairs(doc.qfull.list) do navAdd(z, "qfdel " .. e.id) end
        N.zones = { z }
        first = navFirst(z) or "qfnone"
    elseif doc.trade then
        -- i137: the trade window (N.trd.zones); a window with the same partner keeps the cursor
        sig = "tr|" .. tostring(doc.trade.who) .. (doc.trade.enchant and "|ench" or "")
        N.zones = N.trd.zones(doc.trade)
        first = doc.trade.enchant and (N.zones[1].items[1] and N.zones[1].items[1].id or "none") or ("tslot p " .. (N.trd.free() or 1))
    elseif doc.craft and doc.craft.space then
        -- i182: MAKE SPACE for a craft: the same grid as the loot's; the Disenchant button over it (Up from the grid's top row)
        sig = "lts|craft"
        N.zones = { N.msZone(doc.craft.space) }
        if doc.craft.de then
            local zd = navZone("msde", 1)
            navAdd(zd, "lootde")
            table.insert(N.zones, 1, zd)
        end
        first = navFirst(navZoneNamed("msgrid")) or (doc.craft.de and "lootde") or nil
    elseif q and q.space then
        -- MAKE SPACE for the quest: the same grid as the loot's
        sig = "lts"
        N.zones = { N.msZone(q.space) }
        first = navFirst(N.zones[1])
    elseif q and q.stage == "greeting" then
        sig = "l|" .. tostring(q.npc and q.npc.name)
        local z = navZone("list", (#q.active + #q.available > 4) and 2 or 1)
        z.major = "col"
        -- b-npc-quest-order: ready to turn in, then new, then in progress (the app draws them in this order)
        for _, e in ipairs(q.active) do if e.done then navAdd(z, "pick active " .. e.i) end end
        for _, e in ipairs(q.available) do navAdd(z, "pick avail " .. e.i) end
        for _, e in ipairs(q.active) do if not e.done then navAdd(z, "pick active " .. e.i) end end
        N.zones[1] = z
        first = navFirst(z)
    elseif q and q.id then
        sig = "q|" .. q.stage .. "|" .. q.id
        local choices = (q.stage == "complete" and q.rewards and q.rewards.choices) or {}
        if #choices > 0 then
            local z = navZone("choices", 1)
            for _, c in ipairs(choices) do navAdd(z, "reward " .. q.id .. " " .. c.i) end
            N.zones[#N.zones + 1] = z
        end
        local z = navZone("act", 2)
        if q.stage == "detail" then
            navAdd(z, "decline " .. q.id); navAdd(z, "accept " .. q.id)
            first = "accept " .. q.id
            N.offer = q.id
        elseif q.stage == "progress" then
            navAdd(z, "continue " .. q.id, q.completable ~= false)
            first = "continue " .. q.id
        else
            -- the turn-in (user, 2026-09-30: "highlighting the complete quest button is ugly, if there is a reward,
            -- after selecting it then the quest complete button should only have the A glyph"): with rewards to
            -- choose, the cursor stays on them (Complete is never a stop); with none, it rests on Complete unseen
            navAdd(z, "complete", #choices == 0)
            first = (#choices > 0) and navFirst(N.zones[1]) or "complete"
        end
        N.zones[#N.zones + 1] = z
        if sig ~= N.sig then N.pick = (#choices == 1) and ("reward " .. q.id .. " " .. choices[1].i) or nil end
    elseif m then
        sig = "m|" .. tostring(m.npc and m.npc.name)
        if sig ~= N.sig then N.tab = "buy" end
        local tabs = navZone("tabs", 4)
        navAdd(tabs, "tab buy"); navAdd(tabs, "tab sell"); navAdd(tabs, "tab back")
        -- the design's row: Buy, Sell, Buyback, then Repair and Junk when there is something to do
        tabs.cols = 5
        if m.canRepair and m.needsRepair then navAdd(tabs, "repair") end
        if (m.junk or 0) > 0 then navAdd(tabs, "junk") end
        local grid = navZone("grid", 2)
        if N.tab == "buy" then
            for _, it in ipairs(m.items) do if it.id then navAdd(grid, "buy " .. it.i .. " " .. it.id) end end
        elseif N.tab == "sell" then
            for _, it in ipairs(m.sell) do navAdd(grid, "sell " .. it.bag .. " " .. it.s .. " " .. it.id) end
        else
            for _, it in ipairs(m.buyback) do if it.id then navAdd(grid, "back " .. it.i .. " " .. it.id) end end
        end
        -- ONE PRESS (user, 2026-09-29 11:23: "instead of doing A to select, and then buy, just skip
        -- straight to buy with A, and same thing on Sell"): no picking step, no Buy button position
        N.zones = { tabs, grid }
        -- the cursor starts on what is already SELECTED: the tab that is open (user, 2026-09-30, LATER 19:
        -- "when opening to a page that has tabs and something already highlighted because its selected, that
        -- feels like a really great natural starting point for the cursor")
        first = "tab " .. N.tab
    elseif doc.loot and doc.loot.space then
        -- MAKE SPACE: the cursor walks the general bags; its key is the bag item's own tooltip key
        sig = "lts"
        N.zones = { N.msZone(doc.loot.space) }
        first = navFirst(N.zones[1])
    elseif doc.loot then
        local lt = doc.loot
        sig = "lt"
        local z = navZone("list", 1)
        for _, it in ipairs(lt.items) do navAdd(z, "loot " .. it.i, not it.locked) end
        N.zones = { z }
        first = navFirst(z)
    elseif doc.bank then
        local bk = doc.bank
        sig = "bk|" .. (bk.acct and "a" or "c") .. "|" .. tostring(bk.page)
        local zb = navZone("bkgrid", 7)
        for sl = 1, (bk.n or 0) do navAdd(zb, "bkslot " .. bk.bag .. " " .. sl) end
        local zt
        if bk.pages > 1 then
            zt = navZone("bktabs", 1)
            for pg = 1, bk.pages do navAdd(zt, "bkpage " .. pg) end
        end
        local zg = navZone("bkbags", 7)
        for _, e in ipairs(bk.bags) do for sl = 1, e.slots do navAdd(zg, "bkslot " .. e.bag .. " " .. sl) end end
        N.zones = zt and { zb, zt, zg } or { zb, zg }
        first = navFirst(zb) or navFirst(zg)
    elseif doc.taxi then
        local tx = doc.taxi
        sig = "tx|" .. tostring(tx.map)
        local z = navZone("taxi", 1)
        for _, n in ipairs(tx.nodes) do navAdd(z, "taxi " .. n.i) end
        N.zones = { z }
        first = (tx.cur and ("taxi " .. tx.cur)) or navFirst(z)
    elseif doc.auction then
        local au = doc.auction
        local tabs = navZone("tabs", 2)
        navAdd(tabs, "ahtab browse"); navAdd(tabs, "ahtab sell"); navAdd(tabs, "ahtab owned")
        local zr = navZone("ahright", 1)
        N.ahSel = nil
        local function heads(ctx, order)
            local zh = navZone("ahheads", #order)
            for _, name in ipairs(order) do navAdd(zh, "ahsort " .. ctx .. " " .. name) end
            return zh
        end
        if au.search and au.search.open then
            -- the Filter list (the game's dropdown): the level range, every checkbox, Clear; B (or Filter again) closes it
            sig = "ah|filters"
            local zf = navZone("ahfilt", 1)
            navAdd(zf, "ahedit min"); navAdd(zf, "ahedit max")
            for _, g in ipairs(au.search.groups or {}) do
                for _, f in ipairs(g.filters) do navAdd(zf, "ahfilter " .. f.f) end
            end
            navAdd(zf, "ahfclear")
            N.zones = { zf }
            first = navFirst(zf)
        elseif au.tab == "sell" then
            -- 1.0.9 THE SELL TAB (the game's Sell): your bags' sellable items down the left; the chosen one's form on the right, top to
            -- bottom as the game draws it (Quantity, Buyout only, Bid, the price, the duration, Post). A Post armed: its confirm alone.
            local sl = au.sell or {}
            local it = sl.item
            -- i167: the item is NOT in the window's signature any more (a new one reset the cursor to the top of the list); ACT.ahsitem puts
            -- the cursor on Post itself, and a post / B lands it back on the grid (AH.gridLand)
            sig = "ah|sell" .. (sl.armed and "|armed" or "")
            if sl.armed then
                local zc = navZone("ahsconfirm", 1)
                navAdd(zc, "ahspost")
                N.zones = { zc }
                first = "ahspost"
            else
                -- i167: THE GRID - a header per bag (A folds it), its items AH.SCOLS a row; AH.gridRows is the rows as drawn, for the moves.
                -- A locked item is still a stop (an item just posted stays under the cursor until it goes)
                local zb = navZone("ahsbags", AH.SCOLS)
                local rows, byBag = {}, {}
                for _, b in ipairs(sl.bags or {}) do byBag[b.bag] = byBag[b.bag] or {}; table.insert(byBag[b.bag], b) end
                for _, g in ipairs(sl.groups or {}) do
                    local hid = "ahsfold " .. g.bag
                    navAdd(zb, hid); rows[#rows + 1] = { hid }
                    if not g.shut then
                        local row
                        for k, b in ipairs(byBag[g.bag] or {}) do
                            if (k - 1) % AH.SCOLS == 0 then row = {}; rows[#rows + 1] = row end
                            local id = "ahsitem " .. b.bag .. " " .. b.s .. " " .. b.id
                            navAdd(zb, id); row[#row + 1] = id
                        end
                    end
                end
                AH.gridRows = rows
                if it then
                    local zq = navZone("ahsq", 1)
                    if (sl.max or 1) > 1 then navAdd(zq, "ahsq") end
                    local zo = navZone("ahsbo", 1)
                    if not it.commodity then navAdd(zo, "ahsbo") end
                    local zbid = navZone("ahsbid", 3)
                    if sl.bidOn then navAdd(zbid, "ahsedit bg"); navAdd(zbid, "ahsedit bs"); if sl.copper then navAdd(zbid, "ahsedit bc") end end
                    local zp = navZone("ahsprice", 3)
                    navAdd(zp, "ahsedit pg"); navAdd(zp, "ahsedit ps"); if sl.copper then navAdd(zp, "ahsedit pc") end
                    local zd = navZone("ahsdur", 3)
                    navAdd(zd, "ahsdur 1"); navAdd(zd, "ahsdur 2"); navAdd(zd, "ahsdur 3")
                    local zpo = navZone("ahspost", 1)
                    navAdd(zpo, "ahspost")             -- i167: always a stop (greyed, X / A on it says why)
                    N.zones = { tabs, zb, zq, zo, zbid, zp, zd, zpo }
                    -- i167: an item chosen: the cursor on Post (the user: "the cursor needs to start on the post button")
                    first = "ahspost"
                else
                    N.zones = { tabs, zb }
                    -- the form went (a post, B): the cursor that was on it lands here (the keep-place below finds its zone gone)
                    first = AH.gridLand(zb) or "ahtab sell"
                end
            end
        elseif au.tab == "owned" and au.cancel then
            -- 1.0.9: a Cancel armed: A on it again cancels (the game's own confirm, its cost), B keeps the auction
            sig = "ah|cancel|" .. tostring(au.cancel.i)
            local zc = navZone("ahcconfirm", 1)
            navAdd(zc, "ahcancel " .. au.cancel.i)
            N.zones = { zc }
            first = "ahcancel " .. au.cancel.i
        elseif au.tab == "owned" then
            -- your auctions: the cursor walks them; A on one cancels it (1.0.9, after the game's confirm); the headers sort them
            sig = "ah|owned"
            for _, o in ipairs(au.owned or {}) do navAdd(zr, "ahown " .. o.i) end
            N.zones = { tabs, heads("owned", { "Name", "Bid", "Buyout", "TimeRemaining" }), zr }
            first = navFirst(zr) or "ahtab owned"
        else
            local zs = navZone("ahbar", 3)
            navAdd(zs, "ahedit text"); navAdd(zs, "ahfilters on"); navAdd(zs, "ahsearch")
            local zc = navZone("ahcats", 1)
            navAdd(zc, "ahreset")                  -- i167: Reset over the categories
            navAdd(zc, "ahcat fav")                -- i172: Favorites under Reset (the game's star button)
            if au.fav then N.ahSel = "ahcat fav" end
            for _, c in ipairs(au.cats) do
                navAdd(zc, "ahcat " .. c.i)
                if c.sel then N.ahSel = "ahcat " .. c.i end
            end
            local zh
            if au.item and not au.item.commodity then zh = heads("item", { "Buyout", "Bid" })
            elseif not au.item then zh = heads("browse", au.levelWord and { "Name", "Level", "Price" } or { "Name", "Price" }) end
            -- i186: what each row IS (a listing's auction, a result's item key), for the cursor held over a refresh (AH.holdApply)
            local ident = {}
            if au.item then
                sig = "ah|item|" .. tostring(au.item.id)
                if au.item.commodity then navAdd(zr, "ahbuy"); ident.ahbuy = "c" .. tostring(au.item.id)   -- a commodity: A buys; X / Y the quantity
                else
                    for _, r in ipairs(au.item.rows) do
                        navAdd(zr, "ahrow " .. r.i, (r.price or 0) > 0 and not r.mine)
                        ident["ahrow " .. r.i] = r.auction and ("a" .. r.auction) or nil
                    end
                end
                first = navFirst(zr) or N.ahSel or navFirst(zc)
            else
                -- browsing: the cursor stays on the category asked for (right goes to its results); back from an item,
                -- on the result that was opened
                sig = "ah|b|" .. (au.fav and "fav" or table.concat(au.path or {}, "."))
                for _, r in ipairs(au.results or {}) do
                    navAdd(zr, "ahres " .. r.i)
                    ident["ahres " .. r.i] = "k" .. tostring(r.id) .. ":" .. tostring(r.lvl or 0)
                end
                local back
                for _, r in ipairs(au.results or {}) do if r.i == AH.lastRes then back = "ahres " .. r.i end end
                AH.lastRes = nil
                first = back or N.ahSel or (zc.items[3] and zc.items[3].id) or navFirst(zc)      -- i167: the first category, not Reset (i172: nor Favorites)
            end
            N.zones = zh and { tabs, zs, zc, zh, zr } or { tabs, zs, zc, zr }
            if #zr.items > 0 then AH.navIdent = ident end      -- an empty list keeps the last one (what the held cursor was on)
        end
    elseif doc.mail and doc.mail.send then
        -- f-inbox-send: the Send Mail tab, in the game's own order (To, Subject, the letter, the money, the attachments, Send); the bag
        -- list, when it is up, alone (B puts it away)
        local sd = doc.mail.send
        local tabs = navZone("tabs", 2)
        navAdd(tabs, "mailtab inbox"); navAdd(tabs, "mailtab send")
        if sd.bags then
            sig = "ms|pick"
            -- i201 (issue 733): 8 a row, as the app draws the chooser (InteractView.PICK_COLS; it was 6, so Up / Down went sideways)
            local zp = navZone("mpick", 8)
            for _, b in ipairs(sd.bags) do navAdd(zp, "mailattach " .. b.bag .. " " .. b.s .. " " .. b.id, not b.bound and not b.locked) end
            N.zones = { zp }
            first = navFirst(zp) or "none"
        else
            sig = "ms|form"
            local zf = navZone("mform", 1)
            navAdd(zf, "mailedit to"); navAdd(zf, "mailedit subject"); navAdd(zf, "mailedit body")
            local zm = navZone("mmoney", 5)
            navAdd(zm, "mailcod off"); navAdd(zm, "mailcod on", #sd.items > 0)
            navAdd(zm, "mailedit gold"); navAdd(zm, "mailedit silver"); navAdd(zm, "mailedit copper")
            local za = navZone("msattach", 6)
            for _, it in ipairs(sd.items) do navAdd(za, "maildetach " .. it.k) end
            if #sd.items < MAIL.MAX then navAdd(za, "mailpick on") end
            local zs = navZone("msend", 2)
            navAdd(zs, "mailclear"); navAdd(zs, "mailsend", sd.why == nil)
            N.zones = { tabs, zf, zm, za, zs }
            first = "mailtab send"          -- f-mailbox-look: the tab row first, Down into the form
            -- i154 (issue #50): back from the bag list, the cursor is on the attachments: "+" for one more, else the last one
            if MAIL.backFromPick then
                MAIL.backFromPick = nil
                if #sd.items < MAIL.MAX then first = "mailpick on"
                elseif sd.items[#sd.items] then first = "maildetach " .. sd.items[#sd.items].k end
                N.cur = nil
            end
        end
    elseif doc.mail then
        local ml = doc.mail
        -- UI Art's MAIL_SPEC 4: the letters on the left (always); an open letter's attachments, then its money, on the right
        local mtabs = navZone("tabs", 2)
        navAdd(mtabs, "mailtab inbox"); navAdd(mtabs, "mailtab send")
        local z = navZone("mlist", 1)
        for _, l in ipairs(ml.mails) do navAdd(z, "mail " .. l.i) end
        local za = navZone("mattach", 4)
        if ml.open then
            local o = ml.open
            local hdr
            for _, l in ipairs(ml.mails) do if l.i == o.i then hdr = l end end
            for _, it in ipairs(o.items) do navAdd(za, "mailtake " .. o.i .. " " .. it.a) end
            if hdr and (hdr.money or 0) > 0 then navAdd(za, "mailmoney " .. o.i) end
            sig = "mo|" .. o.i
            first = navFirst(za) or ("mail " .. o.i)
        else
            sig = "ml"
            -- back from a letter: the cursor is on that letter again (LATER 19: start on what was selected)
            -- f-mailbox-look (the user: "the controller dpad has no control inside of there to start"): the mailbox opens on its tab
            -- row, the open tab lit with its arrows; Down goes into the letters. Back from a letter: on that letter again
            first = (MAIL.back and ("mail " .. MAIL.back)) or "mailtab inbox"
            MAIL.back = nil
        end
        N.zones = { mtabs, z, za }
        if first == nil then first = "none" end
    elseif doc.qtsetup then
        -- 1.0.9 QuestTrail's setup: its controls in the game's reading order (a line's several side by side); its menu alone when open
        local q = doc.qtsetup
        sig = "qt|" .. tostring(q.kind) .. "|" .. tostring(q.i) .. (q.menu and "|menu" or "")
        if q.menu then
            local zm = navZone("qtmenu", 1)
            for _, it in ipairs(q.menu.items or {}) do navAdd(zm, "qt " .. it.id) end
            N.zones = { zm }
            first = navFirst(zm)
        else
            local zc = navZone("qtcats", 1)
            for _, c in ipairs(q.cats or {}) do navAdd(zc, "qtcat " .. c.i) end
            local z = navZone("qt", 1)
            for _, it in ipairs(q.items or {}) do
                if it.k ~= "text" and (it.k ~= "head" or it.on ~= nil) then navAdd(z, "qt " .. it.id, it.en ~= false) end
            end
            -- test50 (the user: "I need a next and back button to make it clear"): Reset, Back, Next (Finish on the last), On the top screen
            local zs = navZone("qtstrip", 4)
            if q.reset then navAdd(zs, "qtreset") end
            if q.kind == "setup" then navAdd(zs, "qtgo back", q.back == true) end
            if q.finish then navAdd(zs, "qtfinish") else navAdd(zs, "qtgo next", q["next"] == true) end
            if q.kind == "setup" then navAdd(zs, "qttop") end
            N.zones = { zc, z, zs }
            first = navFirst(z) or navFirst(zs)
        end
    elseif doc.petition then
        local pt = doc.petition
        sig = "pe|" .. tostring(pt.title)
        local z = navZone("petacts", 3)
        if pt.btn.sign ~= nil then navAdd(z, "petsign", pt.btn.sign) end
        if pt.btn.offer ~= nil then navAdd(z, "petoffer", pt.btn.offer) end
        if pt.btn.rename ~= nil then navAdd(z, "petrename", pt.btn.rename) end
        N.zones = { z }
        first = navFirst(z) or "none"
    elseif doc.book then
        local bk = doc.book
        sig = "it|" .. tostring(bk.title)
        local z = navZone("bookacts", 2)
        navAdd(z, "bookprev", bk.prev)
        navAdd(z, "booknext", bk.more)
        N.zones = { z }
        first = (bk.more and "booknext") or (bk.prev and "bookprev") or "none"
    elseif doc.stable then
        local st = doc.stable
        sig = "s|" .. tostring(st.npc and st.npc.name)
        local z = navZone("grid", 4)
        -- a locked (red) slot: the cursor may rest on it; A does nothing there (UI Art's STABLE_SPEC 6)
        for _, pt in ipairs(st.pets) do navAdd(z, "pet " .. pt.i) end
        N.zones = { z }
        first = "pet 1"
        -- the pet picked to move, and the armed purchase, belong to THIS window
        if sig ~= N.sig then N.petFrom, N.armAt, N.stableBox = nil, nil, nil end
    elseif tr then
        sig = "t|" .. tostring(tr.npc and tr.npc.name)
        if sig ~= N.sig then N.trFold, N.trMenu = {}, nil end
        N.trFold = N.trFold or {}
        if N.trMenu then
            -- the Settings menu (the game's, flattened): the three filters and Categorize
            local zm = navZone("trmenu", 1)
            for _, k in ipairs({ "available", "unavailable", "used" }) do navAdd(zm, "trf " .. k) end
            navAdd(zm, "trf categorize")
            N.zones = { zm }
            first = "trf available"
            N.trLines = nil
        else
            local z = navZone("trlist", 2)
            local lines, firstAvail = {}, nil
            local function svc(sv)
                navAdd(z, TRN.cmd(sv))
                if not firstAvail and sv.cat == "available" then firstAvail = TRN.cmd(sv) end
            end
            if tr.step then
                for _, sv in ipairs(tr.services) do
                    if sv.i == tr.step then svc(sv); lines[#lines + 1] = { TRN.cmd(sv) } end
                end
            end
            local head, row = nil, nil
            for _, sv in ipairs(tr.services) do
                if sv.cat == "header" then
                    head = sv.i
                    navAdd(z, "trhead " .. sv.i)
                    lines[#lines + 1] = { "trhead " .. sv.i }
                    row = nil
                elseif sv.i ~= tr.step and not (head and N.trFold[head]) then
                    svc(sv)
                    if row and #row < 2 then row[#row + 1] = TRN.cmd(sv)
                    else row = { TRN.cmd(sv) }; lines[#lines + 1] = row end
                end
            end
            N.trLines = lines
            N.zones = { z }
            first = firstAvail or navFirst(z)
        end
    elseif g then
        local ids = {}
        local z = navZone("list", 1)
        z.major = "col"
        -- b-npc-quest-order: ready to turn in, then new, then in progress (the app draws them in this order)
        for _, e in ipairs(g.active) do if e.done then navAdd(z, "turnin " .. tostring(e.id), e.id ~= nil) end end
        for _, e in ipairs(g.available) do navAdd(z, "take " .. tostring(e.id), e.id ~= nil) end
        for _, e in ipairs(g.active) do if not e.done then navAdd(z, "turnin " .. tostring(e.id), e.id ~= nil) end end
        for _, o in ipairs(g.options) do
            navAdd(z, "opt " .. tostring(o.id), o.id ~= nil and (o.status or 0) == 0)
            ids[#ids + 1] = tostring(o.id)
        end
        if #z.items > 4 then z.cols = 2 end
        sig = "g|" .. tostring(g.npc and g.npc.name) .. "|" .. table.concat(ids, ",")
        N.zones[1] = z
        first = navFirst(z)
    end

    local sigNew = sig ~= N.sig         -- i186
    if sig ~= N.sig then
        -- a different window: start where the eye starts, with nothing picked
        N.sig = sig
        N.cur, N.sel, N.qty, N.scroll = first, nil, 1, 0
        N.openAt = TN(function() return GetTime() end)
        N.xHold = nil
        if not (q and q.id) then N.pick = nil end
    end
    if not sig then return nil end
    -- i186: the auction house's results / listings emptied a moment (a buy's refresh): the cursor HELD there, never to the categories
    local ahHeld = doc.auction and AH.holdApply(sig, sigNew)

    -- the window changed under the highlight (an item sold, a list refreshed): keep what still exists
    if N.sel and not navFind(N.sel) then
        N.sel = nil
        if N.cur == "go" then N.cur = nil end
    end
    if N.cur == "go" and not N.sel then N.cur = nil end
    if N.pick and not navFind(N.pick) then N.pick = nil end
    local zi, ii = navFind(N.cur)
    if not ahHeld and (not zi or not N.zones[zi].items[ii].ok) then
        -- the highlighted item went (sold, bought out): keep the PLACE, not the start (user, 2026-09-30:
        -- "when selling, the cursor should not return to the beginning, just shift the Items on the list
        -- to fill the blanks and keep the cursor where it is")
        local kept = nil
        if N.curAt and N.curAt.sig == sig then
            for _, z in ipairs(N.zones) do
                if z.name == N.curAt.zone and #z.items > 0 then
                    local j = math.min(N.curAt.idx, #z.items)
                    -- i154 (issue #50): Send Mail's bag list walks ON (the item just attached stays in its slot, locked)
                    if z.name == "mpick" then
                        local f = j
                        while f <= #z.items and not z.items[f].ok do f = f + 1 end
                        if f <= #z.items then j = f end
                    end
                    while j >= 1 and not z.items[j].ok do j = j - 1 end
                    if j >= 1 then kept = z.items[j].id end
                end
            end
        end
        -- issue 756: Repair all / Sell junk done and gone: never onto the other one (a second A would run it), but onto the open tab
        if m and N.curAt and N.curAt.sig == sig and N.curAt.zone == "tabs" then kept = "tab " .. N.tab end
        N.cur = kept or first
        zi, ii = navFind(N.cur)
    end
    if zi and ii then N.curAt = { sig = sig, zone = N.zones[zi].name, idx = ii } end
    -- i199 (issue 713): a spell starts waiting for its target in a trade: the cursor goes to the partner's seventh slot, once
    if doc.trade then
        local on = doc.trade.tgt ~= nil
        if on and not N.trd.tgtWas then
            local zj, ij = navFind("tslot t " .. N.trd.SLOTS)
            if zj and N.zones[zj].items[ij].ok then
                N.cur = N.zones[zj].items[ij].id
                N.curAt = { sig = sig, zone = N.zones[zj].name, idx = ij }
            end
        end
        N.trd.tgtWas = on or nil
    else
        N.trd.tgtWas = nil
    end
    -- i108: A on the charter's button under the cursor = a binding click of Dialogs' secure button that presses it
    local petA = nil
    if doc.petition then
        local nm = ({ petsign = "WowCompanionPetSign", petoffer = "WowCompanionPetOffer", petrename = "WowCompanionPetRename" })[N.cur or ""]
        if nm and type(_G[nm]) == "table" then petA = nm end
    end
    -- i199 (issue 713): A on the partner's seventh slot while a spell waits = a binding click of WowCompanionTradeEnchant (the game's slot)
    if doc.trade and doc.trade.tgt and doc.trade.e7 and not N.trd.edit and not doc.trade.enchant and N.cur == "tslot t " .. N.trd.SLOTS
       and N.trd.e7Armed and type(rawget(_G, "WowCompanionTradeEnchant")) == "table" then
        petA = "WowCompanionTradeEnchant"
    end
    -- i137 / i138: the trade's Trade = X, Cancel = B, each a binding click of Dialogs d23's secure button (the game's own button)
    -- i199: while a spell waits, B is ours (N.back: it stops the pick, never the trade); X stays Trade
    local petB, petX = nil, nil
    if doc.trade and not N.trd.edit then
        if type(_G.WowCompanionTradeCancel) == "table" and not doc.trade.tgt then petB = "WowCompanionTradeCancel" end
        if type(_G.WowCompanionTradeAccept) == "table" then petX = "WowCompanionTradeAccept" end
    end
    -- i192 (issue 667): in the bank, X is a binding click of the game's own Purchase (N.bkArm), its confirm the game's
    if doc.bank and not doc.trade and N.bkArmed and type(rawget(_G, "WowCompanionBankBuy")) == "table" then petX = "WowCompanionBankBuy" end
    if petX ~= N.petX then
        N.petX = petX
        if N.holding and N.padBind and TB(function() return InCombatLockdown() end) ~= true then N.padBind("PAD3") end
    end
    if petA ~= N.petA then
        N.petA = petA
        if N.holding and N.padBind and TB(function() return InCombatLockdown() end) ~= true then N.padBind("PAD1") end      -- (padBind: declared further down)
    end
    -- i140 (2026-11-09, the taint hunt: test3's probe caught B -> N.back -> navRun("close") -> ACT.close -> CloseMail(): the game's
    -- whole close chain ran as OUR code and tainted the controller, so the next loot window's close had SetPreferredGamepadInteractTarget
    -- forbidden): B's LAST step on an NPC window is a binding click of a secure button aimed at the window's OWN close button (N.closeAim
    -- below); the game closes it in its own code, as the trade's Cancel above
    if not petB and type(N.closeAim) == "function" then petB = N.closeAim() end
    if petB ~= N.petB then
        N.petB = petB
        if N.holding and N.padBind and TB(function() return InCombatLockdown() end) ~= true then N.padBind("PAD2") end
    end
    -- the vendor's highlighted item IS the one A acts on (sel, for the app's strip)
    local c = type(N.cur) == "string" and N.cur or ""
    N.sel = (m and (c:match("^buy ") or c:match("^sell ") or c:match("^back "))) and c or nil
    if N.qtyFor ~= N.sel then N.qty, N.qtyFor = 1, N.sel end
    N.most = (m and N.sel and N.tab == "buy") and navMost(m, N.sel) or 1
    if N.qty > N.most then N.qty = N.most end
    if N.qty < 1 then N.qty = 1 end

    local rects = (WC.shield and WC.shield.rects()) or {}     -- defined further down
    return { on = N.holding, n = N.n, last = N.last, via = N.via, hid = N.hid > 0 and N.hid or nil,
             hidec = next(N.hideDiag) and N.hideDiag or nil,          -- i135: per window, what the hide did (N.hideNote)
             fight = N.fightDoc and N.fightDoc() or nil,                -- i136: dimmed in a fight, the game's A: { a, w }
             shield = #rects > 0 and rects or nil,
             proven = N.frameSeen or nil, lost = N.lost > 0 and N.lost or nil,
             lostKey = N.lostKey, lostTo = N.lostTo, lostBy = next(N.lostBy) and N.lostBy or nil,
             offer = N.offer and true or nil,
             cur = N.cur, tab = m and N.tab or nil, tt = m and N.tabTaps or nil, sel = N.sel, ts = (N.ts or 0) ~= 0 and N.ts or nil,
             from = N.petFrom, armed = N.armAt and true or nil, xh = N.xHold or nil, td = N.xHold and (N.td or 0) ~= 0 and N.td or nil, box = N.stableBox or nil,
             folds = N.trFoldList and N.trFoldList() or nil, menu = N.trMenu or nil,
             qty = (m and N.sel) and N.qty or nil, most = (m and N.sel) and N.most or nil,
             bs = (doc.trade and N.trd.bs ~= 0) and N.trd.bs or nil,                   -- i138: the right stick's bag scroll
             pick = N.pick, scroll = N.scroll > 0 and N.scroll or nil }
end

local function buildDoc()
    tally.secret, tally.threw = 0, 0
    disagreed = false
    local doc = { type = "interact", iv = IV }
    -- f-loot-feedback: the slots the game cleared in the last LOOT.GONE_S seconds (n counts them: the app plays each once)
    if LOOT.gone and #LOOT.gone > 0 then
        local t, keep, slots = TN(function() return GetTime() end) or 0, {}, {}
        for _, g in ipairs(LOOT.gone) do if t - g.at <= LOOT.GONE_S then keep[#keep + 1] = g; slots[#slots + 1] = g.i end end
        LOOT.gone = keep
        if #slots > 0 then doc.lootGone = { n = LOOT.goneN, slots = slots } end
    end
    -- 1.0.8: a field is being typed with the app's Chat keyboard (N.kbdOpen): which one, and its value when it opened
    if N.kbd then
        if (TN(function() return GetTime() end) or 0) - (N.kbdAt or 0) > N.KBD_TTL then N.kbdClose()
        else doc.kbd = { name = N.kbd, text = N.kbdText, max = N.kbdMax, v = N.kbdV and 1 or nil } end      -- i161: v = voice
    end
    if isOpen("gossip") then doc.gossip = collectGossip() end
    if isOpen("quest") and questStage then doc.quest = collectQuest() end
    if doc.quest and LOOT.ms == "quest" and LOOT.full then doc.quest.space = LOOT.buildSpace() end
    if doc.quest then doc.quest.spk = N.spk.state() end             -- i207: 1 = this page has a recording, 2 = it is speaking
    if LOOT.ms == "craft" and LOOT.full and LOOT.CS.on then doc.craft = LOOT.craftDoc() end     -- i182: Make Space for a craft
    if LOOT.QF.on then doc.qfull = LOOT.qfDoc() end         -- i175: the quest log full screen (with or without the offer under it)
    if isOpen("merchant") then doc.merchant = MERCH.collect() end
    if WINDOWS.trainer and isOpen("trainer") then doc.trainer = collectTrainer(); doc.trainer.ptc = N.ptc; doc.trainer.ptr = N.ptr   -- i141: the pet selects
        doc.trainer.ptw, doc.trainer.ptwn, doc.trainer.ptt = N.ptw, N.ptwn, N.ptTaint      -- i170: why a counted press was dropped; a taint seen
        doc.trainer.ptsn, doc.trainer.pts = N.ptsn or 0, N.ptScroll end                    -- i170b: the scroll click asked for (InteractView)
    if WINDOWS.stable and isOpen("stable") then doc.stable = collectStable() end
    if WINDOWS.petition and isOpen("petition") then doc.petition = LOOT.collectPetition() end
    if WINDOWS.book and isOpen("book") then doc.book = LOOT.collectBook() end
    if N.qt.open() and not N.qt.top and not N.qt.auto then
        doc.qtsetup = N.qt.collect()                                               -- 1.0.9: QuestTrail's setup / intro
        N.qt.lastDoc, N.qt.lastItems = doc.qtsetup, doc.qtsetup and doc.qtsetup.items
    end
    N.lastStable = doc.stable
    if WINDOWS.mail and isOpen("mail") then
        doc.mail = collectMail()
        -- i178: the To box's names, only while it is typed (the app's chips)
        if doc.mail.send and N.kbd == "mailto" then doc.mail.send.names = MAIL.names() end
    end
    if WINDOWS.trade and isOpen("trade") then doc.trade = N.trd.collect() end      -- i137
    if WINDOWS.auction and isOpen("auction") then doc.auction = collectAuction() end
    if N.spk.on() then doc.spoken = { close = N.spk.close, accept = N.spk.accept, read = N.spk.read(), book = N.spk.book() } end     -- 1.0.9: Spoken is loaded
    if WINDOWS.taxi and isOpen("taxi") then doc.taxi = collectTaxi() end
    if WINDOWS.bank and isOpen("bank") then doc.bank = collectBank() end
    -- i161: an auto loot the holder keeps the pad through (spec.lootPass) is no pop-up of ours
    -- i190: ... nor a window the game is closing (LOOT_CLOSED heard, its fade still running: nothing in it, the pass already gone)
    if WINDOWS.loot and isOpen("loot") and not N.lootPassAt and not LOOT.closed() then
        doc.loot = collectLoot()
        -- b-loot-flash: which path hid the game's window first (show / play / early / doc), why not (no), how many shows were heard
        local d = N.lootDiag
        if d then doc.loot.hid = { by = d.by, no = d.no, shows = d.shows, hooked = N.lootHooked and true or nil } end
    end
    -- LOOTWIN_SPEC 7: the item just looted into the freed tile, for 3 s (it outlives the window when it was the last item)
    local ld = LOOT.landing
    if ld and (TN(function() return GetTime() end) or 0) - ld.at < 3 then
        doc.landing = { n = ld.n, from = ld.from, bag = ld.bag, slot = ld.slot, icon = ld.icon, name = ld.name, count = ld.count,
                        q = ld.q, last = ld.last, quest = ld.quest, items = ld.items, tiles = ld.tiles }
    end
    doc.sec = { secret = tally.secret, threw = tally.threw }
    doc.combat = TB(function() return InCombatLockdown() end) or nil
    assignSlots(doc)
    -- The controller takes the buttons only while a window is open and the companion is in charge.
    -- sync() binds or lets go BEFORE the document is built, so `nav.on` is what is true now.
    local open = (doc.gossip or doc.quest or doc.merchant or doc.trainer or doc.stable or doc.mail or doc.auction or doc.taxi or doc.bank or doc.loot or doc.petition or doc.book or doc.qtsetup or doc.trade or doc.qfull or doc.craft) and true or false
    if N.armIdle then N.armIdle() end       -- i144: the fight hold armed out of combat (combat_nav Step 2)
    if N.sync then N.sync(open, doc) end
    if N.grantWait then N.grantWait() end       -- v11: the queued take, once nobody holds
    doc.rel = N.rel
    -- i202: releases deferred in a fight (n), finished (done), one waiting now (on)
    if N.relPendN then doc.relp = { n = N.relPendN, done = N.relDoneN or 0, on = N.relPend and true or nil } end
    if N.lootPassN then doc.lootPass = { n = N.lootPassN, late = N.lootPassLateN, own = N.lootOwnN, pop = N.lootPopN } end      -- i161: auto loots a holder kept the pad through
    -- (G is declared further down: the holder is read through the capture's own state())
    if N.lend and WC.capture and WC.capture.state and WC.capture.state().holder == N.lend then doc.lend = N.lend end
    -- who holds the controller (Home, 2026-09-30: to free a generic "pad:<room>" guest left holding for a room no
    -- longer on screen): "npc", a guest's id, or absent
    if WC.capture and WC.capture.state then doc.holder = WC.capture.state().holder end
    -- v21 (i161): the room suspended under the window that holds (v20's overlay, or its own loot window): the app keeps that room
    if WC.capture and WC.capture.state then doc.under = WC.capture.state().under end
    if N.capDoc then N.capDoc(doc) end      -- v18: b2 = what B is bound to (declared further down)
    -- v8: a room holds through this fight (Home: the room flashes red; `n` counts its "in combat" refusals: a pulse each)
    -- (G is declared further down: through state())
    if WC.capture and WC.capture.state then
        local st = WC.capture.state()
        if st.combat then doc.fight = { n = st.fightN or 0 } end
    end
    -- v9: while a room holds through a fight, EVERY leave the app makes is one tap on this cell (B is the leave by itself)
    if (doc.fight or (N.fight and N.holding and doc.combat)) and N.fc then doc.fightLeave = { row = N.fc.row, col = N.fc.col } end
    -- i147 (combat_nav Step 5c): the held window's OWN pre-aimed leave when it has one (a loot window opened mid-fight, an "npc" hold
    -- at the pull, the Map room's map): that tap closes the game window in the game's own code, whatever was aimed at the pull
    if doc.fightLeave and N.leaveFor then
        local lc = N.leaveFor()
        if lc then doc.fightLeave = lc end
    end
    -- the generic leave cell, whenever a room holds (in a fight it is the same cell as fightLeave)
    if N.leaveAim and doc.holder and doc.holder ~= "npc" then
        if not doc.combat then N.leaveAim() end
        if N.lc then doc.leave = { row = N.lc.row, col = N.lc.col } end
    end
    -- v11: a queued take (granted when the holder lets go; Home may show it)
    if N.wait then doc.wait = { ["for"] = N.wait.id } end
    -- v10: a take waiting for the app's ENTER tap
    if N.pend and N.ra then doc.enter = { row = N.ra.erow, col = N.ra.ecol, ["for"] = N.pend.id, n = N.pend.n } end
    -- i145 (combat_nav_design Step 3, the user 2026-11-11: "If I am in combat and press B I should be able to fully navigate everything
    -- like normal"): in a fight the document says who has the pad - fightMode "room" (the router delivers to us) or "game" - read back
    -- from the router's own wc-mode (the ENTER / LEAVE snippets write it; their post-hooks send this document), and the ENTER cell
    -- always, so the app's reconciler (PadOwnerSync) can take the pad for anything it shows and give it back at Home
    if N.fight and N.fightBackN then doc.fightBack = N.fightBackN end        -- i146: B at a held window's top level, in a fight
    -- i151 (the user, 2026-11-12: "ALL ROOMS SHOULD ALWAYS GO HOME WITH B EVEN IN COMBAT"): a room let go with B in this fight - the app goes
    -- Home (n counts the asks, who = the capture id that asked), and its reconciler taps the LEAVE there
    if doc.combat and N.fightHomeN then doc.fightHome = { n = N.fightHomeN, who = N.fightHomeWho } end
    if N.npcLeft and doc.combat then doc.npcLeft = true end                 -- i146: that window was left: it wants the pad no more
    if doc.combat and N.ra then
        local b1 = N.ra.btns and N.ra.btns[1]
        doc.fightMode = (b1 and TS(function() return b1:GetAttribute("wc-mode") end) == "room") and "room" or "game"
        doc.fightEnter = { row = N.ra.erow, col = N.ra.ecol }
        -- i148 (review): a fight that began in the game menu stays the game's to its end, the menu shown or not (PadMap stepped aside:
        -- the router's wc-mode routes nothing) - "game", no ENTER cell, and gmFight so the app's reconciler does not try
        if N.fightMenu then doc.fightMode, doc.fightEnter, doc.gmFight = "game", nil, true end
    end
    -- i152 (router-heal; the user, 2026-11-12: "I died and then my jump input just stopped working"): the router's own mode in AND out of
    -- a fight (read after N.armIdle's heal above), how many out-of-fight room modes were healed, and whether the player is dead - so the app
    -- can LEAVE an out-of-fight room mode itself (doc.routerLeave: no fight, no holder) and never ENTERs for a dead player's DEATH pop-up
    if N.routerDoc then N.routerDoc(doc) end      -- (F and G are declared further down)
    if N.leftDoc then N.leftDoc(doc) end          -- i203 (6)
    doc.modeFix = N.modeFixN or 0
    doc.dead = TB(function() return UnitIsDeadOrGhost("player") end) or nil
    -- i144 (the user's decision 1, 2026-11-11: the game menu "should be locked until the game menu closes"): the game menu was open at
    -- the pull, so the game has the pad for this fight (PadMap m134) - the bottom screen is locked while the menu still shows
    if N.fightMenu and doc.combat and TB(function() return _G.GameMenuFrame:IsShown() end) == true then doc.gmLock = true end
    if doc.holder == "npc" then
        doc.heal = HEAL.col             -- the app's self-heal cell, only while an "npc" hold exists
        if not doc.pad then doc.pad = padNow end   -- with no window in the document the app still needs the pad to tap it
    end
    if N.selSync then N.selSync() end
    if N.bar and (N.bar.want or N.bar.bound) then doc.sel = { want = N.bar.want or nil, on = N.bar.bound or nil, n = N.bar.n > 0 and N.bar.n or nil } end
    -- WHERE THE NEXT B LEADS (user, 2026-09-29: the Home button shows B whenever B would take the
    -- player Home). "home" | "back" | absent = the controller is not ours. A game dialog on top is
    -- answered by the game's own B first, and the screen then stays on its room: "back".
    if type(WC.bnextOf) == "function" then doc.bnext = WC.bnextOf() end
    if doc.proof then
        local p = doc.proof
        p.seen, p.trusted, p.bad = N.frameSeen or nil, N.trusted or nil, N.distrust
        if N.heardN > 0 then
            p.heard = {}
            for c in pairs(N.heard) do p.heard[#p.heard + 1] = c end
            table.sort(p.heard)
            -- which buttons the game uses as Shift / Ctrl / Alt: those are never listed, by design
            p.mods = { shift = TS(function() return GetCVar("GamePadEmulateShift") end),
                       ctrl = TS(function() return GetCVar("GamePadEmulateCtrl") end),
                       alt = TS(function() return GetCVar("GamePadEmulateAlt") end) }
        end
        -- the app needs the pad to tap `trust`, and no window is open to bring it
        if N.mode and not open and not (N.frameSeen or N.trusted or N.distrust) then doc.pad = padNow end
    end
    if N.mode then
        if open then doc.nav = N.build(doc) else N.sig = nil end
        doc.mode = true
    elseif not open then
        N.sig = nil
    end
    -- THE TOOLTIP (after the nav: the highlight of THIS window). The controller's highlight wins; else
    -- the finger's selection (N.look), for as long as its window is open.
    if doc.merchant or doc.quest or doc.trainer or doc.auction or doc.loot or doc.trade or doc.bank then
        local key = (N.holding and N.mode and N.cur and N.canLook(N.cur)) and N.cur or N.look
        -- the auction house: an item opened shows its tooltip without a cursor too (a finger opens it at once)
        if not key and doc.auction and AH.key then key = "ahbuy" end
        -- i167: the Sell tab draws no tooltip, and a finger's look kept from the Buy tab must not make X a hold-to-compare there (X is Post)
        if doc.auction and AH.tab == "sell" then key = nil end
        if key ~= N.tsKey then N.ts, N.tsKey = 0, key end
        -- i212: an item in the hand is being put down: no description over the slots meanwhile
        if doc.bank and BANK.hand and not doc.trade then key = nil end
        if key then doc.tip = N.tipOf(key) end
        -- i212: X is Purchase in the bank, so no hold-to-compare there
        if doc.bank and doc.tip and not doc.trade then doc.tip.cmp = nil end
        -- the loot window compares AUTOMATICALLY (X is Loot All there): hold-X belongs to the other windows
        N.tipCmp = (doc.tip and doc.tip.cmp and not doc.loot) and true or false
    else
        N.look = nil
    end
    if N.capCheck then N.capCheck() end      -- v13: a hold taken / let go inside the document's own sync
    if N.backSync then N.backSync() end      -- v14: B bound to the guest's back only while it closes a shown window
    return doc
end

-- ---------------------------------------------------------------- the census (read-only)
-- WHICH windows and dialogs this client really opens (user, 2026-09-28: every window is to come
-- to the bottom screen; the order follows what is used). Two secure hooks, which run AFTER the
-- game's own function and cannot change it, add 1 to a count in memory. Nothing is written per
-- event: the counts ride in the heartbeat's document, inside the flush the heartbeat makes anyway,
-- and only when a count changed. "p:" = a panel (ShowUIPanel), "d:" = a dialog (StaticPopup_Show).
local CENSUS_MAX, CENSUS_NAME = 60, 48
-- The log turns over and takes old documents with it (seen 2026-09-28: three minutes gone). So the
-- counts are sent again at every CENSUS_EVERY-th heartbeat, changed or not: bytes in a document
-- that is written anyway, never a flush of their own.
local CENSUS_EVERY = 8
local census = { n = 0, names = {}, dirty = false, dropped = 0, beats = 0 }
local function censusAdd(kind, name)
    name = PS(name)
    if not name or name == "" then return end
    local key = kind .. name:sub(1, CENSUS_NAME)
    if not census.names[key] then
        if census.n >= CENSUS_MAX then census.dropped = census.dropped + 1; return end
        census.n = census.n + 1
        census.names[key] = 0
    end
    census.names[key] = census.names[key] + 1
    census.dirty = true
end
if type(hooksecurefunc) == "function" then
    if type(ShowUIPanel) == "function" then
        pcall(hooksecurefunc, "ShowUIPanel", function(frame)
            pcall(function()
                if type(frame) == "table" and frame.GetName then censusAdd("p:", frame:GetName()) end
            end)
        end)
    end
    if type(StaticPopup_Show) == "function" then
        pcall(hooksecurefunc, "StaticPopup_Show", function(which)
            pcall(censusAdd, "d:", which)
            pcall(N.trd.askLog, which)                  -- i200 (issue 713): its name in the trade's log while a trade is open
        end)
    end
end

local beat = false          -- true while the heartbeat's document is built
local function emitNow(force)
    local doc = buildDoc()
    local counted = false
    if beat and census.n > 0 then
        census.beats = census.beats + 1
        counted = census.dirty or census.beats % CENSUS_EVERY == 0
    end
    if counted then
        doc.census = { n = census.names, dropped = census.dropped > 0 and census.dropped or nil }
    end
    local json = WC.encode(doc)
    if counted and type(json) == "string" then census.dirty = false end
    -- One follow-up look when the events and the frames disagree: it settles both a frame that
    -- showed late and a close event that never arrived. Once per event, so it cannot loop.
    if disagreed and recheckEv ~= ev then
        recheckEv = ev
        C_Timer.After(0.3, function() emitNow(false) end)
    end
    if json == lastJson and not force then return false end
    lastJson = json
    WC.send(json)
    WC.push()
    return true
end

-- Several events land in one frame (a gossip that hands over to a quest; a merchant that also
-- repairs): collect once, at the end of the frame.
local function emitSoon()
    if N.capCheck then N.capCheck() end      -- v13: tell the listeners at once when the holder changed (declared further down)
    if queued then return end
    queued = true
    C_Timer.After(0, function()
        queued = false
        emitNow(false)
    end)
end
LOOT.poke = function() N.n = N.n + 1; emitSoon() end     -- for LOOT.questFirst (declared above N and emitSoon)
N.trd.soon = function() emitSoon() end                    -- i199: for N.trd.e7Clicked (declared above emitSoon)
WC.interactPoke = function() N.n = N.n + 1; emitSoon() end   -- for the live aggro layer (Trail.lua): its iact cells come and go

-- ---------------------------------------------------------------- events

local function mark(slot, shown)
    ev = ev + 1
    if shown then shownAt[slot] = ev else hiddenAt[slot] = ev end
end

local ON = {
    GOSSIP_SHOW = function() mark("gossip", true) end,
    GOSSIP_CLOSED = function() mark("gossip", false) end,
    -- i143: a window another add-on already closed (inside this same event) is not opened
    QUEST_GREETING = function() questStage = "greeting"; if frameShown("quest") ~= false or not LOOT.questGone() then mark("quest", true) end end,
    QUEST_DETAIL = function(startItem) questStage = "detail"; LOOT.qStart = tonumber(startItem) or 0    -- i144: the item it began from
        -- i175: the offer remembered for the game's own Accept; a screen for another quest (or the game's, the offer back) goes
        local qid = TN(function() return GetQuestID() end)
        LOOT.qfLast = { id = qid, title = TS(function() return GetTitleText() end), npc = TS(function() return UnitName("npc") end),
                        at = TN(function() return GetTime() end) or 0 }
        if LOOT.QF.on and not LOOT.QF.wait and (LOOT.QF.via == "game" or LOOT.QF.qid ~= qid) then LOOT.qfClose() end
        if frameShown("quest") ~= false or not LOOT.questGone() then mark("quest", true) end end,
    QUEST_PROGRESS = function() questStage = "progress"; if frameShown("quest") ~= false or not LOOT.questGone() then mark("quest", true) end end,
    QUEST_COMPLETE = function() questStage = "complete"; if frameShown("quest") ~= false or not LOOT.questGone() then mark("quest", true) end end,
    QUEST_FINISHED = function()
        if LOOT.ms == "quest" then LOOT.full, LOOT.ms, LOOT.retry, LOOT.hold, LOOT.rare = false, nil, nil, nil, nil end
        LOOT.qStart = nil
        mark("quest", false)
        N.spk.later()
    end,
    QUEST_REMOVED = function() if LOOT.QF.wait then LOOT.qfLanded(true) end end,      -- i175: an abandon's answer
    MERCHANT_SHOW = function() mark("merchant", true) end,
    MERCHANT_CLOSED = function() mark("merchant", false) end,
    -- i170: the list can fill after the window shows (names arrive late): one look again; a press still on its way ends with the window
    TRAINER_SHOW = function() mark("trainer", true); N.ptw = nil; pcall(C_Timer.After, 0.5, emitSoon) end,
    TRAINER_CLOSED = function() if N.ptWant then N.ptDrop(nil) end; N.ptTaint = nil; mark("trainer", false) end,
    PET_STABLE_SHOW = function() mark("stable", true) end,
    PETITION_SHOW = function() mark("petition", true) end,
    PETITION_CLOSED = function() mark("petition", false) end,
    ITEM_TEXT_BEGIN = function() mark("book", true) end,
    ITEM_TEXT_CLOSED = function() mark("book", false) end,
    PET_STABLE_CLOSED = function() mark("stable", false) end,
    MAIL_SHOW = function() MAIL.open = nil; MAIL.all = nil; MAIL.only = nil; MAIL.tab, MAIL.pick = "inbox", false; mark("mail", true) end,
    -- i137: the trade window; TRADE_ACCEPT_UPDATE says who has accepted (1 / 0), any change in the trade sets both back to 0
    TRADE_SHOW = function()
        N.trd.acc, N.trd.tacc, N.trd.edit, N.trd.dest, N.trd.probed, N.trd.bs, N.trd.pick7 = 0, 0, nil, nil, nil, 0, nil
        N.trd.e7Done, N.trd.logN, N.trd.collWorst = nil, 0, nil   -- i199: the log's count starts again with each trade
        local mine, theirs = 0, 0
        for k = 1, N.trd.SLOTS do
            local p = R(function() return GetTradePlayerItemInfo(k) end)
            local t = R(function() return GetTradeTargetItemInfo(k) end)
            if p and PS(p[1]) then mine = mine + 1 end
            if t and PS(t[1]) then theirs = theirs + 1 end
        end
        N.trd.log("show", { mine = mine, theirs = theirs })
        mark("trade", true)
    end,
    TRADE_CLOSED = function()
        N.trd.log("closed", { acc = N.trd.acc, tacc = N.trd.tacc, e7 = N.trd.e7Done or nil })
        N.trd.acc, N.trd.tacc, N.trd.edit, N.trd.dest, N.trd.pick7 = 0, 0, nil, nil, nil
        N.trd.tgtLogWas, N.trd.tgtWas = nil, nil
        mark("trade", false)
        pcall(N.trd.e7Arm, true)                                -- i199: the enchant cells go back to no action
    end,
    TRADE_ACCEPT_UPDATE = function(p, t)
        N.trd.acc, N.trd.tacc = tonumber(p) or 0, tonumber(t) or 0
        N.trd.log("accept", { p = N.trd.acc, t = N.trd.tacc })
    end,
    -- i200 (issue 713): the game's own trade warnings, logged only (the game shows and answers its own pop-ups)
    TRADE_POTENTIAL_BIND_ENCHANT = function(a1) N.trd.gameLog("bind", a1) end,
    TRADE_POTENTIAL_REMOVE_TRANSMOG = function(a1) N.trd.gameLog("xmog", a1) end,
    TRADE_REPLACE_ENCHANT = function(a1) N.trd.gameLog("replace", a1) end,
    MAIL_CLOSED = function()
        MAIL.open, MAIL.pick = nil, false
        if N.kbd and N.kbd:match("^mail") then N.kbdClose() end
        if MAIL.status == "sending" or MAIL.status == "confirm" then MAIL.status = nil end
        mark("mail", false)
    end,
    -- f-inbox-send: the game's answers to SendMail
    MAIL_SEND_SUCCESS = function()
        if MAIL.status == "sending" or MAIL.status == "confirm" then MAIL.remember(MAIL.sendingTo) end      -- i178: a recent name
        MAIL.form = MAIL.blank()
        MAIL.status, MAIL.err = "sent", nil
    end,
    MAIL_FAILED = function()
        if MAIL.status == "sending" or MAIL.status == "confirm" then MAIL.status = "failed" end
    end,
    -- the game's own check before money / items go to a stranger (Blizzard_SecureTransferUI, the secure environment: its dialog is
    -- the game's, on the top screen, never ours to answer)
    SECURE_TRANSFER_CONFIRM_SEND_MAIL = function()
        if MAIL.status == "sending" then MAIL.status, MAIL.confirmAt = "confirm", TN(function() return GetTime() end) end
    end,
    AUCTION_HOUSE_SHOW = function()
        N.ahTipN = nil
        N.ahPeeked, N.ahPeekWant, N.ahPeekWait = {}, nil, nil       -- i185
        AH.path, AH.results, AH.key, AH.buy, AH.tab = {}, nil, nil, nil, "browse"
        AH.hold, AH.navIdent = nil, nil                             -- i186
        AH.sell, AH.cancel, AH.fav, AH.pick, AH.favWait = nil, nil, nil, nil, nil
        pcall(AH.hookWarn)
        pcall(AH.openFav)           -- i172b: with favourites the window opens on them, as the game's
        mark("auction", true)
    end,
    AUCTION_HOUSE_CLOSED = function()
        AH.buy, AH.sell, AH.cancel, AH.favWait = nil, nil, nil, nil
        AH.placed, AH.buyMsg, AH.requeryWait, AH.gone = nil, nil, nil, {}       -- i184
        mark("auction", false)
    end,
    -- i184: the game's answers to a listing's PlaceBid (the buy the player pressed): bought, or gone / refused
    AUCTION_HOUSE_PURCHASE_COMPLETED = function(auctionID) pcall(AH.buyDone, auctionID) end,
    AUCTION_HOUSE_SHOW_ERROR = function(err) pcall(AH.buyError, err) end,
    AUCTION_HOUSE_SHOW_NOTIFICATION = function(n)
        local E = type(Enum) == "table" and type(Enum.AuctionHouseNotification) == "table" and Enum.AuctionHouseNotification or {}
        local v = TN(function() return n end)
        if v ~= nil and v == E.AuctionWon then pcall(AH.buyDone, nil) end
    end,
    -- i172b: the opening Favorites search found the throttle busy: asked once more when it is ready (nothing else here)
    AUCTION_HOUSE_THROTTLED_SYSTEM_READY = function()
        if AH.favWait and AH.fav and not AH.results and not AH.key then AH.favWait = nil; pcall(AH.browse) end
        if AH.requeryWait then pcall(AH.requery) end          -- i184: the listings asked again once the throttle lets it
        if N.ahPeekWait then pcall(N.ahPeekGo) end            -- i185: a gear result's listings (its stats), once the throttle lets it
    end,
    -- 1.0.9: a post the game took (its own "Auction created."), refused, or an auction cancelled
    AUCTION_HOUSE_AUCTION_CREATED = function() pcall(AH.posted) end,
    AUCTION_HOUSE_POST_ERROR = function() pcall(AH.postFailed) end,
    AUCTION_CANCELED = function()
        AH.cancel = nil
        if AH.tab == "owned" then CALL(function() C_AuctionHouse.QueryOwnedAuctions(AH.sortList("owned")) end) end
    end,
    TAXIMAP_OPENED = function() mark("taxi", true) end,
    START_LOOT_ROLL = function() if type(WC.dialogs) == "table" then pcall(WC.dialogs.look) end end,
    CANCEL_LOOT_ROLL = function() if type(WC.dialogs) == "table" then pcall(WC.dialogs.look) end end,
    CANCEL_ALL_LOOT_ROLLS = function() if type(WC.dialogs) == "table" then pcall(WC.dialogs.look) end end,
    TAXIMAP_CLOSED = function() mark("taxi", false) end,
    BANKFRAME_OPENED = function() BANK.page, BANK.hand, BANK.box, BANK.acct = 1, nil, false, false; mark("bank", true) end,
    BANKFRAME_CLOSED = function() BANK.hand, BANK.box = nil, false; mark("bank", false); if BANK.arm then BANK.arm() end end,
    LOOT_OPENED = function(autoLoot)
        if N.lootHook then N.lootHook() end     -- a LootFrame the client made after this file loaded (the hook is once)
        -- i161: the game's own word that Auto Loot takes this window (lootdocumentation.lua; lootframe.lua reads it the same way)
        -- (review of i161: LOOT.auto is Make Space's auto-loot FUNCTION; the flag is LOOT.autoOn, never that name)
        LOOT.autoOn = TB(function() return autoLoot end) == true
        N.lootPassAt, N.lootPassOwn, N.lootNoPass = nil, nil, nil     -- i181
        LOOT.full, LOOT.bind, LOOT.running, LOOT.hold, LOOT.rare = false, false, false, nil, nil
        LOOT.try, LOOT.want = nil, nil
        mark("loot", true)
        -- the game's panel fade-in runs after our alpha 0: a document once it has finished puts it back (N.hide, STICKY)
        pcall(C_Timer.After, 0.35, emitSoon)
        pcall(C_Timer.After, 0.8, emitSoon)
    end,
    LOOT_CLOSED = function()
        LOOT.autoOn, N.lootPassAt = nil, nil    -- i161
        N.lootPassOwn, N.lootNoPass = nil, nil  -- i181
        LOOT.full, LOOT.bind, LOOT.running, LOOT.hold, LOOT.rare = false, false, false, nil, nil
        LOOT.try, LOOT.want = nil, nil
        if N.lootDiag then N.lootDiag.by, N.lootDiag.no = nil, nil end
        mark("loot", false)
    end,
    -- a bind-on-pickup item asks first (the game's dialog, mirrored): Loot All stops there
    LOOT_BIND_CONFIRM = function() LOOT.bind = true end,
    -- f-loot-feedback (the user, 15 Oct: "flashing the Item and sparkling away"): the game's own word that a slot was TAKEN. The app's
    -- sparkle plays for exactly these slots (doc.lootGone), never for a window closed with B or walked away from
    LOOT_SLOT_CLEARED = function(slot)
        local i = TN(function() return slot end)
        if not i then return end
        LOOT.goneN = (LOOT.goneN or 0) + 1
        LOOT.gone = LOOT.gone or {}
        LOOT.gone[#LOOT.gone + 1] = { i = i, at = TN(function() return GetTime() end) or 0 }
    end,
    UI_ERROR_MESSAGE = function(_, msg)
        -- i184: the game's own red "Item not found." right after a listing's PlaceBid: someone else bought it first
        if AH.placed then
            local m = TS(function() return msg end)
            if m and m ~= "" and m == TS(function() return ERR_ITEM_NOT_FOUND end) then pcall(AH.buyGone) end
        end
        if MAIL.status == "sending" or MAIL.status == "failed" then
            local m = TS(function() return msg end)
            if m and m ~= "" then MAIL.err = m; MAIL.status = "failed" end
        end
        -- i175: the game's "Your quest log is full." (its own Accept, or ours with a count that did not see it): the screen to abandon
        -- one, for the quest last offered (its window is usually gone by now)
        local qmsg = TS(function() return msg end)
        if qmsg and N.mode and not LOOT.QF.on and qmsg == (TS(function() return ERR_QUEST_LOG_FULL end) or LOOT.QF_FULLMSG) then
            local lo = LOOT.qfLast
            local t = TN(function() return GetTime() end) or 0
            if lo and t - lo.at <= 30 then LOOT.qfOpen("game", lo.id, lo.title, lo.npc) else LOOT.qfOpen("game", nil, nil, nil) end
            N.qtry = nil
        end
        -- the game's "Inventory is full" while its loot window is open: the make-space screen (user: "By itself")
        local full = msg ~= nil and msg == TS(function() return ERR_INV_FULL end)
        if full and shownAt.loot > hiddenAt.loot and not LOOT.top() then
            LOOT.full, LOOT.ms = true, nil
            LOOT.want = LOOT.try            -- the item that did not fit (none known: the first item left, at the delete)
        elseif full and isOpen("quest") and N.qtry and (TN(function() return GetTime() end) or 0) - N.qtry.at <= 2 then
            -- a quest giver's item does not fit: Make Space for the quest, then the same accept / reward again
            local t = N.qtry
            local rt = { cmd = t.cmd, a = t.a, c = t.c, title = TS(function() return GetTitleText() end) }
            if t.cmd == "reward" and t.c and t.c > 0 then
                rt.name = TS(function() return (GetQuestItemInfo("choice", t.c)) end)
                local r = R(function() return GetQuestItemInfo("choice", t.c) end)
                rt.icon, rt.count, rt.q = r and PN(r[2]), r and PN(r[3]), r and PN(r[4])
            end
            LOOT.full, LOOT.ms, LOOT.retry, LOOT.hold, LOOT.rare = true, "quest", rt, nil, nil
            N.qtry = nil
            N.n = N.n + 1
            emitSoon()
        end
    end,
    -- the game's own total for a commodity purchase: the purchase is armed with it
    COMMODITY_PRICE_UPDATED = function(unit, total)
        if AH.buy and AH.buy.kind == "commodity" and AH.buy.waiting then
            AH.buy.unit, AH.buy.total = PN(unit), PN(total)
            AH.buy.waiting, AH.buy.armedAt = nil, TN(function() return GetTime() end)
        end
    end,
    COMMODITY_PURCHASE_SUCCEEDED = function() pcall(AH.bought) end,
    COMMODITY_PURCHASE_FAILED = function()
        AH.buy = nil
        pcall(AH.holdKeep)                  -- i186
        -- i184: the game refused (the price tiers moved: someone bought first): said, and the tiers asked again
        AH.buyMsg = { ok = false, words = "The game did not buy it", t = TN(function() return GetTime() end) or 0 }
        pcall(AH.requery)
    end,
}
-- Content refreshes: these change what an OPEN window shows, and are ignored otherwise.
-- GET_ITEM_INFO_RECEIVED fires constantly all over the game, so this gate matters.
local REFRESH = {
    "GOSSIP_OPTIONS_REFRESHED", "ITEM_TEXT_READY", "QUEST_ITEM_UPDATE", "MERCHANT_UPDATE", "BAG_UPDATE_DELAYED",
    "UPDATE_INVENTORY_DURABILITY", "PLAYER_MONEY", "GET_ITEM_INFO_RECEIVED",
    "PLAYER_INTERACTION_MANAGER_FRAME_HIDE", "TRAINER_UPDATE", "PET_STABLE_UPDATE", "MAIL_INBOX_UPDATE",
    -- i170: what else changes an open trainer's list: the game's selection, a service's name arriving late, the pet's points, a
    -- spell the pet (or the player) just learned
    "TRAINER_DESCRIPTION_UPDATE", "TRAINER_SERVICE_INFO_NAME_UPDATE", "UNIT_PET_TRAINING_POINTS", "SPELLS_CHANGED",
    "AUCTION_HOUSE_BROWSE_RESULTS_UPDATED", "AUCTION_HOUSE_BROWSE_RESULTS_ADDED", "COMMODITY_SEARCH_RESULTS_UPDATED",
    "PLAYERBANKSLOTS_CHANGED", "BANK_TABS_CHANGED", "LOOT_SLOT_CLEARED", "LOOT_SLOT_CHANGED", "MAIL_SEND_INFO_UPDATE",
    "ITEM_SEARCH_RESULTS_UPDATED", "OWNED_AUCTIONS_UPDATED", "ITEM_KEY_ITEM_INFO_RECEIVED", "AUCTION_HOUSE_THROTTLED_SYSTEM_READY",
    "AUCTION_HOUSE_FAVORITES_UPDATED",      -- i172: a star turned (ours or the game's): the stars drawn again
    "TRADE_PLAYER_ITEM_CHANGED", "TRADE_TARGET_ITEM_CHANGED", "TRADE_MONEY_CHANGED", "PLAYER_TRADE_MONEY", "TRADE_UPDATE",
    "CURRENCY_DISPLAY_UPDATE",              -- i194: a vendor's currency cost paid: what the player has, drawn again
    "CURRENT_SPELL_CAST_CHANGED",           -- i199: a spell starts / stops waiting for its target (the trade's seventh slot arms)
}

local OPENS = {
    GOSSIP_SHOW = "gossip", QUEST_GREETING = "quest", QUEST_DETAIL = "quest", QUEST_PROGRESS = "quest",
    QUEST_COMPLETE = "quest", MERCHANT_SHOW = "merchant", TRAINER_SHOW = "trainer", PET_STABLE_SHOW = "stable", MAIL_SHOW = "mail", AUCTION_HOUSE_SHOW = "auction",
    TAXIMAP_OPENED = "taxi", BANKFRAME_OPENED = "bank", LOOT_OPENED = "loot", PETITION_SHOW = "petition", ITEM_TEXT_BEGIN = "book",
    TRADE_SHOW = "trade",
}

local f = CreateFrame("Frame")
f:SetScript("OnEvent", function(_, event, ...)
    N.busy = nil                -- the game answered: a press-wait ends (see navRun)
    local h = ON[event]
    if h then
        h(...)
        -- a window opening: the game draws it within this very event, the document comes a frame later
        local slot = OPENS[event]
        if slot and N.early then N.early(slot) end
        emitSoon()
        return
    end
    if event == "PLAYER_MONEY" and N.watchMoney then N.watchMoney() end
    if event == "BAG_UPDATE_DELAYED" and N.trd and N.trd.ltClear then N.trd.ltClear() end     -- i194: the loot-trade lines read again
    if anyOpenByEvent() or lastJson == nil then emitSoon() end
end)

local missing = {}
local WANT = {}
for e in pairs(ON) do WANT[#WANT + 1] = e end
for _, e in ipairs(REFRESH) do WANT[#WANT + 1] = e end
table.sort(WANT)
for _, e in ipairs(WANT) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
if #missing > 0 then
    pcall(function() WC.send(WC.encode({ type = "cap", addon = "interact", missingEvents = missing })) end)
end

-- Ride the core heartbeat (15 s): re-send even when unchanged, so the app gets the pop-up back
-- after the log rotates and drops a stale one if a close was ever missed. Our line is written
-- inside the heartbeat's own frame, so it goes out in the same pad burst: no extra flush.
if type(hooksecurefunc) == "function" and type(WC.snapshot) == "function" then
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "interact", function(reason)
        if reason == "heartbeat" then
            beat = true
            pcall(emitNow, true)
            beat = false
        end
    end)
end

-- ---------------------------------------------------------------- actions (/wci)

-- Pad taps answer on the wire only; the app shows the result. Slash commands also answer in chat.
local quiet = false

local function ack(cmd, ok, why, n)
    WC.send(WC.encode({ type = "interactack", iv = IV, cmd = cmd, ok = ok and true or false, why = why, n = n }))
    WC.push()
    if not ok and not quiet then say("|cffff5555/wci " .. cmd .. ": " .. tostring(why) .. "|r") end
end

local function has(list, id)
    for _, e in ipairs(list or {}) do if e.id == id then return true end end
    return false
end

-- Every action returns ok, why. `why` is a short reason shown on the bottom screen when refused.
local ACT = {}

local function run(fn)
    LOOT.ranGame = true         -- a GAME call was made (the press-wait gate in navRun counts only these; LOOT: N is declared below)
    if CALL(fn) then return true end
    return false, "the game call failed"
end

-- /wci opt <gossipOptionID>
function ACT.opt(a)
    local id = tonumber(a)
    if not id then return false, "no option id" end
    if not isOpen("gossip") then return false, "no gossip open" end
    if not has(collectGossip().options, id) then return false, "option not offered" end
    return run(function() C_GossipInfo.SelectOption(id) end)
end

-- /wci take <questID>     a quest offered in a gossip list
function ACT.take(a)
    local id = tonumber(a)
    if not id then return false, "no quest id" end
    if not isOpen("gossip") then return false, "no gossip open" end
    if not has(collectGossip().available, id) then return false, "quest not offered" end
    return run(function() C_GossipInfo.SelectAvailableQuest(id) end)
end

-- /wci turnin <questID>   a quest in progress, listed in a gossip list
function ACT.turnin(a)
    local id = tonumber(a)
    if not id then return false, "no quest id" end
    if not isOpen("gossip") then return false, "no gossip open" end
    if not has(collectGossip().active, id) then return false, "quest not listed" end
    return run(function() C_GossipInfo.SelectActiveQuest(id) end)
end

-- /wci pick avail|active <index>   an old-style quest greeting list
function ACT.pick(which, a)
    local i = tonumber(a)
    if not i then return false, "no index" end
    if not (isOpen("quest") and questStage == "greeting") then return false, "no quest list open" end
    local q = collectQuest()
    if which == "avail" and q.available[i] then
        return run(function() SelectAvailableQuest(i) end)
    elseif which == "active" and q.active[i] then
        return run(function() SelectActiveQuest(i) end)
    end
    return false, "not in the list"
end

-- The quest actions all answer the quest frame, so they share one guard: the stage must match and
-- the open quest must be the one the tap was made on.
local function questGuard(stage, a)
    local id = tonumber(a)
    if not id then return nil, "no quest id" end
    if not (isOpen("quest") and questStage == stage) then return nil, "no " .. stage .. " open" end
    if TN(function() return GetQuestID() end) ~= id then return nil, "a different quest is open" end
    return id
end

-- /wci accept <questID> [anyway]
-- WITH COMPLETELY FULL BAGS (the user, 2026-10-05: "Make space first"): Make Space opens before the game is asked (the game
-- cannot say whether the quest hands out an item, and it closes its window at once); after the delete the quest is accepted;
-- B there = accept anyway (a quest that gives nothing).
-- i144 (the user, 2026-11-11: "Accepting that quest with a full bag asked me to delete an Item but I didn't actually need more space"):
-- only when the quest may hand out an item (LOOT.acceptNeedsRoom: not one begun from a bag item, not one QuestieDB says gives nothing).
function ACT.accept(a, anyway)
    local id, why = questGuard("detail", a)
    if not id then return false, why end
    -- i175: THE QUEST LOG FULL: the screen to abandon one opens before the game is asked (it would close its window and refuse)
    if not TB(function() return QuestGetAutoAccept() end) and LOOT.qfLogFull() then
        return LOOT.qfOpen("ours", id, TS(function() return GetTitleText() end), TS(function() return UnitName("npc") end))
    end
    if anyway ~= "anyway" and not TB(function() return QuestGetAutoAccept() end) and LOOT.freeGeneral() == 0
       and LOOT.acceptNeedsRoom(id) then
        return LOOT.questFirst({ cmd = "accept", a = a, anyway = true, title = TS(function() return GetTitleText() end) })
    end
    if TB(function() return QuestGetAutoAccept() end) then
        -- already in the log; the game's own button just closes the frame
        return run(function() CloseQuest() end)
    end
    N.qtry = { cmd = "accept", a = a, at = TN(function() return GetTime() end) or 0 }
    N.spk.stop("accept")
    return run(function() AcceptQuest() end)
end

-- i175: the offer accepted again once the abandoned quest left the log (LOOT.qfLanded), answered as a tap's would be
LOOT.retryAccept = function(qid)
    local ok, why = ACT.accept(tostring(qid))
    ack("accept " .. tostring(qid), ok, why)
end
-- /wci qfdel <questID>   QUEST LOG FULL (i176): abandon that quest - the end of a full hold (A held HOLD_SECONDS on its row, or a finger's
-- 1 s hold in the app); LOOT.qfAbandon's guards (in the log, the game lets it go, not in a fight, the abandon slot holds exactly it)
function ACT.qfdel(a) return LOOT.qfAbandon(tonumber(a)) end
-- /wci qfback   the screen's Back / Okay: closed, the offer (if any) as it was
function ACT.qfback() LOOT.qfClose(); return true end

-- /wci decline <questID>
function ACT.decline(a)
    local id, why = questGuard("detail", a)
    if not id then return false, why end
    N.spk.stop("decline")
    return run(function() DeclineQuest() end)
end

-- /wci continue <questID>   the "bring me the items" page -> the reward page
function ACT.continue(a)
    local id, why = questGuard("progress", a)
    if not id then return false, why end
    if not TB(function() return IsQuestCompletable() end) then return false, "not complete yet" end
    return run(function() CompleteQuest() end)
end

-- /wci reward <questID> [choice]   finish the turn-in, taking reward <choice>
function ACT.reward(a, c, freed)
    local id, why = questGuard("complete", a)
    if not id then return false, why end
    local n = TN(function() return GetNumQuestChoices() end) or 0
    local choice = tonumber(c)
    if n == 1 then choice = choice or 1 end
    if n > 1 and not (choice and choice >= 1 and choice <= n) then return false, "pick a reward" end
    if n == 0 then choice = 0 end
    -- the reward's items must fit FIRST: the fixed rewards plus the chosen one, against the free general slots
    local need = (TN(function() return GetNumQuestRewards() end) or 0) + ((choice and choice > 0) and 1 or 0)
    -- the slot just deleted counts as free while the game is still emptying it (exactly once: only if it still holds an item)
    if need > 0 and LOOT.roomNow((freed == "freed") and LOOT.freedAt or nil) < need then
        local rt = { cmd = "reward", a = a, c = choice, need = need, title = TS(function() return GetTitleText() end) }
        local kind, ix = (choice and choice > 0) and "choice" or "reward", (choice and choice > 0) and choice or 1
        local r = R(function() return GetQuestItemInfo(kind, ix) end)
        rt.name, rt.icon, rt.count, rt.q = r and PS(r[1]), r and PN(r[2]), r and PN(r[3]), r and PN(r[4])
        -- EVERY item the reward hands out (the user, 10-06: with 2 rewards it "only looked like it was making space for a
        -- single item"): the fixed rewards, then the chosen one; the app shows them all with "<free> of <need> slots free"
        rt.items = {}
        local function add(k, i)
            local ri = R(function() return GetQuestItemInfo(k, i) end)
            if ri then rt.items[#rt.items + 1] = { name = PS(ri[1]), icon = PN(ri[2]), count = PN(ri[3]), q = PN(ri[4]) } end
        end
        for i = 1, (TN(function() return GetNumQuestRewards() end) or 0) do add("reward", i) end
        if choice and choice > 0 then add("choice", choice) end
        return LOOT.questFirst(rt)
    end
    N.qtry = { cmd = "reward", a = a, c = choice, at = TN(function() return GetTime() end) or 0 }
    return run(function() GetQuestReward(choice) end)
end

-- the app's tap after a load: "the frame heard the controller on this game build before"
function ACT.trust()
    if N.distrust then return false, "not trusted: " .. tostring(N.distrust) end
    N.trusted = true
    N.proofKeep(true)                           -- i203: the next load has it from its hello on
    if N.guestHide then N.guestHide() end       -- i203: a room that holds already: its game window goes dark now, not at the next room
    if N.capCheck then N.capCheck() end         -- i203 (5): the rooms' open cells are armed
    return true
end

-- /wci loottop on|off   r-loot-on-top (Home > Settings): the game keeps its own loot window on the top screen. Turned on while our
-- loot pop-up is up, every alpha we set goes back at once (the game's window shows again); the next document lets the controller go.
function ACT.loottop(a)
    if a ~= "on" and a ~= "off" then return false, "on or off" end
    if type(WowCompanionDB) ~= "table" then WowCompanionDB = {} end      -- the table is everyone's: only the one key is ours
    local was = LOOT.top()
    WowCompanionDB.lootTop = (a == "on")
    if WowCompanionDB.lootTop and not was then
        LOOT.full, LOOT.bind, LOOT.running, LOOT.hold, LOOT.rare = false, false, false, nil, nil
        if shownAt.loot > hiddenAt.loot then N.unhide() end
    end
    N.n = N.n + 1
    emitSoon()
    return true
end

-- /wci ag <0..7|p1|p2|clr|qm>   the live aggro layer's picks (Trail.lua WC.live.tap)
function ACT.ag(a)
    if type(WC.live) ~= "table" or type(WC.live.tap) ~= "function" then return false, "no live layer in this add-on set" end
    local ok, why = WC.live.tap(a)
    return ok ~= false, why
end

-- /wci compass on|off   the compass bar (Trail.lua): the player's choice, kept in WowCompanionDB.compass (our own saved data)
function ACT.compass(a)
    if a ~= "on" and a ~= "off" and a ~= "camon" and a ~= "camoff" then return false, "on, off, camon or camoff" end
    if type(WC.compass) ~= "table" then return false, "no compass in this add-on set" end
    if a == "camon" or a == "camoff" then
        if type(WC.compass.setCam) ~= "function" then return false, "no camera mode in this add-on set" end
        WC.compass.setCam(a == "camon")
    else
        WC.compass.set(a == "on")
    end
    N.n = N.n + 1
    emitSoon()
    return true
end

-- /wci rings on|off   ar1: the aggro rings on the ground (Trail.lua's WC.rings)
function ACT.rings(a)
    if a ~= "on" and a ~= "off" then return false, "on or off" end
    if type(WC.rings) ~= "table" or type(WC.rings.set) ~= "function" then return false, "no aggro rings in this add-on set" end
    WC.rings.set(a == "on")
    N.n = N.n + 1
    emitSoon()
    return true
end

-- /wci tips on|off   tt1: the game's tooltips hidden on the top screen (alpha only; Trail.lua's WC.tips)
function ACT.tips(a)
    if a ~= "on" and a ~= "off" then return false, "on or off" end
    if type(WC.tips) ~= "table" or type(WC.tips.set) ~= "function" then return false, "no tooltip switch in this add-on set" end
    WC.tips.set(a == "on")
    N.n = N.n + 1
    emitSoon()
    return true
end

-- /wci sel on|off   capture v5: the bar's Select listener (Home's bar selector); see N.selSync
function ACT.sel(a)
    if a ~= "on" and a ~= "off" then return false, "on or off" end
    N.bar.want = (a == "on")
    if N.selSync then N.selSync() end
    emitSoon()
    return true
end

-- /wci loot <slot>   the game's LootSlot: ONE game action (a bind-on-pickup item asks first: the game's dialog, mirrored)
function ACT.loot(a)
    local i = tonumber(a)
    if not (i and isOpen("loot")) then return false, "no loot window open" end
    local r = R(function() return GetLootSlotInfo(i) end)
    if not (r and (real(r[2]) or PB(r[10]))) then return false, "already looted" end
    if PB(r[6]) then return false, "locked" end
    LOOT.try = i
    return run(function() LootSlot(i) end)
end

-- THE AUTO-LOOT AFTER THE DELETE (the user, 2026-10-02: "Yes, loot it automatically and close"; their exception to one press =
-- one game action, like Loot All: one hold = the delete + this one LootSlot). The item that did not fit (LOOT.want; else the first
-- real item left) goes into the slot just freed, the only free one, and the app flies it there (LOOT.landing). The game closes
-- its loot window itself when that was the last item; else the compact window comes back (no B, no second Loot).
function LOOT.auto(bag, sl)
    if LOOT.ms == "craft" then
        -- i182: THE CRAFT'S MAKE SPACE. A slot was freed: room for the craft's result now -> Make Space ends ("room") and the room shows
        -- the recipe with Create ready. NEVER the craft itself: CraftRecipe is a protected cast, one hardware press each (the player's A)
        local rt = LOOT.retry
        if rt then
            rt.freed = rt.freed or {}
            rt.freed[#rt.freed + 1] = { bag = bag, slot = sl }
        end
        if rt and LOOT.roomNow(rt.freed) < (rt.need or 1) then LOOT.hold = nil; emitSoon(); return end
        LOOT.craftEnd("room")
        return
    end
    if LOOT.ms == "quest" then
        -- the quest: the same accept / reward again, once (the user's exception); a new "full" opens Make Space again
        local rt = LOOT.retry
        if rt then
            rt.freed = rt.freed or {}
            rt.freed[#rt.freed + 1] = { bag = bag, slot = sl }
        end
        -- LOOTWIN 9: a reward of several items with room for only some of them: Make Space stays up (the freed tile keeps its
        -- gold rim, the next card its tick); nothing is retried and nothing flies before there is room for all
        if rt and rt.cmd == "reward" and rt.need and isOpen("quest") and LOOT.roomNow(rt.freed) < rt.need then
            LOOT.hold = nil
            emitSoon()
            return
        end
        LOOT.full, LOOT.hold, LOOT.ms, LOOT.retry = false, nil, nil, nil
        if rt and isOpen("quest") then
            if rt.icon then
                LOOT.landN = LOOT.landN + 1
                LOOT.landing = { n = LOOT.landN, from = -1, bag = bag, slot = sl, icon = rt.icon, name = rt.name, count = rt.count,
                                 q = rt.q, quest = true, last = true, at = TN(function() return GetTime() end) or 0,
                                 items = (rt.items and #rt.items > 1) and rt.items or nil,
                                 tiles = (rt.items and #rt.items > 1) and rt.freed or nil }
            end
            -- the slot just freed is still being emptied by the game: the retry counts it as free (accept: anyway; reward: +1)
            local ok, why
            LOOT.freedAt = rt.freed
            if rt.cmd == "accept" then ok, why = ACT.accept(rt.a, "anyway")
            else ok, why = ACT.reward(rt.a, rt.c, "freed") end
            LOOT.freedAt = nil
            if not ok then ack(rt.cmd, false, why) end
        end
        emitSoon()
        return
    end
    LOOT.full, LOOT.hold = false, nil
    if not isOpen("loot") then emitSoon(); return end
    local n = TN(function() return GetNumLootItems() end) or 0
    local left, pick, first = 0, nil, nil
    for i = 1, math.min(n, LOOT_MAX) do
        local r = R(function() return GetLootSlotInfo(i) end)
        if r and (real(r[2]) or PB(r[10])) then
            left = left + 1
            if not PB(r[10]) and not PB(r[6]) then
                first = first or i
                if i == LOOT.want then pick = i end
            end
        end
    end
    pick = pick or first
    if not pick then emitSoon(); return end
    local r = R(function() return GetLootSlotInfo(pick) end)
    LOOT.landN = LOOT.landN + 1
    LOOT.landing = { n = LOOT.landN, from = pick, bag = bag, slot = sl, icon = PN(r and r[1]), name = PS(r and r[2]),
                     count = PN(r and r[3]), q = PN(r and r[5]), last = (left <= 1) or nil,
                     at = TN(function() return GetTime() end) or 0 }
    LOOT.try, LOOT.want = pick, nil
    CALL(function() LootSlot(pick) end)
    emitSoon()
end

-- /wci lootdel <bag> <slot> <itemID> [rare]   MAKE SPACE: ONE delete, after the hold (and for blue / purple the box's Yes);
-- Bags' own WC.bagsDestroy (its guards: the item still there, not in combat, nothing on the cursor, legendary refused)
function ACT.lootdel(a, b, c, d)
    LOOT.rare = nil
    if not LOOT.on() then return false, "no make-space screen" end
    if not DELETE_ON then return false, "deleting waits for the test that proves it works here" end
    if type(WC.bagsDestroy) ~= "function" then return false, "the bags addon is too old" end
    local bag, sl, id = tonumber(a), tonumber(b), tonumber(c)
    if not (bag and sl and id) then return false, "no item" end
    local t0 = TN(function() return GetTime() end) or 0
    local ok, why = WC.bagsDestroy(bag, sl, id, d == "rare")
    local fw = LOOT.FILL.watch
    if fw and fw.bag == bag and fw.slot == sl and fw.ok == nil then fw.ok, fw.why = ok and true or false, why end   -- i189
    -- THE GAME DELETES A MOMENT LATER (the user, 2026-10-02: "the item vanishes and it says refused"): Bags checks the slot in
    -- the same instant and answers "refused" for a delete still on its way. So "refused" is re-checked 0.6 s later: the slot
    -- empty = done (the loot window comes back); still there = said then, plainly.
    if not ok and why == "refused" then
        pcall(C_Timer.After, 0.6, function()
            local okI, it = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
            local still = okI and type(it) == "table" and TN(function() return it.itemID end) == id
            if still then
                -- i193: WHY, in the game's own word when it gave one (fix/bags-hold-delete: the user on test 1636 read "the game kept that
                -- item" for every try - the game had BLOCKED the delete each time). The full command, so the app brings that item's tile back
                local bk = LOOT.lastBlock
                local blocked = bk and bk.at >= t0 and tostring(bk.fn):find("DeleteCursorItem", 1, true)
                ack("lootdel " .. bag .. " " .. sl .. " " .. id, false,
                    blocked and ("the game blocked the delete (" .. bk.ev .. ")") or "the game kept that item")
            elseif LOOT.full then
                LOOT.auto(bag, sl)
            end
        end)
        return true
    end
    -- a slot is free: the wanted item goes into it (then the loot window comes back, or closes when it was the last)
    if ok then LOOT.auto(bag, sl) end
    return ok, why
end

-- /wci lootfill   i189 THE TEST BUILD'S FIRE-AT-FILL SWITCH (the user on test 1610, the item delete: "it like charges the bar and then it
-- looks like nothing happens and then does it deleting after like a second of nothing"; their pick: "Test fire-at-fill on the Thor"). Only
-- the app's TEST build taps this cell (MakeSpaceFill.kt). i193: on, Make Space's hold only LOGS its fill and its release's delete
-- (LOOT.msPad; the fire at the fill was blocked on the Thor: the delete stays on A's key-up in every build).
-- In memory only, never saved: a /reload is off again (the test app taps it again). No game call
function ACT.lootfill()
    if not LOOT.on() then return false, "no make-space screen" end
    if not LOOT.FILL.on then LOOT.FILL.on = true; LOOT.fillLog("switch on (the test build's cell)") end
    emitSoon()
    return true
end
-- one "WCPROBE FILL" log line (the app logs wcprobe documents in a test build only: logcat tag WCPROBE)
function LOOT.fillLog(w)
    pcall(function() WC.send(WC.encode({ type = "wcprobe", w = "WCPROBE FILL " .. tostring(w), t = GetTime() })); if WC.push then WC.push() end end)
end
-- the game's own refusal words while a fire-at-fill waits for its answer (ADDON_ACTION_BLOCKED / _FORBIDDEN: the addon, the function)
function LOOT.fillEvent(event, a, b)
    -- i193: the last one, always (ACT.lootdel names it to the player when its delete stayed)
    LOOT.lastBlock = { at = TN(function() return GetTime() end) or 0, ev = tostring(event), fn = tostring(b) }
    local w = LOOT.FILL.watch
    if w and not w.done then w.blocked = (w.blocked and (w.blocked .. "; ") or "") .. tostring(event) .. " " .. tostring(a) .. " " .. tostring(b) end
end
pcall(function()
    local f = CreateFrame("Frame")
    f:RegisterEvent("ADDON_ACTION_BLOCKED")
    f:RegisterEvent("ADDON_ACTION_FORBIDDEN")
    f:SetScript("OnEvent", function(_, event, a, b) LOOT.fillEvent(event, a, b) end)
end)
-- the item on the cursor now (kind "item"), or nil
function LOOT.fillCursor()
    local ok, kind, cid = CALL(function() return GetCursorInfo() end)
    if ok and kind == "item" then return cid or true end
    local ok2, busy = CALL(function() return CursorHasItem() end)
    return (ok2 and busy == true) or nil
end
-- the fire's answer, FILL_CHECK after it (Bags confirms a delete at the next bag update, 1.5 s at most): destroyed, or refused - the
-- item back in its slot, never left on the cursor (cleared here when a pick-up held it)
LOOT.FILL_CHECK = 1.7
function LOOT.fillAnswer(w)
    if w.done then return end
    w.done = true
    if LOOT.FILL.watch == w then LOOT.FILL.watch = nil end
    local cleared = false
    if LOOT.fillCursor() then CALL(function() return ClearCursor() end); cleared = true end
    local okI, it = CALL(function() return C_Container.GetContainerItemInfo(w.bag, w.slot) end)
    local still = okI and type(it) == "table" and TN(function() return it.itemID end) == w.id
    local where = "bag " .. w.bag .. " " .. w.slot .. " item " .. w.id
    if not still and not cleared then
        LOOT.fillLog("destroyed " .. where .. (w.blocked and (" (game said: " .. w.blocked .. ")") or ""))
    else
        LOOT.fillLog("refused " .. where .. ": " .. tostring(w.why or (w.ok and "said yes, item still there" or "no answer"))
            .. (w.blocked and ("; game said: " .. w.blocked) or "; no blocked/forbidden event")
            .. (cleared and "; cursor cleared, item back in the bag" or "; item in the bag, cursor clear"))
    end
end
-- i193 (fix/bags-hold-delete) THE DELETE RUNS ON A's KEY-UP, NEVER AT THE FILL. i189 deleted at the fill from that press's C_Timer; on
-- test 1636 every try was BLOCKED ("WCPROBE FILL fired-at-fill ... (A still held)", then "WowCompanion blocked: DeleteCursorItem()",
-- ADDON_ACTION_BLOCKED; the user: "I keeps saying the game kept thay item"): a timer is no hardware event, and this client wants one for
-- DeleteCursorItem. A's key-up IS one (padGrab's OnGamePadButtonUp / the binding's up edge: the path test 1610 deleted through, the user:
-- "then does it deleting"), so the hold's release runs the delete, inside that edge: ONE hardware press = ONE protected action. The
-- fill itself makes no game call. With the test build's switch on (LOOT.FILL.on, now the probe's logging only) the release's delete is
-- watched: "fired-at-release ... (A key-up)", then "destroyed" or "refused" with the game's words
function LOOT.msFire(h, run)
    local b, sl, id = h.id:match("^bag (%d+) (%d+) (%d+)$")
    b, sl, id = tonumber(b), tonumber(sl), tonumber(id)
    local w = { bag = b, slot = sl, id = id }
    LOOT.FILL.watch = w
    LOOT.fillLog("fired-at-release bag " .. b .. " " .. sl .. " item " .. id .. " (A key-up)")
    run("lootdel " .. b .. " " .. sl .. " " .. id)
    -- a pick-up the delete did not take: the cursor is cleared at once (the item goes back to its slot)
    if w.ok == false and LOOT.fillCursor() then CALL(function() return ClearCursor() end); w.why = (w.why or "refused") .. ", cursor cleared at once" end
    pcall(C_Timer.After, LOOT.FILL_CHECK, function() LOOT.fillAnswer(w) end)
end
-- Make Space's A on a bag item, from the PAD1 edges ([cur] = the controller's cursor now, [run] = navRun). The press starts the hold;
-- held HOLD_SECONDS on the same item, the RELEASE deletes (inside that key-up); blue / purple: the release opens their Yes / No instead,
-- whose Yes is the next press. The test build's switch on: the fill only logs "held-to-fill" (no game call)
function LOOT.msPad(down, cur, run)
    local F = LOOT.FILL
    local t = TN(function() return GetTime() end) or 0
    if down then
        if tostring(cur() or ""):match("^bag %d+ %d+ [1-9]%d*$") then
            local h = { id = cur(), at = t }
            LOOT.hold = h
            if F.on then
                pcall(C_Timer.After, HOLD_SECONDS, function()
                    if LOOT.hold ~= h or not LOOT.on() or LOOT.rare or cur() ~= h.id then return end   -- let go, moved, closed
                    local b, sl, id = h.id:match("^bag (%d+) (%d+) (%d+)$")
                    LOOT.fillLog("held-to-fill bag " .. b .. " " .. sl .. " item " .. id .. " (A still held; no game call, the delete waits for the key-up)")
                end)
            end
            N.n = N.n + 1
            emitSoon()
        end
        return
    end
    local h = LOOT.hold
    LOOT.hold = nil
    if h and h.id == cur() and t - h.at >= HOLD_SECONDS then
        local b, sl, id = h.id:match("^bag (%d+) (%d+) (%d+)$")
        local ok2, it = CALL(function() return C_Container.GetContainerItemInfo(tonumber(b), tonumber(sl)) end)
        local q = ok2 and type(it) == "table" and TN(function() return it.quality end) or 0
        if q >= 3 then
            LOOT.rare = { bag = tonumber(b), slot = tonumber(sl), id = tonumber(id), q = q, name = itemName(tonumber(id)) }
        elseif F.on then
            LOOT.msFire(h, run)
        else
            run("lootdel " .. b .. " " .. sl .. " " .. id)
        end
    end
    N.n = N.n + 1
    emitSoon()
end

-- /wci lootall   LOOT ALL: the user's ONE exception to one-touch-one-action, on the loot window only (2026-10-01: "Loot all is
-- a default behavior when looting ... it should be available as an option"). Slot by slot: the first inside the press,
-- the rest LOOT_STEP apart; it STOPS at a bind-on-pickup confirm (the game's dialog decides), at "Inventory is full" (Make
-- Space opens), or when the window closes. Locked slots are skipped.
function ACT.lootall()
    if not isOpen("loot") then return false, "no loot window open" end
    if LOOT.running then return false, "already looting" end
    local queue = {}
    local n = TN(function() return GetNumLootItems() end) or 0
    for i = 1, math.min(n, LOOT_MAX) do
        local r = R(function() return GetLootSlotInfo(i) end)
        if r and (real(r[2]) or PB(r[10])) and not PB(r[6]) then queue[#queue + 1] = i end
    end
    if #queue == 0 then return false, "nothing to loot" end
    -- a new Loot All tries again: an old "full" or bind confirm no longer stops it (the game says so again if it still is)
    LOOT.running, LOOT.bind, LOOT.full = true, false, false
    local k = 0
    local function step()
        k = k + 1
        if k > #queue or not isOpen("loot") or LOOT.full or LOOT.bind then
            LOOT.running = false
            emitSoon()
            return
        end
        LOOT.try = queue[k]
        CALL(function() LootSlot(queue[k]) end)
        pcall(C_Timer.After, LOOT_STEP, step)
    end
    step()
    return true
end

-- /wci roll <rollID> need|greed|pass|de|transmog   the game's own roll (RollOnLoot): ONE game action. The game's
-- controller does the same itself (GamepadGroupLootFrame_SetupGamepad), so this is not a protected call.
local ROLL_TYPE = { pass = 0, need = 1, greed = 2, de = 3, transmog = 4 }
function ACT.roll(a, b)
    local id, ty = tonumber(a), ROLL_TYPE[b or ""]
    if not (id and ty) then return false, "no such roll" end
    local r = R(function() return GetLootRollItemInfo(id) end)
    if not (r and real(r[2])) then return LOOT.rollPress(id, b, false, "the roll is over") end
    -- i162: answered already (Dialogs d34 saw the game's RollOnLoot): a second press never rolls again
    if type(WC.dialogs) == "table" and type(WC.dialogs.rolled) == "function" and WC.dialogs.rolled(id) then
        return LOOT.rollPress(id, b, false, "already rolled")
    end
    local can = { [1] = PB(r[6]), [2] = PB(r[7]), [3] = PB(r[8]), [4] = PB(r[13]) }
    if ty ~= 0 and not can[ty] then return LOOT.rollPress(id, b, false, "you cannot roll that on this item") end
    -- i195: the line goes BEFORE the game's call, so it comes ahead of the answer the call's hook logs
    LOOT.rollPress(id, b, true, "pressed")
    return run(function() RollOnLoot(id, ty) end)
end
-- i195 (issue 709): one press of our roll cell, for the app's log (Dialogs d38's rollLog): who held A / X at the press - one of our holders
-- (WC.capture's holder: a room / window id, never a name) or "game" (no holder: the game's own roll frame has A / X) - and what came of it
-- ([why]: our own words). Returns ok, why as ACT.roll does.
function LOOT.rollPress(id, kind, ok, why)
    pcall(function()
        if type(WC.dialogs) ~= "table" or type(WC.dialogs.rollLog) ~= "function" then return end
        local st = type(WC.capture) == "table" and type(WC.capture.state) == "function" and WC.capture.state() or nil
        local holder = type(st) == "table" and st.holder or nil
        WC.dialogs.rollLog("press", id, { kind = kind, pad = type(holder) == "string" and holder:sub(1, 24) or "game", res = why })
    end)
    if ok then return true end
    return false, why
end

-- /wci release npc   SELF-HEAL (Home's rule for every room, 2026-09-30): let go of the controller held for an NPC window
-- when no NPC window is open and no guest holds it. A no-action tap; refused while a window is really open.
function ACT.release(a)
    if a ~= "npc" then return false, "release what?" end
    -- (G is declared further down: the guest is read through the capture's own state())
    local st = WC.capture and WC.capture.state and WC.capture.state()
    if st and st.holder and st.holder ~= "npc" then return false, "a room holds it" end
    if not N.holding then return true end
    for slot in pairs(FRAME) do
        if isOpen(slot) then return false, "a window is open" end
    end
    N.release("heal")
    emitSoon()
    return true
end

-- the app shows a dialog on the bottom screen and says so, again and again while it does
function ACT.alive()
    if type(WC.dialogs) == "table" and type(WC.dialogs.alive) == "function" then WC.dialogs.alive() end
    return true
end

-- i167: on a stream the app says it ONCE per newly drawn set of dialogs (Dialogs d35: they stay off the top screen until a real mouse moves)
function ACT.stay()
    if type(WC.dialogs) == "table" and type(WC.dialogs.stay) == "function" then WC.dialogs.stay() end
    return true
end

-- i196: the app's FULL roll window shows out of a fight ("on") or not ("off"): Dialogs d39's rolls hold (the eight keys sunk for the app's
-- cursor); a no-action tap of ours, nothing of the game's is called
function ACT.rollpad(a)
    if a ~= "on" and a ~= "off" then return false, "rollpad what?" end
    if type(WC.dialogs) == "table" and type(WC.dialogs.rollPad) == "function" then WC.dialogs.rollPad(a == "on") end
    return true
end

-- /wci close   close whichever NPC windows are open
-- ---------------------------------------------------------------- QUESTTRAIL'S SETUP, MIRRORED (1.0.9)
-- The user: "Shared trail has a UI pop-up right when the game starts ... remake it on the bottom screen like other UI", all 12 steps in
-- full; B = Back a step, the X closes. QuestTrail (Krom, MIT; Settings > Add-ons) shows "QuestTrailSetup", its configuration assistant,
-- or "QuestTrailSharedIntro", its Shared Trail chooser, 6 s after the login. Both are plain insecure frames of its own. This reads them
-- GENERICALLY (QuestTrail_Setup.lua / QuestTrail_Options.lua 3.1.0): the step's title / about / "i/n" from the window's fields, and every
-- control on the step's page by walking its children in the game's reading order, each paired with the label on its line:
--   CheckButton with .label -> check; a group's switch (a CheckButton without one) -> its head's On / Off; a Slider (also inside the
--   game's MinimalSliderWithSteppers) -> slider; a "-" / "+" pair -> num; a text-less small button -> color (chosen on the top screen);
--   a button whose text ends in "v" -> drop (QuestTrail's own menu: pressed, its rows read, a pick runs the row's own OnClick: the menu
--   closes on any mouse down, our tap's too); other buttons -> button (the chosen Trail mode gold); an EditBox -> edit; GameFontNormal
--   words -> head; other words -> text.
-- Every change is QuestTrail's OWN widget pressed (:Click(), its slider's :SetValue(), its edit box's own Enter): QuestTrail writes its
-- own settings and re-syncs its page; nothing of ours is written. The window is alpha 0 with the shield while mirrored (HIDE.qtsetup);
-- "On the top screen" (N.qt.top) gives it back until it closes. Hung on N (the main chunk is at its 200-local limit).
N.qt = { top = false, ctl = {}, menu = nil }
function N.qt.frame()
    local f = rawget(_G, "QuestTrailSetup")
    if type(f) == "table" and TB(function() return f:IsShown() end) == true then return f, "setup" end
    f = rawget(_G, "QuestTrailSharedIntro")
    if type(f) == "table" and TB(function() return f:IsShown() end) == true then return f, "intro" end
end
-- test60: never "open" while the silent defaults run (no mirror, no controller taken, no B of ours)
function N.qt.open() return N.qt.on() and not N.qt.auto and not N.qt.hush and N.qt.frame() ~= nil end
-- test61 (QuestTrail blamed for a blocked action on the Thor; 1.0.9 holds the route modes back): nothing of ours touches QuestTrail
-- (no hooks, no hides, no silent setup, no mirror, no chat filter) unless the app says "Quest tracking: QuestTrail" is on. Runtime only.
function N.qt.on() return type(WC) == "table" and WC.qtMode == true end
function ACT.qtmode(v)
    local on = v == "on"
    if on == N.qt.on() then return true end
    WC.qtMode = on
    if on then                                                 -- its setup / intro / menu: the mirror's from now (HIDE.qtsetup)
        local fight = TB(function() return InCombatLockdown() end) == true
        for name in pairs(N.qt.WINDOWS) do
            local o = rawget(_G, name)
            if N.qt.zeroed[name] and type(o) == "table" then
                pcall(function() o:SetAlpha(1) end)
                if not fight then pcall(function() o:EnableMouse(true) end) end
            end
            N.qt.zeroed[name] = nil
        end
    end
    emitSoon()
    return true
end
-- the game's "blocked / forbidden action" events, logged with the add-on and the function it names (read only: test61's freeze)
N.blockSeen = {}
do
    local bf = CreateFrame("Frame")
    pcall(function() bf:RegisterEvent("ADDON_ACTION_BLOCKED"); bf:RegisterEvent("ADDON_ACTION_FORBIDDEN") end)
    bf:SetScript("OnEvent", function(_, event, addon, what)
        local key = tostring(event) .. " " .. tostring(addon) .. " " .. tostring(what)
        local t = TN(function() return GetTime() end) or 0
        if N.blockSeen[key] and t - N.blockSeen[key] < 30 then return end
        N.blockSeen[key] = t
        local fight = TB(function() return InCombatLockdown() end) == true
        ack("blocked", false, key .. (fight and " (in combat)" or "") .. (N.qt.on() and " qt on" or " qt off"))
    end)
end
-- the frames come lazily (at the assistant's first start): hooked once they exist; their show / hide is the window opening / closing
N.qt.hooked = {}
function N.qt.hook()
    if not N.qt.on() then return end
    for _, slotName in ipairs({ "qtsetup", "qtintro" }) do
        local f = rawget(_G, FRAME[slotName])
        if type(f) == "table" and not N.qt.hooked[slotName] then
            N.qt.hooked[slotName] = true
            pcall(function()
                f:HookScript("OnShow", function()
                    if not N.qt.on() then return end
                    N.qt.top = false; N.qt.menu = nil; mark(slotName, true)
                    -- QuestTrail's OWN first start of its assistant (not our "QuestTrail settings"): the DS Forever defaults, silently
                    if slotName == "qtsetup" and not N.qt.browse then N.qt.startAuto(f) end
                    emitSoon()
                end)
                f:HookScript("OnHide", function()
                    N.qt.top = false; N.qt.menu = nil; N.qt.browse, N.qt.cats = false, nil; mark(slotName, false); emitSoon()
                    if slotName == "qtsetup" then N.qt.hush = nil end
                end)
            end)
            if TB(function() return f:IsShown() end) == true then
                -- test60: QuestTrail made and showed it in one go (its own first start), before this hook: the silent run starts now
                if slotName == "qtsetup" and not N.qt.browse then N.qt.startAuto(f) end
                mark(slotName, true); emitSoon()
            end
        end
    end
end
do
    local t = 0
    local hf = CreateFrame("Frame")
    hf:SetScript("OnUpdate", function(_, el)
        t = t + (el or 0)
        if t < 0.5 then return end
        t = 0
        pcall(N.qt.hideArrow)                                  -- test3: its plain frames hidden in EVERY mode (QuestTrail loaded)
        if not N.qt.on() then t = -1.5; return end             -- test61: its setup handling only in QuestTrail mode
        pcall(N.qt.hook)
        pcall(N.qt.onceDefaults)
        -- (every 0.5 s until its windows are hooked, then every 2 s: the tracker's item buttons come and go)
        if N.qt.hooked.qtsetup and N.qt.hooked.qtintro then t = -1.5 end
    end)
end

function N.qt.ty(o) return TS(function() return o:GetObjectType() end) end
function N.qt.vis(o) return TB(function() return o:IsVisible() end) == true end
function N.qt.txt(o) return TS(function() return o:GetText() end) end
function N.qt.top_(o) return TN(function() return o:GetTop() end) end
function N.qt.left_(o) return TN(function() return o:GetLeft() end) end
-- a FontString's font object name (GameFontNormal = a gold heading)
function N.qt.font(fs)
    local ok, fo = pcall(function() return fs:GetFontObject() end)
    return ok and type(fo) == "table" and TS(function() return fo:GetName() end) or nil
end
-- every visible widget and FontString under [root], each { o, t = its type, top, left }
function N.qt.walk(root, out, depth)
    if depth > 6 then return out end
    local okR, regs = pcall(function() return { root:GetRegions() } end)
    if okR then for _, r in ipairs(regs) do
        if N.qt.ty(r) == "FontString" and N.qt.vis(r) and (N.qt.txt(r) or "") ~= "" then
            out[#out + 1] = { o = r, t = "FontString", top = N.qt.top_(r) or 0, left = N.qt.left_(r) or 0, parent = root }
        end
    end end
    local okC, kids = pcall(function() return { root:GetChildren() } end)
    if okC then for _, k in ipairs(kids) do
        if N.qt.vis(k) then
            local ty = N.qt.ty(k)
            out[#out + 1] = { o = k, t = ty, top = N.qt.top_(k) or 0, left = N.qt.left_(k) or 0, parent = root }
            -- inside a group box (a plain Frame) its own controls; a slider's insides and a button's own words are not walked
            if ty == "Frame" then N.qt.walk(k, out, depth + 1) end
        end
    end end
    return out
end

-- the page's controls, as the document's items (and N.qt.ctl: id -> the widget(s) a press acts on)
function N.qt.read(page, skip)
    local all = N.qt.walk(page, {}, 0)
    table.sort(all, function(a, b) if math.abs(a.top - b.top) > 6 then return a.top > b.top end return a.left < b.left end)
    local used, items, ctl = {}, {}, {}
    for _, e in ipairs(all) do if skip and skip[e.o] then used[e] = true end end
    local function label(e)
        local best, bd
        for _, f in ipairs(all) do
            if not used[f] and f.t == "FontString" and math.abs(f.top - e.top) <= 14 and f.left < e.left then
                local d = e.left - f.left
                if not bd or d < bd then best, bd = f, d end
            end
        end
        if best then used[best] = true; return N.qt.txt(best.o) end
    end
    local function add(it, w) items[#items + 1] = it; it.id = tostring(#items); ctl[it.id] = w; it.top = 0 end
    for _, e in ipairs(all) do
        if not used[e] then
            local o, ty = e.o, e.t
            local en = TB(function() return o:IsEnabled() end) ~= false
            if ty == "CheckButton" then
                used[e] = true
                local lab = type(o.label) == "table" and N.qt.txt(o.label) or nil
                if lab then
                    for _, f in ipairs(all) do if f.o == o.label then used[f] = true end end
                    add({ k = "check", t = lab, on = TB(function() return o:GetChecked() end) == true, en = en, row = e.top }, { o })
                else
                    -- a group's switch: its On / Off words beside it go; its head takes its state (merged below)
                    for _, f in ipairs(all) do if not used[f] and f.t == "FontString" and f.parent == e.parent and math.abs(f.top - e.top) <= 14 and
                        f.left > e.left - 80 and f.left < e.left then used[f] = true end end
                    add({ k = "switch", on = TB(function() return o:GetChecked() end) == true, en = en, row = e.top, box = e.parent }, { o })
                end
            elseif ty == "Slider" or (ty == "Frame" and type(o.Slider) == "table") then
                local sl = (ty == "Slider") and o or o.Slider
                used[e] = true
                -- the minimal slider's own value words (its label right of the bar), then its pieces are not walked again
                local own
                for _, f in ipairs(all) do if f.t == "FontString" and f.parent == o and not own then own = N.qt.txt(f.o) end end
                for _, f in ipairs(all) do if f.o == sl or f.parent == o then used[f] = true end end
                local okM, lo, hi = pcall(function() return sl:GetMinMaxValues() end)
                local v = TN(function() return sl:GetValue() end) or 0
                local stp = TN(function() return sl:GetValueStep() end)
                if not (stp and stp > 0) then stp = okM and (hi - lo) / 20 or 1 end
                -- the value as QuestTrail shows it: the word right of the bar on its line (the classic slider's), else the number
                local txt
                for _, f in ipairs(all) do if not used[f] and f.t == "FontString" and math.abs(f.top - e.top) <= 14 and f.left > e.left then
                    txt = N.qt.txt(f.o); used[f] = true; break end end
                txt = own or txt
                if not txt and type(o.RightText) == "table" then txt = N.qt.txt(o.RightText) end
                add({ k = "slider", t = label(e) or "", v = v, min = okM and lo or 0, max = okM and hi or 1, step = stp,
                      txt = txt or tostring(math.floor(v * 100 + 0.5) / 100), en = en, row = e.top }, { sl })
            elseif ty == "Button" then
                local t = N.qt.txt(o)
                local w = TN(function() return o:GetWidth() end) or 0
                if t == "-" then
                    used[e] = true
                    local plus, val
                    for _, f in ipairs(all) do
                        if not used[f] and math.abs(f.top - e.top) <= 14 and f.left > e.left then
                            if f.t == "Button" and N.qt.txt(f.o) == "+" and not plus then plus = f; used[f] = true
                            elseif f.t == "FontString" and not val then val = f; used[f] = true end
                        end
                    end
                    local vt = val and N.qt.txt(val.o) or "0"
                    add({ k = "num", t = label(e) or "", v = tonumber(vt) or 0, min = -1e9, max = 1e9, txt = vt, en = en, row = e.top },
                        { o, plus and plus.o })
                elseif not t or t == "" then
                    used[e] = true
                    if w <= 60 then add({ k = "color", t = label(e) or "", en = en, row = e.top }, { o }) end   -- a swatch
                elseif t:match("%s+v$") then
                    used[e] = true
                    add({ k = "drop", t = label(e) or "", v = (t:gsub("%s+v$", "")), en = en, row = e.top }, { o })
                else
                    used[e] = true
                    local okF, r, g, b = pcall(function() local fs = o:GetFontString(); return fs:GetTextColor() end)
                    add({ k = "button", t = t, on = okF and r and r > 0.9 and g > 0.7 and b < 0.3 or nil, en = en, row = e.top }, { o })
                end
            elseif ty == "EditBox" then
                used[e] = true
                local t = N.qt.txt(o) or ""
                if t:match("^https?://") or t:match("discord") then add({ k = "text", t = t, row = e.top }, nil)
                else add({ k = "edit", t = label(e) or "", v = t, en = en, row = e.top }, { o }) end
            end
        end
    end
    -- the words left: headings (QuestTrail's GameFontNormal) and text
    for _, e in ipairs(all) do
        if not used[e] and e.t == "FontString" then
            used[e] = true
            local t = N.qt.txt(e.o)
            local f = N.qt.font(e.o) or ""
            local it = { k = (f == "GameFontNormal" or f == "GameFontNormalLarge") and #t <= 48 and "head" or "text", t = t, row = e.top, box = e.parent }
            items[#items + 1] = it; it.id = tostring(#items)
        end
    end
    -- back in reading order; a group's switch goes onto its head
    table.sort(items, function(a, b) if math.abs(a.row - b.row) > 6 then return a.row > b.row end return (tonumber(a.id) or 0) < (tonumber(b.id) or 0) end)
    local out = {}
    for _, it in ipairs(items) do
        if it.k == "switch" then
            local head
            for _, h in ipairs(items) do if h.k == "head" and h.box == it.box then head = h end end
            if head then head.on, head.en, head.sid = it.on, it.en, it.id else it.k = "check"; it.t = "On"; out[#out + 1] = it end
        else out[#out + 1] = it end
    end
    -- ids again in order (the cursor's), each pointing at its widget; the line it sits on (side by side) as a number
    N.qt.ctl = {}
    local rowN, lastTop = 0, nil
    for i, it in ipairs(out) do
        local w = ctl[it.sid or it.id]
        it.sid, it.box = nil, nil
        if not lastTop or math.abs(it.row - lastTop) > 6 then rowN = rowN + 1; lastTop = it.row end
        it.row = rowN
        it.id = tostring(i)
        N.qt.ctl[it.id] = { kind = it.k, w = w, min = it.min, max = it.max, step = it.step }
        if it.k == "num" then it.min, it.max = nil, nil end
    end
    return out
end

function N.qt.collect()
    local f, kind = N.qt.frame()
    if not f then return nil end
    local q = { kind = kind }
    if kind == "setup" then
        q.title = TS(function() return f.title:GetText() end) or "QuestTrail"
        q.about = TS(function() return f.about:GetText() end)
        local cnt = TS(function() return f.count:GetText() end) or ""
        q.i, q.n = tonumber(cnt:match("^(%d+)")), tonumber(cnt:match("/(%d+)$"))
        q.back = TB(function() return f.back:IsEnabled() end) == true
        q.next = TB(function() return f["next"]:IsEnabled() end) == true
        q.finish = TB(function() return f.finish:IsShown() end) == true or nil
        q.reset = TB(function() return f.reset:IsShown() end) == true or nil
        local page
        for _, pg in pairs(type(f.pages) == "table" and f.pages or {}) do if TB(function() return pg:IsShown() end) == true then page = pg end end
        q.items = page and N.qt.read(page) or {}
    else
        -- the Shared Trail intro: its title is "QuestTrail", its body the about; its OK the strip's
        q.title, q.i, q.n = "Shared Trail", 1, 1
        local skip, okB = {}, nil
        local okR, regs = pcall(function() return { f:GetRegions() } end)
        local words = {}
        if okR then for _, r in ipairs(regs) do if N.qt.ty(r) == "FontString" and N.qt.vis(r) then words[#words + 1] = r end end end
        table.sort(words, function(a, b) return (N.qt.top_(a) or 0) > (N.qt.top_(b) or 0) end)
        if words[1] then skip[words[1]] = true end
        if words[2] then skip[words[2]] = true; q.about = N.qt.txt(words[2]) end
        local okC, kids = pcall(function() return { f:GetChildren() } end)
        if okC then for _, k in ipairs(kids) do if N.qt.ty(k) == "Button" and N.qt.txt(k) == (OKAY or "OK") then skip[k] = true; okB = k end end end
        N.qt.ok = okB
        q.items = N.qt.read(f, skip)
        q.finish, q.finishWord = true, OKAY or "OK"
    end
    if N.qt.menu then q.menu = { t = N.qt.menu.t, items = N.qt.menu.items } end
    -- "QuestTrail settings" (Add-ons): browsable by its steps' titles
    if N.qt.browse and kind == "setup" and N.qt.cats then q.browse = true; q.cats = N.qt.cats end
    return q
end

-- QuestTrail's own menu, just opened by its dropdown: its rows (words, chosen, their own OnClick) kept here, so a pick runs that row's
-- own handler even after the menu closed (it closes on any mouse down, our tap's too)
function N.qt.readMenu(title)
    local m = rawget(_G, "QuestTrailMenuFrame")
    if type(m) ~= "table" or TB(function() return m:IsShown() end) ~= true then return end
    local items, fns = {}, {}
    local okC, kids = pcall(function() return { m:GetChildren() } end)
    if okC then
        table.sort(kids, function(a, b) return (N.qt.top_(a) or 0) > (N.qt.top_(b) or 0) end)
        for _, r in ipairs(kids) do
            local t = type(r.text) == "table" and N.qt.txt(r.text) or nil
            if N.qt.vis(r) and t and t ~= "" then
                local on = type(r.mark) == "table" and TB(function() return r.mark:IsShown() end) == true and (TN(function() return r.mark:GetAlpha() end) or 0) > 0.9
                items[#items + 1] = { t = t, on = on or nil, id = "m" .. (#items + 1) }
                fns["m" .. #items] = r
            end
        end
    end
    N.qt.menu = { t = title, items = items, rows = fns }
    emitSoon()
end

-- ---- THE DS FOREVER DEFAULTS (the user, test51: "identify a default setting set for quest trail and then just expose the other
-- settings in the addons menu"; the list approved as proposed, minus the compass): QuestTrail's own first start of its assistant is
-- never shown: its pages are walked unseen, each default set THROUGH QuestTrail's own widget (its button / check box / group switch
-- clicked, read back after), then its own Finish marks it done. Matched by QuestTrail 3.1.0's own words (English); a setting not found
-- or not taken is said in the answer and left as QuestTrail's.
N.qt.DEFAULTS = {
    { step = "Shared Trail", k = "button", t = "World Trail", on = true },
    -- its tracker, and with it its hide of Blizzard's (autoQuestWatch CVars): 3.1.0 a group's switch, 3.2.x a check in Questing Helpers
    { k = "head", t = "Quest Tracker", on = false, any = { { k = "head", t = "Quest Tracker" }, { k = "check", t = "Enable Quest Tracker" } } },
    { k = "head", t = "Questing Helpers", on = false },       -- auto-accept / turn-in / sell grey / repair
    { k = "check", t = "Minimap button", on = false },
    { k = "check", t = "Extended minimap", on = false },      -- the mouse wheel's zoom (3.2.x: "Extended Minimap"; matched by case)
    { k = "check", t = "Fiercely announce new levels", on = false },
}
-- test58: the defaults ONCE per install of QuestTrail, whenever they were never applied (a player who had gone through its assistant
-- in an earlier build never saw it again): its own /qtr setup, run unseen, the same widget-driven walk, its own Finish. Kept in
-- WowCompanion's own saved table (WowCompanionDB.qtDefaults); never in a fight, never while a window of its is up.
N.qt.DEFAULTS_V = 2                                           -- 2: QuestTrail 3.2.1 (its tracker switch moved)
function N.qt.onceDefaults()
    if N.qt.onceTried or N.qt.auto or not N.qt.on() then return end            -- (once a session at most; a closed setup is never re-opened)
    local db = rawget(_G, "WowCompanionDB")
    if type(db) ~= "table" or (tonumber(db.qtDefaults) or 0) >= N.qt.DEFAULTS_V then return end
    if not (type(SlashCmdList) == "table" and type(SlashCmdList.QUESTTRAIL) == "function") then return end
    if N.qt.open() or TB(function() return InCombatLockdown() end) == true then return end
    -- after QuestTrail's own start (6 s after the login): it may start the assistant itself, which runs the same defaults
    local t = TN(function() return GetTime() end) or 0
    N.qt.seenAt = N.qt.seenAt or t
    if t - N.qt.seenAt < 12 then return end
    N.qt.onceTried = true
    N.qt.browse = false
    pcall(SlashCmdList.QUESTTRAIL, "setup")              -- its OnShow (hooked) starts the unseen walk
end
function N.qt.startAuto(f)
    if N.qt.auto then return end
    N.qt.auto, N.qt.hush = true, true                         -- (hush: until the window is gone, whatever the run did)
    N.qt.onceTried = true
    -- test60: ONE attempt: the flag at its start, so a run that stalls or errors never loops at the next login / reload
    local db = rawget(_G, "WowCompanionDB")
    if type(db) == "table" then db.qtDefaults = N.qt.DEFAULTS_V end
    pcall(function() f:SetAlpha(0) end)                       -- never seen, not even for a frame
    local function run()
        local ok, err = pcall(N.qt.runAuto, f)
        if not ok then
            ack("qtdefaults", false, "stopped: " .. tostring(err))
            N.qt.endAuto(f)
        end
    end
    if type(C_Timer) == "table" then
        C_Timer.After(0.1, run)
        C_Timer.After(20, function()                          -- a hard watchdog: still going after 20 s, it ends here
            if N.qt.auto then ack("qtdefaults", false, "timed out"); N.qt.endAuto(f) end
        end)
    else run() end
end
-- the end of the silent run, whatever happened: its own Finish, else its own X; never left open, never mirrored
function N.qt.endAuto(f)
    if TB(function() return f:IsShown() end) == true then pcall(function() f.finish:Click() end) end
    if TB(function() return f:IsShown() end) == true then
        local okC, kids = pcall(function() return { f:GetChildren() } end)
        if okC then for _, k in ipairs(kids) do
            if N.qt.ty(k) == "Button" and (N.qt.txt(k) or "") == "" and (TN(function() return k:GetWidth() end) or 0) >= 20 and k ~= f.back and
                k ~= f["next"] and k ~= f.reset and TB(function() return k:IsShown() end) == true and (N.qt.top_(k) or 0) >= (N.qt.top_(f) or 0) - 40 then
                pcall(function() k:Click() end)
            end
        end end
    end
    if TB(function() return f:IsShown() end) == true then pcall(function() f:Hide() end) end
    N.qt.auto = false
    emitSoon()
end
-- a default's widget: its kind and words (any of its versions' [any], the words without regard to case)
function N.qt.isDef(r, it)
    for _, a in ipairs(r.any or { r }) do
        if it.k == a.k and type(it.t) == "string" and it.t:lower() == a.t:lower() then return true end
    end
    return false
end
function N.qt.runAuto(f)
    local done, missed, steps = {}, {}, 0
    local want = {}
    for i, r in ipairs(N.qt.DEFAULTS) do want[i] = r end
    local function apply(items, title)
        for i, r in pairs(want) do
            if not r.step or r.step == title then
                for _, it in ipairs(items) do
                    if N.qt.isDef(r, it) and (it.on ~= nil or it.k == "button") then    -- (a button not chosen reads as nil)
                        if (it.on == true) ~= r.on then
                            local c = N.qt.ctl[it.id]
                            local w = c and c.w and c.w[1]
                            if w then pcall(function() w:Click() end) end
                        end
                        want[i] = nil
                        done[#done + 1] = r.t
                        break
                    end
                end
            end
        end
    end
    -- every step's page, from the first: the defaults found on it set, then its own Next; its own Finish at the end
    for _ = 1, 20 do
        steps = steps + 1
        local page
        for _, pg in pairs(type(f.pages) == "table" and f.pages or {}) do if TB(function() return pg:IsShown() end) == true then page = pg end end
        local title = TS(function() return f.title:GetText() end)
        if page then apply(N.qt.read(page), title) end
        if TB(function() return f["next"]:IsEnabled() end) ~= true then break end
        pcall(function() f["next"]:Click() end)
    end
    for _, r in pairs(want) do missed[#missed + 1] = r.t .. " (not found)" end
    N.qt.endAuto(f)                                            -- its own Finish (else its X): ended, whatever was found
    ack("qtdefaults", #missed == 0, (#missed == 0) and ("set: " .. table.concat(done, ", ")) or ("missed: " .. table.concat(missed, ", ")), steps)
    emitSoon()
end
-- ---- the COMPASS hidden on the top screen (the user: "I kind of don't like the compass"): QuestTrail's compass option stays on, so it
-- keeps computing, and Map's bridge reads it (QuestTrailArrowFrame: shown, its .arrow shown, .bearing / .label / .dist); only its
-- alpha goes to 0 and it takes no mouse, again whenever QuestTrail sets its alpha or shows it. Its hearth / teleport buttons too.
-- test58 (the user: "There's a QuestTrail tracker on the top screen that needs to be hidden"): its tracker too, QuestTrailTrackerFrame and
-- its quest item buttons (QuestTrailItemButton<n>, SECURE: their alpha only, their mouse off out of a fight), by the same rule
-- test61: NEVER its secure buttons (QuestTrailHearthButton / TeleportButton / ItemButton<n>, SecureActionButtonTemplate): no alpha, no
-- mouse, no hook; only its plain frames
-- 1.0.10-test3 (the user: "The QuestTrail UI needs to be hidden"): whenever QuestTrail is loaded, in EVERY Quest tracking mode, its plain
-- frames that show on the top screen: the compass (kept shown at alpha 0, Map's reader), the tracker, its minimap button, its dungeon
-- list, its update notice; its setup / intro / menu too while QuestTrail mode is off (in it they are the mirror's). Logged once each.
N.qt.HIDDEN = { "QuestTrailArrowFrame", "QuestTrailTrackerFrame", "QuestTrailMinimapButton", "QuestTrailDungeonList", "QuestTrailUpdateFrame",
    "QuestTrailHeightDebug" }                                  -- (3.2.x: its height debug window)
N.qt.WINDOWS = { QuestTrailSetup = true, QuestTrailSharedIntro = true, QuestTrailMenuFrame = true }
N.qt.zeroed, N.qt.hideHooked = {}, {}
function N.qt.loaded() return type(SlashCmdList) == "table" and type(SlashCmdList.QUESTTRAIL) == "function" end
function N.qt.wantHidden(name) return N.qt.loaded() and (not N.qt.WINDOWS[name] or not N.qt.on()) end
function N.qt.hideArrow()
    if not N.qt.loaded() then return end
    local fight = TB(function() return InCombatLockdown() end) == true
    local busy = false
    local function zero(o, name)
        if type(o) ~= "table" or busy or not N.qt.wantHidden(name) then return end
        busy = true
        pcall(function() o:SetAlpha(0) end)
        if not fight then pcall(function() o:EnableMouse(false) end) end
        busy = false
    end
    local names = {}
    for _, n in ipairs(N.qt.HIDDEN) do names[#names + 1] = n end
    if not N.qt.on() then for n in pairs(N.qt.WINDOWS) do names[#names + 1] = n end end
    local fresh = {}
    for _, name in ipairs(names) do
        local o = rawget(_G, name)
        -- (never a protected frame: QuestTrail's secure buttons are not in these lists, and one found protected is left alone)
        if type(o) == "table" and TB(function() return o:IsProtected() end) ~= true then
            if (TN(function() return o:GetAlpha() end) or 0) > 0 then zero(o, name) end
            if not N.qt.zeroed[name] then
                N.qt.zeroed[name] = true
                fresh[#fresh + 1] = name
                zero(o, name)
            end
            if not N.qt.hideHooked[name] then
                N.qt.hideHooked[name] = true
                pcall(function() hooksecurefunc(o, "SetAlpha", function(self, a) if (a or 0) > 0 then zero(self, name) end end) end)
                pcall(function() o:HookScript("OnShow", function(self) zero(self, name) end) end)
            end
        end
    end
    if #fresh > 0 then ack("qthide", true, "hidden: " .. table.concat(fresh, ", ") .. (N.qt.on() and " (qt mode)" or " (qt mode off)")) end
    N.qt.hooked.arrow = N.qt.zeroed.QuestTrailArrowFrame
end
-- ---- "QUESTTRAIL SETTINGS" (Add-ons): QuestTrail's own pages, through its own command (/qtr setup), mirrored and browsable by its
-- steps' titles (read by stepping through once with its own arrows, then back to the first)
function ACT.qtopen()
    if not N.qt.on() then return false, "QuestTrail mode is off" end
    if N.qt.open() then return true end
    if TB(function() return InCombatLockdown() end) == true then return false, "not in a fight" end
    if not (type(SlashCmdList) == "table" and type(SlashCmdList.QUESTTRAIL) == "function") then return false, "QuestTrail is not loaded" end
    N.qt.browse, N.qt.cats = true, nil
    pcall(SlashCmdList.QUESTTRAIL, "setup")
    local f = rawget(_G, "QuestTrailSetup")
    if type(f) ~= "table" then N.qt.browse = false; return false, "QuestTrail did not open its settings" end
    local cats = {}
    pcall(function()
        for _ = 1, 20 do
            local cnt = TS(function() return f.count:GetText() end) or ""
            cats[#cats + 1] = { i = tonumber(cnt:match("^(%d+)")) or (#cats + 1), t = TS(function() return f.title:GetText() end) or "" }
            if TB(function() return f["next"]:IsEnabled() end) ~= true then break end
            f["next"]:Click()
        end
        for _ = 1, 20 do
            if TB(function() return f.back:IsEnabled() end) ~= true then break end
            f.back:Click()
        end
    end)
    N.qt.cats = cats
    emitSoon()
    return true
end
-- /wci qtcat <i>   to step i (its own arrows, as many times as it takes)
function ACT.qtcat(a)
    local want = tonumber(a)
    local f, kind = N.qt.frame()
    if not (want and kind == "setup") then return false, "QuestTrail's settings are not open" end
    N.qt.menu = nil
    for _ = 1, 20 do
        local i = tonumber((TS(function() return f.count:GetText() end) or ""):match("^(%d+)")) or want
        if i == want then break end
        local b = (i < want) and f["next"] or f.back
        if TB(function() return b:IsEnabled() end) ~= true then break end
        pcall(function() b:Click() end)
    end
    emitSoon()
    return true
end

-- /wci qt <id> [-|+]   QuestTrail's own widget: pressed, stepped, or its menu's row picked
function ACT.qt(id, sign)
    if not N.qt.open() then return false, "QuestTrail's setup is not open" end
    local m = N.qt.menu
    if m and type(id) == "string" and id:match("^m%d+$") then
        local row = m.rows[id]
        N.qt.menu = nil
        if not row then return false, "the menu changed" end
        local fn = row:GetScript("OnClick")
        if type(fn) == "function" then pcall(fn, row) end
        emitSoon()
        return true
    end
    local c = N.qt.ctl[tostring(id)]
    local w = c and c.w and c.w[1]
    if not w then return false, "the page changed" end
    if c.kind == "slider" then
        if sign ~= "-" and sign ~= "+" then return true end
        local v = TN(function() return w:GetValue() end) or 0
        local nv = v + ((sign == "+") and 1 or -1) * (c.step or 1)
        if c.min then nv = math.max(c.min, nv) end
        if c.max then nv = math.min(c.max, nv) end
        pcall(function() w:SetValue(nv) end)
    elseif c.kind == "num" then
        local b = (sign == "+") and c.w[2] or c.w[1]
        if not b then return false, "no such step" end
        pcall(function() b:Click() end)
    elseif c.kind == "drop" then
        pcall(function() w:Click() end)
        local title = nil
        for _, it in ipairs((N.qt.lastItems or {})) do if it.id == tostring(id) then title = it.t end end
        if type(C_Timer) == "table" then C_Timer.After(0.05, function() N.qt.readMenu(title) end) else N.qt.readMenu(title) end
    elseif c.kind == "edit" then
        return N.kbdOpen("qt" .. id, TS(function() return w:GetText() end) or "", 8, function(t)
            if not N.qt.open() then return false, "QuestTrail's setup closed" end
            pcall(function() w:SetText(tostring(t or "")) end)
            local fn = w:GetScript("OnEnterPressed")
            if type(fn) == "function" then pcall(fn, w) end
            return true
        end)
    elseif c.kind == "color" then
        return false, "colours are chosen on the top screen"
    else
        pcall(function() w:Click() end)                -- a check box, a group's switch, a button (a Trail mode)
        -- test50 (the user: "Selecting world trail is not doing anything": it was already the choice): a button chosen moves the
        -- cursor on to Next (Finish on the last step), so the way on is plain; the app flashes the button and says it was chosen
        if c.kind == "button" then
            local q = N.qt.lastDoc
            N.cur = (q and q.finish) and "qtfinish" or "qtgo next"
        end
    end
    emitSoon()
    return true
end
-- /wci qtgo back|next   its own arrows
function ACT.qtgo(dir)
    local f, kind = N.qt.frame()
    if kind ~= "setup" then return false, "no steps here" end
    local b = (dir == "next") and f["next"] or f.back
    if TB(function() return b:IsEnabled() end) ~= true then return false, "no step that way" end
    N.qt.menu = nil
    pcall(function() b:Click() end)
    emitSoon()
    return true
end
-- /wci qtfinish   its own Finish (or the intro's OK)
function ACT.qtfinish()
    local f, kind = N.qt.frame()
    if not f then return false, "QuestTrail's setup is not open" end
    local b = (kind == "setup") and f.finish or N.qt.ok
    if not b then return false, "no Finish" end
    pcall(function() b:Click() end)
    return true
end
-- /wci qtreset   its own Reset (the step's settings back to QuestTrail's defaults)
function ACT.qtreset()
    local f, kind = N.qt.frame()
    if kind ~= "setup" then return false, "no Reset here" end
    pcall(function() f.reset:Click() end)
    emitSoon()
    return true
end
-- /wci qtclose   its own X (the assistant ends, done for good, as QuestTrail's X does); the intro has its OK
function ACT.qtclose()
    local f, kind = N.qt.frame()
    if not f then return false, "QuestTrail's setup is not open" end
    if kind == "intro" then return ACT.qtfinish() end
    local okC, kids = pcall(function() return { f:GetChildren() } end)
    if okC then for _, k in ipairs(kids) do
        if N.qt.ty(k) == "Button" and (N.qt.txt(k) or "") == "" and (TN(function() return k:GetWidth() end) or 0) >= 20 and k ~= f.back and k ~= f["next"]
            and k ~= f.reset and (N.qt.top_(k) or 0) >= (N.qt.top_(f) or 0) - 40 then pcall(function() k:Click() end); return true end
    end end
    return false, "its close button was not found"
end
-- /wci qttop   its window back on the top screen until it closes (colours, anything this cannot do here)
function ACT.qttop()
    if not N.qt.open() then return false, "QuestTrail's setup is not open" end
    N.qt.top, N.qt.menu = true, nil
    emitSoon()
    return true
end
-- ---------------------------------------------------------------- SPOKEN (1.0.9, Settings > Add-ons)
-- The user's rulings on Spoken (rusty-key/spoken-wow, opt-in from the Add-ons tab): its top-screen windows HIDDEN (its player window,
-- its portrait, its minimap button, its first-run welcome), and OUR stop rules: speech stops when the player leaves the NPC (B, Decline,
-- the window closed; "Stop speech on B, Decline or close", default on) and on Accept ("Stop speech on Accept", default off). Only
-- Spoken's own public API (Spoken:StopAll) and its own settings table are touched (an add-on's, never the game's: no taint); its own
-- sound CVar writes are the user's accepted exception. The options live in the app; it taps "spkopt" with the value it has.
N.spk = { close = true, accept = false }
function N.spk.on()
    local sp = rawget(_G, "Spoken")
    return (type(sp) == "table" and type(sp.StopAll) == "function") and sp or nil
end
function N.spk.stop(why)
    local sp = N.spk.on()
    if not sp then return end
    if not ((why == "accept" and N.spk.accept) or (why ~= "accept" and N.spk.close)) then return end
    pcall(sp.StopAll, sp)
    N.spk.at, N.spk.offer, N.spk.till = ev, LOOT.qfLast, (TN(function() return GetTime() end) or 0) + 2
    N.spk.later()
end
-- Spoken queues a page closed before it was read (within its 0.4 s) at its next 0.1 s look AFTER the close: past our stop. So once more a
-- moment after the stop, and after the game's own close (an Accept waits for the server); never once anything opened since the stop
function N.spk.later()
    local at, offer = N.spk.at, N.spk.offer
    if not at or (TN(function() return GetTime() end) or 0) > N.spk.till then return end
    pcall(C_Timer.After, 0.25, function()
        for _, n in pairs(shownAt) do if n > at then return end end
        if LOOT.qfLast ~= offer then return end          -- an offer another add-on took at once (i143): no window, its line stays
        if (TN(function() return GetQuestID() end) or 0) ~= 0 or isOpen("quest") or isOpen("gossip") then return end
        local sp = N.spk.on()
        if sp then pcall(sp.StopAll, sp) end
    end)
end
-- its windows off, in its own settings (the voice alone: Frame.Style "none"; no portrait; the minimap icon hidden; the welcome seen)
function N.spk.hide()
    local env = rawget(_G, "SpokenEnv")
    local ad = type(env) == "table" and rawget(env, "Addon") or nil
    local db = type(ad) == "table" and ad.db or nil
    if type(db) ~= "table" or type(db.profile) ~= "table" then return false end
    pcall(function()
        local fr = db.profile.Frame
        if type(fr) == "table" then fr.Style = "none"; fr.HidePortrait = true end
        local mm = db.profile.Minimap
        if type(mm) == "table" and type(mm.LibDBIcon) == "table" then mm.LibDBIcon.hide = true end
        if type(db.global) == "table" then db.global.Welcomed = true end
    end)
    pcall(function() local ic = LibStub and LibStub("LibDBIcon-1.0", true); if ic then ic:Hide("Spoken") end end)
    pcall(function() local w = rawget(_G, "SpokenWelcomeFrame"); if type(w) == "table" then w:Hide() end end)
    return true
end
-- i207 READ QUESTS (a player whose voice packs were in and whose quests stayed silent; the owner, 2026-12-23: "Yep"): the value is
-- SPOKEN'S, never ours: said in the document as Spoken has it, set only by a press (ACT.spkread), through Spoken's own functions.
-- Spoken_Quests' add-on object, or nil: its environment is the global VoiceOver, a name the older voice players use too (AddonFolder says whose)
function N.spk.quests()
    local env = rawget(_G, "VoiceOver")
    if type(env) ~= "table" or rawget(env, "AddonFolder") ~= "Spoken_Quests" then return nil end
    local ad = rawget(env, "Addon")
    return (type(ad) == "table" and type(ad.IsAutoplayOn) == "function" and type(ad.SetAutoplay) == "function") and ad or nil
end
-- Do quests read themselves? Spoken's quests part on AND its Read Automatically on. nil = not known (Spoken_Quests not loaded, its
-- settings not there yet, a Spoken without these functions)
function N.spk.read()
    local sp, ad = N.spk.on(), N.spk.quests()
    if not sp or not ad then return nil end
    local ok, auto = pcall(ad.IsAutoplayOn, ad)
    if not ok or type(auto) ~= "boolean" then return nil end
    if type(sp.IsPartOn) ~= "function" then return auto end                 -- a Spoken without parts: they are all on
    local ok2, part = pcall(sp.IsPartOn, sp, "quests")
    if not ok2 or type(part) ~= "boolean" then return nil end
    return part and auto
end
-- a change made inside Spoken is told at once; each function hooked once. The part's switch: Spoken's own front page and its Welcome
-- call Sources:SetTurnedOff, its Quests page Spoken:SetPartOn, a profile change Sources:Apply; all of them end in Sources:Apply (its
-- environment is the global SpokenEnv). A Spoken without it: SetPartOn alone
N.spk.hooked = {}
function N.spk.watch()
    if type(hooksecurefunc) ~= "function" then return end
    local env = rawget(_G, "SpokenEnv")
    local src = type(env) == "table" and rawget(env, "Sources") or nil
    local at = { SetAutoplay = N.spk.quests() }
    if type(src) == "table" and type(src.Apply) == "function" then at.Apply = src else at.SetPartOn = N.spk.on() end
    for name, t in pairs(at) do
        if not N.spk.hooked[name] and type(t[name]) == "function" then
            N.spk.hooked[name] = pcall(hooksecurefunc, t, name, function() pcall(emitSoon) end)
        end
    end
end
-- i207 READ ALOUD, THE NPC'S QUEST PAGE (the owner, 2026-12-23: "A speaker button on quests in the Quests room (X) and at the NPC (Y).
-- It appears only when the quest has a recording, and turns into Stop while reading."). Offer, progress and reward pages, by Spoken's own
-- reader of the page on screen (its story API knows only quests in the log): asked with the page's own event, so the answer does not
-- hang on when the game's panel shows. Found: kept for that page; nothing found: asked again after a second at the earliest
N.spk.EV = { detail = "QUEST_DETAIL", progress = "QUEST_PROGRESS", complete = "QUEST_COMPLETE" }
function N.spk.line()
    local ad, e = N.spk.quests(), N.spk.EV[questStage or ""]
    if not (ad and e and N.spk.on() and type(ad.GetVisibleLine) == "function" and type(ad.ReadVisibleQuest) == "function") then return nil end
    local id, now, p = TN(function() return GetQuestID() end), GetTime(), N.spk.page
    if p and p.id == id and p.e == e and now - p.at < (p.file and 30 or 1) then return p.file end
    local ok, l = pcall(ad.GetVisibleLine, ad, e)
    local file = ok and type(l) == "table" and type(l.fileName) == "string" and l.fileName or nil
    N.spk.page = { id = id, e = e, at = now, file = file }
    return file
end
-- 1 = the page can be read, 2 = its line speaks now, nil = no button (no Spoken, no recording, no cell, a screen of ours over the offer)
function N.spk.state()
    N.spk.said = nil
    if type(WC.pmenu) ~= "table" or type(WC.pmenu.SPK) ~= "table" or LOOT.QF.on or LOOT.ms or isOpen("trade") then return nil end
    local file = N.spk.line()
    if not file then return nil end
    local sp = N.spk.on()
    local ok, on = pcall(function()
        local clip = not sp:IsPaused() and sp:GetNowPlaying()
        return type(clip) == "table" and clip.key == file
    end)
    N.spk.said = (ok and on) and 2 or 1
    return N.spk.said
end
-- Spoken's queue changed / a part was switched / its voice packs have loaded: the open page's button follows
function N.spk.hear()
    local sp = N.spk.on()
    if N.spk.heard or not sp or type(sp.RegisterCallback) ~= "function" then return end
    N.spk.heard = pcall(function()
        sp:RegisterCallback("AUDIO_CHANGED", function()
            local was = N.spk.said
            if was and isOpen("quest") and N.spk.state() ~= was then emitSoon() end
        end)
        local function anew() N.spk.page = nil; if isOpen("quest") then emitSoon() end end
        sp:RegisterCallback("PART_SWITCHED", anew)
        sp:RegisterCallback("VOICE_PACKS_LOADED", anew)
    end)
end
-- /wci spkpage   Read aloud on the open page, or Stop while it speaks. A press reads NOW: what speaks makes way
function ACT.spkpage()
    if not isOpen("quest") then return false, "no quest open" end
    local was = N.spk.state()
    if not was then return false, "No recording" end
    local sp, ad, file = N.spk.on(), N.spk.quests(), N.spk.line()
    pcall(sp.StopAll, sp)
    if was == 2 then emitSoon() return true end
    pcall(ad.ReadVisibleQuest, ad, "DS Forever")
    emitSoon()
    local ok, queued = pcall(function()
        for _, clip in ipairs(sp:GetQueue()) do if clip.key == file then return true end end
    end)
    if ok and queued then return true end
    return false, "Spoken could not play it"        -- all of the game's sound off, for one
end
-- i207 OPEN COMPENDIUM (the owner, 2026-12-23, after a player's "something to open the compendium?": "On our Spoken card in Settings. It
-- opens Spoken's window on the top screen"): Spoken's own window, by its own functions. Never opened in a fight, and closed as one
-- starts (N.spk.shut, before the lockdown). While it is up the controller is the game's (PadMap steps aside for the windows of the
-- game's controller manager, where Spoken registers it): the app leaves its room for Home
function N.spk.comp()
    local C = SpokenCompendium
    if type(C) ~= "table" or not N.spk.on() then return nil end
    for _, f in ipairs({ "Toggle", "IsOpen", "Hide" }) do if type(C[f]) ~= "function" then return nil end end
    return C
end
-- the press's column on Quests' pfocus row; nil: no button (no compendium in this Spoken, every part of it off, an older Quests add-on)
function N.spk.book()
    local C = N.spk.comp()
    if not C or type(WC.pmenu) ~= "table" or type(WC.pmenu.SPK) ~= "table" then return nil end
    if type(C.Available) == "function" and not TB(function() return C:Available() end) then return nil end
    return WC.pmenu.SPK.book
end
-- /wci spkbook   already open: it stays open (the press says Open, never close)
function ACT.spkbook()
    local C = N.spk.comp()
    if not C then return false, "Spoken is not loaded" end
    if TB(function() return InCombatLockdown() end) or N.fightNow then return false, "After the fight" end
    if not TB(function() return C:IsOpen() end) then pcall(C.Toggle, C) end
    if TB(function() return C:IsOpen() end) then return true end
    return false, "Did not open"
end
function N.spk.shut()
    local C = N.spk.comp()
    if C and TB(function() return C:IsOpen() end) then pcall(C.Hide, C) end
end
-- Quests' pfocus columns (WC.pmenu.SPK): their taps answer as our own rows' do
function WC.spkTap(cmd) return N.spk.tap(cmd) end
-- at login (before Spoken's own welcome looks, at PLAYER_ENTERING_WORLD) and once more a moment after entering the world
do
    local sf = CreateFrame("Frame")
    sf:SetScript("OnEvent", function(_, event)
        pcall(N.spk.hide)
        pcall(N.spk.watch)
        pcall(N.spk.hear)
        if event == "PLAYER_ENTERING_WORLD" and type(C_Timer) == "table" then C_Timer.After(3, function() pcall(N.spk.hide); pcall(emitSoon) end) end   -- a reload in a fight has no heartbeat to say it
    end)
    pcall(function() sf:RegisterEvent("PLAYER_LOGIN") end)
    pcall(function() sf:RegisterEvent("PLAYER_ENTERING_WORLD") end)
end
-- /wci spkopt close|accept on|off   our stop options, as the app's Settings say them
function ACT.spkopt(which, v)
    if which ~= "close" and which ~= "accept" then return false, "no such option" end
    N.spk[which] = (v == "on")
    emitSoon()
    return true
end
-- /wci spkread on|off   Spoken's own "Read Automatically" (i207). On turns on both switches quests need (its quests part, then Read
-- Automatically); Off turns off Read Automatically alone, so Spoken's Play buttons stay (greetings go by the same switch of Spoken's)
function ACT.spkread(v)
    if v ~= "on" and v ~= "off" then return false, "no such option" end
    local sp, ad = N.spk.on(), N.spk.quests()
    if N.spk.read() == nil then return false, "Spoken's quests are not loaded" end
    if v == "on" and type(sp.SetPartOn) == "function" and type(sp.IsPartOn) == "function" then
        local ok, part = pcall(sp.IsPartOn, sp, "quests")
        if ok and part == false then pcall(sp.SetPartOn, sp, "quests", true) end
    end
    pcall(ad.SetAutoplay, ad, v == "on")
    if N.spk.read() ~= (v == "on") then return false, "Spoken did not take it" end
    return true
end

-- /wci bookprev | booknext   a book's pages (the game's own calls, as its Prev / Next buttons)
function ACT.bookprev()
    if not isOpen("book") then return false, "no book open" end
    if (TN(function() return ItemTextGetPage() end) or 1) <= 1 then return false, "the first page" end
    return run(function() ItemTextPrevPage() end)
end
function ACT.booknext()
    if not isOpen("book") then return false, "no book open" end
    if TB(function() return ItemTextHasNextPage() end) ~= true then return false, "the last page" end
    return run(function() ItemTextNextPage() end)
end

function ACT.close()
    local any = false
    if isOpen("quest") then any = true; CALL(function() CloseQuest() end) end
    if isOpen("merchant") then any = true; CALL(function() CloseMerchant() end) end
    if isOpen("gossip") then any = true; CALL(function() C_GossipInfo.CloseGossip() end) end
    if isOpen("trainer") then any = true; CALL(function() CloseTrainer() end) end
    if isOpen("stable") then any = true; CALL(function() C_StableInfo.ClosePetStables() end) end
    if isOpen("petition") then any = true; CALL(function() ClosePetition() end) end
    if isOpen("book") then any = true; CALL(function() CloseItemText() end) end
    if isOpen("mail") then any = true; CALL(function() CloseMail() end) end
    if isOpen("auction") then any = true; ahCancelBuy(); CALL(function() C_AuctionHouse.CloseAuctionHouse() end) end
    if isOpen("taxi") then any = true; CALL(function() CloseTaxiMap() end) end
    if isOpen("loot") then any = true; CALL(function() CloseLoot() end) end
    if isOpen("bank") then
        any = true
        BANK.hand, BANK.box = nil, false
        CALL(function() if C_Bank and C_Bank.CloseBankFrame then C_Bank.CloseBankFrame() else CloseBankFrame() end end)
    end
    if not any then return false, "nothing open" end
    N.spk.stop("close")
    return true
end

-- ---------------------------------------------------------------- trade actions (i137; N.trd above)
-- "tradein <bag> <slot> <itemID>": a bag item into the first empty traded slot (or the seventh, when it was picked: "tradepick 7")
function ACT.tradein(a, b, c)
    if not isOpen("trade") then return false, "no trade open" end
    if N.trd.tgtNow() then return false, "Stop the spell first" end         -- i199: never your own item as the spell's target
    local bag, sl, id = tonumber(a), tonumber(b), tonumber(c)
    if not (bag and sl) then return false, "no bag slot" end
    local ok, info = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
    if not ok or type(info) ~= "table" or (id and TN(function() return info.itemID end) ~= id) then return false, "that item moved" end
    if TB(function() return info.isLocked end) then return false, "that item is locked" end
    local k = N.trd.dest or N.trd.free()
    if not k then return false, "the trade is full" end
    N.trd.dest = nil
    return run(function()
        if CursorHasItem() then ClearCursor() end
        C_Container.PickupContainerItem(bag, sl)
        ClickTradeButton(k)
    end)
end
-- "tradeout <k>": your item in slot k back to your bags
function ACT.tradeout(a)
    local k = tonumber(a)
    if not (isOpen("trade") and k) then return false, "no trade open" end
    if N.trd.tgtNow() then return false, "Stop the spell first" end         -- i199
    local r = R(function() return GetTradePlayerItemInfo(k) end)
    if not (r and PS(r[1])) then return false, "that slot is empty" end
    return run(function()
        if CursorHasItem() then ClearCursor() end
        ClickTradeButton(k)          -- the game's click on its slot: the item to the cursor
        ClearCursor()                -- and back to where it came from
    end)
end
-- "tradepick <k>": an empty slot chosen; the seventh ("Will not be traded") takes the next item put in, the others need nothing
function ACT.tradepick(a)
    if not isOpen("trade") then return false, "no trade open" end
    if N.trd.tgtNow() then return false, "Stop the spell first" end         -- i199
    local k = tonumber(a)
    N.trd.dest = nil
    N.trd.pick7 = (k == N.trd.SLOTS) or nil          -- i139: the seventh: the list of your soulbound items
    return true
end
-- "tradeench inv <slot> <itemID>" / "tradeench bag <bag> <slot> <itemID>" / "tradeench off": a soulbound item into the seventh slot
function ACT.tradeench(a, b, c, d)
    if not isOpen("trade") then return false, "no trade open" end
    if a == "off" then N.trd.pick7 = nil; return true end
    if N.trd.tgtNow() then return false, "Stop the spell first" end         -- i199
    local k = N.trd.SLOTS
    if a == "inv" then
        local sl, id = tonumber(b), tonumber(c)
        if not sl or TN(function() return GetInventoryItemID("player", sl) end) ~= id then return false, "that item moved" end
        N.trd.pick7 = nil
        return run(function()
            if CursorHasItem() then ClearCursor() end
            PickupInventoryItem(sl)
            ClickTradeButton(k)
        end)
    elseif a == "bag" then
        local bag, sl, id = tonumber(b), tonumber(c), tonumber(d)
        local ok, info = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
        if not ok or type(info) ~= "table" or TN(function() return info.itemID end) ~= id then return false, "that item moved" end
        N.trd.pick7 = nil
        return run(function()
            if CursorHasItem() then ClearCursor() end
            C_Container.PickupContainerItem(bag, sl)
            ClickTradeButton(k)
        end)
    end
    return false, "inv, bag or off"
end
-- "trademoney edit|set|off": the stepper opened (with what is offered now), its amount offered (the game's own call), or left
function ACT.trademoney(a)
    if not isOpen("trade") then return false, "no trade open" end
    if a == "edit" then N.trd.editStart(); return true end
    if a == "off" then N.trd.edit = nil; return true end
    if a ~= "set" then return false, "edit, set or off" end
    local e = N.trd.edit
    if not e then return false, "the stepper is not open" end
    local v = N.trd.copper(e)
    N.trd.edit = nil
    return run(function()
        if C_TradeInfo and type(C_TradeInfo.SetTradeMoney) == "function" then C_TradeInfo.SetTradeMoney(v) else SetTradeMoney(v) end
    end)
end
-- "tradeadj <g|s|c> <step>": the stepper's coin moved (touch: its arrows; the controller: Up / Down)
function ACT.tradeadj(a, b)
    if not isOpen("trade") then return false, "no trade open" end
    local d = tonumber(b)
    if not (a == "g" or a == "s" or a == "c") or not d then return false, "a coin and a step" end
    N.trd.adj(a, d)
    if N.trd.edit then for i, cn in ipairs(N.trd.COINS) do if cn == a then N.trd.edit.sel = i end end end
    return true
end
-- i138: AFTER TRADE IS PRESSED (the user on test15: "there is an are you sure you want to accept trade that pops up on the top
-- screen"): once per trade, a read-only look at what the game shows then - its dialogs (which / top) and any shown global frame
-- named like a popup or a confirm - in one cap line, so the next build can mirror it
function N.trd.probe()
    if N.trd.probed or not isOpen("trade") then return end
    N.trd.probed = true
    local pops, frames = {}, {}
    for i = 1, 4 do
        local f = _G["StaticPopup" .. i]
        if type(f) == "table" and TB(function() return f:IsShown() end) == true then
            pops[#pops + 1] = { i = i, which = TS(function() return f.which end),
                                text = TS(function() return f.text and f.text:GetText() end) or TS(function() return f.Text and f.Text:GetText() end),
                                edit = TB(function() return f.EditBox and f.EditBox:IsShown() end) or nil,
                                money = TB(function() return f.MoneyInputFrame and f.MoneyInputFrame:IsShown() end) or nil,
                                inserted = (type(f.insertedFrame) == "table") or nil }
        end
    end
    local n = 0
    for k, v in pairs(_G) do
        if n >= 12 then break end
        if type(k) == "string" and type(v) == "table" and (k:find("Popup") or k:find("Confirm") or k:find("Dialog")) and not k:find("^StaticPopup%d")
           and type(v.IsShown) == "function" and type(v.GetObjectType) == "function" then
            local ok, sh = pcall(v.IsShown, v)
            if ok and sh == true then n = n + 1; frames[#frames + 1] = k end
        end
    end
    pcall(function() WC.send(WC.encode({ type = "cap", probe = "tradeconfirm", v = IV, pops = pops, frames = frames })); WC.push() end)
end
WC.tradeProbe = function(via)
    if via then pcall(N.trd.log, "act", { c = "accept", via = via }) end      -- i199: the Trade press in the log (Dialogs says how)
    if C_Timer and C_Timer.After then C_Timer.After(0.6, function() pcall(N.trd.probe) end) end
end

-- Trade and Cancel are the dialogs' secure buttons (Dialogs d23); with none built there is nothing safe to call from here
function ACT.tradeaccept() return false, "the Trade button is not ready: press it on the top screen" end
function ACT.tradecancel() return false, "the Cancel button is not ready: press it on the top screen" end
-- "tradestart <unit>": the game's InitiateTrade with that player (this build takes the player's GUID; the unit on an older one)
function ACT.tradestart(a)
    local u = (type(a) == "string" and a ~= "") and a or "target"
    if TB(function() return UnitIsPlayer(u) end) ~= true then return false, "not a player" end
    local g = TS(function() return UnitGUID(u) end)
    if not g then return false, "nobody to trade with" end
    return run(function() if not pcall(InitiateTrade, g) then InitiateTrade(u) end end)
end

-- ---------------------------------------------------------------- tooltips (LATER 1 + 2, user 2026-09-30)
-- "when I am buying something its not really clear what I am buying, like what does this water do, or
-- what are the stats on this armor" / "on quest rewards, I need a tooltip to see what my reward choices
-- actually are". The GAME'S OWN tooltip lines for ONE item at a time: the controller's highlight, else
-- the item a finger selected (a `look` cell on the ipick row: changes nothing in the game). Same line format as
-- Bags / Character: t / c = left text and colour "rrggbb", r / rc = right text and colour. A secret or
-- unreadable line is left out, never guessed. COMPARE: what is worn in the item's slot(s), the same way.
local TIP_MAX = 24
local function hexOf(col)
    if type(col) ~= "table" then return nil end
    local r = TN(function() return col.r end); local g = TN(function() return col.g end); local b = TN(function() return col.b end)
    if not (r and g and b) then return nil end
    local function h(v) return math.max(0, math.min(255, math.floor(v * 255 + 0.5))) end
    return string.format("%02x%02x%02x", h(r), h(g), h(b))
end
-- the game's plural escape "|4singular:plural;" (Thor, 2026-10-01: "(1 |4Hr:Hr; Cooldown)"): the form by the number
-- before it, the plural when there is none
local function plural(t)
    t = t:gsub("(%d+)(%s*)|4([^:;]*):([^;]*);", function(n, sp, one, many)
        return n .. sp .. ((tonumber(n) == 1) and one or many)
    end)
    return (t:gsub("|4[^:;]*:([^;]*);", "%1"))
end
local function tipText(v)
    local t = TS(function() return v end)
    if t and t:byte(1) and t:byte(1) > 3 then return plural(t) end
    return nil
end
-- i160 (issue #233): the game's sell price line - its line type (Enum.TooltipDataLineType.SellPrice, 11 without the enum) and its
-- copper (`price`, what TooltipDataRules.SellPrice hands GameTooltip_OnTooltipAddMoney); nil for every other line or no price
function N.sellPriceOf(ln)
    if N.LT_SELL == nil then N.LT_SELL = TN(function() return Enum.TooltipDataLineType.SellPrice end) or 11 end
    if TN(function() return ln.type end) ~= N.LT_SELL then return nil end
    local p = TN(function() return ln.price end)
    if p and p > 0 then return math.floor(p) end
end
-- the words in front of the coins: the game's own (SELL_PRICE .. ":", as GameTooltip_OnTooltipAddMoney writes them)
function N.sellWords() return (TS(function() return SELL_PRICE end) or "Sell Price") .. ":" end
-- i160 review: [shop] = a worn piece's tooltip (the game's shopping tooltip: no sell price there, TooltipDataRules.SellPrice)
local function linesOf(fn, shop)
    local ok, data = CALL(fn)
    if not ok or type(data) ~= "table" or type(data.lines) ~= "table" then return nil end
    N.tipData = data
    local out = {}
    for i = 1, math.min(#data.lines, TIP_MAX) do
        local ln = data.lines[i]
        if type(ln) == "table" then
            local t = tipText(ln.leftText)
            local m = (not shop) and N.sellPriceOf(ln) or nil          -- the shopping tooltip draws no coins (any words: as before)
            if m then
                out[#out + 1] = { t = t or N.sellWords(), m = m }      -- i160: the sell price, drawn as the game's coins by the app
            elseif t then
                local row = { t = t, c = hexOf(ln.leftColor) }
                local rt = tipText(ln.rightText)
                if rt then row.r = rt; row.rc = hexOf(ln.rightColor) end
                out[#out + 1] = row
            end
        end
    end
    return #out > 0 and out or nil
end
-- where an item is worn: the game's equip location -> the character slots to compare against
local EQUIP_SLOTS = {
    INVTYPE_HEAD = { 1 }, INVTYPE_NECK = { 2 }, INVTYPE_SHOULDER = { 3 }, INVTYPE_BODY = { 4 },
    INVTYPE_CHEST = { 5 }, INVTYPE_ROBE = { 5 }, INVTYPE_WAIST = { 6 }, INVTYPE_LEGS = { 7 },
    INVTYPE_FEET = { 8 }, INVTYPE_WRIST = { 9 }, INVTYPE_HAND = { 10 }, INVTYPE_FINGER = { 11, 12 },
    INVTYPE_TRINKET = { 13, 14 }, INVTYPE_CLOAK = { 15 }, INVTYPE_WEAPON = { 16, 17 },
    INVTYPE_2HWEAPON = { 16 }, INVTYPE_WEAPONMAINHAND = { 16 }, INVTYPE_WEAPONOFFHAND = { 17 },
    INVTYPE_SHIELD = { 17 }, INVTYPE_HOLDABLE = { 17 }, INVTYPE_RANGED = { 18 }, INVTYPE_RANGEDRIGHT = { 18 },
    INVTYPE_THROWN = { 18 }, INVTYPE_RELIC = { 18 }, INVTYPE_TABARD = { 19 },
}
-- the item id behind a look key, and its tooltip reader
local function lookSource(key)
    if type(key) ~= "string" then return nil end
    local w = {}
    for word in key:gmatch("%S+") do w[#w + 1] = word end
    local a, b, c, d = tonumber(w[2]), tonumber(w[3]), tonumber(w[4]), nil
    if w[1] == "buy" and a then
        return b, function() return C_TooltipInfo.GetMerchantItem(a) end
    elseif w[1] == "back" and a then
        return b, function()
            if C_TooltipInfo.GetBuybackItem then return C_TooltipInfo.GetBuybackItem(a) end
            return C_TooltipInfo.GetMerchantBuybackItem(a)
        end
    elseif w[1] == "tslot" and b then
        -- i137: a trade slot, "tslot p|t <k>": yours or the partner's
        local side = w[2]
        return nil, function()
            if side == "p" then return C_TooltipInfo.GetTradePlayerItem(b) end
            return C_TooltipInfo.GetTradeTargetItem(b)
        end
    elseif w[1] == "tradein" and a and b then
        return c, function() return C_TooltipInfo.GetBagItem(a, b) end
    elseif w[1] == "tradeench" and w[2] == "inv" and b then
        return c, function() return C_TooltipInfo.GetInventoryItem("player", b) end
    elseif w[1] == "tradeench" and w[2] == "bag" and b and c then
        return d, function() return C_TooltipInfo.GetBagItem(b, c) end
    elseif (w[1] == "sell" or w[1] == "bag") and a and b then
        -- "bag <bag> <slot> <itemID>": any item in the player's bags (the Bags room's cursor, via WC.tipOf)
        return c, function() return C_TooltipInfo.GetBagItem(a, b) end
    elseif w[1] == "bkslot" and a and b then
        -- i212 (issue 781): a slot of the bank window, the bank's or a bag's; an empty one has nothing to say
        local it = isOpen("bank") and bankItem(a, b)
        if not it then return nil end
        return it.id, function() return C_TooltipInfo.GetBagItem(a, b) end
    elseif w[1] == "reward" and b then
        -- a controller highlight on a reward choice: "reward <questID> <i>"
        return nil, function() return C_TooltipInfo.GetQuestItem("choice", b) end
    elseif w[1] == "train" and a then
        local j = TRN.resolve(a, w[3]) or a           -- i170: the service by its identity, wherever the list moved it
        return nil, function() return C_TooltipInfo.GetTrainerService(j) end
    elseif w[1] == "ahrow" and a and AH.key and N.ahRowLink(a) then
        -- i167 (the user 2026-11-19: "When looking at Items on the AH I cant see their stats in any way for some of them"): an item's
        -- listing is ITS OWN item (its suffix, its level, its stats): the game's buy list shows the row's own link, so do we
        local link = N.ahRowLink(a)
        return TN(function() return (C_Item.GetItemInfoInstant(link)) end), function() return C_TooltipInfo.GetHyperlink(link) end
    elseif w[1] == "ahres" and a and not AH.key and N.ahResLink(a) then
        -- i185 (the user 2026-12-07: "when looking at certain gear peices you cant see the actual stats on that gear until you go in and
        -- look at the prices"): a gear result whose listings the game holds: its first listing's own link, as its listings page shows
        local link = N.ahResLink(a)
        return TN(function() return (C_Item.GetItemInfoInstant(link)) end), function() return C_TooltipInfo.GetHyperlink(link) end
    elseif (w[1] == "ahres" and a) or w[1] == "ahrow" or w[1] == "ahbuy" then
        -- THE AUCTION HOUSE's tooltips (user, 2026-09-30: "we need tool tips in the ah"): a result, or the item opened
        -- (its listings / its price tiers); the game's own item tooltip by its item key
        local key
        if w[1] == "ahres" then key = AH.rs and AH.rs[a] and AH.rs[a].itemKey else key = AH.key end
        local id = key and TN(function() return key.itemID end)
        if not id then return nil end
        local lvl, suf = TN(function() return key.itemLevel end), TN(function() return key.itemSuffix end)
        -- i167: as the game's own browse list (GameTooltip:SetItemKey(id, level, suffix, required level)); a pet cage by its item
        local req = TN(function() return C_AuctionHouse.GetItemKeyRequiredLevel(key) end)
        return id, function()
            if C_TooltipInfo.GetItemKey then return C_TooltipInfo.GetItemKey(id, lvl or 0, suf or 0, req) end
            return C_TooltipInfo.GetItemByID(id)
        end
    elseif w[1] == "loot" and a then
        local link = TS(function() return GetLootSlotLink(a) end)
        local id = link and TN(function() return (C_Item.GetItemInfoInstant(link)) end)
        return id, function() return C_TooltipInfo.GetLootItem(a) end
    elseif w[1] == "roll" and a then
        -- a LOOT ROLL (user, 2026-09-30: a weapon or armour "should probably show it and my currently equipped
        -- compared automatically"): the game's own roll tooltip; the compare and its stat changes as at a vendor
        local link = TS(function() return GetLootRollItemLink(a) end)
        local id = link and TN(function() return (C_Item.GetItemInfoInstant(link)) end)
        return id, function() return C_TooltipInfo.GetLootRollItem(a) end
    elseif w[1] == "qitem" and (w[2] == "choice" or w[2] == "reward") and b then
        return nil, function() return C_TooltipInfo.GetQuestItem(w[2], b) end
    elseif w[1] == "link" and #w == 2 and w[2]:match("^%a+:[%-%d:]+$") then
        -- a LINK in a chat message (Chat, 2026-10-07: the user wants to view what is linked): "link item:19019:0:..." or
        -- "link spell:133", the link's inner part; the game's own tooltip for it, an item's with the compare
        local pl = w[2]
        return tonumber(pl:match("^item:(%d+)")), function() return C_TooltipInfo.GetHyperlink(pl) end
    end
    return nil
end
local function canLook(key) return select(2, lookSource(key)) ~= nil end
-- i167: an item listing's own link (C_AuctionHouse.GetItemSearchResultInfo's itemLink), nil for none
function N.ahRowLink(i)
    local ok, r = CALL(function() return C_AuctionHouse.GetItemSearchResultInfo(AH.key, i) end)
    local link = ok and type(r) == "table" and TS(function() return r.itemLink end)
    if link and link:find("|H") then return link end
end
-- i167: an auction tooltip read before the client has the item's data comes back empty (or a name alone) and nothing asked again:
-- ask the game for the item (C_Item.RequestLoadItemDataByID) and look again shortly, a few times per key at most
N.AH_TIP_TRIES = 8
function N.ahTipRetry(key, id)
    N.ahTipN = N.ahTipN or {}
    local n = N.ahTipN[key] or 0
    if n >= N.AH_TIP_TRIES then return end
    N.ahTipN[key] = n + 1
    if id then CALL(function() C_Item.RequestLoadItemDataByID(id) end) end
    if N.ahTipWait then return end
    N.ahTipWait = true
    local ok = pcall(function() C_Timer.After(0.4, function() N.ahTipWait = nil; if isOpen("auction") then emitSoon() end end) end)
    if not ok then N.ahTipWait = nil end
end
N.canLook = canLook
local function questItemID(kind, i)
    return TN(function() local _, _, _, _, _, id = GetQuestItemInfo(kind, i); return id end)
end
-- i159 (bags-nocmp1): opt.nw = no worn tooltips (the compare entries carry only the game's stat changes; see IV)
function N.tipOf(key, opt)
    if type(key) ~= "string" or not C_TooltipInfo then return nil end
    local noWorn = type(opt) == "table" and opt.nw == true
    local id, fn = lookSource(key)
    if not fn then return nil end
    -- i185: a gear result without its listings yet: asked for (once per item key, the cursor resting)
    local ri = tonumber(key:match("^ahres (%d+)$") or "")
    if ri and not AH.key and not N.ahResLink(ri) then pcall(N.ahPeek, ri) end
    N.tipData = nil
    local lines = linesOf(fn)
    -- i156: the item's own tooltip data, kept from this one read for the compare below (it was read a second time for it)
    local data = N.tipData
    if key:match("^ah") and (not lines or #lines < 2) then N.ahTipRetry(key, id) end
    if not lines then return { key = key, none = true } end
    local tip = { key = key, lines = lines }
    if not id then
        local k, i = key:match("^qitem (%a+) (%d+)$")
        if k then id = questItemID(k, tonumber(i)) end
        local ci = key:match("^reward %d+ (%d+)$")
        if ci then id = questItemID("choice", tonumber(ci)) end
    end
    if id then
        local loc = TS(function() return select(4, C_Item.GetItemInfoInstant(id)) end)
        local slots = loc and EQUIP_SLOTS[loc]
        -- i157 (bags-act1, the user's pick 2026-11-13: "a two-hander compares vs main hand + off hand together"): a two-hander shows
        -- both worn hands, its stat changes counted against the pair (the game's paired comparison) under the main hand; an off-hand
        -- piece while a two-hander is worn (the off hand empty) compares with that two-hander
        local twoH = loc == "INVTYPE_2HWEAPON"
        if twoH then slots = { 16, 17 } end
        if slots and (loc == "INVTYPE_WEAPONOFFHAND" or loc == "INVTYPE_SHIELD" or loc == "INVTYPE_HOLDABLE")
           and not TN(function() return GetInventoryItemID("player", 17) end) then
            local ml = TS(function() return GetInventoryItemLink("player", 16) end)
            local mloc = ml and TS(function() return select(4, C_Item.GetItemInfoInstant(ml)) end)
            if mloc == "INVTYPE_2HWEAPON" then slots = { 16 } end
        end
        local pairLink = twoH and TN(function() return GetInventoryItemID("player", 16) end)
            and TS(function() return GetInventoryItemLink("player", 17) end) or nil
        if slots then
            local cmp = {}
            -- the item looked at, as the game's comparison wants it (its guid or its link)
            local item = nil
            if type(data) == "table" then
                local guid, link = TS(function() return data.guid end), TS(function() return data.hyperlink end)
                if guid then item = { guid = guid } elseif link then item = { hyperlink = link } end
            end
            for _, sl in ipairs(slots) do
                if TN(function() return GetInventoryItemID("player", sl) end) then
                    -- i159: the Bags room's hover shows no worn piece (the user: "I dont want to see that"): its tooltip is not read
                    local l
                    if noWorn then l = {} else l = linesOf(function() return C_TooltipInfo.GetInventoryItem("player", sl) end, true) end
                    if l then
                        -- THE STAT CHANGES (user, 2026-09-30: "The compare is missing the stat changes"): the game's own
                        -- lines from C_TooltipComparison.GetItemComparisonDelta, under its own header, as its shopping
                        -- tooltip adds them; nothing is computed here
                        local link = TS(function() return GetInventoryItemLink("player", sl) end)
                        -- i157: a two-hander's off hand: its loss is in the main hand's changes (pair = 16), none of its own
                        local paired = twoH and sl == 17 and TN(function() return GetInventoryItemID("player", 16) end) ~= nil
                        local entry = { slot = sl, lines = l }
                        if noWorn then entry.nw = true end
                        if paired then entry.pair = 16 end
                        if twoH and sl == 16 and pairLink then entry.with = 17 end
                        if not paired and item and link and C_TooltipComparison and C_TooltipComparison.GetItemComparisonDelta then
                            local ok, delta
                            if entry.with then
                                -- the game's own pair form (comparisonItem, equippedItem, pairedItem, addPairedStats); a build without it
                                -- errors or gives nothing, and then the app counts the pair from the items' stats (no delta here)
                                ok, delta = CALL(function() return C_TooltipComparison.GetItemComparisonDelta(item, { hyperlink = link },
                                    { hyperlink = pairLink }, true) end)
                                if not (ok and type(delta) == "table" and #delta > 0) then ok, delta = false, nil end
                                -- i158: a build that IGNORES the extra arguments answers the main hand's changes alone; the same
                                -- lines as the plain form = not the pair's: nothing given (the app counts against both hands)
                                if ok then
                                    local ok1, one = CALL(function() return C_TooltipComparison.GetItemComparisonDelta(item, { hyperlink = link }) end)
                                    if ok1 and type(one) == "table" and #one == #delta then
                                        local same = true
                                        for k = 1, #one do if TS(function() return one[k] end) ~= TS(function() return delta[k] end) then same = false end end
                                        if same then ok, delta = false, nil end
                                    end
                                end
                            else
                                ok, delta = CALL(function() return C_TooltipComparison.GetItemComparisonDelta(item, { hyperlink = link }) end)
                            end
                            if ok and type(delta) == "table" and #delta > 0 then
                                local n0 = #l
                                l[#l + 1] = { t = " " }
                                l[#l + 1] = { t = TS(function() return ITEM_DELTA_DESCRIPTION end) or "If you replace this item, the following stat changes will occur:", c = "ffd100" }
                                for _, dl in ipairs(delta) do
                                    local txt = TS(function() return dl end)
                                    if txt then
                                        -- the game colours only the number ("|cff00ff00+129|r Armor"): the line takes that
                                        -- colour (green a gain, red a loss) and every code is stripped (user: "a string of text")
                                        local hex = txt:match("|c%x%x(%x%x%x%x%x%x)")
                                        local clean = (txt:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", ""))
                                        l[#l + 1] = { t = clean, c = hex and hex:lower() or "ffffff" }
                                    end
                                end
                                -- i157: how many of the last lines are the game's changes (the app's compare: its own count only
                                -- where the game gave none)
                                if #l - n0 - 2 > 0 then entry.dn = #l - n0 - 2 end
                            end
                        end
                        cmp[#cmp + 1] = entry
                    end
                end
            end
            if #cmp > 0 then tip.cmp = cmp end
        end
    end
    return tip
end
-- /wci look <key...>   the item a finger selected; nothing happens in the game
-- Dialogs.lua's loot rolls: their cells and the selected roll's tooltip (with the compare)
-- i162: a roll the dialogs read before this file's next document gets its cells now (its first document carries them); only the rolls
-- that carry cells (LOOT.openRolls), so assignSlots keeps exactly these
WC.rollCells = function(id)
    if ROLLCELLS[id] then return ROLLCELLS[id] end
    for _, o in ipairs(LOOT.openRolls()) do if o == id then return LOOT.rollCellsFor(id) end end
end
WC.rollTip = function(id) return N.tipOf("roll " .. tostring(id)) end
-- the tooltip of a key, with the compare and its stat changes, for other rooms (Bags: "bag <bag> <slot> <itemID>")
-- i159: opt = { nw = true } (Bags): the compare without the worn pieces' tooltips, only the game's stat changes
WC.tipOf = function(key, opt) return N.tipOf(key, opt) end
function ACT.look(a, b, c, d)
    local key = table.concat({ a, b, c, d }, " ")
    if not (a and canLook(key)) then return false, "nothing to look at" end
    N.look = key
    -- what a finger selected is where the controller cursor goes on (LATER 19: the selected thing is the
    -- natural starting point)
    if N.holding and N.mode and navFind(key) and N.cur ~= key then N.cur, N.ts = key, 0 end
    emitSoon()
    return true
end

-- ---------------------------------------------------------------- auction house actions
local function ahSorts() return AH.sortList("item") end

-- i185 (the user 2026-12-07: "when looking at certain gear peices you cant see the actual stats on that gear until you go in and look at
-- the prices. thats turbo shit, let me see the stats please."): a browse result is an ITEM KEY (item, level, suffix); its tooltip by the
-- key is the base item, and a piece whose stats come with the listing (a random suffix, bonus stats) shows none. A listing's own link has
-- them. N.ahResLink: a result's first listing's link when the game holds its listings (any search of that key: the listings page opened
-- before, or N.ahPeek). N.ahPeek: a gear result the cursor rests on: its listings asked for once per item key (SendSearchQuery, the
-- game's own search; the throttle respected), the tooltip comes back with ITEM_SEARCH_RESULTS_UPDATED. Never a commodity, never a
-- result that is not worn gear, never with an item opened (AH.key: its own listings are the page).
N.AH_PEEK_S = 0.35
function N.ahResLink(i)
    local r = AH.rs and AH.rs[i]
    local key = r and r.itemKey
    if not key then return nil end
    local n = TN(function() return C_AuctionHouse.GetNumItemSearchResults(key) end) or 0
    for j = 1, math.min(n, 3) do
        local ok, sr = CALL(function() return C_AuctionHouse.GetItemSearchResultInfo(key, j) end)
        local link = ok and type(sr) == "table" and TS(function() return sr.itemLink end)
        if link and link:find("|H") then return link end
    end
end
function N.ahPeekKey(key)
    return table.concat({ TN(function() return key.itemID end) or 0, TN(function() return key.itemLevel end) or 0,
        TN(function() return key.itemSuffix end) or 0, TN(function() return key.battlePetSpeciesID end) or 0 }, ":")
end
function N.ahPeek(i)
    local r = AH.rs and AH.rs[i]
    local key = r and r.itemKey
    local id = key and TN(function() return key.itemID end)
    if not id or AH.key then return end
    local info = ahKeyInfo(key)
    if info and TB(function() return info.isCommodity end) then return end
    local loc = TS(function() return select(4, C_Item.GetItemInfoInstant(id)) end)
    if not (loc and EQUIP_SLOTS[loc]) then return end
    N.ahPeeked = N.ahPeeked or {}
    local k = N.ahPeekKey(key)
    if N.ahPeeked[k] then return end
    N.ahPeekWant = { i = i, k = k, key = key }
    if N.ahPeekTimer then return end
    N.ahPeekTimer = true
    local ok = pcall(C_Timer.After, N.AH_PEEK_S, function() N.ahPeekTimer = nil; pcall(N.ahPeekGo) end)
    if not ok then N.ahPeekTimer = nil end
end
function N.ahPeekGo()
    local w = N.ahPeekWant or N.ahPeekWait
    N.ahPeekWant, N.ahPeekWait = nil, nil
    if not w or AH.key or not isOpen("auction") then return end
    local want = "ahres " .. w.i
    if N.cur ~= want and N.look ~= want then return end                -- the cursor (or the finger) moved on: nothing asked
    local r = AH.rs and AH.rs[w.i]
    if not (r and r.itemKey and N.ahPeekKey(r.itemKey) == w.k) then return end
    if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then N.ahPeekWait = w; return end
    N.ahPeeked = N.ahPeeked or {}
    N.ahPeeked[w.k] = true
    CALL(function() C_AuctionHouse.SendSearchQuery(w.key, ahSorts(), true) end)
end

-- i184 (the user 2026-12-07: "when buying something on the AH sometimes I think someone else buys the same thing so it just kinda sits
-- there and looks like you buy something when you dont. I want it to drop that entry or refresh the list where your cursor is currently
-- at so that you can keep going as normal"): a listing's PlaceBid waits for the game's answer. Only the game's own events and its own
-- error text; nothing read off the screen. Every ending asks for the listings again; the cursor keeps its place (N.curAt clamps it).
-- Nothing here buys: the PlaceBid was the player's press, and none is ever made again from an answer.
function AH.waitBuy(auction, row, t)
    local tok = { auction = auction, row = row, at = t }
    AH.placed = tok
    pcall(C_Timer.After, AH.BUY_WAIT, function() if AH.placed == tok then pcall(AH.buyLate) end end)
end
function AH.buyEnd(ok, words, goneID)
    AH.placed = nil
    AH.holdKeep()               -- i186: the cursor's place in the listings, held while they come again
    if goneID then AH.gone[goneID] = true end
    AH.buyMsg = { ok = ok, words = words, t = TN(function() return GetTime() end) or 0 }
    pcall(AH.requery)
    emitSoon()
end
function AH.buyDone(auctionID)
    local p = AH.placed
    if not p then return end
    local id = TN(function() return auctionID end)
    if id and id ~= p.auction then return end
    AH.buyEnd(true, "Bought", p.auction)
end
function AH.buyGone()
    local p = AH.placed
    if p then AH.buyEnd(false, "Already sold", p.auction) end
end
function AH.buyError(err)
    if not AH.placed then return end
    local e = TN(function() return err end)
    local E = type(Enum) == "table" and type(Enum.AuctionHouseError) == "table" and Enum.AuctionHouseError or {}
    if e ~= nil and e == E.ItemNotFound then return AH.buyGone() end
    if e ~= nil and e == E.NotEnoughMoney then return AH.buyEnd(false, "Not enough money", nil) end
    AH.buyEnd(false, "The game did not buy it", nil)
end
function AH.buyLate()
    if AH.placed then AH.buyEnd(false, "No answer from the game", nil) end
end
-- the open item's listings (or price tiers) asked for again; the throttle busy: once it is ready (AUCTION_HOUSE_THROTTLED_SYSTEM_READY)
function AH.requery()
    local key = AH.key
    if not key then AH.requeryWait = nil; return end
    if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then AH.requeryWait = true; return end
    AH.requeryWait = nil
    CALL(function() C_AuctionHouse.SendSearchQuery(key, ahSorts(), true) end)
end
-- the game's browse query: the word, the level range, the filters checked, plus the category's own (and its implicit filter)
function AH.browse()
    if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then return false, "the auction house is busy: one moment" end
    local cat = (#AH.path > 0) and ahCategory(AH.path) or nil
    if #AH.path > 0 and not cat then return false, "no such category" end
    local filters = {}
    for k, v in pairs(AH.filters()) do if v then filters[#filters + 1] = k end end
    table.sort(filters)
    if cat and cat.implicitFilter then filters[#filters + 1] = cat.implicitFilter end
    local query = { searchString = AH.search.text, sorts = AH.sortList("browse"), filters = filters,
                    itemClassFilters = (cat and cat.filters) or {},
                    minLevel = tonumber(AH.search.min) or 0, maxLevel = tonumber(AH.search.max) or 0 }
    local done, err
    if AH.fav then
        -- i172: the favourites list, sorted as the browse is (the game's QueryAll(AllFavorites): SearchForFavorites(sorts))
        done, err = run(function() C_AuctionHouse.SearchForFavorites(AH.sortList("browse")) end)
    else
        done, err = run(function() C_AuctionHouse.SendBrowseQuery(query) end)
        AH.lastQuery = query
    end
    if done then AH.results, AH.key, AH.buy = true, nil, nil end
    return done, err
end
-- /wci ahfav [i|key]   i172: the game's favourite star on an item, turned over (C_AuctionHouse.SetFavoriteItem(itemKey, not IsFavoriteItem),
-- what the game's own star button and its row menu call; not restricted). `i` = the browse result; `key` = the item opened; no word =
-- a finger's row number (AH.pick, the iqty cell just before) or else the item opened
function AH.favKey(a)
    local pick = AH.pick
    AH.pick = nil
    local i = tonumber(a)
    if not i and a == nil and pick and (TN(function() return GetTime() end) or 0) - pick.at <= AH.PICK_S then i = pick.k end
    if i then
        if AH.key then return nil end
        local r = AH.rs and AH.rs[i]
        return r and r.itemKey or nil
    end
    return AH.key
end
function ACT.ahfav(a)
    if not isOpen("auction") then return false, "no auction house open" end
    local key = AH.favKey(a)
    if type(key) ~= "table" then return false, "no item" end
    if TB(function() return C_AuctionHouse.FavoritesAreAvailable() end) == false then return false, "Favorites unavailable" end
    local on = AH.isFav(key) == true
    if not on and TB(function() return C_AuctionHouse.HasMaxFavorites() end) == true then return false, "Favorites full" end
    local done, err = run(function() C_AuctionHouse.SetFavoriteItem(key, not on) end)
    emitSoon()
    return done, err
end
-- i172b: the window opens on Favorites when the player has some (the game's AuctionHouseFrame OnShow: QueryAll(AllFavorites))
function AH.openFav()
    if TB(function() return C_AuctionHouse.HasFavorites() end) ~= true then return end
    AH.fav = true
    if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then AH.favWait = true; return end
    if not AH.browse() then AH.favWait = true end
end
-- the controller's Select (i172b; RT in i172): the row under the cursor, or the item opened (nil = nothing to star here)
function AH.favCmd()
    if AH.filtersOpen or AH.tab ~= "browse" then return nil end
    if AH.key then return "ahfav key" end
    local i = tostring(N.cur or ""):match("^ahres (%d+)$")
    return i and ("ahfav " .. i) or nil
end
local function ahIsOpen() return isOpen("auction") end
-- a commodity's quantity, one step (X / Y, or a tap on - / +): never past what is listed; a change cancels an armed purchase
local function ahStep(d)
    local info = AH.key and ahKeyInfo(AH.key)
    if not (info and TB(function() return info.isCommodity end)) then return false, "not a commodity" end
    local avail = 0
    local id = TN(function() return AH.key.itemID end)
    local n = id and TN(function() return C_AuctionHouse.GetNumCommoditySearchResults(id) end) or 0
    for i = 1, n do
        local ok, r = CALL(function() return C_AuctionHouse.GetCommoditySearchResultInfo(id, i) end)
        if ok and type(r) == "table" and not TB(function() return r.containsOwnerItem end) then avail = avail + (TN(function() return r.quantity end) or 0) end
    end
    local q = math.max(1, math.min(math.max(1, avail), AH.qty + d))
    if q ~= AH.qty then AH.qty = q; ahCancelBuy() end
    emitSoon()
    return true
end
-- i210 (issue 772: "I need to manually press x to increase purchase amount, where I would like to just click on a stack (or multiple) and
-- purchase the whole bunch"): X / Y on a commodity. One step on the press; held past AH.HOLD_FIRST seconds steps of ten every AH.HOLD_EVERY
-- (the vendor's hold), of a hundred after AH.HOLD_FAST steps, until the release, another key or the item closed. Only the number moves:
-- the purchase is still Buy Now and its confirm, each its own press
AH.HOLD_FIRST, AH.HOLD_EVERY, AH.HOLD_FAST = 0.5, 0.25, 10
function AH.qtyKey(key, down)
    if not down then
        if AH.held and AH.held.key == key then AH.held = nil end
        return false
    end
    local d = (key == "PAD3") and 1 or -1
    local item = AH.key
    if not ahStep(d) then return false end
    local rec = { key = key, at = TN(function() return GetTime() end) or 0, n = 0 }
    AH.held = rec
    local function step()
        if AH.held ~= rec then return end
        if not (N.holding and ahIsOpen() and AH.key == item) or AH.buy then AH.held = nil; return end
        if (TN(function() return GetTime() end) or 0) - rec.at >= AH.HOLD_FIRST then
            rec.n = rec.n + 1
            ahStep(d * ((rec.n > AH.HOLD_FAST) and 100 or 10))
        end
        pcall(C_Timer.After, AH.HOLD_EVERY, step)
    end
    pcall(C_Timer.After, AH.HOLD_EVERY, step)
    return true
end
-- i211 (issue 772: "it isn't perfectly sorted. Example : red wolf meat / mystery meat"; the player's picture: 3s 24c, 3s 83c, 3s 25c): the
-- game's price tiers can come out of order, so they are put by price here, the document's rows and a finger's row number (AH.upTo) alike.
-- The purchase itself never names a tier: the game fills a quantity and says its total before the confirm. At most AH.TIERS_MAX are read
AH.TIERS_MAX = 120
function AH.tiers(id)
    local out = {}
    local n = id and TN(function() return C_AuctionHouse.GetNumCommoditySearchResults(id) end) or 0
    for i = 1, math.min(n, AH.TIERS_MAX) do
        local ok, r = CALL(function() return C_AuctionHouse.GetCommoditySearchResultInfo(id, i) end)
        if ok and type(r) == "table" then
            out[#out + 1] = { at = i, price = TN(function() return r.unitPrice end), count = TN(function() return r.quantity end) or 0,
                              mine = TB(function() return r.containsOwnerItem end) }
        end
    end
    table.sort(out, function(a, b)
        local x, y = a.price or math.huge, b.price or math.huge
        if x ~= y then return x < y end
        return a.at < b.at
    end)
    return out
end
-- i211 ("when purchasing multiple items ... it doesn't update the AH listings"): bought: said, one again, and the tiers asked for anew
function AH.bought()
    AH.buy = nil
    AH.qty = 1
    AH.holdKeep()                           -- i186: the cursor stays on Buy while they come
    AH.buyMsg = { ok = true, words = "Bought", t = TN(function() return GetTime() end) or 0 }
    pcall(AH.requery)
    emitSoon()
end
-- a commodity's tiers from the cheapest to the [k]th (yours left out: the game never sells you your own); 0 = none
function AH.upTo(k)
    local id = AH.key and TN(function() return AH.key.itemID end)
    local sum = 0
    for i, r in ipairs(AH.tiers(id)) do
        if i > k then break end
        if not r.mine then sum = sum + r.count end
    end
    return sum
end
-- i211: the auction house's fixed commands by number, for the shared "ahdo" cell (assignSlots). The order never changes while the game
-- runs, so a number can never name another command. The document says AH.NUM + n where a command has no cell of its own
AH.NUM = 100
AH.CMDS = { "ahtab browse", "ahtab sell", "ahtab owned", "ahback", "ahbuy", "ahqty less", "ahqty more", "ahreset", "ahsearch", "ahedit text",
            "ahfilters on", "ahfilters off", "ahedit min", "ahedit max", "ahfclear", "ahsort browse Price", "ahsort browse Name",
            "ahsort browse Level", "ahsort item Buyout", "ahsort item Bid", "ahsort owned Name", "ahsort owned Bid", "ahsort owned Buyout",
            "ahsort owned TimeRemaining", "ahcat fav" }
for i = 1, 15 do AH.CMDS[#AH.CMDS + 1] = "ahcat " .. i end             -- 26..40: the categories at the top level
function AH.cmdNo(key)
    if not (AH.cells and AH.cells.cmd) then return nil end
    for n, c in ipairs(AH.CMDS) do if c == key then return AH.NUM + n end end
end
-- the number of the iqty cell just before, used once
function AH.pickNo()
    local pick = AH.pick
    AH.pick = nil
    if not (pick and (TN(function() return GetTime() end) or 0) - pick.at <= AH.PICK_S) then return nil end
    return pick.k
end
-- /wci ahdo   the command of that number, exactly as its own cell runs it
function ACT.ahdo()
    local k = AH.pickNo()
    if not ahIsOpen() then return false, "no auction house open" end
    local cmd = k and AH.CMDS[k]
    if not cmd then return false, "press it again" end
    local name, a, b = cmd:match("^(%S+) ?(%S*) ?(%S*)$")
    return ACT[name](a ~= "" and a or nil, b ~= "" and b or nil)
end
-- /wci ahpick   the row of that number: a listing or a price tier with an item open (ACT.ahlist), else a result of the list
function ACT.ahpick()
    if AH.key then return ACT.ahlist() end
    local k = AH.pickNo()
    if not k then return false, "press it again" end
    return ACT.ahres(tostring(k))
end
-- /wci ahqty less|more   touch's - / + on a commodity's quantity
function ACT.ahqty(a)
    if not ahIsOpen() then return false, "no auction house open" end
    return ahStep((a == "more") and 1 or -1)
end
-- i171: the game's tab order (AuctionHouseFrame: Buy, Sell, Auctions); [d] = +1 (R) / -1 (L); nil past either end
AH.TABS = { "browse", "sell", "owned" }
function AH.tabStep(tab, d)
    local at = 1
    for k, t in ipairs(AH.TABS) do if t == tab then at = k end end
    return AH.TABS[at + d]
end
-- /wci ahtab browse|sell|owned
function ACT.ahtab(a)
    if not ahIsOpen() then return false, "no auction house open" end
    if a ~= "browse" and a ~= "owned" and a ~= "sell" then return false, "no such tab" end
    ahCancelBuy()
    AH.tab, AH.cancel = a, nil
    if a ~= "browse" then AH.filtersOpen = false end        -- the Filter list is Buy's: it kept the cursor, unseen, on the new tab
    if AH.sell then AH.sell.armedAt = nil end
    AH.hookWarn()
    if a == "owned" then CALL(function() C_AuctionHouse.QueryOwnedAuctions(AH.sortList("owned")) end) end
    emitSoon()
    return true
end
-- /wci ahcat <path>   a category anywhere in the tree ("5" or "5.1"): browse it (its sub-categories open under it)
function ACT.ahcat(a)
    if not ahIsOpen() then return false, "no auction house open" end
    if a == "fav" then
        -- i172: Favorites (the game's star button over its categories); pressed again while shown it folds as a category does
        ahCancelBuy()
        if AH.fav and not AH.key then AH.fav, AH.results, AH.rs = nil, nil, nil; emitSoon(); return true end
        if TB(function() return C_AuctionHouse.HasFavorites() end) ~= true then return false, "No favorites" end
        if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then return false, "the auction house is busy: one moment" end
        AH.fav, AH.path, AH.key, AH.buy, AH.tab, AH.filtersOpen = true, {}, nil, nil, "browse", false
        return AH.browse()
    end
    local path = {}
    for n in tostring(a or ""):gmatch("%d+") do path[#path + 1] = tonumber(n) end
    if #path == 0 then return false, "no such category" end
    local cat = ahCategory(path)
    if not cat then return false, "no such category" end
    -- i167 (the user 2026-11-19: "Tapping on a category in the ah a second time should collapse or deselect the category"): the one
    -- selected, pressed again, goes up a level as the game's list does - its sub-categories fold, a sub-category is deselected
    local same = (#path == #AH.path) and not AH.key
    if same then for k = 1, #path do if path[k] ~= AH.path[k] then same = false end end end
    if same and not AH.fav then
        local up = {}
        for k = 1, #path - 1 do up[k] = path[k] end
        ahCancelBuy()
        AH.path, AH.key, AH.buy = up, nil, nil
        if #up == 0 then AH.results = nil; emitSoon(); return true end
        return AH.browse()
    end
    if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then return false, "the auction house is busy: one moment" end
    AH.path, AH.key, AH.buy, AH.fav = path, nil, nil, nil
    return AH.browse()            -- 1.0.8: with the search word, the level range and the filters, as the game's Search
end
-- /wci ahreset   i167: Reset over the categories - the word, the level range, the filters and the category back to the game's own start
-- (the browse as the window opens: nothing asked yet). No game call.
function ACT.ahreset()
    if not ahIsOpen() then return false, "no auction house open" end
    N.kbdClose()
    ahCancelBuy()
    AH.path, AH.results, AH.key, AH.buy, AH.lastRes, AH.fav = {}, nil, nil, nil, nil, nil
    AH.search.text, AH.search.min, AH.search.max = "", "", ""
    AH.search.filters = AH.filterDefaults()
    AH.tab, AH.filtersOpen = "browse", false
    emitSoon()
    return true
end
-- /wci ahsearch   the game's Search button: the word, the range and the filters, in the category browsed (or all of them)
function ACT.ahsearch()
    if not ahIsOpen() then return false, "no auction house open" end
    N.kbdClose()
    AH.tab, AH.filtersOpen, AH.fav = "browse", false, nil
    return AH.browse()
end
-- /wci ahedit text|min|max   the search box, or the Filter list's level range: the keyboard opens on it. Done on the word searches
-- (the game's Enter in its search box); the range waits for Search.
function ACT.ahedit(a, v)
    if not ahIsOpen() then return false, "no auction house open" end
    local max = AH.FIELD[a]
    if not max then return false, "no such field" end
    return N.kbdOpen("ah" .. a, AH.search[a], max, function(t)
        if not ahIsOpen() then return false, "the auction house closed" end
        t = tostring(t or "")
        if a ~= "text" then
            t = t:gsub("%s", "")
            if t ~= "" and not t:match("^%d+$") then return false, "numbers only" end
            t = (t == "") and "" or tostring(tonumber(t))
        end
        AH.search[a] = t
        if a == "text" then AH.tab, AH.filtersOpen, AH.fav = "browse", false, nil; AH.browse() end
        return true
    end, v == "v" and N.VOICE_FIELD["ahedit " .. a])
end
-- /wci ahfilters on|off   the game's Filter list
function ACT.ahfilters(a)
    if not ahIsOpen() then return false, "no auction house open" end
    if a ~= "on" and a ~= "off" then return false, "on or off" end
    AH.filtersOpen = (a == "on")
    emitSoon()
    return true
end
-- /wci ahfilter <Enum.AuctionHouseFilter>   one checkbox of the Filter list
function ACT.ahfilter(a)
    local f = tonumber(a)
    if not (f and ahIsOpen()) then return false, "no auction house open" end
    local on = AH.filters()
    on[f] = not on[f]
    emitSoon()
    return true
end
-- /wci ahfclear   the game's Clear: the filters back to its defaults and no level range
function ACT.ahfclear()
    if not ahIsOpen() then return false, "no auction house open" end
    AH.search.filters, AH.search.min, AH.search.max = AH.filterDefaults(), "", ""
    emitSoon()
    return true
end
-- /wci ahsort browse|item|owned <Price|Name|Level|Buyout|Bid|TimeRemaining>   a column header pressed: the game's sort, asked again
function ACT.ahsort(ctx, name)
    if not ahIsOpen() then return false, "no auction house open" end
    if not (AH.SORTABLE[ctx] and AH.SORTABLE[ctx][name]) then return false, "not a sortable column" end
    if not AH.sortEnum(name) then return false, "this build has no such sort" end
    AH.addSort(ctx, name)
    if ctx == "browse" and AH.results and not AH.key then return AH.browse() end
    if ctx == "item" and AH.key then
        ahCancelBuy()
        return run(function() C_AuctionHouse.SendSearchQuery(AH.key, AH.sortList("item"), true) end)
    end
    if ctx == "owned" and AH.tab == "owned" then
        return run(function() C_AuctionHouse.QueryOwnedAuctions(AH.sortList("owned")) end)
    end
    emitSoon()
    return true
end
-- /wci ahres <i>   one result: ask for its listings (an item) or its price tiers (a commodity)
function ACT.ahres(a)
    local i = tonumber(a)
    if not (i and ahIsOpen()) then return false, "no auction house open" end
    local r = AH.rs and AH.rs[i]
    if not (r and r.itemKey) then return false, "the results changed" end
    ahCancelBuy()
    AH.key, AH.qty, AH.res = r.itemKey, 1, i
    -- i186: the item's listings (or tiers) are on their way: the cursor waits in the list for them, not on the categories
    local info = ahKeyInfo(r.itemKey)
    local id = TN(function() return r.itemKey.itemID end)
    local com = info and TB(function() return info.isCommodity end)
    AH.hold = { sig = "ah|item|" .. tostring(id), idx = 1, id = com and "ahbuy" or "ahrow 1", t = TN(function() return GetTime() end) or 0 }
    return run(function() C_AuctionHouse.SendSearchQuery(r.itemKey, ahSorts(), true) end)
end
-- /wci ahbuy   a commodity, AH.qty of it: press 1 starts the game's purchase (its total comes back), press 2 confirms
function ACT.ahbuy()
    if not ahIsOpen() then return false, "no auction house open" end
    local key = AH.key
    local info = key and ahKeyInfo(key)
    local id = key and TN(function() return key.itemID end)
    if not (id and info and TB(function() return info.isCommodity end)) then return false, "nothing to buy" end
    local t = TN(function() return GetTime() end) or 0
    local b = AH.buy
    if b and b.kind == "commodity" and b.armedAt and t - b.armedAt <= AH_ARM and b.qty == AH.qty then
        if (TN(function() return GetMoney() end) or 0) < (b.total or 0) then ahCancelBuy(); return false, "not enough money" end
        AH.buy = nil
        local done, err = run(function() C_AuctionHouse.ConfirmCommoditiesPurchase(id, b.qty) end)
        if done then AH.holdHere() end          -- i186: the cursor held on Buy while the price tiers come again
        return done, err
    end
    ahCancelBuy()
    local done, err = run(function() C_AuctionHouse.StartCommoditiesPurchase(id, AH.qty) end)
    if done then AH.buy = { kind = "commodity", qty = AH.qty, started = true, waiting = true } end
    return done, err
end
-- /wci ahrow <i>   an item's listing: press 1 arms it with its buyout, press 2 (same listing) buys it (PlaceBid)
function ACT.ahrow(a)
    local i = tonumber(a)
    AH.hold = nil                   -- i184: a press of the player's own: the cursor is theirs again
    if not (i and ahIsOpen() and AH.key) then return false, "no auction house open" end
    local ok, r = CALL(function() return C_AuctionHouse.GetItemSearchResultInfo(AH.key, i) end)
    if not (ok and type(r) == "table") then return false, "the listings changed" end
    local auction, buyout = TN(function() return r.auctionID end), TN(function() return r.buyoutAmount end)
    if not (auction and buyout and buyout > 0) then return false, "no buyout on this one" end
    if TB(function() return r.containsOwnerItem end) then return false, "that one is yours" end
    local t = TN(function() return GetTime() end) or 0
    local b = AH.buy
    if b and b.kind == "item" and b.row == i and b.armedAt and t - b.armedAt <= AH_ARM then
        if (TN(function() return GetMoney() end) or 0) < buyout then AH.buy = nil; return false, "not enough money" end
        AH.buy = nil
        local done, err = run(function() C_AuctionHouse.PlaceBid(auction, buyout) end)
        if done then AH.holdHere(); AH.waitBuy(auction, i, t) end        -- i184: the game's answer (or none) ends it; never a second PlaceBid (i186: the cursor held)
        return done, err
    end
    AH.buy = { kind = "item", row = i, total = buyout, qty = TN(function() return r.quantity end), armedAt = t }
    emitSoon()
    return true
end
-- /wci ahlist   i174: a finger's listing - the row's number from the iqty cell just before (AH.pick, used once, within AH.PICK_S), then
-- ACT.ahrow on it (press 1 arms, press 2 on the same row buys). No number, or an old one: refused, nothing armed
function ACT.ahlist()
    local pick = AH.pick
    AH.pick = nil
    if not (ahIsOpen() and AH.key) then return false, "no auction house open" end
    if not (pick and (TN(function() return GetTime() end) or 0) - pick.at <= AH.PICK_S) then return false, "choose a listing first" end
    -- i210: a commodity's row is a price tier: the quantity becomes all there is up to it (nothing is bought or armed)
    local info = ahKeyInfo(AH.key)
    if info and TB(function() return info.isCommodity end) then
        local n = AH.upTo(pick.k)
        if n < 1 then return false, "nothing to buy there" end
        return ahStep(n - AH.qty)
    end
    return ACT.ahrow(tostring(pick.k))
end
-- ---------------------------------------------------------------- the auction house: SELL and CANCEL (1.0.9)
-- The user (1.0.9, "Yes, build it"): post from the bags and cancel your own auctions on the bottom screen, the game's way. Read from
-- the client's own Sell frames (Blizzard_AuctionHouseUI: SellFrame, CommoditiesSellFrame, ItemSellFrame) and mirrored:
--   the item: one of the bags' items the game will take (C_AuctionHouse.IsSellItemValid);
--   the quantity: a commodity starts at its stack (the most: GetAvailablePostCount), an item at 1;
--   the price: the game's own first guess (the vendor price x DEFAULT_AUCTION_PRICE_MULTIPLIER, rounded up to the silver; nothing
--     when ShouldAutoPopulatePrice is off), then the lowest listing once the game's search comes back (a commodity: its first price;
--     an item: the cheapest buyout at its item level, any level for a green or a pet), until the player types one;
--   an item's bid: "Buyout only" checked by default, as the game's; unchecked, a bid too (never at or over the buyout);
--   the duration: 12 / 24 / 48 h, starting on the game's last choice (its CVar, READ only: nothing is written);
--   the deposit: CalculateCommodityDeposit / CalculateItemDeposit (rounded up to the silver where the game has no copper);
--   Post: armed first (a confirm with the deposit, the user's ask), then the game's PostCommodity / PostItem, in the press. When
--   the game wants a second word (AUCTION_HOUSE_POST_WARNING) its own dialog shows (mirrored on the bottom screen like any); its
--   Accept is the game's, and our post-hook on it confirms OUR post (the game's own frame has none pending).
-- Cancel: A on your auction arms it (the game's CANCEL_AUCTION words and cost); A again cancels it (C_AuctionHouse.CancelAuction).
-- Never in a fight. Everything hangs on AH (the main chunk is at Lua's 200-local limit).
AH.sell = nil
AH.cancel = nil
AH.SFIELD = { pg = 7, ps = 2, pc = 2, bg = 7, bs = 2, bc = 2 }
-- i167: the Sell tab's grid - AH.SCOLS items a row (the app draws exactly this many), a header per bag; AH.shut[bag] = folded (session only)
AH.SCOLS = 4
AH.shut = {}
AH.THROTTLE_POLL = 0.5
function AH.bagName(bag)
    local n = TS(function() return C_Container.GetBagName(bag) end)
    if n and n ~= "" then return n end
    if bag == 0 then return AH.gs("BACKPACK_TOOLTIP", "Backpack") end
    return "Bag " .. bag
end
-- i173 (issue 590): [no] the refused items (AH.sellBags' second list): a bag of them only still gets its header; g.x = how many
function AH.sellGroups(bags, no)
    local out, at = {}, {}
    local function group(bag)
        local g = at[bag]
        if not g then
            g = { bag = bag, name = AH.bagName(bag), n = 0, shut = AH.shut[bag] or nil }
            at[bag] = g
            out[#out + 1] = g
        end
        return g
    end
    for _, b in ipairs(bags) do local g = group(b.bag); g.n = g.n + 1 end
    for _, b in ipairs(no or {}) do local g = group(b.bag); g.x = (g.x or 0) + 1 end
    table.sort(out, function(a, b) return a.bag < b.bag end)
    return out
end
-- i173 (issue 590): why the game refuses an item at the auction house, from its own answers for the slot only (never the screen):
-- "bound" (the slot's isBound), "quest" (GetContainerItemQuestInfo), "damaged" (GetContainerItemDurability below its most), else "no"
function AH.noWhy(bag, sl, info)
    if TB(function() return info.isBound end) == true then return "bound" end
    local okQ, qi = CALL(function() return C_Container.GetContainerItemQuestInfo(bag, sl) end)
    if okQ and type(qi) == "table" and (TB(function() return qi.isQuestItem end) == true or (TN(function() return qi.questID end) or 0) > 0) then
        return "quest"
    end
    local okD, dc, dm = CALL(function() return C_Container.GetContainerItemDurability(bag, sl) end)
    if okD and type(dc) == "number" and type(dm) == "number" and dm > 0 and dc < dm then return "damaged" end
    return "no"
end
-- i167: the throttle greys Post; the game's AUCTION_HOUSE_THROTTLED_SYSTEM_READY can come before our document or not at all on this
-- client, so while it greys Post the form is looked at again every AH.THROTTLE_POLL s (one timer at a time, the window open)
function AH.pollThrottle()
    if AH.polling then return end
    AH.polling = true
    local ok = pcall(function()
        C_Timer.After(AH.THROTTLE_POLL, function()
            AH.polling = nil
            if isOpen("auction") and AH.sell then emitSoon() end
        end)
    end)
    if not ok then AH.polling = nil end
end
-- i167: where the cursor lands in the grid with no item in the form: the cell last picked, or the nearest one left (the same place in
-- the grid; an item cell before a header), else the first
function AH.gridLand(zb)
    local w = AH.curTo
    if w then
        for _, x in ipairs(zb.items) do if x.id == w.id then return x.id end end
        local n = #zb.items
        if n > 0 then
            local j = math.max(1, math.min(w.idx or 1, n))
            for k = j, n do if zb.items[k].id:match("^ahsitem ") then return zb.items[k].id end end
            for k = j, 1, -1 do if zb.items[k].id:match("^ahsitem ") then return zb.items[k].id end end
            return zb.items[j].id
        end
    end
    return navFirst(zb)
end
-- the cell just picked, kept for the landing above (its place in the grid zone)
function AH.keepCell(id)
    local idx
    local z = navZoneNamed("ahsbags")
    if z then for k, x in ipairs(z.items) do if x.id == id then idx = k end end end
    AH.curTo = { id = id, idx = idx or (AH.curTo and AH.curTo.idx) or 1 }
end
function AH.dur()
    local d = AH.sellDur or TN(function() return tonumber(GetCVar("auctionHouseDurationDropdown")) end) or 2
    return (d >= 1 and d <= 3) and d or 2
end
function AH.gs(name, fallback) return TS(function() return _G[name] end) or fallback end
function AH.loc(bag, sl)
    local ok, loc = CALL(function() return ItemLocation:CreateFromBagAndSlot(bag, sl) end)
    if ok and type(loc) == "table" then return loc end
end
-- the bags' items the game takes (the grid's cells), and (i173, issue 590) the ones it refuses, greyed with the game's reason
function AH.sellBags()
    local out, no = {}, {}
    for bag = 0, 5 do
        for sl = 1, TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0 do
            local ok, info = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
            local id = ok and type(info) == "table" and TN(function() return info.itemID end)
            local loc = id and AH.loc(bag, sl)
            if loc and TB(function() return C_AuctionHouse.IsSellItemValid(loc, false) end) == true then
                local link = TS(function() return info.hyperlink end)
                out[#out + 1] = { bag = bag, s = sl, id = id, icon = TN(function() return info.iconFileID end),
                    n = TN(function() return info.stackCount end) or 1, q = TN(function() return info.quality end),
                    name = link and link:match("%[(.-)%]") or nil, locked = TB(function() return info.isLocked end) or nil }
            elseif loc then
                no[#no + 1] = { bag = bag, s = sl, id = id, icon = TN(function() return info.iconFileID end),
                    n = TN(function() return info.stackCount end) or 1, q = TN(function() return info.quality end), no = AH.noWhy(bag, sl, info) }
            end
        end
    end
    return out, no
end
function AH.defaultPrice(loc)
    if TB(function() return C_AuctionHouse.ShouldAutoPopulatePrice() end) == false then return 0 end
    local link = TS(function() return C_Item.GetItemLink(loc) end)
    local p = 100
    if link and link:find("|Hitem:") then
        local vendor = TN(function() return select(11, C_Item.GetItemInfo(link)) end)
        local mult = TN(function() return Constants.AuctionConstants.DEFAULT_AUCTION_PRICE_MULTIPLIER end) or 1
        p = vendor and (vendor * mult) or 100
        p = p + (100 - (p % 100))                    -- the game's own: always up to the next silver
    end
    return math.max(p, 100)
end
function AH.maxQty(sl) return math.max(1, TN(function() return C_AuctionHouse.GetAvailablePostCount(sl.loc) end) or 1) end
function AH.deposit(sl)
    local d
    if sl.commodity then d = TN(function() return C_AuctionHouse.CalculateCommodityDeposit(sl.id, AH.dur(), sl.qty) end)
    else d = TN(function() return C_AuctionHouse.CalculateItemDeposit(sl.loc, AH.dur(), sl.qty) end) end
    d = d or 0
    if TB(function() return C_AuctionHouse.SupportsCopperValues() end) ~= true then d = math.ceil(d / 100) * 100 end
    return d
end
-- what stops the post, in the game's own order (SellFrame:CanPostItem, then the commodity's / item's own); nil = it can go.
-- i155 (#88): and its number (1 item, 2 deposit, 3 quantity, 4 throttle, 5 price, 6 buyout <= bid) for the report
function AH.sellWhy(sl, deposit)
    if not TB(function() return C_Item.DoesItemExist(sl.loc) end) then return AH.gs("AUCTION_HOUSE_SELL_FRAME_ERROR_ITEM", "Choose an item"), 1 end
    if (TN(function() return GetMoney() end) or 0) < (deposit or AH.deposit(sl)) then
        return AH.gs("AUCTION_HOUSE_SELL_FRAME_ERROR_DEPOSIT", "Not enough money for the deposit"), 2
    end
    if (sl.qty or 0) < 1 then return AH.gs("AUCTION_HOUSE_SELL_FRAME_ERROR_QUANTITY", "Choose a quantity"), 3 end
    if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then return AH.gs("ERR_GENERIC_THROTTLE", "One moment"), 4 end
    local bid = (sl.bidOn and (sl.bid or 0) > 0) and sl.bid or nil
    local buy = ((sl.unit or 0) > 0) and sl.unit or nil
    if sl.commodity then
        if not buy then return AH.gs("AUCTION_HOUSE_SELL_FRAME_ERROR_PRICE", "Type a price"), 5 end
    else
        if not bid and not buy then return AH.gs("AUCTION_HOUSE_SELL_FRAME_ERROR_PRICE", "Type a price"), 5 end
        if bid and buy and buy <= bid then return AH.gs("AUCTION_HOUSE_SELL_FRAME_ERROR_BUYOUT", "The buyout must be more than the bid"), 6 end
    end
    return nil
end
function AH.sellCollect()
    local t = TN(function() return GetTime() end) or 0
    local bags, no = AH.sellBags()
    local out = { bags = bags, no = (#no > 0) and no or nil, dur = AH.dur(), copper = TB(function() return C_AuctionHouse.SupportsCopperValues() end) or nil, cols = AH.SCOLS,
                  durs = { AH.gs("AUCTION_DURATION_ONE", "12 Hours"), AH.gs("AUCTION_DURATION_TWO", "24 Hours"), AH.gs("AUCTION_DURATION_THREE", "48 Hours") },
                  boWord = AH.gs("AUCTION_HOUSE_BUYOUT_MODE_CHECK_BOX", "Buyout only") }
    if AH.sellMsg and t - AH.sellMsg.t <= 4 then out.msg = { ok = AH.sellMsg.ok, words = AH.sellMsg.words } end
    out.groups = AH.sellGroups(out.bags, out.no)
    if AH.postingAt and t - AH.postingAt <= 5 then out.posting = true else AH.postingAt = nil end
    local sl = AH.sell
    if sl and not TB(function() return C_Item.DoesItemExist(sl.loc) end) then AH.sell, sl = nil, nil end
    if not sl then return out end
    -- the listings now, cheapest first (the game's own search for this item), and the price the game would fill in
    local rows, best = {}, nil
    if sl.commodity then
        local n = TN(function() return C_AuctionHouse.GetNumCommoditySearchResults(sl.id) end) or 0
        for i = 1, n do
            local ok, r = CALL(function() return C_AuctionHouse.GetCommoditySearchResultInfo(sl.id, i) end)
            if ok and type(r) == "table" then
                local pr = TN(function() return r.unitPrice end)
                if i == 1 then best = pr end
                if #rows < 8 then rows[#rows + 1] = { price = pr, count = TN(function() return r.quantity end), mine = TB(function() return r.containsOwnerItem end) or nil } end
            end
        end
    elseif sl.key then
        local lvl = TN(function() return C_Item.GetCurrentItemLevel(sl.loc) end)
        local info = ahKeyInfo(sl.key)
        local anyLevel = TN(function() return C_Item.GetItemQuality(sl.loc) end) == 2 or (info and TB(function() return info.isPet end)) or false
        local n = TN(function() return C_AuctionHouse.GetNumItemSearchResults(sl.key) end) or 0
        for i = 1, n do
            local ok, r = CALL(function() return C_AuctionHouse.GetItemSearchResultInfo(sl.key, i) end)
            if ok and type(r) == "table" then
                local buy = TN(function() return r.buyoutAmount end)
                local rl = TN(function() return r.itemKey.itemLevel end)
                if buy and buy > 0 and (anyLevel or rl == lvl) and (not best or buy < best) then best = buy end
                if #rows < 8 then rows[#rows + 1] = { price = buy, bid = TN(function() return r.bidAmount end), count = TN(function() return r.quantity end),
                                                      mine = TB(function() return r.containsOwnerItem end) or nil, lvl = rl } end
            end
        end
    end
    if not sl.user and best and best > 0 then sl.unit = best end
    local mx = AH.maxQty(sl)
    if sl.qty > mx then sl.qty = mx end
    out.item = { bag = sl.bag, s = sl.s, id = sl.id, commodity = sl.commodity or nil,
                 name = TS(function() return C_Item.GetItemName(sl.loc) end), icon = TN(function() return C_Item.GetItemIcon(sl.loc) end),
                 q = TN(function() return C_Item.GetItemQuality(sl.loc) end), lvl = TN(function() return C_Item.GetCurrentItemLevel(sl.loc) end) }
    out.qty, out.max, out.unit, out.bid, out.bidOn = sl.qty, mx, sl.unit or 0, sl.bid or 0, sl.bidOn or nil
    out.deposit = AH.deposit(sl)
    out.total = sl.qty * (((sl.unit or 0) > 0) and sl.unit or ((sl.bidOn and sl.bid) or 0))
    out.why, out.wn = AH.sellWhy(sl, out.deposit)
    if out.wn == 4 then AH.pollThrottle() end
    out.listings, out.searched = rows, (#rows > 0) or nil
    if sl.armedAt and (t - sl.armedAt > AH_ARM or out.why) then sl.armedAt = nil end
    out.armed = sl.armedAt and true or nil
    out.status = sl.status
    return out
end
-- /wci ahsitem <bag> <slot> <itemID>   the item to sell (the game's item slot, filled from the bags)
function ACT.ahsitem(a, b, c)
    if not ahIsOpen() then return false, "no auction house open" end
    local bag, sl, id = tonumber(a), tonumber(b), tonumber(c)
    local loc = bag and sl and AH.loc(bag, sl)
    if not (loc and TN(function() return C_Item.GetItemID(loc) end) == id) then return false, "the bags changed" end
    if TB(function() return C_AuctionHouse.IsSellItemValid(loc, false) end) ~= true then return false, "the auction house won't take this" end
    if TB(function() return C_Item.IsLocked(loc) end) == true then return false, "that item is locked" end
    local okK, key = CALL(function() return C_AuctionHouse.GetItemKeyFromItem(loc) end)
    local st = TN(function() return C_AuctionHouse.GetItemCommodityStatus(loc) end)
    local commodity = st ~= nil and st == TN(function() return Enum.ItemCommodityStatus.Commodity end)
    local new = { bag = bag, s = sl, id = id, loc = loc, key = okK and key or nil, commodity = commodity, bid = 0, bidOn = false }
    new.qty = commodity and math.min(TN(function() return C_Item.GetStackCount(loc) end) or 1, AH.maxQty(new)) or 1
    new.unit = AH.defaultPrice(loc)
    AH.sell, AH.cancel = new, nil
    AH.keepCell("ahsitem " .. bag .. " " .. sl .. " " .. id)
    N.cur = "ahspost"                    -- i167: picking an item puts the cursor on Post (never the gold box)
    if new.key then
        local sorts = { { sortOrder = AH.sortEnum("Price") or 0, reverseSort = false } }
        run(function() C_AuctionHouse.SendSearchQuery(new.key, sorts, true) end)
    end
    emitSoon()
    return true
end
-- /wci ahsfold <bag>   i167: a bag's header in the Sell grid folds / unfolds it (A or a touch on it); the cursor in it goes to the header
function ACT.ahsfold(a)
    local bag = tonumber(a)
    if not (bag and ahIsOpen()) then return false, "no auction house open" end
    AH.shut[bag] = (not AH.shut[bag]) or nil
    local b = tostring(N.cur or ""):match("^ahsitem (%-?%d+) ")
    if AH.shut[bag] and tonumber(b) == bag then N.cur = "ahsfold " .. bag end
    emitSoon()
    return true
end
-- /wci ahsqty less|more|max   the quantity (i171: Y less / X more, touch's - / +, the game's Max)
function ACT.ahsqty(a)
    local sl = AH.sell
    if not (sl and ahIsOpen()) then return false, "choose an item to sell" end
    local mx = AH.maxQty(sl)
    local q = (a == "max") and mx or (sl.qty + ((a == "more") and 1 or -1))
    q = math.max(1, math.min(mx, q))
    if q ~= sl.qty then sl.qty, sl.armedAt = q, nil end
    emitSoon()
    return true
end
-- /wci ahsdur 1|2|3   12 / 24 / 48 hours (kept for the session; the game's CVar is only read)
function ACT.ahsdur(a)
    local d = tonumber(a)
    if not (d and d >= 1 and d <= 3 and ahIsOpen()) then return false, "no such duration" end
    AH.sellDur = d
    if AH.sell then AH.sell.armedAt = nil end
    emitSoon()
    return true
end
-- /wci ahsbo   the game's "Buyout only" check box (an item's bid on or off)
function ACT.ahsbo()
    local sl = AH.sell
    if not (sl and ahIsOpen()) or sl.commodity then return false, "an item only" end
    sl.bidOn, sl.bid, sl.armedAt = not sl.bidOn, 0, nil
    emitSoon()
    return true
end
-- /wci ahsedit pg|ps|pc|bg|bs|bc   the price's (p) or the bid's (b) gold / silver / copper box: the keyboard opens on it
function ACT.ahsedit(a)
    local sl = AH.sell
    if not (sl and ahIsOpen()) then return false, "choose an item to sell" end
    local max = AH.SFIELD[a]
    if not max then return false, "no such field" end
    local isBid = a:sub(1, 1) == "b"
    if isBid and not sl.bidOn then return false, "Buyout only is checked" end
    local v = (isBid and sl.bid or sl.unit) or 0
    local part = a:sub(2, 2)
    local now = (part == "g") and math.floor(v / 10000) or (part == "s") and (math.floor(v / 100) % 100) or (v % 100)
    return N.kbdOpen("ahs" .. a, (now > 0) and tostring(now) or "", max, function(t)
        if not (AH.sell == sl and ahIsOpen()) then return false, "the item changed" end
        t = tostring(t or ""):gsub("%s", "")
        if t ~= "" and not t:match("^%d+$") then return false, "numbers only" end
        local n = tonumber(t) or 0
        local cur = (isBid and sl.bid or sl.unit) or 0
        local g, sv, cp = math.floor(cur / 10000), math.floor(cur / 100) % 100, cur % 100
        if part == "g" then g = n elseif part == "s" then sv = math.min(n, 99) else cp = math.min(n, 99) end
        local total = g * 10000 + sv * 100 + cp
        if isBid then sl.bid = total else sl.unit = total end
        sl.user, sl.armedAt = true, nil
        return true
    end)
end
-- /wci ahspost   the game's Post: press 1 arms it (the deposit shown), press 2 posts (PostCommodity / PostItem, in the press)
function ACT.ahspost()
    local sl = AH.sell
    if not (sl and ahIsOpen()) then return false, "choose an item to sell" end
    if TB(function() return InCombatLockdown() end) == true then return false, "not in a fight" end
    local why = AH.sellWhy(sl)
    if why then return false, why end
    local t = TN(function() return GetTime() end) or 0
    if not (sl.armedAt and t - sl.armedAt <= AH_ARM) then
        sl.armedAt, sl.status = t, nil
        emitSoon()
        return true
    end
    sl.armedAt = nil
    local dur, qty = AH.dur(), sl.qty
    local ok, needs
    if sl.commodity then
        ok, needs = CALL(function() return C_AuctionHouse.PostCommodity(sl.loc, dur, qty, sl.unit) end)
        if ok and needs then sl.pending = { "commodity", sl.loc, dur, qty, sl.unit } end
    else
        local bid = (sl.bidOn and (sl.bid or 0) > 0) and sl.bid or nil
        local buy = ((sl.unit or 0) > 0) and sl.unit or nil
        ok, needs = CALL(function() return C_AuctionHouse.PostItem(sl.loc, dur, qty, bid, buy) end)
        if ok and needs then sl.pending = { "item", sl.loc, dur, qty, bid, buy } end
    end
    LOOT.ranGame = true
    if not ok then return false, "the game call failed" end
    if needs then
        sl.status = "warn"
    else
        -- i167: the game's own Sell frame clears its form right after the post call (ClearPost) and waits for nothing; ours did wait for
        -- AUCTION_HOUSE_AUCTION_CREATED with Post greyed ("posting"), and a part-stack post (the item still in the bags) stayed grey for
        -- good when that event did not come. The form goes now; the cursor goes back to the item's cell in the grid
        AH.sell, AH.postingAt = nil, t
    end
    emitSoon()
    return true
end
-- the game's own "Auction created.": the item is gone from the form (as the game's ClearPost), the word shown
-- i167: the form already went at the post (a new item may be in it now): only the word and the posting mark change here
function AH.posted()
    AH.sellMsg = { ok = true, words = AH.gs("ERR_AUCTION_STARTED", "Auction created."), t = TN(function() return GetTime() end) or 0 }
    AH.postingAt = nil
end
function AH.postFailed()
    AH.postingAt = nil
    if AH.sell and AH.sell.status == "warn" then AH.sell.pending, AH.sell.status = nil, "failed" end
    AH.sellMsg = { ok = false, words = "The game did not post it", t = TN(function() return GetTime() end) or 0 }
end
-- the game's post warning (AUCTION_HOUSE_POST_WARNING): its own dialog's Accept, post-hooked, confirms OUR post; its hide drops it
function AH.hookWarn()
    if AH.warnHooked then return end
    local d = type(StaticPopupDialogs) == "table" and StaticPopupDialogs.AUCTION_HOUSE_POST_WARNING
    if type(d) ~= "table" or type(d.OnAccept) ~= "function" or type(hooksecurefunc) ~= "function" then return end
    AH.warnHooked = true
    pcall(hooksecurefunc, d, "OnAccept", function()
        local sl = AH.sell
        local p = sl and sl.pending
        if not p then return end
        sl.pending, sl.status = nil, "posting"
        if p[1] == "commodity" then CALL(function() C_AuctionHouse.ConfirmPostCommodity(p[2], p[3], p[4], p[5]) end)
        else CALL(function() C_AuctionHouse.ConfirmPostItem(p[2], p[3], p[4], p[5], p[6]) end) end
        if AH.sell == sl then AH.sell, AH.postingAt = nil, TN(function() return GetTime() end) or 0 end      -- i167: ClearPost, as above
        emitSoon()
    end)
    if type(d.OnHide) == "function" then
        pcall(hooksecurefunc, d, "OnHide", function()
            local sl = AH.sell
            if sl then sl.pending = nil; if sl.status == "warn" then sl.status = nil end end
        end)
    end
end
-- an armed Cancel for the document: the game's own words (with its cost when there is one)
function AH.cancelDoc()
    local c = AH.cancel
    if not c then return nil end
    local t = TN(function() return GetTime() end) or 0
    if t - c.at > AH_ARM then AH.cancel = nil; return nil end
    local cost = TN(function() return C_AuctionHouse.GetCancelCost(c.id) end) or 0
    return { i = c.i, cost = cost, words = (cost > 0) and AH.gs("CANCEL_AUCTION_CONFIRMATION_MONEY", "Cancelling this auction will cost:")
                                         or AH.gs("CANCEL_AUCTION_CONFIRMATION", "Cancel this auction? You will lose your deposit.") }
end
-- /wci ahcancel <i>   your auction i (the Auctions tab's row): press 1 arms it, press 2 cancels it (the game's CancelAuction)
function ACT.ahcancel(a)
    local i = tonumber(a)
    if not (i and ahIsOpen()) then return false, "no auction house open" end
    if TB(function() return InCombatLockdown() end) == true then return false, "not in a fight" end
    local ok, r = CALL(function() return C_AuctionHouse.GetOwnedAuctionInfo(i) end)
    local id = ok and type(r) == "table" and TN(function() return r.auctionID end)
    if not id then return false, "your auctions changed" end
    if TN(function() return r.status end) == 1 then return false, "that one has sold" end
    if TB(function() return C_AuctionHouse.CanCancelAuction(id) end) == false then return false, "the game won't cancel this one" end
    local t = TN(function() return GetTime() end) or 0
    local c = AH.cancel
    if c and c.id == id and t - c.at <= AH_ARM then
        local cost = TN(function() return C_AuctionHouse.GetCancelCost(id) end) or 0
        if (TN(function() return GetMoney() end) or 0) < cost then AH.cancel = nil; return false, "not enough money" end
        AH.cancel = nil
        return run(function() C_AuctionHouse.CancelAuction(id) end)
    end
    if TB(function() return C_AuctionHouse.IsThrottledMessageSystemReady() end) == false then return false, "the auction house is busy: one moment" end
    AH.cancel = { id = id, i = i, at = t }
    emitSoon()
    return true
end

-- /wci ahback   one level up: a purchase armed -> cancelled; an item -> the results; results -> the categories; a category -> its parent
function ACT.ahback()
    if not ahIsOpen() then return false, "no auction house open" end
    if AH.cancel then AH.cancel = nil                                   -- 1.0.9: an armed Cancel: the auction stays
    elseif AH.sell and AH.sell.armedAt then AH.sell.armedAt = nil      -- 1.0.9: an armed Post: back to the form
    elseif AH.tab == "sell" and AH.sell then AH.sell = nil             -- 1.0.9: the item chosen goes back to the bags (i167: the cursor onto its cell)
    elseif AH.buy then ahCancelBuy()
    elseif AH.key then
        -- i186: back on the result opened, held there if the results are refreshing
        local k = AH.key
        AH.hold = AH.res and { sig = "ah|b|" .. (AH.fav and "fav" or table.concat(AH.path, ".")), idx = AH.res, id = "ahres " .. AH.res,
            key = "k" .. tostring(TN(function() return k.itemID end)) .. ":" .. tostring(TN(function() return k.itemLevel end) or 0),
            t = TN(function() return GetTime() end) or 0 } or nil
        AH.key = nil; AH.lastRes = AH.res
    elseif AH.tab ~= "browse" then AH.tab = "browse"
    elseif AH.fav then AH.fav, AH.results, AH.rs = nil, nil, nil     -- i172: the favourites list -> the categories
    elseif #AH.path > 0 then
        local path = {}
        for k = 1, #AH.path - 1 do path[k] = AH.path[k] end
        AH.path = path
        AH.results = nil
    else return false, "at the top" end
    emitSoon()
    return true
end

-- ---------------------------------------------------------------- the flight master's action
-- /wci taxi <slot>   fly there: the game's TakeTaxiNode, ONE game action
function ACT.taxi(a)
    local i = tonumber(a)
    if not (i and isOpen("taxi")) then return false, "no flight master open" end
    local ty = TS(function() return TaxiNodeGetType(i) end)
    if ty == "CURRENT" then return false, "you are here" end
    if ty ~= "REACHABLE" then return false, "not discovered" end
    local cost = TN(function() return TaxiNodeCost(i) end) or 0
    if (TN(function() return GetMoney() end) or 0) < cost then return false, "not enough money" end
    return run(function() TakeTaxiNode(i) end)
end

-- ---------------------------------------------------------------- the keyboard (1.0.8: Send Mail, the auction-house search)
-- A field borrowed from Chat.lua (WC.chatField, chat22): the app's Chat keyboard types it with Chat's own rows and hash check, and
-- its Send hands the text to [done]. Meanwhile every press is the keyboard's (padPress stands still) and doc.kbd tells the app to
-- show it. It goes on done, on the app's "kbd off" (B / its close), when the window closes, or after KBD_TTL unused.
N.KBD_TTL = 300
-- i161: the fields X opens on the app's voice page (the words fields; never To, money or the level range)
N.VOICE_FIELD = { ["mailedit subject"] = true, ["mailedit body"] = true, ["ahedit text"] = true }
function N.kbdClose()
    if not N.kbd then return end
    N.kbd, N.kbdText, N.kbdV = nil, nil, nil
    if type(WC.chatField) == "table" then pcall(WC.chatField.close) end
    emitSoon()
end
function N.kbdOpen(name, text, max, done, voice)
    local f = WC.chatField
    if type(f) ~= "table" or type(f.open) ~= "function" then return false, "the Chat add-on is too old" end
    local ok = f.open({ name = name, text = text or "", max = max,
        holds = function() return N.kbd == name and N.holding == true end,
        done = function(t)
            local d, why = done(t)
            if d then N.kbdClose() end
            emitSoon()
            return d, why
        end })
    if not ok then return false, "the keyboard did not open" end
    N.kbd, N.kbdText, N.kbdAt, N.kbdMax = name, text or "", TN(function() return GetTime() end) or 0, max
    N.kbdV = voice and true or nil                   -- i161: the app opens its voice page on it
    emitSoon()
    return true
end
-- /wci kbd off   the app's keyboard closed without Done (B, its close): the field goes, the value stays as it was
function ACT.kbd(a)
    if a ~= "off" then return false, "off only" end
    N.kbdClose()
    return true
end

-- ---------------------------------------------------------------- mail actions
local function mailHeader(i)
    local r = R(function() return GetInboxHeaderInfo(i) end)
    if not r then return nil end
    return { money = PN(r[5]) or 0, cod = PN(r[6]) or 0, items = PN(r[8]) or 0 }
end

-- /wci mail <i>   open a letter on the bottom screen (reading it marks it read, as the game does)
function ACT.mail(a)
    local i = tonumber(a)
    if not (i and isOpen("mail")) then return false, "no mailbox open" end
    if not mailHeader(i) then return false, "the inbox changed" end
    MAIL.open = i
    emitSoon()
    return true
end
function ACT.mailback()
    MAIL.back, MAIL.open = MAIL.open, nil
    emitSoon()
    return true
end

-- ---- Send Mail (f-inbox-send)
function MAIL.isOpen() return isOpen("mail") end
-- /wci mailtab inbox|send   the game's two tabs
function ACT.mailtab(a)
    if not MAIL.isOpen() then return false, "no mailbox open" end
    if a ~= "inbox" and a ~= "send" then return false, "no such tab" end
    N.kbdClose()
    MAIL.tab, MAIL.pick = a, false
    if a == "send" then MAIL.open = nil end
    emitSoon()
    return true
end
-- /wci mailedit <field>   To, Subject, the letter, or the money's gold / silver / copper: the keyboard opens on it
function ACT.mailedit(a, v)
    if not MAIL.isOpen() or MAIL.tab ~= "send" then return false, "no Send Mail open" end
    local max = MAIL.FIELD[a]
    if not max then return false, "no such field" end
    -- i177: the box already open keeps its typed words (a second press on it re-opened it with the old value)
    if N.kbd == "mail" .. a then return true end
    local digits = a == "gold" or a == "silver" or a == "copper"
    return N.kbdOpen("mail" .. a, MAIL.form[a], max, function(t)
        if not MAIL.isOpen() then return false, "the mailbox closed" end
        t = tostring(t or "")
        if digits then
            t = t:gsub("%s", "")
            if t ~= "" and not t:match("^%d+$") then return false, "numbers only" end
            if a ~= "gold" and (tonumber(t) or 0) > 99 then return false, "0 to 99" end
            t = (t == "") and "" or tostring(tonumber(t))
        end
        MAIL.form[a] = t
        MAIL.status, MAIL.err = nil, nil
        return true
    end, v == "v" and N.VOICE_FIELD["mailedit " .. a])
end
-- /wci mailcod on|off   the game's two radio buttons: Send Money, or C.O.D. (only with an attachment)
function ACT.mailcod(a)
    if not MAIL.isOpen() then return false, "no mailbox open" end
    if a ~= "on" and a ~= "off" then return false, "on or off" end
    if a == "on" and #MAIL.attached() == 0 then return false, "C.O.D. needs an attachment" end
    MAIL.form.cod = (a == "on")
    emitSoon()
    return true
end
-- /wci mailpick on|off   the bag list to choose an attachment from
function ACT.mailpick(a)
    if not MAIL.isOpen() or MAIL.tab ~= "send" then return false, "no Send Mail open" end
    if a == "on" and #MAIL.attached() >= MAIL.MAX then return false, "no room for more" end
    if MAIL.pick and a ~= "on" then MAIL.backFromPick = true end       -- i154: the cursor back onto the attachments
    MAIL.pick = (a == "on")
    emitSoon()
    return true
end
-- /wci mailattach <bag> <slot> <itemID>   the item goes onto the letter: picked up, then the game's own ClickSendMailItemButton
-- (the first free attachment), inside the press; anything left in the hand goes back where it came from
function ACT.mailattach(a, b, c)
    local bag, sl, id = tonumber(a), tonumber(b), tonumber(c)
    if not (bag and sl and id and MAIL.isOpen()) then return false, "no mailbox open" end
    if TB(function() return CursorHasItem() end) then return false, "something is in your hand" end
    local ok, info = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
    if not (ok and type(info) == "table") or TN(function() return info.itemID end) ~= id then return false, "that slot changed" end
    if TB(function() return info.isBound end) then return false, "soulbound items cannot be mailed" end
    if #MAIL.attached() >= MAIL.MAX then return false, "no room for more" end
    local done = run(function()
        C_Container.PickupContainerItem(bag, sl)
        ClickSendMailItemButton()
    end)
    if TB(function() return CursorHasItem() end) then
        CALL(function() C_Container.PickupContainerItem(bag, sl) end)       -- it did not go: back into its own slot
        CALL(function() ClearCursor() end)
        return false, "the game did not take it"
    end
    -- i154 (issue #50): the list stays up for the next item, as the game's own bags do; it goes only when the letter is full
    if #MAIL.attached() >= MAIL.MAX then MAIL.pick = false; MAIL.backFromPick = true end
    emitSoon()
    return done, (not done) and "the game did not take it" or nil
end
-- /wci maildetach <k>   an attachment back to the bags (the game's own right-click on it)
function ACT.maildetach(a)
    local k = tonumber(a)
    if not (k and MAIL.isOpen()) then return false, "no mailbox open" end
    if not TB(function() return HasSendMailItem(k) end) then return false, "nothing there" end
    local done = run(function() ClickSendMailItemButton(k, true) end)
    if #MAIL.attached() == 0 then MAIL.form.cod = false end
    emitSoon()
    return done
end
-- /wci mailresume   the stranger check answered (or cancelled) on the top screen: the bottom screen takes over again (a touch:
-- the controller is the game's meanwhile). A letter that went says so by itself (MAIL_SEND_SUCCESS).
function ACT.mailresume()
    if MAIL.status ~= "confirm" then return false, "nothing to confirm" end
    MAIL.status = nil
    emitSoon()
    return true
end
-- /wci mailclear   the letter written goes (the attachments stay on it, as in the game until it is sent)
function ACT.mailclear()
    if not MAIL.isOpen() then return false, "no mailbox open" end
    N.kbdClose()
    MAIL.form = MAIL.blank()
    MAIL.status, MAIL.err = nil, nil
    emitSoon()
    return true
end
-- /wci mailsend   the game's Send (SendMailButtonMixin:OnClick): the money or the C.O.D. set, then SendMail, all inside this press
function ACT.mailsend()
    if not MAIL.isOpen() or MAIL.tab ~= "send" then return false, "no Send Mail open" end
    if MAIL.status == "sending" or MAIL.status == "confirm" then return false, "the letter is on its way" end
    -- i177: a box still open holds words MAIL.form does not have yet (the app hands them over before its Send)
    if N.kbd and N.kbd:match("^mail") then return false, "press Done on the box first" end
    local f = MAIL.form
    local items = MAIL.attached()
    local why = MAIL.whyNot(f, items)
    if why then return false, why end
    local subject = (f.subject ~= "") and f.subject or MAIL.autoSubject(items)
    local copper = MAIL.copper(f)
    MAIL.status, MAIL.err = "sending", nil
    MAIL.sendingTo = f.to                                          -- i178: kept among the recent names once the game says it went
    local done = run(function()
        SetSendMailCOD(0)
        SetSendMailMoney(0)
        if f.cod then SetSendMailCOD(copper) elseif copper > 0 then SetSendMailMoney(copper) end
        SendMail(f.to, subject, f.body)
    end)
    if not done then MAIL.status = "failed"; MAIL.err = "the game call failed" end
    emitSoon()
    return done, (not done) and MAIL.err or nil
end
-- /wci mailtake <i> <a>   one attachment (TakeInboxItem); never on a COD letter (it costs money)
function ACT.mailtake(a, b)
    local i, k = tonumber(a), tonumber(b)
    if not (i and k and isOpen("mail")) then return false, "no mailbox open" end
    local h = mailHeader(i)
    if not h then return false, "the inbox changed" end
    if h.cod > 0 then return false, "this letter costs money (COD): use the top screen" end
    return run(function() TakeInboxItem(i, k) end)
end
function ACT.mailmoney(a)
    local i = tonumber(a)
    if not (i and isOpen("mail")) then return false, "no mailbox open" end
    local h = mailHeader(i)
    if not h or h.money <= 0 then return false, "no money in it" end
    return run(function() TakeInboxMoney(i) end)
end
-- /wci mailopenall   i167 (the user 2026-11-19: "When opening my mailbox there should be a button to open all of my mail"): every letter's
-- money and items, ONE game call (TakeInboxMoney / TakeInboxItem, the calls Take does) every MAIL.ALL_GAP s, so the server is never flooded;
-- a COD letter is never touched (it costs money), nothing is ever deleted (the game drops an emptied letter itself as it always does),
-- and it stops when the general bags have no free slot (the game's own words) or when a press of the same button / B says so
MAIL.ALL_GAP, MAIL.ALL_TRIES = 0.5, 4
-- i168 (the user: "keep going while anything fits"): an attachment [id] x [count] fits when a bag has a free slot that takes it (a general
-- bag, family 0; a profession bag whose family shares a bit with the item's GetItemFamily; the reagent bag for a crafting reagent) or a
-- stack of it has room for the whole count. Read only.
MAIL.REAGENT_BAG = 5
-- the game's bit.band (a Lua without it: the same by arithmetic, the families are small bit fields)
function MAIL.band(a, b)
    local ok, v = pcall(function() return bit.band(a, b) end)
    if ok and type(v) == "number" then return v end
    local r, p = 0, 1
    a, b = math.floor(a), math.floor(b)
    while a > 0 and b > 0 do
        if a % 2 == 1 and b % 2 == 1 then r = r + p end
        a, b, p = math.floor(a / 2), math.floor(b / 2), p * 2
    end
    return r
end
function MAIL.fits(id, count)
    count = count or 1
    local fam = TN(function() return C_Item.GetItemFamily(id) end) or TN(function() return GetItemFamily(id) end) or 0
    local maxStack = TN(function() return select(8, C_Item.GetItemInfo(id)) end) or TN(function() return select(8, GetItemInfo(id)) end) or 1
    local reagent = TB(function() return select(17, C_Item.GetItemInfo(id)) end) == true
    for bag = 0, MAIL.REAGENT_BAG do
        local ok, free, bagFam = pcall(function() return C_Container.GetContainerNumFreeSlots(bag) end)
        if ok and type(free) == "number" and free > 0 then
            if bag == MAIL.REAGENT_BAG then
                if reagent then return true end
            elseif type(bagFam) ~= "number" or bagFam == 0 then
                return true
            else
                if MAIL.band(bagFam, fam) ~= 0 then return true end
            end
        end
    end
    if maxStack > 1 then
        for bag = 0, MAIL.REAGENT_BAG do
            for sl = 1, TN(function() return C_Container.GetContainerNumSlots(bag) end) or 0 do
                local okI, info = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
                if okI and type(info) == "table" and TN(function() return info.itemID end) == id
                   and (TN(function() return info.stackCount end) or 1) + count <= maxStack then return true end
            end
        end
    end
    return false
end
function MAIL.allEnd(ok, words)
    MAIL.all = nil
    MAIL.allMsg = words and { ok = ok, words = words, t = TN(function() return GetTime() end) or 0 } or nil
    emitSoon()
end
function MAIL.allStep()
    local a = MAIL.all
    if not a then return end
    if not isOpen("mail") then MAIL.all = nil; return end
    local n = TN(function() return GetInboxNumItems() end) or 0
    local pick, ph
    for i = 1, math.min(n, MAIL_MAX) do
        local h = mailHeader(i)
        if h and h.cod <= 0 and (h.money > 0 or h.items > 0) and (not a.only or MAIL.itemOf(i, a.only)) and (a.tries[i] or 0) < MAIL.ALL_TRIES then pick, ph = i, h; break end
    end
    if not pick then return MAIL.allEnd(true, nil) end
    a.tries[pick] = (a.tries[pick] or 0) + 1
    if ph.money > 0 then
        CALL(function() TakeInboxMoney(pick) end)
    else
        local k, kit
        for x = 1, ATTACH_MAX do
            local it = R(function() return GetInboxItem(pick, x) end)
            if it and real(it[1]) then k, kit = x, it; break end
        end
        -- i168: stops only when the next item fits nowhere
        if k and not MAIL.fits(PN(kit[2]), PN(kit[4])) then return MAIL.allEnd(false, AH.gs("ERR_INV_FULL", "Inventory is full.")) end
        if not k then a.tries[pick] = MAIL.ALL_TRIES else CALL(function() TakeInboxItem(pick, k) end) end
    end
    a.steps = a.steps + 1
    emitSoon()
    local ok = pcall(function() C_Timer.After(MAIL.ALL_GAP, MAIL.allStep) end)
    if not ok then MAIL.all = nil end
end
-- /wci mailrow lo|hi   i180: the letter named by the iqty cell just before (lo: k, hi: 40 + k), opened as "mail <i>" opens it
MAIL.ROW_PICK_S = 3
function ACT.mailrow(a)
    local pick = MAIL.rowPick
    MAIL.rowPick = nil
    if not isOpen("mail") then return false, "no mailbox open" end
    if a ~= "lo" and a ~= "hi" then return false, "no such row" end
    if not (pick and (TN(function() return GetTime() end) or 0) - pick.at <= MAIL.ROW_PICK_S) then return false, "choose a letter first" end
    local i = pick.k + ((a == "hi") and QTY_MAX or 0)
    if i > math.min(TN(function() return GetInboxNumItems() end) or 0, MAIL_MAX) then return false, "the inbox changed" end
    return ACT.mail(tostring(i))
end
-- /wci mailonly <i> | pick | hi   i212: only the letters with letter i's item (pick / hi: a finger's, the number by the iqty cell just before;
-- hi: 40 + it); with one item's letters on show: every letter again. A list of ours: nothing happens in the game
function ACT.mailonly(a)
    if not isOpen("mail") or MAIL.tab == "send" then return false, "no mailbox open" end
    local pick = MAIL.rowPick
    MAIL.rowPick = nil
    if MAIL.only then MAIL.only = nil; emitSoon(); return true end
    local i = tonumber(a)
    if not i then
        if not (pick and (TN(function() return GetTime() end) or 0) - pick.at <= MAIL.ROW_PICK_S) then return false, "choose a letter first" end
        i = pick.k + ((a == "hi") and QTY_MAX or 0)
    end
    local it = i <= math.min(TN(function() return GetInboxNumItems() end) or 0, MAIL_MAX) and MAIL.itemOf(i) or nil
    if not it then return false, "no item in this letter" end
    MAIL.only = it
    emitSoon()
    return true
end
function ACT.mailopenall()
    if not isOpen("mail") then return false, "no mailbox open" end
    if MAIL.all then MAIL.all = nil; emitSoon(); return true end      -- the same button again stops it
    MAIL.allMsg = nil
    MAIL.all = { steps = 0, tries = {}, only = MAIL.only and MAIL.only.id or nil }      -- i212: one item's letters alone
    LOOT.ranGame = true
    MAIL.allStep()
    return true
end
-- /wci mailall <i>   everything in a letter (AutoLootMailItem), never on a COD letter
function ACT.mailall(a)
    local i = tonumber(a)
    if not (i and isOpen("mail")) then return false, "no mailbox open" end
    local h = mailHeader(i)
    if not h then return false, "the inbox changed" end
    if h.cod > 0 then return false, "this letter costs money (COD): use the top screen" end
    return run(function() AutoLootMailItem(i) end)
end

-- ---------------------------------------------------------------- stable actions
local ARM_SECONDS = 3

-- /wci petmove <from> <to>   the game's own swap of two stable slots (C_StableInfo.SetPetSlot)
function ACT.petmove(a, b)
    local from, to = tonumber(a), tonumber(b)
    if not (from and to) or from == to then return false, "no move" end
    if not isOpen("stable") then return false, "no stable open" end
    local ok, info = CALL(function() return C_StableInfo.GetStablePetInfo(from) end)
    if not (ok and type(info) == "table") then return false, "no pet there" end
    local done, err = run(function() C_StableInfo.SetPetSlot(from, to) end)
    return done, err
end

-- /wci pet <i>   a touch on a pet slot: the first picks it, a second on another slot moves it there
function ACT.pet(a)
    local i = tonumber(a)
    if not i then return false, "no slot" end
    if not isOpen("stable") then return false, "no stable open" end
    if N.petFrom and N.petFrom ~= i then
        local from = N.petFrom
        N.petFrom = nil
        return ACT.petmove(from, i)
    end
    N.petFrom = (N.petFrom == i) and nil or i
    emitSoon()
    return true
end

-- /wci stablebox   X / a tap on Purchase: the game's own purchase box (UI Art's STABLE_SPEC 5); A / Yes in it buys
function ACT.stablebox()
    if not isOpen("stable") then return false, "no stable open" end
    local slots = TN(function() return C_StableInfo.GetNumStableSlots() end) or 0
    local max = TN(function() return Constants.PetConsts.MAX_STABLE_SLOTS end)
    if max and slots >= max then return false, "every stable slot is yours already" end
    N.stableBox = (not N.stableBox) or nil
    emitSoon()
    return true
end
-- /wci stableslot   buy the next stable slot: C_StableInfo.BuyStableSlot (what the game's own confirmation calls)
function ACT.stableslot()
    if not isOpen("stable") then return false, "no stable open" end
    local cost = TN(function() return C_StableInfo.GetNextStableSlotCost() end) or 0
    if (TN(function() return GetMoney() end) or 0) < cost then return false, "not enough money" end
    local done, err = run(function() C_StableInfo.BuyStableSlot() end)
    return done, err
end

-- ---------------------------------------------------------------- trainer actions

-- /wci trf available|unavailable|used|categorize   the game's own filter switches
function ACT.trf(a)
    if not isOpen("trainer") then return false, "no trainer open" end
    if a == "categorize" then
        local on = TB(function() return C_Trainer.GetCategorizeTrainerUI() end)
        return run(function() C_Trainer.SetCategorizeTrainerUI(not on) end)
    end
    if a ~= "available" and a ~= "unavailable" and a ~= "used" then return false, "no such filter" end
    local on = TB(function() return GetTrainerServiceTypeFilter(a) end)
    return run(function() SetTrainerServiceTypeFilter(a, not on) end)
end
-- /wci trmenu   the trainer's Settings menu (touch: the drop-down; controller: +)
function ACT.trmenu()
    if not isOpen("trainer") then return false, "no trainer open" end
    N.trMenu = (not N.trMenu) or nil
    emitSoon()
    return true
end
-- the folded groups as a plain list of header numbers (a table keyed by number would encode as an array)
function N.trFoldList()
    if not N.trFold then return nil end
    local out = {}
    for h in pairs(N.trFold) do out[#out + 1] = h end
    table.sort(out)
    return #out > 0 and out or nil
end
-- /wci trspell   Y at the trainer (or a tap on its "Y Spellbook" hint): the user, 2026-09-30, "Y opens the Spellbook
-- room; B comes back". The trainer window stays open (hidden); the controller is LENT to the Spellbook room as a guest
-- (capture.take("spells") passes while N.lend == "spells"); its release with why "trainer" gives it back here.
function ACT.trspell()
    if not isOpen("trainer") then return false, "no trainer open" end
    if trProfession() then return false, "a profession trainer has no Spellbook" end
    local room = WowCompanion and WowCompanion.spellsRoom
    if type(room) ~= "table" or type(room.open) ~= "function" then return false, "the Spellbook room is not loaded" end
    N.trMenu = nil
    N.lend = "spells"
    local ok, why = pcall(room.open, "book", "trainer")
    if not ok or why == false then N.lend = nil; return false, "the Spellbook room did not open" end
    emitSoon()
    return true
end
-- /wci trhead <i>   fold / open a group (touch)
function ACT.trhead(a)
    local h = tonumber(a)
    if not (h and isOpen("trainer")) then return false, "no trainer open" end
    N.trFold = N.trFold or {}
    N.trFold[h] = (not N.trFold[h]) or nil
    emitSoon()
    return true
end

-- i170 THE PET TRAINER'S PRESS, START TO END (the user, 2026-11-19: "it opens and doesnt work halfd the time"). The game's Train button
-- buys the service its OWN window has selected (blizzard_trainerui ClassTrainerTrainButton_OnClick: selectedService, a DISPLAY index ->
-- skill index), and only its own row click sets that cleanly (ClassTrainerSkillButton_OnClick -> ClassTrainer_SetSelection). What made
-- it work only some of the time, each now closed:
--   (1) a service not on the game's visible page (its list draws about 7 rows, CLASS_TRAINER_SKILLS_DISPLAYED) had no row: the old
--       fallback called SelectTrainerService from our code and still pressed Train, which then bought whatever the game's window had
--       selected (its nearest learnable skill) or nothing (Train off: the i142 log). Now the game's OWN list is scrolled to it first
--       (N.ptScrollPlan: everything from the bottom screen, the user's standing ruling), by a REAL click the app makes on the game's
--       scroll arrow or track (TapBridge.tapGame: local `input tap`, stream Desktop's click). The game's scroll bar acts on a real
--       mouse-down (blizzard_sharedxml scrollbar.lua OnStepperMouseDown: one row; OnTrackMouseDown: one page, toward the cursor), so
--       the scroll runs in the game's own clean code and its rows stay untainted (scrolling from OUR code would init them tainted).
--       Our shield over the hidden window lets the mouse through while a step is asked for (WC.shieldPass). The add-on looks again
--       every PT_TICK; at most PT_STEPS clicks, then a short note;
--   (2) the row cell kept a POOLED row frame between the press and the app's tap; a list rebuild in between (TRAINER_UPDATE,
--       TRAINER_SERVICE_INFO_NAME_UPDATE, a filter) gives that frame another service. Now ClassTrainerFrame_Update is hooked and the
--       row is looked up again by identity (or the press dropped);
--   (3) the Train cell was ALWAYS armed: a lost or late row tap, a doubled press or a replay pressed Train on the game's current
--       selection. Now the Train cell is armed only after the row click, when the game's own word (GetTrainerSelectionIndex, the
--       window's selectedService) says it took OUR service, and disarmed after one Train, a timeout or any doubt;
--   (4) the game's row values written by insecure code (our filter switch can rebuild the list inside our call) would make its Train
--       "forbidden" (issue 90's error): issecurevariable on the row and the window says so first, and the press is refused;
--   (5) a press while one is still on its way is refused ("busy"), never queued behind it.
-- Out of combat only (the cells' attributes); nothing written but our own two cells' attributes.
N.PT_TTL = 3            -- seconds a pet press may take from the select to the Train tap
function N.ptRow(i)
    local sb = ClassTrainerFrame and ClassTrainerFrame.ScrollBox
    local okF, frames = pcall(function() return sb:GetFrames() end)
    for _, f in ipairs(okF and type(frames) == "table" and frames or {}) do
        local okE, ed = pcall(function() local e = f:GetElementData(); return e and (e.data or e) end)
        if okE and type(ed) == "table" and ed.skillIndex == i and TB(function() return f:IsShown() end) == true then
            -- what the game's row click and Train read before the row click rewrites the window's selectedService (cleanly)
            for _, v in ipairs({ { f, "displayIndex" }, { ClassTrainerFrame, "displayIndexToSkillIndex" } }) do
                local okS, sec, by = pcall(issecurevariable, v[1], v[2])
                if okS and sec == false then
                    N.ptTaint = tostring(by or "?")
                    return nil, "the game's trainer window was changed by an add-on (" .. N.ptTaint .. "): close it and talk to the trainer again"
                end
            end
            return f
        end
    end
    return nil, nil, true          -- off the game's visible page (N.ptScrollPlan brings it in)
end
-- i170b: a frame's box in game px (the pad's: physical px, top-left origin), as Radial's gm3 rectOf, without its alpha test (the
-- trainer window is ours at alpha 0 and still takes the mouse). nil when unreadable
function N.gameRect(fr)
    local ok, r = pcall(function()
        if not fr:IsShown() then return nil end
        local pw, ph = GetPhysicalScreenSize()
        local uw, uh = UIParent:GetWidth(), UIParent:GetHeight()
        local l, t, w, h = fr:GetLeft(), fr:GetTop(), fr:GetWidth(), fr:GetHeight()
        if not (pw and ph and uw and uh and l and t and w and h) or uw <= 0 or uh <= 0 or w <= 0 or h <= 0 then return nil end
        local es = fr:GetEffectiveScale() / UIParent:GetEffectiveScale()
        local sx, sy = pw / uw, ph / uh
        local function r1(v) return math.floor(v * 10 + 0.5) / 10 end
        return { x = r1(l * es * sx), y = r1((uh - t * es) * sy), w = r1(w * es * sx), h = r1(h * es * sy) }
    end)
    return ok and r or nil
end
-- i170b: how far service i is from the game's visible page and where the app clicks to bring it nearer: { dir "up" | "down", rows,
-- step "arrow" | "track", x, y (the click, game px), arrow, track, list (the boxes) }, or nil, why. Read only.
N.PT_STEPS, N.PT_TICK, N.PT_RETAP = 8, 0.15, 0.7
function N.ptScrollPlan(i)
    local w = ClassTrainerFrame
    local okT, target = pcall(function() local m = w.skillIndexToDisplayIndex; return (m and m[i]) or nil end)
    target = okT and PN(target) or nil
    if not target then return nil, "not in the game's list" end
    local lo, hi
    local okF, frames = pcall(function() return w.ScrollBox:GetFrames() end)
    for _, f in ipairs(okF and type(frames) == "table" and frames or {}) do
        local okE, d = pcall(function() local e = f:GetElementData(); e = e and (e.data or e); return e and e.displayIndex end)
        d = okE and PN(d) or nil
        if d and d > 0 and TB(function() return f:IsShown() end) == true then
            lo = math.min(lo or d, d); hi = math.max(hi or d, d)
        end
    end
    if not lo then return nil, "the game's list shows nothing" end
    local dir = (target < lo) and "up" or "down"
    local rows = (dir == "up") and (lo - target) or (target - hi)
    local sb = w.ScrollBar
    local back, fwd, track, thumb, list = nil, nil, nil, nil, N.gameRect(w.ScrollBox)
    pcall(function() back, fwd = N.gameRect(sb.Back), N.gameRect(sb.Forward) end)
    pcall(function() track, thumb = N.gameRect(sb.Track), N.gameRect(sb.Track.Thumb or sb:GetThumb()) end)
    local arrow = (dir == "up") and back or fwd
    local plan = { dir = dir, rows = rows, lo = lo, arrow = arrow, track = track, list = list }
    -- far away: one page on the track beyond the thumb (toward the row); near, or no room on the track: one row on the arrow
    if rows > 3 and track and thumb then
        local y0, y1
        if dir == "down" then y0, y1 = thumb.y + thumb.h, track.y + track.h else y0, y1 = track.y, thumb.y end
        if y1 - y0 >= 6 then plan.step, plan.x, plan.y = "track", track.x + track.w / 2, (y0 + y1) / 2 end
    end
    if not plan.step and arrow then plan.step, plan.x, plan.y = "arrow", arrow.x + arrow.w / 2, arrow.y + arrow.h / 2 end
    if not plan.step then return nil, "the game's scroll bar is not readable" end
    return plan
end
-- the skill the game's WINDOW has selected (what its Train button buys), read only
function N.ptWinSel()
    local w = ClassTrainerFrame
    local okW, v = pcall(function() local d = w.selectedService; local m = w.displayIndexToSkillIndex; return (m and d and m[d]) or d end)
    return okW and PN(v) or nil
end
function N.ptArm(on)
    if not N.itGo or InCombatLockdown() then return end
    pcall(N.itGo.SetAttribute, N.itGo, "type", on and "macro" or nil)
end
function N.ptDrop(why)
    N.ptWant, N.ptScroll = nil, nil
    pcall(N.ptPass, false)
    N.ptArm(false)
    if N.itSel and not InCombatLockdown() then pcall(N.itSel.SetAttribute, N.itSel, "clickbutton", nil) end
    if why then N.ptw, N.ptwn = why, (N.ptwn or 0) + 1 end
    emitSoon()
end
-- after every rebuild of the game's list: the pending press's row again, by identity (before the row tap), or the game's selection
-- checked (between the row tap and Train)
function N.ptRepoint()
    local w = N.ptWant
    if not w then return end
    if InCombatLockdown() then N.ptDrop("a fight started: press Train again after it"); return end
    local i = TRN.resolve(w.i, w.k)
    if not i then N.ptDrop("the trainer's list changed: press Train again"); return end
    w.i = i
    if w.scroll then return end                   -- i170b: still scrolling: the tick looks for the row
    if w.rowAt then
        if N.ptWinSel() ~= i then N.ptDrop("the trainer's list changed: press Train again") end
        return
    end
    local f = N.ptRow(i)
    if f then pcall(N.itSel.SetAttribute, N.itSel, "clickbutton", f)
    else N.ptDrop("the trainer's list changed: press Train again") end
end
function N.ptHook()
    if N.ptHooked or type(ClassTrainerFrame_Update) ~= "function" then return end
    N.ptHooked = pcall(hooksecurefunc, "ClassTrainerFrame_Update", function() pcall(N.ptRepoint) end)
end
-- the itrain cells' post-click (after the game's own click ran): col 1 = the row, col 0 = Train
function N.ptClicked(col)
    local w = N.ptWant
    if not w or w.scroll then return end
    if col == 1 then
        w.rowAt = TN(function() return GetTime() end) or 0
        local i = TRN.resolve(w.i, w.k)
        local sel = TN(function() return GetTrainerSelectionIndex() end)
        local win = N.ptWinSel()
        if not i or sel ~= i or (win and win ~= i) then N.ptDrop("the game did not take the selection: press Train again"); return end
        if TB(function() return ClassTrainerTrainButton:IsEnabled() end) == false then
            N.ptDrop("the game's Train button is off for it"); return
        end
        N.ptArm(true)
    elseif col == 0 then
        w.done = true
        N.ptDrop(nil)
    end
end
function N.petTrain(i, k)
    if InCombatLockdown() then return false, "not in a fight" end
    if not (N.itSel and N.itGo) then return false, "the Train cell is not ready" end
    local now = TN(function() return GetTime() end) or 0
    if N.ptWant and now - N.ptWant.at < N.PT_TTL then return false, "busy: the last one is still training" end
    local f, why, off = N.ptRow(i)
    if not f and not off then N.ptDrop(nil); return false, why end
    N.ptHook()
    N.ptArm(false)                                -- armed only once the game took the selection (N.ptClicked)
    local w = { i = i, k = k, at = now, steps = 0 }
    N.ptWant = w
    N.ptTimeout(w)
    if f then N.ptGo(w, f); return true end
    -- i170b: off the game's page: scroll its own list there first (the app's real clicks; N.ptTick looks again)
    local plan, pwhy = N.ptScrollPlan(i)
    if not plan then N.ptDrop(nil); return false, pwhy end
    w.scroll = true
    N.ptAsk(w, plan)
    pcall(C_Timer.After, N.PT_TICK, function() N.ptTick(w) end)
    return true
end
-- the row phase: the row cell aimed at the game's own row, counted for the app's two taps (InteractView.petTrainSync)
function N.ptGo(w, f)
    w.scroll, N.ptScroll = nil, nil
    pcall(N.ptPass, false)
    w.at = TN(function() return GetTime() end) or w.at
    pcall(N.itSel.SetAttribute, N.itSel, "type", "click")
    pcall(N.itSel.SetAttribute, N.itSel, "clickbutton", f)
    N.ptr = 1
    N.ptc = (N.ptc or 0) + 1
    emitSoon()
end
-- the press's clock: PT_TTL from its last step (a scroll's steps each restart it)
function N.ptTimeout(w)
    local function check()
        if N.ptWant ~= w then return end
        local left = N.PT_TTL - ((TN(function() return GetTime() end) or 0) - w.at)
        if left > 0.01 then pcall(C_Timer.After, left, check) return end
        N.ptDrop("no answer from the game: press Train again")
    end
    pcall(C_Timer.After, N.PT_TTL, check)
end
-- i170b: one scroll click asked of the app (doc.trainer.pts, its number ptsn); the shield lets the mouse through meanwhile
function N.ptAsk(w, plan)
    w.steps = w.steps + 1
    w.lo, w.askAt = plan.lo, TN(function() return GetTime() end) or 0
    w.at = w.askAt
    N.ptsn = (N.ptsn or 0) + 1
    plan.n = N.ptsn
    N.ptScroll = plan
    pcall(N.ptPass, true)
    emitSoon()
end
-- i170b: the shield over the hidden trainer window passes the mouse (true) or takes it back (false)
function N.ptPass(on)
    if type(WC.shieldPass) == "function" then WC.shieldPass(ClassTrainerFrame, on) end
end
-- i170b: while scrolling, every PT_TICK: the row on the page = the row phase; the list moved = the next click; no move in PT_RETAP
-- (a lost click) = the same click again; PT_STEPS clicks without the row = a short note
function N.ptTick(w)
    if N.ptWant ~= w or not w.scroll then return end
    if InCombatLockdown() then N.ptDrop("a fight started: press Train again after it"); return end
    local i = TRN.resolve(w.i, w.k)
    if not i then N.ptDrop("the trainer's list changed: press Train again"); return end
    w.i = i
    local f, why, off = N.ptRow(i)
    if f then N.ptGo(w, f); return end
    if not off then N.ptDrop(why); return end
    local plan, pwhy = N.ptScrollPlan(i)
    if not plan then N.ptDrop(pwhy); return end
    local now = TN(function() return GetTime() end) or 0
    if plan.lo ~= w.lo or now - (w.askAt or 0) >= N.PT_RETAP then
        if w.steps >= N.PT_STEPS then N.ptDrop("Couldn't reach it in the game's list"); return end
        N.ptAsk(w, plan)
    end
    pcall(C_Timer.After, N.PT_TICK, function() N.ptTick(w) end)
end

-- /wci train <i> [<k>]   learn one service: <k> its identity (TRN.key), the index looked up again now (i170)
function ACT.train(a, b)
    local i0 = tonumber(a)
    if not i0 then return false, "no service" end
    if not isOpen("trainer") then return false, "no trainer open" end
    local i, r = TRN.resolve(i0, b)
    if not (i and r) then return false, "the trainer's list changed" end
    if PS(r[2]) ~= "available" then return false, (PS(r[2]) == "used") and "already known" or "cannot be learned yet" end
    local c = R(function() return GetTrainerServiceCost(i) end)
    local cost = c and PN(c[1]) or 0
    -- i142: a pet skill costs the pet's TRAINING POINTS (blizzard_trainerui: C_PetInfo.GetPetTrainingPoints, total - used), not money
    local petTr = TB(function() return C_Trainer.GetTrainerType() == Enum.TrainerType.Pet end) == true
    if petTr then
        if TRN.petHas(TRN.petKnown(), PS(r[1]), PS(r[5])) then return false, "your pet already knows this" end     -- i170
        local tp = R(function() return C_PetInfo.GetPetTrainingPoints() end)
        local left = tp and PN(tp[1]) and PN(tp[2]) and (PN(tp[1]) - PN(tp[2])) or nil
        if left and left < cost then return false, "not enough training points" end
        -- i141: at a PET trainer our code never buys (forbidden there): the game's own row click, then its own Train (N.petTrain)
        return N.petTrain(i, b or TRN.key(PS(r[1]), PS(r[5])))
    elseif (TN(function() return GetMoney() end) or 0) < cost then return false, "not enough money" end
    local done, err = run(function() BuyTrainerService(i) end)
    return done, err
end
-- i192 (issue 667): THE BANK'S PURCHASE - a secure click of the game's own Purchase button, never C_Bank.PurchaseBankTab from here (it is
-- the game's: forbidden to every add-on). The game shows its own confirm (CONFIRM_BUY_BANK_TAB, mirrored by Dialogs), the player's Yes
-- there buys. Aimed only while it would buy the tab the room shows (the game's panel on the same bank type) and the money is there.
function N.bkTarget()
    if not isOpen("bank") then return nil end
    local bf = _G.BankFrame
    local panel = type(bf) == "table" and bf.BankPanel or nil
    local btn = type(panel) == "table" and panel.PurchaseButton or nil
    if type(btn) ~= "table" then return nil end
    local ty = bankTypeNow()
    local gameTy = TN(function() return panel:GetActiveBankType() end)
    if not ty or gameTy ~= ty then return nil end
    local okN, nx = CALL(function() return C_Bank.FetchNextPurchasableBankTabData(ty) end)
    if not (okN and type(nx) == "table") then return nil end
    local cost = TN(function() return nx.tabCost end) or 0
    if (TN(function() return GetMoney() end) or 0) < cost then return nil end
    return btn
end
function N.bkArm()
    if TB(function() return InCombatLockdown() end) == true then return N.bkArmed end
    local t = N.bkTarget()
    if not rawget(_G, "WowCompanionBankBuy") then
        pcall(function()
            local b = CreateFrame("Button", "WowCompanionBankBuy", UIParent, "SecureActionButtonTemplate")
            b:RegisterForClicks("AnyDown", "AnyUp")      -- a binding click fires a secure button only when it takes the press too (d25)
        end)
    end
    for _, b in ipairs({ rawget(_G, "WowCompanionBankBuy") or false, N.bkCell or false }) do
        if type(b) == "table" then
            pcall(function() b:SetAttribute("clickbutton", t); b:SetAttribute("type", t and "click" or nil) end)
        end
    end
    N.bkArmed = t ~= nil and N.bkCell ~= nil
    return N.bkArmed
end
BANK.arm = function() return N.bkArm() end       -- collectBank sits above N's declaration
-- i141 the secure "itrain" cells: col 0 a click of the game's own Train button (a /click at click time: the trainer UI loads on
-- demand), col 1 the game's own row (its click target set per press). i170: col 0 starts DISARMED (type nil) and is armed only by
-- N.ptClicked after the row; both report their clicks to N.ptClicked. i199: col 3 the partner's "Will not be traded" slot (N.trd.e7Arm)
if WC.pad and type(WC.pad.secureRow) == "function" then
    pcall(WC.pad.secureRow, "itrain", N.SWEEP_COL + N.SWEEP_N, function(btn, col)
        -- i203 (6) / (8): the closes of windows their rooms left open (N.leftAim aims them; nothing else does)
        if col >= N.SWEEP_COL then N.swCells[col] = btn; N.swFor[col] = nil; btn:SetAttribute("type", nil); return end
        if col == 2 then N.bkCell = btn; btn:SetAttribute("type", nil); return end      -- i192: the bank's Purchase (N.bkArm aims it)
        if col == N.trd.E7_COL then N.trd.e7Cell = btn; btn:SetAttribute("type", nil); return end   -- i199: the partner's seventh slot (N.trd.e7Arm)
        if col == 1 then N.itSel = btn; return end         -- i142: the game's row click, its target set per select
        N.itGo = btn
        btn:SetAttribute("macrotext", "/click ClassTrainerTrainButton")
        btn:SetAttribute("type", (N.ptWant and N.ptWant.rowAt) and "macro" or nil)
    end, function(col)
        if col <= 1 then pcall(N.ptClicked, col) end
        if col == N.trd.E7_COL then pcall(N.trd.e7Clicked, "touch") end
        emitSoon()
    end)
end

-- ---------------------------------------------------------------- vendor actions

local function merchantGuard()
    if not isOpen("merchant") then return false, "no vendor open" end
    return true
end

-- /wci qty <k>   the next buy, if it comes within QTY_SECONDS, makes k purchases instead of one
local QTY_SECONDS = 3
local wanted = nil

function ACT.qty(a)
    local k = tonumber(a)
    wanted = nil
    if not k or k < 1 or k > QTY_MAX or k ~= math.floor(k) then return false, "not a count" end
    if isOpen("bank") or isOpen("loot") or LOOT.on() then wanted = { k = k, at = GetTime() }; return true end     -- a bank / bag slot's number
    if isOpen("auction") then AH.pick = { k = k, at = GetTime() }; return true end       -- i172: a finger's row number, for "ahfav"
    if isOpen("mail") then MAIL.rowPick = { k = k, at = GetTime() }; return true end     -- i180: a finger's letter, for "mailrow"
    local ok, why = merchantGuard()
    if not ok then return false, why end
    wanted = { k = k, at = GetTime() }
    return true
end

-- ---------------------------------------------------------------- bank actions (moves are Bags': WC.bagsMove)
local function bankReady()
    if not isOpen("bank") then return false, "no bank open" end
    if type(WC.bagsMove) ~= "function" or type(WC.bagsFirstEmpty) ~= "function" then return false, "the bags addon is too old" end
    return true
end
local function bankSlotArg(a, b)
    -- "<bag> <slot>" from the controller, or "<bag>" + the count cell's number from a finger
    local bag, sl = tonumber(a), tonumber(b)
    if bag and not sl then
        sl = 1
        if wanted and GetTime() - wanted.at <= QTY_SECONDS then sl = wanted.k end
        wanted = nil
    end
    return bag, sl
end
-- /wci bkwd <bag> <slot>   withdraw: to the first free slot of your bags (ONE game action, Bags' move)
function ACT.bkwd(a, b)
    local ok, why = bankReady(); if not ok then return false, why end
    local bag, sl = bankSlotArg(a, b)
    local it = bag and sl and bankItem(bag, sl)
    if not it then return false, "empty" end
    local tb, ts = WC.bagsFirstEmpty("bags", it.id)
    if not tb then return false, ts or "your bags are full" end
    return WC.bagsMove(bag, sl, tb, ts)
end
-- /wci bkdep <bag> <slot>   deposit: to the first free slot of the bank
function ACT.bkdep(a, b)
    local ok, why = bankReady(); if not ok then return false, why end
    local bag, sl = bankSlotArg(a, b)
    local it = bag and sl and bankItem(bag, sl)
    if not it then return false, "empty" end
    local tb, ts = WC.bagsFirstEmpty(BANK.acct and "account" or "bank", it.id)
    if not tb then return false, ts or "the bank is full" end
    return WC.bagsMove(bag, sl, tb, ts)
end
-- /wci bkdo <bag>   a finger's Deposit / Withdraw: the slot is the count cell's number
function ACT.bkdo(a)
    local bag = tonumber(a)
    if not bag then return false, "no slot" end
    if isBankBag(bag) then return ACT.bkwd(a) end
    return ACT.bkdep(a)
end
-- /wci bkmove <bag> <slot> <toBag> <toSlot>   the item in the hand put down (Bags' move, the game's pick-up + put-down)
function ACT.bkmove(a, b, c, d)
    local ok, why = bankReady(); if not ok then return false, why end
    BANK.hand = nil
    local fb, fs, tb, ts = tonumber(a), tonumber(b), tonumber(c), tonumber(d)
    if not (fb and fs and tb and ts) then return false, "no slot" end
    return WC.bagsMove(fb, fs, tb, ts)
end
-- /wci bkpick <bag>   a finger picks the slot (the count cell's number) into the hand; nothing is sent to the game
function ACT.bkpick(a)
    if not isOpen("bank") then return false, "no bank open" end
    local bag, sl = bankSlotArg(a)
    if not (bag and sl and bankItem(bag, sl)) then return false, "empty" end
    BANK.hand = { bag, sl }
    emitSoon()
    return true
end
-- /wci bklook <bag>   i212: a finger chose the slot (the count cell's number): its description, nothing in the game
function ACT.bklook(a)
    if not isOpen("bank") then return false, "no bank open" end
    local bag, sl = bankSlotArg(a)
    local key = bag and sl and ("bkslot " .. bag .. " " .. sl)
    N.look = key and canLook(key) and key or nil
    emitSoon()
    return true
end
-- /wci bkput <bag>   a finger puts the hand down on the slot (the count cell's number)
function ACT.bkput(a)
    local bag, sl = bankSlotArg(a)
    local h = BANK.hand
    if not h then return false, "nothing in the hand" end
    return ACT.bkmove(h[1], h[2], bag, sl)
end
function ACT.bkcancel() BANK.hand, BANK.box = nil, false; emitSoon(); return true end
-- /wci bkbox   the purchase box (the next tab's cost); its Yes = bkbuy
function ACT.bkbox()
    if not isOpen("bank") then return false, "no bank open" end
    local ty = bankTypeNow()
    local okN, nx = CALL(function() return C_Bank.FetchNextPurchasableBankTabData(ty) end)
    if not (okN and type(nx) == "table") then return false, "nothing to buy" end
    BANK.box = not BANK.box
    emitSoon()
    return true
end
-- /wci bkbuy   the next bank tab: the game's C_Bank.PurchaseBankTab, inside the press (ONE game action)
function ACT.bkbuy()
    if not (isOpen("bank") and BANK.box) then return false, "open the purchase box first" end
    BANK.box = false
    local ty = bankTypeNow()
    local okN, nx = CALL(function() return C_Bank.FetchNextPurchasableBankTabData(ty) end)
    if not (okN and type(nx) == "table") then return false, "nothing to buy" end
    local cost = TN(function() return nx.tabCost end) or 0
    if (TN(function() return GetMoney() end) or 0) < cost then return false, "not enough money" end
    -- i192 (issue 667): never C_Bank.PurchaseBankTab from here (forbidden to add-ons): the game's own Purchase, then its own Yes
    return false, "press Purchase: the game asks"
end
-- /wci bkpage <n>   a page (a bought tab)
function ACT.bkpage(a)
    local pg = tonumber(a)
    if not (pg and isOpen("bank")) then return false, "no bank open" end
    BANK.page, BANK.hand = pg, nil
    emitSoon()
    return true
end
-- /wci bktab char|acct   the two named tabs
function ACT.bktab(a)
    if not isOpen("bank") then return false, "no bank open" end
    local acctT = TN(function() return Enum.BankType.Account end)
    if a == "acct" and not (acctT and TB(function() return C_Bank.CanViewBank(acctT) end)) then return false, "no account bank" end
    BANK.acct, BANK.page, BANK.hand, BANK.box = (a == "acct"), 1, nil, false
    emitSoon()
    return true
end

-- a finger: "Hold to delete" held 1 s on the screen (the app times it), the slot as the count cell's number
local function lootTouch(a, rare)
    local bag = tonumber(a)
    local sl = 1
    if wanted and GetTime() - wanted.at <= QTY_SECONDS then sl = wanted.k end
    wanted = nil
    local ok2, it = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
    local id = ok2 and type(it) == "table" and TN(function() return it.itemID end)
    if not (bag and id) then return false, "empty" end
    local q = TN(function() return it.quality end) or 0
    if q >= 3 and not rare then
        LOOT.rare = { bag = bag, slot = sl, id = id, q = q, name = itemName(id) }
        emitSoon()
        return true
    end
    return ACT.lootdel(bag, sl, id, rare and "rare" or nil)
end
function ACT.lootdelc(a) return lootTouch(a, false) end
-- /wci lookbag <bag>   a finger chose a bag slot on Make Space (the slot as the count): its tooltip, nothing in the game
function ACT.lookbag(a)
    local bag = tonumber(a)
    local sl = 1
    if wanted and GetTime() - wanted.at <= QTY_SECONDS then sl = wanted.k end
    wanted = nil
    local ok2, it = CALL(function() return C_Container.GetContainerItemInfo(bag, sl) end)
    local id = ok2 and type(it) == "table" and TN(function() return it.itemID end)
    if not (bag and id) then return false, "empty" end
    N.look = "bag " .. bag .. " " .. sl .. " " .. id
    emitSoon()
    return true
end
function ACT.lootdelr(a) return lootTouch(a, true) end
function ACT.lootback()
    if LOOT.ms == "craft" then return LOOT.craftEnd("back") end          -- i182: the craft's Make Space: back to the recipe
    local rt = LOOT.ms == "quest" and LOOT.retry
    LOOT.full, LOOT.hold, LOOT.rare = false, nil, nil
    if LOOT.ms == "quest" then LOOT.ms, LOOT.retry = nil, nil end
    emitSoon()
    if rt and rt.anyway then return ACT.accept(rt.a, "anyway") end      -- the accept's Back = accept anyway
    return true
end
function ACT.lootno() LOOT.rare = nil; emitSoon(); return true end
-- /wci lootde   i182: the craft's Make Space's Disenchant button: Make Space ends with "de" (the room goes to the Disenchant grid and asks
-- for Make Space again when it comes back). No game action
function ACT.lootde()
    if not (LOOT.ms == "craft" and LOOT.on()) then return false, "no make-space screen" end
    if not LOOT.deKnown() then return false, "no disenchant" end
    return LOOT.craftEnd("de")
end

-- i194: THE GAME'S QUESTIONS ABOUT A PURCHASE (gamedialogdefs / MerchantFrame.lua): a currency or a rare item spent, an item that cannot be
-- refunded, a high price. The player answers them (Dialogs mirrors the game's pop-up on the bottom screen; its button is the game's own and
-- its OnAccept makes the purchase); DS Forever never presses them
MERCH.ASKS = { CONFIRM_PURCHASE_TOKEN_ITEM = true, CONFIRM_PURCHASE_NONREFUNDABLE_ITEM = true, CONFIRM_PURCHASE_ITEM_DELAYED = true,
               CONFIRM_HIGH_COST_ITEM = true }
function MERCH.asking()
    for j = 1, 4 do
        local f = _G["StaticPopup" .. j]
        if type(f) == "table" and S(function() return f:IsShown() end) == true then
            local which = S(function() return f.which end)
            if type(which) == "string" and MERCH.ASKS[which] then return which end
        end
    end
    return nil
end
-- i194: an EXTENDED-COST purchase ([k] purchases of the vendor's [stack]; [price] = its money part, [left] = what the vendor has left).
-- Every cost and the money are checked first (refused with the cost's name: "not enough Undermine Real"); then the purchase goes the
-- way the game's own right-click on the vendor's item goes: MerchantFrame_ConfirmExtendedItemCost, the game's function, which buys at
-- once what the game buys without asking and otherwise shows the game's question (CONFIRM_PURCHASE_TOKEN_ITEM ...) for the PLAYER to
-- answer - never answered here. Its "item button" is a plain table with the fields that function reads (the game's own button for
-- this item may be on another page of the vendor's frame). A client without that function: the plain BuyMerchantItem, as before for
-- money. Returns ok, why ("asks" = the game's question is up, nothing bought yet), the count bought.
function MERCH.buy(i, info, k, price, stack, left)
    local n
    if k > 1 then
        n = k * stack
        local most = TN(function() return GetMerchantItemMaxStack(i) end) or stack
        if n > most then return false, "at most " .. most .. " at a time" end
        if left and left > 0 and k > left then return false, "only " .. left .. " left" end
    end
    local short = MERCH.short(MERCH.costs(i), k)
    if short then return false, "not enough " .. short end
    if price > 0 and (TN(function() return GetMoney() end) or 0) < price * k then return false, "not enough money" end
    local confirm = type(MerchantFrame_ConfirmExtendedItemCost) == "function" and MerchantFrame_ConfirmExtendedItemCost or nil
    if not confirm then
        local done, err = run(function() BuyMerchantItem(i, n) end)
        return done, err, n or stack
    end
    -- the game's own button (vanilla MerchantFrame.lua MerchantFrame_UpdateMerchantInfo) sets showNonrefundablePrompt = isHeirloom,
    -- which this client hard-codes false: so never set here (a non-refundable flag would show the wrong question)
    local button = {
        count = stack, price = price, link = TS(function() return GetMerchantItemLink(i) end),
        texture = TN(function() return info.texture end), name = TS(function() return info.name end),
    }
    function button.GetID() return i end
    local done, err = run(function() confirm(button, n) end)
    if not done then return false, err end
    if MERCH.asking() then return true, "asks" end
    return true, nil, n or stack
end

-- /wci buy <index> <itemID>   one purchase (the vendor's own stack size), or as many as the
-- quantity tap just before it asked for
function ACT.buy(a, b)
    local i, id = tonumber(a), tonumber(b)
    -- the count is used ONCE, by the buy that follows it, whatever that buy turns out to be
    local k = 1
    if wanted and GetTime() - wanted.at <= QTY_SECONDS then k = wanted.k end
    wanted = nil
    if not (i and id) then return false, "no item" end
    local ok, why = merchantGuard()
    if not ok then return false, why end
    if TN(function() return GetMerchantItemID(i) end) ~= id then return false, "the vendor's list changed" end
    local okI, info = CALL(function() return C_MerchantFrame.GetItemInfo(i) end)
    if not (okI and type(info) == "table") then return false, "item not readable" end
    if TB(function() return info.isPurchasable end) == false then return false, "cannot be bought" end
    local left = TN(function() return info.numAvailable end)
    if left == 0 then return false, "sold out" end
    local price = TN(function() return info.price end) or 0
    local stack = TN(function() return info.stackCount end) or 1
    if stack < 1 then stack = 1 end
    -- i194: a currency / item cost: checked, then the GAME'S OWN buy path with its own question (MERCH.buy)
    if TB(function() return info.hasExtendedCost end) then return MERCH.buy(i, info, k, price, stack, left) end
    if k == 1 then
        if (TN(function() return GetMoney() end) or 0) < price then return false, "not enough money" end
        -- no count: what a plain click on the vendor's button does
        local done, err = run(function() BuyMerchantItem(i) end)
        return done, err, stack
    end
    -- The game counts ITEMS, in steps of the vendor's stack, up to the item's full stack: the
    -- same limits its own split-stack box applies (MerchantFrame.lua).
    local n = k * stack
    local most = TN(function() return GetMerchantItemMaxStack(i) end) or stack
    if n > most then return false, "at most " .. most .. " at a time" end
    if left and left > 0 and k > left then return false, "only " .. left .. " left" end
    if (TN(function() return GetMoney() end) or 0) < price * k then return false, "not enough money" end
    local done, err = run(function() BuyMerchantItem(i, n) end)
    return done, err, n
end

-- /wci back <index> <itemID>   buy an item back
function ACT.back(a, b)
    local i, id = tonumber(a), tonumber(b)
    if not (i and id) then return false, "no item" end
    local ok, why = merchantGuard()
    if not ok then return false, why end
    if linkID(TS(function() return GetBuybackItemLink(i) end)) ~= id then return false, "the buyback list changed" end
    return run(function() BuybackItem(i) end)
end

-- /wci sell <bag> <slot> <itemID>   sell one stack. With a vendor open, using a bag item sells it.
-- With NO vendor open the same call would use or equip it, so the guard below is the whole point.
function ACT.sell(a, b, c)
    local bag, slot, id = tonumber(a), tonumber(b), tonumber(c)
    if not (bag and slot and id) then return false, "no item" end
    if not CARRIED.has(bag) then return false, "not a carried bag" end       -- i201: the reagent bag sells too
    local ok, why = merchantGuard()
    if not ok then return false, why end
    if frameShown("merchant") == false then return false, "no vendor open" end
    local okI, info = CALL(function() return C_Container.GetContainerItemInfo(bag, slot) end)
    if not (okI and type(info) == "table") then return false, "that slot is empty" end
    if TN(function() return info.itemID end) ~= id then return false, "a different item is there now" end
    if TB(function() return info.isLocked end) then return false, "item is locked" end
    if TB(function() return info.hasNoValue end) then return false, "the vendor will not buy it" end
    return run(function() C_Container.UseContainerItem(bag, slot) end)
end

-- /wci repair   repair everything, from the player's own money
function ACT.repair()
    local ok, why = merchantGuard()
    if not ok then return false, why end
    if not TB(function() return CanMerchantRepair() end) then return false, "this vendor cannot repair" end
    local r = R(function() return GetRepairAllCost() end)
    local cost = r and PN(r[1]) or 0
    if cost <= 0 then return false, "nothing to repair" end
    if (TN(function() return GetMoney() end) or 0) < cost then return false, "not enough money" end
    return run(function() RepairAllItems() end)
end

-- /wci junk   sell every grey item
function ACT.junk()
    local ok, why = merchantGuard()
    if not ok then return false, why end
    local _, junk = sellList()
    if (junk or 0) == 0 then return false, "no junk to sell" end
    return run(function() C_MerchantFrame.SellAllJunkItems() end)
end

-- /wci mertab buy|sell|back   issue 748: a finger's vendor tab: the controller goes on from there. The cursor stands on the tab, never on
-- an item of the new list (A buys or sells at once). No game action
function ACT.mertab(a)
    if not isOpen("merchant") then return false, "no vendor open" end
    if a ~= "buy" and a ~= "sell" and a ~= "back" then return false, "no such tab" end
    N.tabLand("tab " .. a)
    N.cur, N.look, N.ts = "tab " .. a, nil, 0
    N.tabTaps = (N.tabTaps or 0) + 1
    emitSoon()
    return true
end

-- One command, from the pad or from chat: "<verb> <args...>".
local lastActAt = 0         -- GetTime() of the last action WE ran, for the money watchdog
local function dispatch(cmd)
    lastActAt = TN(function() return GetTime() end) or 0
    local w = {}
    for word in cmd:gmatch("%S+") do w[#w + 1] = word end
    local fn = ACT[w[1]]
    if not fn then ack(cmd, false, "unknown command"); return end
    local ok, done, why, n = pcall(fn, w[2], w[3], w[4], w[5])
    -- i199 (issue 713): each trade action in the log (its first word only when a short plain word: never a name or a GUID)
    if w[1]:match("^trade") and w[1] ~= "tradeadj" then
        local a = type(w[2]) == "string" and #w[2] <= 8 and w[2]:match("^%l+$") or nil
        local k = (w[1] == "tradepick") and tonumber(w[2]) or nil         -- i200: the receiver's slot chosen (7 = the slot-7 list)
        if k and (k < 1 or k > N.trd.SLOTS or k % 1 ~= 0) then k = nil end
        pcall(N.trd.log, "act", { c = w[1], a = a, k = k, ok = (ok and done) and true or false, why = (ok and not done and type(why) == "string") and why or nil })
    end
    if not ok then ack(cmd, false, "threw"); return end
    -- A count that was taken needs no answer of its own: the buy that follows reports how many it
    -- bought, and every answer costs a flush. A count that was REFUSED is worth the line.
    if (w[1] == "qty" or w[1] == "alive" or w[1] == "stay" or w[1] == "rollpad" or w[1] == "look" or w[1] == "lookbag" or w[1] == "mertab") and done then return end
    ack(cmd, done, why, done and n or nil)
    emitSoon()
end

-- ---------------------------------------------------------------- controller: taking the buttons

local PAD_KEYS = { "PADDUP", "PADDDOWN", "PADDLEFT", "PADDRIGHT", "PAD1", "PAD2", "PAD3", "PAD4" }
local PAD_DIR = { PADDUP = "up", PADDDOWN = "down", PADDLEFT = "left", PADDRIGHT = "right" }
local PAD_SET = {}
for _, k in ipairs(PAD_KEYS) do PAD_SET[k] = true end
-- CONTRACT VERSION 4: the buttons beyond the eight a guest may ask for (`extra`), delivered like the
-- face buttons and kept from the game while listed. First need: Select (PADBACK) as "back" in the
-- Spellbook's Bind box, so that B stays a button a spell can go on (user, 2026-09-29: "in that menu
-- lets just use the select button for back").
local EXTRA_OK = { PADBACK = true, PADFORWARD = true, PADLSHOULDER = true, PADRSHOULDER = true,
                   PADLTRIGGER = true, PADRTRIGGER = true, PADLSTICK = true, PADRSTICK = true }
local padOwner = CreateFrame("Frame", "WowCompanionInteractPadOwner", UIParent)
local padSink = CreateFrame("Button", "WowCompanionInteractPad", UIParent)
padSink:RegisterForClicks("AnyDown", "AnyUp")
-- the frame that hears controller buttons directly; shown only while we hold
local padGrab = CreateFrame("Frame", "WowCompanionInteractGrab", UIParent)
pcall(function()
    padGrab:SetFrameStrata("TOOLTIP")
    padGrab:SetFrameLevel(9000)
    padGrab:SetSize(1, 1)
    padGrab:SetPoint("TOPLEFT", UIParent, "TOPLEFT", 0, 0)
    padGrab:Hide()
end)

-- THE SHARED CAPTURE (WowCompanion.capture, at the end of this section). One holder at a time:
-- the NPC windows (this file) or ONE guest, e.g. the Bags room. `G` is the guest.
local G = { holder = nil, spec = nil, chord = nil, eat = nil }
-- the extra keys the guest holds right now, as a list (bindings, re-assertion)
local function extraKeys()
    local out = {}
    local ex = G.holder and G.spec and G.spec.extra
    if ex then for k in pairs(ex) do out[#out + 1] = k end end
    table.sort(out)
    return out
end

-- ---------------------------------------------------------------- controller: hiding the game's window

-- what the frame probe found visible only while a window is open (2026-09-28), by window
local HIDE = {
    gossip = { "GossipFrame" },
    quest = { "QuestFrame" },
    merchant = { "MerchantFrame", "ContainerFrameCombinedBags", "GamepadBagBar" },
    trainer = { "ClassTrainerFrame" },
    stable = { "PetStableFrame" },
    petition = { "PetitionFrame" },
    book = { "ItemTextFrame" },
    -- the game opens the bags with the mailbox and the auction house as it does at a vendor (user, 2026-09-30:
    -- "it opens backpack in the top screen"): hidden by alpha the same way, never closed
    mail = { "MailFrame", "OpenMailFrame", "ContainerFrameCombinedBags", "GamepadBagBar" },
    auction = { "AuctionHouseFrame", "ContainerFrameCombinedBags", "GamepadBagBar" },
    taxi = { "FlightMapFrame", "TaxiFrame" },
    bank = { "BankFrame", "ContainerFrameCombinedBags", "GamepadBagBar" },
    loot = { "LootFrame" },
    trade = { "TradeFrame", "ContainerFrameCombinedBags", "GamepadBagBar" },      -- i137
    -- 1.0.9: QuestTrail's setup assistant / Shared Trail intro, and its own dropdown menu while it is mirrored
    qtsetup = { "QuestTrailSetup", "QuestTrailSharedIntro", "QuestTrailMenuFrame" },
}
local HIDE_ALWAYS = { "GamepadPersistentInputLegend" }
local hidden = {}           -- frame or region -> the alpha it had

-- THE SHIELD (user, 2026-09-28: "Nothing, shield over that window"). Alpha 0 makes a window
-- invisible; its buttons still take a finger on the top screen. So while a window is hidden, a
-- frame of OUR OWN lies over its rectangle and swallows the taps. The game's frames are still
-- only ever touched by alpha. Above the game's windows and dialogs, below the tap pad's cells.
-- Released by the same paths as the hiding; a reload starts with none.
local shieldPool, shieldOf = {}, {}         -- spare frames; target -> { frame, owner, box }

-- The rectangle to cover, in SCREEN units (a frame's own units times its effective scale): the
-- window AND what hangs outside it. Seen on the Thor: the vendor's tabs sit below its frame, and
-- the frame has a scale of its own, so its plain rectangle is neither the right size nor all of it.
-- Children and their children, shown ones only.
local SHIELD_KIDS = 120
local function shieldBox(target)
    local L, B, Rt, T
    local seen = 0
    local function add(f)
        local r = R(function() return f:GetRect() end)
        local sc = TN(function() return f:GetEffectiveScale() end)
        if type(r) ~= "table" or not sc then return end
        local l, b, w, h = PN(r[1]), PN(r[2]), PN(r[3]), PN(r[4])
        if not (l and b and w and h) or w <= 0 or h <= 0 then return end
        l, b, w, h = l * sc, b * sc, w * sc, h * sc
        L = math.min(L or l, l)
        B = math.min(B or b, b)
        Rt = math.max(Rt or (l + w), l + w)
        T = math.max(T or (b + h), b + h)
    end
    local function walk(f, depth)
        add(f)
        if depth >= 2 then return end
        pcall(function()
            for _, kid in ipairs({ f:GetChildren() }) do
                seen = seen + 1
                if seen > SHIELD_KIDS then return end
                if type(kid) == "table" and kid.IsShown and kid:IsShown() then walk(kid, depth + 1) end
            end
        end)
    end
    walk(target, 0)
    if not L then return nil end
    return { L, B, Rt - L, T - B }
end
local function shieldClear(target)
    local e = shieldOf[target]
    if not e then return end
    pcall(function() e.frame:EnableMouse(false) end)
    pcall(function() e.frame:Hide() end)
    shieldPool[#shieldPool + 1] = e.frame
    shieldOf[target] = nil
end
local function shieldCover(target, owner)
    if type(target) ~= "table" then return end
    if TB(function() return target:IsShown() end) ~= true then shieldClear(target); return end
    local box = shieldBox(target)
    local us = TN(function() return UIParent:GetEffectiveScale() end)
    local e = shieldOf[target]
    local f = e and e.frame or table.remove(shieldPool) or CreateFrame("Frame", nil, UIParent)
    local ok = pcall(function()
        f:SetFrameStrata("FULLSCREEN_DIALOG")
        f:SetFrameLevel(100)
        f:ClearAllPoints()
        if box and us and us > 0 then
            -- placed by numbers, in our parent's units: it follows the window at every document
            f:SetPoint("BOTTOMLEFT", UIParent, "BOTTOMLEFT", box[1] / us, box[2] / us)
            f:SetSize(box[3] / us, box[4] / us)
        else
            f:SetAllPoints(target)
        end
        f:EnableMouse(not (WC.shieldPassing and WC.shieldPassing[target]))     -- i170b: passing while the app scrolls the game's list
        f:Show()
    end)
    if ok then
        shieldOf[target] = { frame = f, owner = owner, box = box }
    elseif e then
        shieldClear(target)
    else
        pcall(function() f:Hide() end)
        shieldPool[#shieldPool + 1] = f
    end
end
local function shieldClearAll(owner)
    local gone = {}
    for target, e in pairs(shieldOf) do
        if owner == nil or e.owner == owner then gone[#gone + 1] = target end
    end
    for _, target in ipairs(gone) do shieldClear(target) end
end
-- Where the shields lie: { left, bottom, width, height } each, in SCREEN units (the game's 768
-- high screen: a pixel is a unit times the screen's height / 768). Empty = laid over the frame
-- itself, its place unknown to us.
local function shieldRects()
    local out = {}
    for _, e in pairs(shieldOf) do
        local b = e.box
        if b then
            out[#out + 1] = { math.floor(b[1] + 0.5), math.floor(b[2] + 0.5), math.floor(b[3] + 0.5), math.floor(b[4] + 0.5) }
        else
            out[#out + 1] = {}
        end
    end
    return out
end
WC.shield = { cover = shieldCover, clear = shieldClear, clearAll = shieldClearAll, rects = shieldRects }
-- i170b: the shield over [target] lets the mouse through (on) or takes it back: the app's real click on the hidden trainer's own
-- scroll bar (N.ptAsk) must reach the game. Our own frame only; free in a fight
WC.shieldPassing = {}
function WC.shieldPass(target, on)
    if type(target) ~= "table" then return end
    WC.shieldPassing[target] = on and true or nil
    local e = shieldOf[target]
    if e then pcall(function() e.frame:EnableMouse(not on) end) end
end

local function dim(obj, win)
    if type(obj) ~= "table" or hidden[obj] ~= nil then return end
    local ok, a = pcall(function() return obj:GetAlpha() end)
    if not ok or type(a) ~= "number" then return end
    -- i203 (7): a room's window never gets a 0 back: Map.lua's guard had put the world map at 0 again between our give-back and this
    -- (a room taking anew), and the map then stayed invisible after the room was gone
    if win and a == 0 then a = 1 end
    if pcall(function() obj:SetAlpha(0) end) then
        hidden[obj] = a
        N.hid = N.hid + 1
    end
end

-- The game's item tooltip. The cursor of the game's own (invisible) window still rests on an item,
-- so its tooltip stood on the top screen (seen on the Thor, 2026-09-28). The game sets this
-- frame's alpha itself as it fades it: it is put to 0 again at every document, and back to 1.
local function dimTip()
    local tip = _G.GameTooltip
    if type(tip) ~= "table" then return end
    if not pcall(function() tip:SetAlpha(0) end) then return end
    if hidden[tip] == nil then
        hidden[tip] = 1
        N.hid = N.hid + 1
    end
end

-- b-loot-flash, TAKE 2: THE CLOSE. On LOOT_CLOSED the game does not hide its window at once: Close() plays the panel's fade-out
-- (HideAnim, 0.1 s) and hides it when that ends. Our release comes a frame after LOOT_CLOSED, so putting the alpha back then showed
-- the window fading out on the top screen at the end of EVERY loot (batch4: "for a moment before disappearing"). While the game is
-- closing it (shown, isOpen false), the window and its pieces stay dark here; LootFrame's OnHide (N.lootHook) puts them back.
-- A loot that opens again first takes them over as hidden (lootAdopt).
local lootLater = {}        -- LootFrame or one of its pieces -> the alpha it gets back once the window is hidden
local function lootPieces(lf)
    local set = { [lf] = true }
    pcall(function() for _, ch in ipairs({ lf:GetChildren() }) do set[ch] = true end end)
    pcall(function() for _, rg in ipairs({ lf:GetRegions() }) do set[rg] = true end end)
    return set
end
local function lootAdopt()
    for obj, a in pairs(lootLater) do
        if hidden[obj] == nil then hidden[obj] = a; N.hid = N.hid + 1 end
    end
    lootLater = {}
end
local function lootRestoreLater()
    for obj, a in pairs(lootLater) do pcall(function() obj:SetAlpha(a) end) end
    lootLater = {}
end

function N.unhide()
    shieldClearAll("npc")
    local keep = N.preKeep and N.preKeep() or nil       -- i186: a pre-hidden window stays dark (never lit for a moment)
    keep = N.leftKeep and N.leftKeep(keep) or keep      -- i203 (6): so does a room's window left open
    local lf = _G.LootFrame
    local closing = N.lootHooked and type(lf) == "table" and hidden[lf] ~= nil and lf.isOpen == false
        and TB(function() return lf:IsShown() end) == true
    local pieces = closing and lootPieces(lf) or nil
    local kept = 0
    if type(WC.legend) == "table" then pcall(WC.legend.hold, false) end        -- i206
    for obj, a in pairs(hidden) do
        if keep and keep[obj] then kept = kept + 1
        else
            if pieces and pieces[obj] then lootLater[obj] = a
            else pcall(function() obj:SetAlpha(a) end) end
            hidden[obj] = nil
        end
    end
    N.hid = kept
    if N.preApply then N.preApply() end         -- i186: a game window a room is about to take stays dark through anyone's unhide
    if N.leftApply then N.leftApply() end       -- i203 (6): its shield again (all were cleared above)
end

-- Frames whose OWN show animation fades them in after our alpha 0 (the loot window: ScrollingFlatPanelMixin.Open plays the
-- panel's fade-in; the user saw it on the top screen, 2026-10-01): their alpha 0 is put back at every document, as the
-- tooltip's is, and once more when the game's fade has run.
-- b-loot-flash (the board, 2026-10-13: "It should never appear on top"): the fade (ShowAnim, 0.1 s, setToFinalAlpha) drives
-- the FRAME's own alpha, so between its end and our next document the window stood at 1. Its PIECES (children, regions) are
-- dimmed as well: what is drawn is the frame's alpha times theirs, so the fade has nothing to show. Put back by N.unhide.
local STICKY = { LootFrame = true }
local function dimPieces(fr)
    pcall(function() for _, ch in ipairs({ fr:GetChildren() }) do dim(ch) end end)
    pcall(function() for _, rg in ipairs({ fr:GetRegions() }) do dim(rg) end end)
end
function N.hide(doc)
    for kind, names in pairs(HIDE) do
        if doc[kind] then
            for _, name in ipairs(names) do
                if STICKY[name] then lootAdopt() end
                dim(_G[name])
                if STICKY[name] and hidden[_G[name]] ~= nil then
                    hidden[_G[name]] = 1        -- never a fade's value of the moment: 1 is what goes back
                    pcall(function() _G[name]:SetAlpha(0) end)
                    dimPieces(_G[name])
                end
                if hidden[_G[name]] ~= nil then shieldCover(_G[name], "npc") end
            end
        end
    end
    -- i206: the legend by its one keeper (ActionBar lg1); without that file, as before
    if type(WC.legend) == "table" then pcall(WC.legend.hold, true)
    else for _, name in ipairs(HIDE_ALWAYS) do dim(_G[name]) end end
    dimTip()
    -- The controller's cursor: the game sets the alpha of the frame ITSELF as it shows and hides
    -- it, and reads it back (IsCursorHidden). So the frame is left alone and its pieces are dimmed.
    local cursor = _G.SmartNavigation
    if type(cursor) == "table" then
        pcall(function() for _, c in ipairs({ cursor:GetChildren() }) do dim(c) end end)
        pcall(function() for _, r in ipairs({ cursor:GetRegions() }) do dim(r) end end)
    end
end

local function inCombat()
    return TB(function() return InCombatLockdown() end) == true
end

-- b-loot-flash, TAKE 2 (batch4, with i111 really installed: "still shows every loot window for a moment before disappearing").
-- The in-event hide (N.early) runs from OUR LOOT_OPENED handler; the game shows LootFrame from ITS handler, and the order of the
-- two is the client's. So the hide also rides the window's own show: a HookScript on LootFrame's OnShow (it runs inside the very
-- Show() call, before anything is drawn) and on its fade (ShowAnim OnPlay / OnFinished). ALPHA ONLY: no Blizzard function is
-- called, nothing is shown or hidden, the hold and the keys stay N.early's. The same gate as N.early's hide; when the hold then
-- fails, N.early puts the alpha back. N.lootDiag says which path hid the window (doc.loot.hid), so a Thor log can tell.
N.lootDiag = { shows = 0 }
function N.lootHideWanted()
    if WINDOWS.loot == false then return false, "off" end
    if LOOT.top() then return false, "top" end
    if not N.mode then return false, "mode" end
    if not (N.frameSeen or N.trusted) then return false, "proof" end
    -- i136: in a fight too (the user's "Hide the game's"): N.fightDim's rule
    return true
end
function N.lootDim(by)
    local fr = _G.LootFrame
    if type(fr) ~= "table" then return end
    lootAdopt()
    -- its own alpha may be the fade's value of the moment: 1 is what goes back (N.unhide)
    if hidden[fr] == nil then N.hid = N.hid + 1 end
    hidden[fr] = 1
    pcall(function() fr:SetAlpha(0) end)
    dimPieces(fr)
    N.lootDiag.by = N.lootDiag.by or by
end
local lootHooked = false
function N.lootHook()
    if lootHooked then return end
    local fr = _G.LootFrame
    if type(fr) ~= "table" or type(fr.HookScript) ~= "function" then return end
    lootHooked = pcall(function()
        fr:HookScript("OnHide", function() lootRestoreLater() end)     -- the game's close has run: its alpha back
        fr:HookScript("OnShow", function(self)
            if self.isInEditMode then return end        -- Edit Mode shows it to be placed: no loot, nothing of ours
            N.lootDiag.shows = N.lootDiag.shows + 1
            local ok, why = N.lootHideWanted()
            if ok then N.lootDim("show") else N.lootDiag.no = why end
        end)
    end)
    local anim = lootHooked and fr.ShowAnim
    if type(anim) == "table" and type(anim.HookScript) == "function" then
        pcall(function() anim:HookScript("OnPlay", function() if hidden[fr] ~= nil then N.lootDim("play") end end) end)
        pcall(function() anim:HookScript("OnFinished", function() if hidden[fr] ~= nil then pcall(function() fr:SetAlpha(0) end) end end) end)
    end
    N.lootHooked = lootHooked
end
N.lootHook()

-- CAPTURE VERSION 5: THE BAR'S SELECT LISTENER (Home, 2026-09-30, LATER 7: "press select to get a
-- controller selector that starts on the home button"). ONLY Select (PADBACK) is bound, on an owner of
-- its own, and only while the app wants it (`sel on`), the companion is in charge, NOBODY holds the
-- controller (no NPC window, no guest), there is no fight, and no dialog waits for the game's focus key
-- (an unfocused invite: Select IS that key, Dialogs.lua d10's line promises it). A press is one
-- document {type:"cappad", room:"bar", k:"PADBACK", n}. Everything else Select does stays the game's.
N.bar = { want = false, bound = false, n = 0, re = 0 }
local selOwner = CreateFrame("Frame", "WowCompanionInteractSelOwner", UIParent)
local selSink = CreateFrame("Button", "WowCompanionInteractSel", UIParent)
selSink:RegisterForClicks("AnyDown", "AnyUp")
selSink:SetScript("OnClick", function(_, key, down)
    if down or not N.bar.bound then return end      -- on the release, like the face buttons
    if N.holding and N.npcExtra.PADBACK then return end     -- i172b: an NPC window keeps Select (the trainer's menu, the AH's star): never both
    N.bar.n = N.bar.n + 1
    WC.send(WC.encode({ type = "cappad", room = "bar", k = "PADBACK", n = N.bar.n }))
    WC.push()
end)
local SEL_BIND = "CLICK WowCompanionInteractSel:PADBACK"
function N.selSync()
    if inCombat() then return end                   -- frozen; PLAYER_REGEN_DISABLED already let go
    local unfocused = 0
    if type(WC.dialogs) == "table" and type(WC.dialogs.unfocused) == "function" then
        local ok, n = pcall(WC.dialogs.unfocused)
        if ok and type(n) == "number" then unfocused = n end
    end
    local want = N.bar.want and N.mode and not N.holding and not G.holder and unfocused == 0
    if want and not N.bar.bound then
        if pcall(function() SetOverrideBindingClick(selOwner, true, "PADBACK", "WowCompanionInteractSel", "PADBACK") end) then
            N.bar.bound = true
            N.bar.re = 0
        end
    elseif not want and N.bar.bound then
        if pcall(function() ClearOverrideBindings(selOwner) end) then N.bar.bound = false end
    end
end
-- the guest's frames, by name; a name the client does not have, or a frame that is not shown, is fine
local function guestHide()
    if not (G.holder and N.canHide()) then return end
    -- i203 (7): the room suspended under an overlay (the pause wheel) too: the proof may come while the wheel is up; (11) and the take it
    -- made there (its window opened under the wheel: the first take had none)
    local sps = { G.spec }
    if G.under then sps[#sps + 1] = G.under.spec; sps[#sps + 1] = G.under.retake end
    for _, sp in ipairs(sps) do
        for _, name in ipairs(type(sp.hide) == "table" and sp.hide or {}) do
            local f = type(name) == "string" and _G[name]
            if type(f) == "table" then
                N.left[name] = nil                  -- i203 (6): the holder's own now
                N.winWatch(name)
                dim(f, true)
                if hidden[f] ~= nil then shieldCover(f, "npc") end
            end
        end
    end
    N.hide({})
end
N.guestHide = guestHide
-- i203 (2): this session's hello (the app is here): the kept proof counts from now on, and a room opened before it goes dark at once
function N.helloProof()
    if not (N.trusted or N.frameSeen or N.distrust) and N.proofKept() then N.trusted = true end
    guestHide()
    emitSoon()              -- (N.capCheck: the rooms' open cells are armed now)
end
if type(WC.onDriven) == "function" then pcall(WC.onDriven, N.helloProof) end
-- i203 (3): the game loads a window's add-on inside its own open call, and shows the window after it: this event is the moment between
do
    local lf = CreateFrame("Frame")
    pcall(function() lf:RegisterEvent("ADDON_LOADED") end)
    lf:SetScript("OnEvent", function()
        if N.winsWatch then N.winsWatch() end
        if G.holder and type(G.spec) == "table" and type(G.spec.hide) == "table" then guestHide() end
    end)
end

-- i203 (6): THE WINDOWS A ROOM LEFT OPEN. N.left[name] = { id = the guest that had it, at = when ours last held, c = lost to a fight }
function N.winOwned(name)
    local function has(sp) for _, n in ipairs(type(sp) == "table" and type(sp.hide) == "table" and sp.hide or {}) do if n == name then return true end end end
    if G.holder and has(G.spec) then return true end
    if G.under and (has(G.under.spec) or has(G.under.retake)) then return true end
    for _, n in ipairs(N.pre and N.pre.names or {}) do if n == name then return true end end
    return false
end
function N.winShown(name) local f = _G[name]; return type(f) == "table" and TB(function() return f:IsShown() end) == true end
-- the guest [id] stops holding with [spec]'s windows: the ones still open stay dark (called before anything is given back)
function N.leftAdd(id, spec, why)
    if not N.canHide() or type(spec) ~= "table" or type(spec.hide) ~= "table" then return end
    local any = false
    for _, name in ipairs(spec.hide) do
        if type(name) == "string" and type(_G[name]) == "table" and hidden[_G[name]] ~= nil and N.winShown(name) then
            N.left[name] = { id = id, at = TN(function() return GetTime() end) or 0, c = why == "combat" or nil }
            any = true
        end
    end
    if any then N.leftWatch(); emitSoon() end           -- (told at once: a wait that ran out sends no document of its own)
end
-- [name] is left no longer: its alpha and its clicks back, unless a holder's (or a pre-hide's) own hide has it
function N.leftGive(name)
    N.left[name] = nil
    local f = _G[name]
    if type(f) == "table" and not N.winOwned(name) and hidden[f] ~= nil then
        local a = hidden[f]
        hidden[f] = nil                             -- (before the alpha: Map.lua's guard asks capture.isDark)
        N.hid = math.max(0, (N.hid or 1) - 1)
        pcall(function() f:SetAlpha(a) end)
        shieldClear(f)
    end
    emitSoon()
end
-- for N.unhide: [set] with the frames that stay dark now
function N.leftKeep(set)
    if not next(N.left) then return set end
    if not N.canHide() then N.left = {}; return set end        -- the proof gone: everything is seen again
    for name in pairs(N.left) do
        local f = _G[name]
        if type(f) == "table" and hidden[f] ~= nil and N.winShown(name) then set = set or {}; set[f] = true end
    end
    return set
end
function N.leftApply()
    for name in pairs(N.left) do
        local f = _G[name]
        if type(f) == "table" and hidden[f] ~= nil then shieldCover(f, "npc") end
    end
end
-- while any is left: twice a second. Ours hold (or a fight runs: nothing can be closed) = dark; nobody for N.LEFT_S = given back
function N.leftWatch()
    if N.leftOn then return end
    N.leftOn = true
    local function look()
        local t, any = TN(function() return GetTime() end) or 0, false
        for name, e in pairs(N.left) do
            if not N.winShown(name) or N.winOwned(name) then N.leftGive(name)
            elseif N.holding or G.holder or (InCombatLockdown() and not e.c) then e.at = t; any = true
            elseif t - e.at >= N.LEFT_S then N.leftLate = (N.leftLate or 0) + 1; N.leftGive(name)
            else any = true end
        end
        if any and N.leftNeed then emitSoon() end          -- (8): it waits for a cell that rests
        N.leftOn = any or nil
        if any then pcall(C_Timer.After, 0.5, look) end
    end
    pcall(C_Timer.After, 0.5, look)
end
-- a room's window, once per frame: shown = the holder's alpha 0 and its shield (a room that took before its window opened had none);
-- hidden = a left one is done with, and no shield stays over nothing
N.winHooked = {}
function N.winWatch(name)
    local f = _G[name]
    if N.winHooked[name] or type(f) ~= "table" or type(f.HookScript) ~= "function" then return end
    N.winHooked[name] = true
    pcall(function()
        f:HookScript("OnShow", function()
            N.byUs[name] = N.ownTap()
            if N.winOwned(name) then guestHide()
            -- our tap opened it, but another room has the controller by now (a late tap): dark at once, whoever holds; its room takes it, or
            -- the app closes it
            elseif N.byUs[name] and N.WIN_GUEST[name] then N.preHide(N.WIN_GUEST[name], { name }, 3, true) end
        end)
        f:HookScript("OnHide", function()
            N.byUs[name] = nil
            if N.left[name] then N.leftGive(name) else shieldClear(f) end
        end)
    end)
end
-- (10) who opened a room's window, our own tap or the game's key: noted as it shows. Asked at the take it was wrong for the rooms the app
-- brings up FOR that window (Group Finder, Social, Calendar): the app's hold tap came a moment after the player's own key
N.byUs = {}
-- (the world map is two rooms', both hold before it opens; the bags open with a vendor's window too: Bags.lua hides its own)
N.WIN_GUEST = { PlayerSpellsFrame = "spells", CharacterFrame = "character", LFGParentFrame = "groupfinder", FriendsFrame = "social",
                CommunitiesFrame = "social", SocialUIFrame = "social", CalendarFrame = "calendar" }
WC.ownTap = N.ownTap
N.ROOM_WINS = { "PlayerSpellsFrame", "CharacterFrame", "WorldMapFrame", "LFGParentFrame", "FriendsFrame", "CommunitiesFrame", "SocialUIFrame",
                "CalendarFrame", "ContainerFrameCombinedBags" }
function N.winsWatch() for _, n in ipairs(N.ROOM_WINS) do N.winWatch(n) end end
N.winsWatch()
function N.oursOpen(names)
    for _, n in ipairs(names) do
        if type(n) == "string" and N.winShown(n) then
            local by = N.byUs[n]
            if by == nil then by = N.ownTap() end           -- (its OnShow is running right now, or it is no window of the list)
            if by then return true end
        end
    end
    return false
end
-- the document's word and the cells' aim (out of a fight; in one what was aimed stays): each left window { w, g = its guest, c = its cell }
function N.leftDoc(doc)
    local l
    for name, e in pairs(N.left) do
        if N.winShown(name) then l = l or {}; l[#l + 1] = { w = name, g = e.id } end
    end
    if l then table.sort(l, function(a, b) return a.w < b.w end) end
    N.leftAim(l or {})
    if not l then return end
    doc.left = { l = l, sec = "itrain", n = N.leftLate }
    if not doc.pad then doc.pad = padNow end
end
function N.leftAim(l)
    N.leftNeed = nil
    local lock = InCombatLockdown()
    local t = TN(function() return GetTime() end) or 0
    local function set(col, cb)
        local btn = N.swCells[col]
        pcall(function() btn:SetAttribute("type", cb and "click" or nil); btn:SetAttribute("clickbutton", cb) end)
    end
    if not lock then
        for col = N.SWEEP_COL, N.SWEEP_COL + N.SWEEP_N - 1 do
            local w = N.swFor[col]
            if w and not (N.left[w] and N.winShown(w)) then N.swFor[col] = nil; N.swGone[col] = t; set(col, nil) end
        end
    end
    for _, e in ipairs(l) do
        for col, w in pairs(N.swFor) do if w == e.w then e.c = col end end
        local cb = not e.c and not lock and N.closeOf and N.closeOf(e.w) or nil
        if cb then
            for col = N.SWEEP_COL, N.SWEEP_COL + N.SWEEP_N - 1 do
                if N.swCells[col] and not N.swFor[col] and t - (N.swGone[col] or -1e9) >= N.SWEEP_QUIET then
                    N.swFor[col] = e.w; e.c = col; set(col, cb); break
                end
            end
            if not e.c then N.leftNeed = true end
        end
    end
end
-- i203 (5): may a room's cell open the game's window behind it now? And the re-arming when the answer changes: N.capCheck, and the fight's
-- two edges (N.fightNow: set in PLAYER_REGEN_DISABLED, still before the lockdown). Each room's entry writes its ONE open cell directly:
-- never a rebuild of its row there (TapPad places every secure cell anew), the edge of a fight is where a stutter shows.
-- WC.roomFree: what a room that still wants the controller runs once nobody holds it (Group Finder, Calendar asked again only at a
-- heartbeat: after a loot window the room stood without its keys and its window lit). The Spellbook, Controller and Character rooms are
-- entered again by the app ((12), RoomBack.kt)
-- (9): nor while an NPC or loot window holds: the room's take only waits then, and nothing would hide what our tap opened
WC.roomWindowOk = function()
    return N.canHide() and not N.fightNow and not N.fight and not (N.holding and not G.holder) and not InCombatLockdown()
end
WC.roomArms = type(WC.roomArms) == "table" and WC.roomArms or {}
function N.rearmRooms(edge)
    if InCombatLockdown() then return end                   -- (the fight's end runs it)
    N.okWas = WC.roomWindowOk()
    -- [edge]: a fight's start or end, an NPC window's too: no document for it (at a fight's edges the rooms send theirs by themselves; at
    -- every loot they would be three more)
    for _, fn in ipairs(WC.roomArms) do pcall(fn, edge) end
end
WC.roomFree = type(WC.roomFree) == "table" and WC.roomFree or {}
function N.freeTell()
    pcall(C_Timer.After, 0.05, function()
        if G.holder or N.holding or N.wait or N.pend or InCombatLockdown() then return end
        for _, fn in ipairs(WC.roomFree) do
            pcall(fn, N.rel)                                -- (how and by whom the controller was let go: { by, who })
            if G.holder or N.holding then return end
        end
    end)
end

-- i186 / capture v24 (the user on test 1609, 2026-12-08: "The leather working button works but it opens it on the top screen for like 3
-- seconds first"): A GAME WINDOW A ROOM IS ABOUT TO TAKE, DARK FROM ITS FIRST FRAME. A profession cast from the tap-to-cast bar, a pad
-- binding or the Spellbook opens the game's window before the app has shown the room: the room's take (spec.hide) came only after the
-- document's round trip and the room's own tap, so the window stood on the top screen for that time. capture.preHide(id, names, secs)
-- puts those windows to alpha 0 NOW (inside the opening event / the window's OnShow, before the first draw), with guestHide's gate
-- (the capture proven or trusted, never distrusted) and its shields. ALPHA ONLY: a fight allows it; nothing is shown, hidden, bound or
-- called; the controller stays where it is. It ends:
--   * the guest [id] takes (guestHide holds the same windows from then on, its release brings them back as ever);
--   * [secs] pass with no take by [id] (the app is not there to show the room): the windows come back;
--   * capture.preHide(id, nil): the room says the window closed (it comes back for the next open);
--   * the watchdog's distrust (N.unhide with the proof gone): the windows come back with everything else.
-- Every N.unhide meanwhile (another holder letting go) re-applies it in the same call, so nothing flashes between a release and the take.
N.PRE_MAX_S = 10
function N.preGate()
    return N.canHide() and not N.distrust
end
function N.preApply()
    local p = N.pre
    if not p then return end
    if not N.preGate() then N.pre = nil; N.preEnded = "proof"; return end
    for _, name in ipairs(p.names) do
        local f = _G[name]
        if type(f) == "table" then
            dim(f, true)
            if hidden[f] ~= nil then shieldCover(f, "npc") end
        end
    end
end
-- the frames a pre-hide keeps dark now (nil: none), for N.unhide
function N.preKeep()
    local p = N.pre
    if not p or not N.preGate() then return nil end
    local set = nil
    for _, name in ipairs(p.names) do
        local f = _G[name]
        if type(f) == "table" and hidden[f] ~= nil then set = set or {}; set[f] = true end
    end
    return set
end
-- the pre-hide's windows back (not the ones the holder's own spec.hide keeps dark)
function N.preRestore(names)
    local keep = {}
    if G.holder and G.spec and type(G.spec.hide) == "table" then for _, n in ipairs(G.spec.hide) do keep[n] = true end end
    for _, name in ipairs(names) do
        local f = _G[name]
        if type(f) == "table" and not keep[name] and not N.left[name] and hidden[f] ~= nil then
            local a = hidden[f]
            hidden[f] = nil
            pcall(function() f:SetAlpha(a) end)
            N.hid = math.max(0, (N.hid or 1) - 1)
            shieldClear(f)
        end
    end
end
function N.preEnd(why)
    local p = N.pre
    if not p then return end
    N.pre = nil
    N.preEnded = why
    if G.holder == p.id or (G.under and G.under.holder == p.id) then return end      -- taken: the guest's hide holds them now
    -- i203: still waiting behind a holder; (10) or opened by our own tap and never taken (its wait displaced, or too long): dark, and named
    if (p.own and why ~= "cancel") or (why == "timeout" and N.wait and N.wait.id == p.id) then N.leftAdd(p.id, { hide = p.names }) end
    N.preRestore(p.names)
end
function N.preCheck(seq)
    local p = N.pre
    if not p or p.seq ~= seq then return end
    if G.holder == p.id then N.pre = nil; N.preEnded = "taken"; return end
    local now = TN(function() return GetTime() end) or 0
    -- a take on its way (queued behind a holder, or pending a fight's ENTER) keeps it, up to N.PRE_MAX_S in all
    local coming = (N.wait and N.wait.id == p.id) or (N.pend and N.pend.id == p.id)
    if coming and now - p.at < N.PRE_MAX_S then
        pcall(C_Timer.After, 0.5, function() N.preCheck(seq) end)
        return
    end
    if now >= p.til or now - p.at >= N.PRE_MAX_S then N.preEnd("timeout"); return end
    pcall(C_Timer.After, 0.5, function() N.preCheck(seq) end)
end
-- [own] (i203 (10)): our own tap opened them, not the game's key
function N.preHide(id, names, secs, own)
    if type(id) ~= "string" or id == "" or id == "npc" then return false, "bad id" end
    if names == nil then
        if N.pre and N.pre.id == id then N.preEnd("cancel") end
        return true
    end
    if type(names) ~= "table" then return false, "bad spec" end
    local list = {}
    for _, n in ipairs(names) do if type(n) == "string" and n ~= "" then list[#list + 1] = n end end
    if not list[1] then return false, "bad spec" end
    if G.holder == id then guestHide(); return true, "held" end              -- the guest's own hide already covers it
    if not N.preGate() then return false, "proof" end
    secs = tonumber(secs) or 6
    if secs < 1 then secs = 1 elseif secs > N.PRE_MAX_S then secs = N.PRE_MAX_S end
    local now = TN(function() return GetTime() end) or 0
    if N.pre and N.pre.id == id then
        N.pre.til = math.max(N.pre.til, now + secs)       -- the same open again (TRADE_SKILL_SHOW, then the window's OnShow): one timer
        N.pre.own = N.pre.own or own == true or nil
        N.preApply()
        return true
    end
    if N.pre then N.preEnd("replaced") end
    N.preSeq = (N.preSeq or 0) + 1
    N.pre = { id = id, names = list, at = now, til = now + secs, seq = N.preSeq, own = own == true or nil }
    N.preN = (N.preN or 0) + 1
    N.preApply()
    local seq = N.preSeq
    pcall(C_Timer.After, 0.5, function() N.preCheck(seq) end)
    return true
end

local padBind               -- defined with the bindings, further down

-- CAPTURE v10: A ROOM KEEPS THE CONTROLLER THROUGH A FIGHT ON SPELLS' ROUTER (i81; SPEC_COMBAT items 4-12, the user's
-- ControllerForever pattern). MEASURED on this client: a grab frame cannot be switched in a fight (EnableGamePadButton is a
-- protected function, silently ignored: the 10:47 / 11:03 dead pad); our bindings cannot change in a fight; [combat]
-- STATE-DRIVER snippets never run here (i80, 32 fights); CLICK-WRAPPED secure snippets DO run in a fight (Spells' m21 B).
-- So in a fight the pad is Spells' router (PadMap m22: permanent overrides on A B X Y + the D-pad to secure buttons, bound
-- from each fight's start to its end) and this file only flips the router's per-button attribute "wc-mode":
--   * a room (or an NPC window) holds at PLAYER_REGEN_DISABLED (before the lockdown): our frame goes fully off, our
--     bindings go, every router button gets wc-mode "room" (+ wc-room-dest: our sink for faces and D-pad, the LEAVE button
--     for B). The room gets its presses, the game none.
--   * LEAVE (B in room mode, or the app's tap on doc.leave / doc.fightLeave = idlg col 24): WowCompanionRoomLeave's wrapped
--     snippet sets wc-mode nil on every router button through frame refs, and the same click clicks the game window's
--     close under the room (aimed before the lockdown). Its post-hook lets the holder go (lost "B", rel B). The next press
--     is the fight's.
--   * ENTER (a room's take, or an NPC window, during a fight): the take is PENDING (doc.enter = idlg col 25, n) until the
--     app's tap lands on WowCompanionRoomEnter, whose snippet sets wc-mode "room"; its post-hook makes the holder real.
--   * the fight ends with a holder: back to the frame route, the room stays (item 8).
--   * no router / no secure cells (the pad without secure rows): the old release at the fight start.
local FIGHT_KEEP = true
N.fightKeep = FIGHT_KEEP

-- v8: the window under the room and the close button the game's own B would click; nil, nil = no window open; false = one
-- is open that cannot be closed by a click of ours (no close button), or another game window is focused too
local F = {}               -- v9: the fight hold's pieces (one local: the main chunk is at its 200)
function F.shown(f) return type(f) == "table" and TB(function() return f:IsShown() end) == true end
-- capture v14 (Home, 2026-10-06: Social's B clicked nothing on the new SocialUIFrame; its macro clicks the Friends /
-- Communities close buttons): would a click on button <name> close a window that is shown now? false only when it surely
-- would not: a macro whose every /click names no button or one not visible, a click button whose target is not visible,
-- a button not visible itself. A macro with no /click (Professions' /stopcasting) and anything unreadable count as yes.
function F.closes(name, depth, hide)
    local b = type(name) == "string" and _G[name]
    if type(b) ~= "table" then return false end
    depth = depth or 0
    if depth > 3 then return true end
    local kind = TS(function() return b:GetAttribute("type") end) or TS(function() return b:GetAttribute("type1") end)
    if kind == "macro" then
        local mt = TS(function() return b:GetAttribute("macrotext") end) or TS(function() return b:GetAttribute("macrotext1") end)
        if not mt or not mt:find("/click") then return true end
        for t in mt:gmatch("/click%s+([%w_]+)") do
            if t ~= name and F.closes(t, depth + 1, hide) then return true end
        end
        return false
    end
    if kind == "click" then
        local cb = T(function() return b:GetAttribute("clickbutton") end)
        return type(cb) == "table" and F.seen(cb, hide)
    end
    return F.seen(b, hide)
end
-- capture v17 (Spells, b92: the Spellbook's B showed the window instead of closing it): the game HIDES a window's close button in
-- controller mode (PlayerSpellsFrameMixin / ProfessionsMixin :InitializeGamepad -> CloseButton:Hide()), and a click on it still
-- closes the window. So a button counts while it OR the window it sits on (its parent) is visible; unreadable counts as yes.
function F.seen(x, hide)
    if TB(function() return x:IsVisible() end) ~= false then return true end
    local p = T(function() return x:GetParent() end)
    if type(p) == "table" and TB(function() return p:IsVisible() end) == true then return true end
    -- v18 (b93 Talents, "stays open when pressing B"): the button may sit in a container the game hides too; it counts while a
    -- guest window (spec.hide) that holds it anywhere below is visible
    for _, n in ipairs(type(hide) == "table" and hide or {}) do
        local w = type(n) == "string" and _G[n]
        if type(w) == "table" and TB(function() return w:IsVisible() end) == true then
            local a = p
            for _ = 1, 8 do
                if type(a) ~= "table" then break end
                if a == w then return true end
                local up = a
                a = T(function() return up:GetParent() end)
            end
        end
    end
    return false
end
function F.target()
    local sp = G.spec or {}
    local win, btn
    -- capture v9: spec.leave (the window's own close, e.g. Professions while a craft runs: its back is /stopcasting) first
    local named = (type(sp.leave) == "string" and F.closes(sp.leave, 0, sp.hide)) and sp.leave
                  or (type(sp.backWant or sp.back) == "string" and F.closes(sp.backWant or sp.back, 0, sp.hide)) and (sp.backWant or sp.back) or nil
    if named then
        btn = _G[named]
        win = T(function() return btn:GetParent() end)
        if not F.shown(win) then win = nil end
    end
    if not btn then
        for _, name in ipairs(type(sp.hide) == "table" and sp.hide or {}) do
            local f = type(name) == "string" and _G[name]
            if F.shown(f) then
                win = f
                local cb = T(function() return f.CloseButton end)
                btn = type(cb) == "table" and cb or nil
                break
            end
        end
    end
    -- every window the game's controller manager has open must be this one (read only)
    local others = false
    pcall(function()
        local m = GamepadMode and GamepadMode.FrameControlsManager
        for _, f in ipairs(m and m.shownFrames or {}) do
            if f ~= win and F.shown(f) then others = true end
        end
    end)
    if others then return false end
    if win and not btn then return false end
    return win, btn
end
-- the secure pieces (made at load, out of combat; a client without them simply never arms)
-- one wrapped-click snippet for both buttons: every router button (frame refs "wc-r-1" .. "wc-r-<wc-rn>") gets this button's
-- "wc-set" as its wc-mode ("room" for ENTER, nothing for LEAVE)
F.FLIP = [=[
    local set = self:GetAttribute("wc-set")
    local n = self:GetAttribute("wc-rn") or 0
    for i = 1, n do
        local r = self:GetFrameRef("wc-r-" .. i)
        if r then r:SetAttribute("wc-mode", set) end
    end
]=]
-- i147 (combat_nav_design Step 5c): the game windows with a pre-aimed leave of their own (Dialogs d27's cells, in this order): the
-- capture's window kind, its frame, and the window's own close (found the closeAim way)
F.WINS = { { "loot", "LootFrame" }, { "map", "WorldMapFrame" }, { "gossip", "GossipFrame" }, { "quest", "QuestFrame" },
           { "merchant", "MerchantFrame" }, { "trainer", "ClassTrainerFrame" }, { "bank", "BankFrame" } }
function F.closeOf(fname)
    local f = _G[fname]
    if type(f) ~= "table" then return nil end
    for _, get in ipairs({ function() return f.CloseButton end, function() return f.ClosePanelButton end,
                           function() return f.BorderFrame and f.BorderFrame.CloseButton end,
                           function() return _G[fname .. "CloseButton"] end,
                           function() return fname == "CalendarFrame" and _G.CalendarCloseButton or nil end }) do
        local b = T(get)
        if type(b) == "table" and type(b.GetObjectType) == "function" then return b end
    end
end
N.closeOf = F.closeOf
-- out of combat: every per-window leave aimed at its window's close (again whenever a close button appears: load-on-demand windows)
function F.aimLeaves()
    if inCombat() or not (F.leaves and N.ra) then return end
    F.aimed = F.aimed or {}
    for i, w in ipairs(F.WINS) do
        local b, cb = F.leaves[i], F.closeOf(w[2])
        if b and type(WC.dialogs) == "table" and type(WC.dialogs.leaveCell) == "function" and F.aimed[i] ~= (cb or false) then
            local cell = WC.dialogs.leaveCell(i)
            if cell and pcall(function()
                for k, r in ipairs(N.ra.btns) do SecureHandlerSetFrameRef(b, "wc-r-" .. k, r) end
                b:SetAttribute("wc-rn", #N.ra.btns)
                b:SetAttribute("type", cb and "click" or nil)
                b:SetAttribute("clickbutton", cb)
                cell:SetAttribute("clickbutton", b)
            end) then F.aimed[i] = cb or false end
        end
    end
end
-- in a fight (read only): the per-window leave for what holds now - the pending / holding NPC window, the room's own window, or the
-- window the game shows under it (F.target) - as {row, col}; nil = the generic leave (aimed at the pull)
function F.leaveFor()
    if not (F.aimed and type(WC.dialogs) == "table" and type(WC.dialogs.leaveCell) == "function") then return nil end
    if N.fcFor and N.fcFor == (G.holder or "npc") then return nil end     -- the pull aimed the generic leave at this holder's own close
    local names = {}
    if N.holding and not G.holder then
        for _, w in ipairs(F.WINS) do if w[1] ~= "map" and isOpen(w[1]) then names[#names + 1] = w[2] end end
    elseif G.spec and type(G.spec.hide) == "table" then
        for _, n in ipairs(G.spec.hide) do names[#names + 1] = n end
    end
    for _, name in ipairs(names) do
        for i, w in ipairs(F.WINS) do
            if w[2] == name and F.aimed[i] and F.shown(_G[name]) then
                local _, row, col = WC.dialogs.leaveCell(i)
                if row then return { row = row, col = col } end
            end
        end
    end
end
-- i144 (combat_nav_design Step 2, the user 2026-11-11: "everything on the bottom screen breaks in combat"): made OUT OF COMBAT only - at
-- load, or by the first N.routerArm after a /reload inside a fight (a secure CreateFrame in the lockdown is ADDON_ACTION_BLOCKED, and the
-- fight hold then never existed for the rest of the session). The post-hooks ride the same build.
function F.make()
    if F.hold or inCombat() then return F.hold ~= nil end
    pcall(function()
        F.hold = CreateFrame("Frame", "WowCompanionFightHold", UIParent, "SecureHandlerBaseTemplate")
        F.leave = CreateFrame("Button", "WowCompanionRoomLeave", UIParent, "SecureActionButtonTemplate")
        F.leave:RegisterForClicks("AnyDown", "AnyUp")
        SecureHandlerWrapScript(F.leave, "OnClick", F.hold, F.FLIP)
        F.enter = CreateFrame("Button", "WowCompanionRoomEnter", UIParent, "SecureActionButtonTemplate")
        F.enter:RegisterForClicks("AnyDown", "AnyUp")
        F.enter:SetAttribute("wc-set", "room")
        SecureHandlerWrapScript(F.enter, "OnClick", F.hold, F.FLIP)
        -- i147 (combat_nav Step 5c): one leave per game window, the same FLIP, each aimed out of combat at its window's own close
        F.leaves = {}
        for i = 1, #F.WINS do
            local b = CreateFrame("Button", "WowCompanionRoomLeave" .. i, UIParent, "SecureActionButtonTemplate")
            b:RegisterForClicks("AnyDown", "AnyUp")
            SecureHandlerWrapScript(b, "OnClick", F.hold, F.FLIP)
            b:HookScript("OnClick", function() if N.fight then N.fightLeft() end end)
            F.leaves[i] = b
        end
    end)
    if F.leave and not F.leaveHooked then
        F.leaveHooked = true
        -- i152: an out-of-fight LEAVE the app tapped for a stuck room mode (doc.routerLeave) gets its document (the FLIP cleared it)
        pcall(function() F.leave:HookScript("OnClick", function()
            if N.fight then N.fightLeft() else N.leaveOut(); if N.lastRouterRoom then N.lastRouterRoom = false; emitSoon() end end
        end) end)
    end
    if F.enter and not F.enterHooked then
        F.enterHooked = true
        pcall(function() F.enter:HookScript("OnClick", function() N.fightEntered() end) end)
    end
    return F.hold ~= nil
end
-- the router's buttons (Spells, PadMap m22: made at login, never destroyed) and what each one delivers in room mode
F.ROUTER = { { "WowCompanionCombatFace8", "PAD1" }, { "WowCompanionFaceB", "PAD2" }, { "WowCompanionCombatFace5", "PAD3" },
             { "WowCompanionCombatFace6", "PAD4" }, { "WowCompanionFaceD1", "PADDLEFT" }, { "WowCompanionFaceD2", "PADDUP" },
             { "WowCompanionFaceD3", "PADDRIGHT" }, { "WowCompanionFaceD4", "PADDDOWN" } }
-- out of combat or before the lockdown: refs + destinations + the two cells; true = a fight hold is possible
function N.routerArm()
    if inCombat() then return N.ra ~= nil end          -- i144: never a secure write in the lockdown; what was armed stays armed
    N.ra = nil
    F.make()
    if not (F.hold and F.leave and F.enter) then return false end
    local pm = WC.padMap
    if not (type(pm) == "table" and type(pm.routerReady) == "function" and pm.routerReady()) then return false end
    local cell, row, col, ecell, erow, ecol
    if type(WC.dialogs) == "table" and type(WC.dialogs.closeCell) == "function" then cell, row, col = WC.dialogs.closeCell() end
    if type(WC.dialogs) == "table" and type(WC.dialogs.enterCell) == "function" then ecell, erow, ecol = WC.dialogs.enterCell() end
    if not (cell and ecell) then return false end
    local btns = {}
    for _, e in ipairs(F.ROUTER) do
        local b = _G[e[1]]
        if type(b) ~= "table" then return false end
        btns[#btns + 1] = b
    end
    local ok = pcall(function()
        for i, b in ipairs(btns) do
            -- i146 (combat_nav_design Step 4; the user, 2026-11-11: "If I am in combat and press B I should be able to fully navigate
            -- everything like normal"): B in room mode goes to our sink as PAD2 like every other key, so the app's own B chain decides
            -- (one step back, then Home - where its reconciler taps LEAVE); the secure escape LT + RT + B is "wc-esc" (PadMap m135)
            b:SetAttribute("wc-room-dest", "WowCompanionInteractPad")
            b:SetAttribute("wc-esc", (F.ROUTER[i][2] == "PAD2") and "WowCompanionRoomLeave" or nil)
            SecureHandlerSetFrameRef(F.leave, "wc-r-" .. i, b)
            SecureHandlerSetFrameRef(F.enter, "wc-r-" .. i, b)
        end
        F.leave:SetAttribute("wc-rn", #btns)
        F.enter:SetAttribute("wc-rn", #btns)
        cell:SetAttribute("clickbutton", F.leave)
        ecell:SetAttribute("clickbutton", F.enter)
    end)
    if not ok then return false end
    N.ra = { btns = btns, row = row, col = col, erow = erow, ecol = ecol }
    return true
end
-- out of combat / before the lockdown only: every router button to a mode ("room" or nil)
function N.routerMode(mode)
    if not N.ra or inCombat() then return end
    for _, b in ipairs(N.ra.btns) do pcall(function() b:SetAttribute("wc-mode", mode) end) end
end

-- before the lockdown: aim the leave button (and the app's fight cell at it); true = the room may keep the controller
function N.fightArm()
    N.fc = nil
    if not N.ra then return false end
    local win, btn = F.target()
    if win == false then win, btn = nil, nil end         -- several game windows: the leave closes none of them (the router wins anyway)
    pcall(function()
        F.leave:SetAttribute("type", btn and "click" or nil)
        F.leave:SetAttribute("clickbutton", btn)
    end)
    N.fc = { row = N.ra.row, col = N.ra.col }
    -- i147: who the generic leave was aimed for (its own window's close): that holder keeps it; anyone else gets its window's own leave
    N.fcFor = btn and (G.holder or "npc") or nil
    return true
end

-- the leave button was clicked in a fight: its snippet already cleared the bindings; the room is let go
function N.fightLeft()
    if not N.fight or not N.holding then return end
    local id, spec = G.holder, G.spec
    if not id then N.npcLeft = true end
    N.fight = nil
    if N.lend == id then N.lend = nil end
    G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
    -- i147 (combat_nav Step 5a): a window this leave could not close stays hidden by alpha (the shields over it) until the fight's end -
    -- never back on the top screen mid-fight; the closed ones get their alpha back at once
    -- i148 (review): only the held window's OWN frames count (never the tooltip, the input legend or the cursor's pieces, which every
    -- hide dims too), a loot window fading out (isOpen false) is closed, and the look is taken again until the close has landed
    local names = {}
    if id and spec and type(spec.hide) == "table" then
        for _, n in ipairs(spec.hide) do names[#names + 1] = n end
    elseif not id then
        for _, list in pairs(HIDE) do
            for _, n in ipairs(list) do
                if n ~= "ContainerFrameCombinedBags" and n ~= "GamepadBagBar" then names[#names + 1] = n end
            end
        end
    end
    -- i203 (11): the room suspended under the pause wheel (the wheel held, a pick went Home) is left with it: G.under kept it, its window lit
    -- up and stayed, and the room believed it still held
    local u, list = G.under, { { id = id, hide = id and names or {} } }
    if u then
        G.under = nil
        local un = {}
        for _, sp in ipairs({ u.spec, u.retake }) do
            for _, n in ipairs(type(sp.hide) == "table" and sp.hide or {}) do un[#un + 1] = n end
        end
        list[#list + 1] = { id = u.holder, hide = un }
        local all = {}
        for _, n in ipairs(names) do all[#all + 1] = n end
        for _, n in ipairs(un) do all[#all + 1] = n end
        names = all
        if u.spec and type(u.spec.lost) == "function" then pcall(u.spec.lost, "B") end       -- as the holder's: gone Home, never taken again by itself
    end
    N.fightBehind = { names = names, id = id, list = list }
    N.behindCheck()
    N.holding = false
    N.npcExtra = {}
    N.backAt = nil
    N.relN = N.relN + 1
    N.rel = { n = N.relN, by = "B", who = id or "npc" }
    if spec and type(spec.lost) == "function" then pcall(spec.lost, "B") end
    emitSoon()
end
-- i148 (combat_nav Step 5a, review; the user 2026-11-11: "If I am looting ... my dpad should not stop working"): is a window the fight's
-- leave let go of still up? A frame of its own still visible, hidden by us, and not a loot window fading out = left behind: its shields
-- and alpha stay (looked at again every half second of the fight, so a close that lands a frame later still gives everything back);
-- none = everything back now (N.unhide keeps a fading loot window dark until its OnHide). The shields of what did close go at once.
function N.behindCheck()
    local fb = N.fightBehind
    if type(fb) ~= "table" then return end
    local lf = _G.LootFrame
    local function up(f)
        if type(f) ~= "table" or hidden[f] == nil then return false end
        if f == lf and T(function() return lf.isOpen end) == false then return false end
        return TB(function() return f:IsVisible() end) == true
    end
    local behind = false
    for _, n in ipairs(fb.names) do if up(_G[n]) then behind = true; break end end
    if not behind then
        N.fightBehind = nil
        N.unhide()
        return
    end
    local gone = {}
    for target, e in pairs(shieldOf) do if e.owner == "npc" and not up(target) then gone[#gone + 1] = target end end
    for _, target in ipairs(gone) do shieldClear(target) end
    if inCombat() and not fb.timer then
        fb.timer = true
        pcall(C_Timer.After, 0.5, function()
            if N.fightBehind ~= fb then return end
            fb.timer = nil
            N.behindCheck()
        end)
    end
end
-- THE GENERIC LEAVE (Home, 2026-10-01; the user: rooms "should act the EXACT same for all rooms"): the SAME secure button out
-- of a fight. One click on the idlg cell (doc.leave) clicks the holder's own back / close (aimed out of combat, the button
-- the game's own B would click) and lets the holder go as "left" (lost("left")); a holder with no game window is only let go.
-- REFUSED for LEAVE_YOUNG seconds after a take: the close is not aimed yet, and the release checks the age, so a tap that
-- lands after a NEW room took can never close the new room.
local LEAVE_YOUNG = 2
function N.leaveOut()
    if N.fight or not G.holder or inCombat() then return end
    local t = TN(function() return GetTime() end) or 0
    if t - (N.takeAt or 0) < LEAVE_YOUNG then return end
    local id, spec = G.holder, G.spec
    if N.lend == id then N.lend = nil end
    G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
    N.release("left", id)
    if spec and type(spec.lost) == "function" then pcall(spec.lost, "left") end
    emitSoon()
end
-- out of combat, at every document: aim the leave button at the holder's close (or at nothing while the take is young)
function N.leaveAim()
    N.lc = nil
    if inCombat() or not F.leave or not G.holder then return end
    local cell, row, col
    if type(WC.dialogs) == "table" and type(WC.dialogs.closeCell) == "function" then cell, row, col = WC.dialogs.closeCell() end
    if not cell then return end
    local t = TN(function() return GetTime() end) or 0
    local young = t - (N.takeAt or 0) < LEAVE_YOUNG
    local win, btn = F.target()
    local aim = (not young and win and btn) or nil
    pcall(function()
        F.leave:SetAttribute("type", aim and "click" or nil)
        F.leave:SetAttribute("clickbutton", aim)
        cell:SetAttribute("clickbutton", F.leave)
    end)
    N.lc = { row = row, col = col }
    if young and not F.aging then
        F.aging = true
        pcall(C_Timer.After, LEAVE_YOUNG + 0.1, function() F.aging = nil; emitSoon() end)
    end
end
-- THE ENTER landed (its snippet set the router to room): the pending holder becomes real
N.enterN = 0
function N.fightEntered()
    local pe = N.pend
    -- i152 (router-heal; the user, 2026-11-12: "I died and then my jump input just stopped working"): an ENTER that lands OUT of a fight
    -- (the app's tap for the DEATH pop-up arrived after dying ended the fight: PLAYER_REGEN_ENABLED had already run) set every router
    -- button to room mode with nobody to hold or clear it - undone at once. Not in the pull's pre-lockdown window (N.fight set: room
    -- mode is the fight's own there)
    if not inCombat() then
        if not N.fight then N.modeHeal("enter") end
        return
    end
    if not N.ra or N.holding then return end      -- repeats of one tap: nothing
    -- i148 (review; the user's decision 1, 2026-11-11: the game menu "should be locked until the game menu closes"): the game menu was
    -- open at the pull, so PadMap stepped aside and nothing of ours is bound for this fight - an ENTER would only make each press act in
    -- the room AND in the game: refused for the whole fight (doc.gmFight tells the app not to try)
    if N.fightMenu then N.pend = nil; return end
    if not pe then
        -- a stray ENTER (nothing pending: the app's reconciler took the pad for something of its own - the bar, a radial, a room whose
        -- take is still on its way): its snippet already set the router to room. i145 (combat_nav Step 3): held by the guest "app",
        -- which swallows the keys (the app reads its own controller); a room's take then swaps in place; never the orphan-NPC leave
        N.fight, N.holding, N.npcExtra = "router", true, {}
        G.holder, G.spec, G.chord, G.eat, G.bnext = "app", { press = function() end }, nil, nil, "home"
        N.takeAt = TN(function() return GetTime() end) or 0
        N.fc = { row = N.ra.row, col = N.ra.col }
        emitSoon()
        return
    end
    N.pend = nil
    N.fight = "router"
    N.holding = true
    N.npcExtra = {}
    N.fc = { row = N.ra.row, col = N.ra.col }
    if pe.id ~= "npc" then
        G.holder, G.spec, G.chord, G.eat = pe.id, pe.spec, nil, nil
        G.bnext = "home"
        N.takeAt = TN(function() return GetTime() end) or 0
        guestHide()
    end
    emitSoon()
end
-- i144: the fight hold built (out of combat) and armed whenever it is not (Step 2: "arming happens out of combat"): at every document, so
-- a room or a loot window opened mid-fight finds the ENTER ready whatever the Hub's NPC-windows bit, and a /reload in a fight arms at its end
F.make()
N.leaveFor = function() return F.leaveFor() end
function N.armIdle()
    if inCombat() then return end
    if not N.ra then pcall(N.routerArm) end
    pcall(F.aimLeaves)                      -- i147: the per-window leaves follow the close buttons the game has made
    pcall(N.modeHeal, "doc")                -- i152: never room mode out of a fight
end
-- i152 (router-heal; the user, 2026-11-12: "its not just a, inputs work like I can see the button pushing but its not actually doing
-- anything in game"): room mode on the router OUT of a fight (no lockdown, no fight hold: the pull's pre-lockdown window has N.fight)
-- sends every routed press (A / X / Y / B / D-pad / Start: PadMap's PRE snippet) to our sink with nobody holding - nothing reaches the
-- game. Interact owns wc-mode: cleared here, out of combat only (our own attributes on the router buttons), counted in doc.modeFix
N.modeFixN = 0
function N.modeHeal(why)
    if inCombat() or N.fight or not (N.ra and N.ra.btns) then return false end
    local room = false
    for _, b in ipairs(N.ra.btns) do
        if TS(function() return b:GetAttribute("wc-mode") end) == "room" then room = true; break end
    end
    if not room then return false end
    N.routerMode(nil)
    N.modeFixN = N.modeFixN + 1
    N.modeFixWhy = why
    emitSoon()
    return true
end
-- i152: the router's mode for the document (buildDoc above; F and G are known here): "room" or nil, and out of a fight with nobody holding
-- the generic leave's cell (aimed at nothing first: out of combat that tap only flips the mode back)
function N.routerDoc(doc)
    if not (N.ra and N.ra.btns) then N.lastRouterRoom = false; return end
    local b1 = N.ra.btns[1]
    doc.routerMode = (b1 and TS(function() return b1:GetAttribute("wc-mode") end) == "room") and "room" or nil
    -- (review: never while anything holds or waits to hold - an "npc" hold out of combat has no G.holder; a stale LEAVE crossing into
    -- the next pull would drop that fight's hold)
    if doc.routerMode and not doc.combat and not inCombat() and not N.fight and not G.holder and not N.holding and not N.pend and F.leave then
        pcall(function() F.leave:SetAttribute("type", nil) end)
        doc.routerLeave = { row = N.ra.row, col = N.ra.col }
    end
    N.lastRouterRoom = doc.routerMode == "room"
end
WC.interactModeHeal = function(why) return N.modeHeal(why or "ext") end
-- the moments a death / a load can leave it behind, and a 1 s watchdog out of combat
do
    local hf = CreateFrame("Frame")
    hf:SetScript("OnEvent", function(_, event)
        pcall(C_Timer.After, 0.2, function() pcall(N.modeHeal, event) end)
    end)
    for _, e in ipairs({ "PLAYER_DEAD", "PLAYER_ALIVE", "PLAYER_UNGHOST", "PLAYER_ENTERING_WORLD" }) do
        pcall(function() hf:RegisterEvent(e) end)
    end
    pcall(C_Timer.NewTicker, 1, function() if not inCombat() then pcall(N.modeHeal, "tick") end end)
end
-- v11: the queue (one place: the latest requester)
function N.queue(id, spec)
    local old = N.wait
    -- v25 (i197): a YIELDING take (the dialogs' rolls hold) never displaces another waiter: it asks again at its next document
    if old and old.id ~= id and type(spec) == "table" and spec.yield == true then return false, "busy" end
    if old and old.id ~= id and type(old.spec.lost) == "function" then pcall(old.spec.lost, "taken") end
    N.wait = { id = id, spec = spec }
    -- i203 (10): its window may be open already. By our own tap (in the very moment an NPC window came): dark while it waits. By the game's
    -- own key: seen, as ever - the bottom screen shows the NPC window, so the player would see it nowhere
    if type(spec) == "table" and type(spec.hide) == "table" and N.oursOpen(spec.hide) then N.preHide(id, spec.hide, N.PRE_MAX_S, true) end
    emitSoon()
    return true, "queued"           -- v11: ok, but NOT held yet (Professions: no game window opened before the grant)
end
-- at every document: nobody holds any more -> the waiter takes (out of a fight at once; in a fight it becomes a pending ENTER)
function N.grantWait()
    N.relDone("wait")           -- i202
    local w = N.wait
    if not w or G.holder or N.holding or N.pend then return end
    N.wait = nil
    local ok, got, why = pcall(WC.capture.take, w.id, w.spec)
    if not (ok and got) and type(w.spec.lost) == "function" then pcall(w.spec.lost, tostring(why or "refused")) end
end
-- a take (or an NPC window) wants the controller during a fight: pending until the app's tap lands on the ENTER cell
function N.wantEnter(id, spec)
    if not N.ra then return false end
    if N.fightMenu then return false end        -- i148: a fight that began in the game menu is the game's to its end (no ENTER can work)
    if N.pend and N.pend.id == id then return true end
    N.enterN = N.enterN + 1
    N.pend = { id = id, spec = spec, n = N.enterN }
    emitSoon()
    return true
end

-- the capture lets go of the guest by itself: "combat", "npc"
local function guestLost(why)
    if not G.holder then return end
    local spec = G.spec
    if N.lend == G.holder then N.lend = nil end
    N.leftAdd(G.holder, spec, why)              -- i203 (6)
    if G.under then N.leftAdd(G.under.holder, G.under.spec, why); N.leftAdd(G.under.holder, G.under.retake, why) end
    G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
    N.unhide()
    -- what the guest had left to the game is ours again, for whoever holds next; its extra keys
    -- go back to the game
    if N.holding and not inCombat() then
        for _, k in ipairs(PAD_KEYS) do padBind(k) end
        if spec and spec.extra then
            for k in pairs(spec.extra) do pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
        end
    end
    if type(spec.lost) == "function" then pcall(spec.lost, why) end
    -- v20: the room suspended under an overlay is lost the same way (an NPC window, a fight without the router, a pre-emption)
    local u = G.under
    if u then
        G.under = nil
        if N.holding and not inCombat() and u.spec and u.spec.extra then
            for k in pairs(u.spec.extra) do pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
        end
        if u.spec and type(u.spec.lost) == "function" then pcall(u.spec.lost, why) end
    end
end

-- i161 CAPTURE v21: A LOOT WINDOW OVER ITS OWN ROOM (the user, 2026-11-16: "it should just open the loot menu inside of the bags and
-- then keep the player inside of the bag room"). From N.early("loot"), while a room holds: when the room says the loot is its own
-- (spec.lootUnder() true: Bags opened one of its bag items a moment ago) the room is SUSPENDED, not lost - the same G.under as v20's
-- overlay, marked loot: nothing of the room's is called, its hidden windows stay hidden (no N.unhide), the eight go to our sink for the
-- loot window (the room's pass / back / a gone), the room's extra keys go back to the game. Out of a fight only, with the companion in
-- charge of the loot window (the NPC-windows bit, the proof), one level (never under an overlay or another suspension). True = done.
function N.lootUnder()
    if not (G.holder and G.spec and type(G.spec.lootUnder) == "function") then return false end
    if G.under or G.spec.overlay or N.fight or inCombat() or not N.holding then return false end
    if not (N.mode and (N.frameSeen or N.trusted)) then return false end
    local ok, mine = pcall(G.spec.lootUnder)
    if not (ok and mine == true) then return false end
    local spec = G.spec
    G.under = { holder = G.holder, spec = spec, bnext = G.bnext, takeAt = N.takeAt, loot = true }
    G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
    if N.lend == G.under.holder then N.lend = nil end
    for _, k in ipairs(PAD_KEYS) do padBind(k) end
    if spec.extra then
        for k in pairs(spec.extra) do pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
    end
    N.selSync()
    N.lootUnderN = (N.lootUnderN or 0) + 1
    emitSoon()
    return true
end
-- the loot window over a suspended room closed (N.release, out of a fight): the room RESUMES as it was. The loot window's alpha comes
-- back (N.unhide) and the room's windows are dimmed again in the same call (nothing is drawn between), its keys and extra keys bound
-- again; rel by "resume" (never "B": the app stays in the room). A take waiting meanwhile goes on waiting BEHIND the resumed room, as
-- v20's resume leaves it (granted when the room lets go), except an overlay (v20: it goes over the resumed room). True = resumed.
-- Review of i161: a waiting take used to WIN here (the room told lost("taken"), the app sent Home) - but N.wait does not say when it
-- queued, so a pop-up already waiting behind Bags BEFORE the box was opened (Dialogs' take queues behind any room) sent the player Home
-- at the end of every loot, which is what the user asked to stop ("keep the player inside of the bag room").
function N.lootResume()
    local u = G.under
    if not (u and u.loot) or N.fight then return false end
    if inCombat() or not N.holding then N.lootUnderDrop("npc"); return false end      -- (never left suspended with nothing to resume)
    G.under = nil
    -- a take that waited meanwhile: an overlay (the pause wheel) goes over the resumed room as v20 has it; anything else waits on
    local w = N.wait
    local over = w and w.id ~= u.holder and type(w.spec) == "table" and w.spec.overlay == true
    N.unhide()
    for k in pairs(N.npcExtra) do pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
    N.npcExtra = {}
    G.holder, G.spec, G.chord, G.eat, G.bnext = u.holder, u.spec, nil, nil, u.bnext
    if N.wait and N.wait.id == u.holder then N.wait = nil end
    for _, k in ipairs(PAD_KEYS) do padBind(k) end
    for _, k in ipairs(extraKeys()) do padBind(k) end
    N.stickSync(false)
    N.selSync()
    N.stale = false
    guestHide()
    N.backAt = nil
    N.relN = N.relN + 1
    N.rel = { n = N.relN, by = "resume", who = "npc", to = u.holder }
    if type(u.spec.resumed) == "function" then
        if u.space then pcall(u.spec.resumed, "craft", LOOT.CS.res) else pcall(u.spec.resumed, "loot") end     -- i182
    end
    emitSoon()
    if u.retake then pcall(WC.capture.take, u.holder, u.retake) end      -- a take again while suspended (v20's rule)
    if over then N.wait = nil; pcall(WC.capture.take, w.id, w.spec) end   -- the waiting overlay over the room, at once
    return true
end
-- a fight starts with a room suspended under its loot window: the room goes as before i161 (lost "npc"), the loot window holds on
-- under the fight's own rules
function N.lootUnderDrop(why)
    local u = G.under
    if not (u and u.loot) then return false end
    G.under = nil
    if u.spec and type(u.spec.lost) == "function" then pcall(u.spec.lost, why or "npc") end
    emitSoon()
    return true
end
-- i182 CAPTURE v23: MAKE SPACE FOR A CRAFT (the user, 2026-12-07: "if I go to craft and there isnt enough space ton then prompt the make
-- inventory space screen and then go on to craft after the space it made"). The room that holds ([id], Professions) asks BEFORE its craft
-- (the game would only say "Inventory is full."): the room is SUSPENDED under Make Space as under its own loot window (v21: nothing of the
-- room's is called, its hidden window stays hidden), and Make Space holds the pad with no game window. It ends with LOOT.craftEnd(res);
-- the doc without it lets the pad go (N.sync -> N.release) and the room RESUMES, told spec.resumed("craft", res). Out of a fight only,
-- with the companion in charge of the game's windows (the proof), one level, nothing else on Make Space. True = Make Space is up.
LOOT.CS = { on = false, n = 0, res = nil }
function LOOT.deKnown() return type(WC.bagsDeKnown) == "function" and WC.bagsDeKnown() == true end
function N.spaceUnder(id)
    if not (id and G.holder == id and G.spec) then return false, "not the holder" end
    if G.under or G.spec.overlay or N.fight or inCombat() or not N.holding then return false, "busy" end
    if not (N.mode and (N.frameSeen or N.trusted)) then return false, "the companion does not show the game's windows" end
    if LOOT.full or LOOT.QF.on then return false, "busy" end
    for slot in pairs(FRAME) do if isOpen(slot) then return false, "a window is open" end end
    local spec = G.spec
    G.under = { holder = G.holder, spec = spec, bnext = G.bnext, takeAt = N.takeAt, loot = true, space = true }
    G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
    if N.lend == G.under.holder then N.lend = nil end
    for _, k in ipairs(PAD_KEYS) do padBind(k) end
    if spec.extra then
        for k in pairs(spec.extra) do pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
    end
    N.selSync()
    return true
end
-- req: { name, icon, q, count (the recipe's yield), need (slots), title (the recipe), prof (the profession) }
function LOOT.craftFirst(id, req)
    if type(req) ~= "table" then return false, "bad spec" end
    local ok, why = N.spaceUnder(id)
    if not ok then return false, why end
    LOOT.CS.n = LOOT.CS.n + 1
    LOOT.CS.on, LOOT.CS.res, LOOT.CS.prof = true, nil, type(req.prof) == "string" and req.prof or nil
    LOOT.full, LOOT.ms, LOOT.hold, LOOT.rare = true, "craft", nil, nil
    LOOT.retry = { cmd = "craft", name = type(req.name) == "string" and req.name or nil, icon = tonumber(req.icon), q = tonumber(req.q),
                   count = tonumber(req.count), title = type(req.title) == "string" and req.title or nil,
                   need = math.max(1, math.min(tonumber(req.need) or 1, 8)) }
    N.cur = nil
    LOOT.poke()
    return true
end
-- Make Space for the craft ends: [res] for the resumed room; the next document has no craft (the pad goes back to the room)
function LOOT.craftEnd(res)
    if LOOT.ms ~= "craft" then return false, "no make-space screen" end
    LOOT.CS.on, LOOT.CS.res = false, res
    LOOT.full, LOOT.hold, LOOT.rare, LOOT.ms, LOOT.retry = false, nil, nil, nil, nil
    N.cur = nil
    emitSoon()
    return true
end
function LOOT.craftDoc()
    local sp = LOOT.buildSpace()
    local rt = LOOT.retry or {}
    return { space = sp, name = rt.name, icon = rt.icon, q = rt.q, count = rt.count, title = rt.title, prof = LOOT.CS.prof,
             de = LOOT.deKnown() or nil, k = LOOT.CS.n }
end
-- Review of i161 (THE DOUBLE B): the loot window's B is a binding click of our secure close (N.closeAim), and a secure button acts on the
-- PRESS (SecureActionButton_OnClick with the game's ActionButtonUseKeyDown, its default). When LOOT_CLOSED and the resume come before
-- that B's RELEASE, the release reached the resumed room as ITS B (a room's face buttons act on the release): Bags left too, and the app
-- went Home - one B two steps, never loot -> Bags -> Home. N.release marks that release (resumeEat) when the loot window closed by B;
-- N.resumeEaten(key, down) is asked by the frame (direct) and the binding route (padPress): a down of that key clears the mark (a new press
-- is the room's as ever), its up within RESUME_EAT_S is handed on the way its press went (to the game), never to the room.
N.RESUME_EAT_S = 3
function N.resumeEaten(key, down)
    local re = N.resumeEat
    if not (re and re.k == key) then return false end
    N.resumeEat = nil
    if down then return false end
    return (TN(function() return GetTime() end) or 0) - re.at <= N.RESUME_EAT_S
end

-- WHY the controller goes back, for the app (user, 2026-09-28: "Pressing b to leave the cursor
-- should take me back to the home by default for everything"): "B" = the player left with B;
-- "closed" = the window went by itself or by an answer; "combat"; "mode" = the companion is no
-- longer in charge; "npc" = an NPC window took it from a guest; or a guest's own word.
local B_WINDOW = 3          -- seconds in which a window that closes counts as closed by that B
function N.release(why, who)
    -- v9: a room holding through a fight is let go ONLY by the secure leave button (N.fightLeft)
    if N.fight then return end
    -- i147 (Step 5a): a window the fight's leave left behind stays hidden until PLAYER_REGEN_ENABLED
    if N.fightBehind and inCombat() then return end
    -- i161 (capture v21): the loot window over a suspended room closed: the room holds again, as it was
    if G.under and G.under.loot then
        -- review of i161: closed by B (its secure close ran on the press): that B's release is not the resumed room's (N.resumeEaten)
        local t = TN(function() return GetTime() end) or 0
        local byB = N.backAt ~= nil and t - N.backAt <= B_WINDOW
        if N.lootResume() then
            N.resumeEat = byB and { k = "PAD2", at = t } or nil
            return
        end
    end
    -- the game's window comes back first: it must never stay invisible with nobody driving it
    N.unhide()
    pcall(function() padGrab:EnableGamePadButton(false) end)
    pcall(function() padGrab:EnableGamePadStick(false) end)
    N.stickOn = false
    pcall(function() padGrab:Hide() end)
    if not N.holding then return end
    -- Not in combat: bindings cannot be changed there. Outside v8, combat USUALLY never finds us holding, because
    -- PLAYER_REGEN_DISABLED lets go first.
    -- i202 (issue 734, the owner's pick 12-20 "Add it to 1688 (Recommended)": "wait until combat ends, the way other paths already
    -- do"): but a hold can still be let go INSIDE the lockdown - 734's battleground: the game's own pop-up held by Dialogs (d33) closed
    -- mid-fight, and this ClearOverrideBindings(padOwner) was refused by the game (ADDON_ACTION_BLOCKED, the report's one "blocked"
    -- line). Harmless, but it showed as a blocked action, and the old code then counted the controller as let go while our keys were
    -- in fact still bound (dead A / B after the fight until the next hold). Now the release is PENDING, as N.selSync and the fight's
    -- leave (N.fightBehind) already wait: the frame route is off already (above), the controller counts as nobody's (the capture's
    -- state, B's word), a press on our still-bound keys does nothing (padPress), and N.relDone clears the bindings at
    -- PLAYER_REGEN_ENABLED - or at the first thing that runs out of the lockdown before it (a take, a hold, a document, a re-bind
    -- check), so a new holder's keys are bound AFTER the clear and never wiped by it. The app learns the release now (N.rel), as before.
    -- Review of i202: N.holding goes false NOW, as the old code's blocked clear left it - only N.relPend remembers that the keys are
    -- still bound. Kept true, every fight gate that asks "not N.holding" (a take's or an NPC window's pending ENTER, N.fightEntered,
    -- the dimmed window) refused for the REST of the fight: a battleground's next pop-up, loot window or room could not be entered
    -- until its end. Now the next ENTER works as before; its hold is the fight's (v9), and N.relDone binds its keys again after the
    -- clear. A second release meanwhile finds nothing held (above) and is not deferred twice.
    if inCombat() then
        local t = TN(function() return GetTime() end) or 0
        if not why then why = (N.backAt and t - N.backAt <= B_WINDOW) and "B" or "closed" end
        N.backAt = nil
        N.relN = N.relN + 1
        N.rel = { n = N.relN, by = why, who = who or "npc" }
        N.relPendN = (N.relPendN or 0) + 1
        N.relPend = { n = N.relPendN, at = t, by = why, who = who or "npc" }
        N.relLog("defer", N.relPend)
        N.holding = false
        return
    end
    N.npcExtra = {}
    if pcall(function() ClearOverrideBindings(padOwner) end) then
        N.holding = false
        local t = TN(function() return GetTime() end) or 0
        if not why then why = (N.backAt and t - N.backAt <= B_WINDOW) and "B" or "closed" end
        N.backAt = nil
        N.relN = N.relN + 1
        N.rel = { n = N.relN, by = why, who = who or "npc" }
    end
end
-- i202: the release N.release left PENDING in a fight, finished out of the lockdown: the bindings cleared once, the controller let go.
-- [src] = what ran it ("regen", "take", "hold", "sync", "check", "wait"). Nothing pending, or still in the lockdown: nothing (false).
-- A holder that took meanwhile (review of i202: a fight's ENTER - a pop-up, a loot window or a room entered in the same fight - holds
-- with our old keys still bound) gets its keys bound again right after the clear - the new take wins, the old release never wipes it.
N.FIGHT_START_S = 1        -- i202: PLAYER_REGEN_DISABLED comes in the same frame as the lockdown: a second is plenty
function N.relDone(src)
    local p = N.relPend
    if not p or inCombat() then return false end
    N.relPend = nil
    N.npcExtra = {}            -- (an NPC window held now asks its extra keys again at its next document: N.sync binds what it lacks)
    local cleared = pcall(function() ClearOverrideBindings(padOwner) end)
    N.relDoneN = (N.relDoneN or 0) + 1
    N.relLog("done", p, src, cleared)
    if N.holding then
        for _, k in ipairs(PAD_KEYS) do padBind(k) end
        for _, k in ipairs(extraKeys()) do padBind(k) end
    elseif G.holder then
        N.hold()
        for _, k in ipairs(extraKeys()) do padBind(k) end
        guestHide()
    end
    emitSoon()
    return true
end
-- i202: one line for the log when a release is deferred and when it is finished (a "cap" probe like npchide / trade: numbers and
-- our own words only - the why and the holder's capture id, never a name); ms = how long the keys stayed bound
function N.relLog(ev, p, src, cleared)
    local t = TN(function() return GetTime() end) or 0
    local ms = (ev == "done" and p and p.at) and math.floor((t - p.at) * 1000 + 0.5) or nil
    pcall(function() WC.send(WC.encode({ type = "cap", probe = "relpend", v = IV, ev = ev, n = p and p.n or nil, by = p and p.by or nil,
                                         who = p and p.who or nil, src = src, cleared = cleared, ms = ms })) end)
end

-- CONTRACT VERSION 2: what a guest may leave to the GAME. Lesson of 2026-09-28 22:57: a guest that
-- closed the game's window by calling the game's own Lua function from a press poisoned the game's
-- controller code (2,050 refused calls). So the close is the game's to do, in the game's own code:
--   spec.back = "<global button>"   B is a CLICK on that button, through a binding
--   spec.pass = { "PAD2", ... }     these keys go to the game untouched
-- wantOf(k): what key k is bound to while we hold: our sink, the guest's button, or nil = not ours.
-- v26 (i198, review of Dialogs d41; the user's pick "Keep A/B/X while rolls wait"): WHILE A LOOT ROLL IS OPEN OUT OF A FIGHT (Dialogs d42
-- says so: capture.rolls(true)) no holder's pass leaves A / B / X to the game, whose roll frame (hidden or not) would Need / Pass / Greed
-- with them: a passed B is a click on the holder's own `leave` (its window's close, when that click closes a shown window and A is not
-- passed with it: Character's B still closes Character, in the game's own code), else the sink (the holder's press, as if not passed);
-- a passed A / X the sink. Out of a fight only (nothing is bound in one); the rolls gone, the pass is what the holder asked for.
N.ROLL_KEYS = { PAD1 = true, PAD2 = true, PAD3 = true }
function N.rollKept(k)
    return N.rollsOpen == true and N.ROLL_KEYS[k] == true and not inCombat()
end
function N.rollLeave(sp)
    if not (sp and type(sp.leave) == "string" and not (sp.pass and sp.pass.PAD1)) then return nil end
    return F.closes(sp.leave, 0, sp.hide) and sp.leave or nil
end
local function wantOf(k)
    local sp = G.holder and G.spec
    if sp then
        if sp.pass and sp.pass[k] then
            if not N.rollKept(k) then return nil end
            local lv = k == "PAD2" and N.rollLeave(sp) or nil
            if lv then return lv, "LeftButton" end
            return "WowCompanionInteractPad", k
        end
        if k == "PAD2" and sp.back then return sp.back, "LeftButton" end
        if k == "PAD1" and sp.a then return sp.a, "LeftButton" end
    end
    -- the charter (i108): A on one of its buttons is a binding click of the secure button that presses the game's own
    if k == "PAD1" and not G.holder and N.petA then return N.petA, "LeftButton" end
    -- i137 / i138: B in a trade = a click of the secure Cancel, X = of the secure Trade (the game's code answers)
    if k == "PAD2" and not G.holder and N.petB then return N.petB, "LeftButton" end
    if k == "PAD3" and not G.holder and N.petX then return N.petX, "LeftButton" end
    -- the key's own name rides along as the "mouse button", so one sink serves all eight
    return "WowCompanionInteractPad", k
end

function padBind(k)
    local button, mouse = wantOf(k)
    if not button then
        return pcall(function() SetOverrideBinding(padOwner, true, k, nil) end)
    end
    return pcall(function() SetOverrideBindingClick(padOwner, true, k, button, mouse) end)
end
N.padBind = function(k) return padBind(k) end      -- for N.build (declared above this)

-- does the frame keep this key of the eight for us right now?
local function keeps(k)
    local sp = G.holder and G.spec
    -- i138: in a trade, X and B go on to their bindings (the secure Trade / Cancel); the frame keeps the rest
    if not sp and ((k == "PAD3" and N.petX) or (k == "PAD2" and N.petB)) then return false end
    -- i199 (issue 713): A on the partner's seventh slot while a spell waits goes on to its binding (the secure WowCompanionTradeEnchant)
    if not sp and k == "PAD1" and N.petA == "WowCompanionTradeEnchant" then return false end
    if not sp then return true end
    if sp.pass and sp.pass[k] then
        -- v26: kept from the game while a roll is open (the leave's click goes through its binding)
        if not N.rollKept(k) then return false end
        return not (k == "PAD2" and N.rollLeave(sp))
    end
    -- an armed chord comes before `back`: B is its cancel
    if k == "PAD2" and sp.back and not G.chord then return false end
    if k == "PAD1" and sp.a then return false end
    return true
end

function N.hold()
    N.relDone("hold")           -- i202: a release left pending in the fight is finished before anything is bound again
    if N.holding or inCombat() then return end
    local any = false
    for _, k in ipairs(PAD_KEYS) do
        if padBind(k) then any = true end
    end
    -- the direct way in; a build without it still has the bindings
    local direct = pcall(function()
        padGrab:Show()
        padGrab:EnableGamePadButton(true)
    end)
    N.holding = any or direct
    N.reasserts = 0
    N.selSync()                 -- v5: the bar's Select listener stands aside while an NPC window holds
end

-- THE STICKS are the game's (user bug 2026-09-30: "My control stick is not working inside of rooms ... the control
-- stick should move my charactor"). A frame with stick input on takes BOTH sticks, so the grab turns it on only
-- while an NPC WINDOW holds (the right stick scrolls its tooltips; see onStick), never while a room holds as guest.
N.stickOn = false
function N.stickSync(npcOpen)
    local want = (N.holding and not G.holder and npcOpen) and true or false
    if want == N.stickOn then return end
    N.stickOn = want
    pcall(function() padGrab:EnableGamePadStick(want) end)
end

-- The game's controller UI sets its own bindings again when its window changes (a tab, a page, a
-- new list), and the later binding wins. Take back what it took. Bounded per window, so that two
-- pieces of code can never pass a key back and forth without end.
local REASSERT_MAX = 40
function N.check()
    if N.relDone("check") then return end      -- i202: nothing of a pending release is bound again: it is cleared
    if not N.holding or inCombat() then return end
    local keys = {}
    for _, k in ipairs(PAD_KEYS) do keys[#keys + 1] = k end
    for _, k in ipairs(extraKeys()) do keys[#keys + 1] = k end
    if not G.holder then for k in pairs(N.npcExtra) do keys[#keys + 1] = k end end
    for _, k in ipairs(keys) do
        local now = TS(function() return GetBindingAction(k, true) end)
        local button, mouse = wantOf(k)
        if button and now ~= ("CLICK " .. button .. ":" .. mouse) then
            if (N.reasserts or 0) >= REASSERT_MAX then return end
            N.reasserts = (N.reasserts or 0) + 1
            N.lost = N.lost + 1
            -- WHICH key, and WHAT held it: the recording must name the key the game keeps taking
            N.lostKey, N.lostTo = k, now
            N.lostBy[k] = (N.lostBy[k] or 0) + 1
            padBind(k)
        end
    end
end

-- No flash (user, 2026-09-28): the game shows its window inside the opening event and the document
-- is built a frame later, so the window was drawn once before it was dimmed. With the direct way
-- in PROVEN in this session, the keys are taken and the window dimmed inside the event. Until the
-- document has built the highlight for THIS window, presses are swallowed (N.stale).
function N.early(slot)
    if WINDOWS[slot] == false then N.hideNote(slot, "early") return end      -- not switched on yet: the game keeps its window
    if slot == "loot" and LOOT.top() then return end   -- r-loot-on-top: the game keeps its loot window
    if slot == "loot" and N.lootPass() then return end -- i161: an auto loot the holder keeps the pad through
    -- an NPC window opens: it comes first, whoever is in charge of it. The guest lets go.
    -- i161 (capture v21): ... unless it is a loot window the room opened itself (Bags' Open): the room is suspended under it
    if G.holder and not (slot == "loot" and N.lootUnder()) then
        guestLost("npc")
        if not N.mode then N.release("npc", "npc") end
    end
    if N.mode and (N.frameSeen or N.trusted) and inCombat() and not N.holding then          -- i136: dimmed in the fight
        N.fightDim(slot)
        N.hideNote(slot, "fight")
        return
    end
    if not (N.mode and (N.frameSeen or N.trusted)) or inCombat() then N.hideNote(slot, "early") return end
    if not N.holding then
        N.hold()
        N.stale = N.holding
    end
    if N.holding then
        if slot == "loot" then N.lootDiag.by = N.lootDiag.by or "early" end
        N.hide({ [slot] = true })
    elseif slot == "loot" and type(_G.LootFrame) == "table" and hidden[_G.LootFrame] ~= nil then
        N.unhide()          -- the OnShow hook dimmed it, but the controller is not ours: the game's window must stay usable
    end
    N.hideNote(slot, "early")
end

-- i161 (bags-de1): AN AUTO LOOT A HOLDER KEEPS THE PAD THROUGH. The holder asked (spec.lootPass() true: the Bags room's Disenchant grid), the
-- game says Auto Loot takes this window (LOOT.autoOn), out of a fight: the holder keeps the pad (no guestLost), the document carries no loot
-- pop-up (N.lootPassAt) and the game's window stays as the OnShow hook left it (dimmed) while the mats go to the bags. Still open LOOT.PASS_S
-- later (the bags full: the mats stay): the ordinary path (the pop-up with Make Space). N.lootPassN counts them (doc.lootPass).
LOOT.PASS_S = 0.5
-- i181 (capture v22; the user 2026-12-06: the Disenchant grid "only take up the left half, and the loot pop up on the right"): the holder
-- may answer "own" - it shows THIS loot window itself (the grid's right half: its own disenchant's mats), auto loot or not. Then the
-- document carries no pop-up either, there is no late hand-over (the holder takes the mats, or hands the window to the ordinary pop-up
-- with capture.lootPop: bags full), and a watchdog hands it over itself the moment that holder is gone or a fight starts (the game's
-- window is never left dimmed with nobody showing it). A window handed over is never passed again (N.lootNoPass, until LOOT_CLOSED).
LOOT.OWN_WATCH_S = 0.5
function N.lootPass()
    if inCombat() or N.lootNoPass then return false end
    local sp = G.holder and G.spec
    if not (sp and type(sp.lootPass) == "function") then return false end
    local ok, keep = pcall(sp.lootPass, LOOT.autoOn == true)
    if not ok then return false end
    if keep == "own" then
        N.lootPassAt = TN(function() return GetTime() end) or 0
        N.lootPassOwn = G.holder
        N.lootPassN = (N.lootPassN or 0) + 1
        N.lootOwnN = (N.lootOwnN or 0) + 1
        local at, who = N.lootPassAt, G.holder
        pcall(C_Timer.After, LOOT.OWN_WATCH_S, function() N.lootOwnWatch(at, who) end)
        return true
    end
    if not LOOT.autoOn or keep ~= true then return false end
    N.lootPassAt = TN(function() return GetTime() end) or 0
    N.lootPassN = (N.lootPassN or 0) + 1
    local at = N.lootPassAt
    pcall(C_Timer.After, LOOT.PASS_S, function() N.lootPassLate(at) end)
    return true
end
-- i181: an "own" pass whose holder is gone (another room, Home, a release) or that a fight reached: the ordinary pop-up now
function N.lootOwnWatch(at, who)
    if N.lootPassAt ~= at or N.lootPassOwn ~= who then return end
    if G.holder ~= who or inCombat() then N.lootPop(nil); return end
    pcall(C_Timer.After, LOOT.OWN_WATCH_S, function() N.lootOwnWatch(at, who) end)
end
-- i181: the "own" loot window to the ordinary pop-up (capture.lootPop; the watchdog): [who] nil = whoever passed it
function N.lootPop(who)
    if not (N.lootPassAt and N.lootPassOwn) then return false, "no own pass" end
    if who ~= nil and N.lootPassOwn ~= who then return false, "not yours" end
    N.lootPassOwn = nil
    N.lootNoPass = true
    N.lootPopN = (N.lootPopN or 0) + 1
    N.lootPassLate(N.lootPassAt)
    return true
end
-- the auto loot's window is still open: the ordinary path now (the holder lets go to the pop-up)
function N.lootPassLate(at)
    if N.lootPassAt ~= at then return end
    N.lootPassAt = nil
    if not isOpen("loot") then return end
    LOOT.autoOn = false
    N.lootPassLateN = (N.lootPassLateN or 0) + 1
    N.early("loot")
    emitSoon()
end

-- THE WATCHDOG. Whatever says that the game may be hearing the controller while its window is
-- invisible: the window comes back at once, the proof is dropped for this session, and the
-- document says so (`proof.bad`), which makes the app forget it.
-- i136 (test76, the user: "the loot is popping up in both places" ... "I think that's what's happening to a lot of the windows that
-- were popping up today actually: they were opening in combat"; their answer: "Hide the game's"): a window the NPC-windows setting
-- covers that opens while the game still counts a fight (InCombatLockdown lingers a few seconds after the kill) could not be taken -
-- bindings are locked - so the game kept it on the top screen beside ours. Now it is DIMMED there anyway (alpha only, which a fight
-- allows) and ours shows; the controller stays the game's (its A acts on the game's invisible window) until the app's ENTER tap
-- (v10) or PLAYER_REGEN_ENABLED hands it to us, and meanwhile the document says what A will do: the game's own selection
-- (nav.fight.a, from the frame under the game's cursor). Gated as ever: the setting, the proof, the loot window's own switch.
N.fightDimmed = {}
function N.fightDim(slot)
    if WINDOWS[slot] == false or (slot == "loot" and LOOT.top()) then return false end
    if not (N.mode and (N.frameSeen or N.trusted)) or not inCombat() or N.holding or G.holder then return false end
    N.hide({ [slot] = true })
    N.fightDimmed[slot] = true
    return true
end
-- what the game's A will act on now: the text of the frame under its cursor (a gossip option, a quest's button, an item), or a loot
-- slot's item; nil when nothing readable is there
function N.fightA()
    local function first(fn) local r = R(fn); return r and r[1] or nil end
    local foci = first(function() return GetMouseFoci() end)
    local fr = (type(foci) == "table" and type(foci[1]) == "table") and foci[1] or first(function() return GetMouseFocus() end)
    for _ = 1, 5 do
        if type(fr) ~= "table" then return nil end
        local slot = TN(function() return fr:GetSlotIndex() end) or TN(function() return fr.slotIndex end)
            or TN(function() return fr:GetElementData().slotIndex end)
        if slot then
            local info = R(function() return GetLootSlotInfo(slot) end)
            local name = info and PS(info[2]) or nil
            if name then return name end
        end
        local t = TS(function() return fr:GetText() end)
            or TS(function() return fr.Text:GetText() end) or TS(function() return fr.Name:GetText() end)
        if t and t ~= "" then return t end
        fr = first(function() return fr:GetParent() end)
    end
    return nil
end
function N.fightDoc()
    if N.holding or not next(N.fightDimmed) or not inCombat() then return nil end
    local kinds = {}
    for k in pairs(N.fightDimmed) do kinds[#kinds + 1] = k end
    table.sort(kinds)
    return { a = N.fightA(), w = kinds }
end

-- i135: why an NPC window opening now would NOT be hidden (nil: it is): the gates of N.early / N.sync, in their order
function N.hideWhy(slot)
    if WINDOWS[slot] == false then return "off" end
    if slot == "loot" and LOOT.top() then return "top" end
    if not N.mode then return "mode" end
    if N.distrust then return "distrust:" .. tostring(N.distrust) end
    if not (N.frameSeen or N.trusted) then return "proof" end
    if inCombat() then return "combat" end
    if not N.holding then return "hold" end
    return nil
end
-- i135: what the hide did for a window that opened (by "early" = inside its opening event, "doc" = at its document): the game frames
-- dimmed, or why none; kept per window (the document's nav.hidec) and one {"type":"cap","probe":"npchide"} line per open and change
N.hideDiag, N.hideNoted = {}, {}
function N.hideNote(slot, how)
    if not HIDE[slot] then return end
    local why = N.hideWhy(slot)
    local fr = {}
    for _, name in ipairs(HIDE[slot]) do
        local o = _G[name]
        if type(o) == "table" and hidden[o] ~= nil then fr[#fr + 1] = name end
    end
    local ok = #fr > 0
    if not why and not ok then why = "noframe" end
    if ok and why == "combat" then why = "combat: dimmed in fight" end         -- i136
    N.hideDiag[slot] = { how = how, ok = ok, why = why, fr = ok and fr or nil, open = shownAt[slot] }
    local key = tostring(shownAt[slot]) .. "|" .. tostring(ok) .. "|" .. tostring(why) .. "|" .. #fr
    if N.hideNoted[slot] == key then return end
    N.hideNoted[slot] = key
    pcall(function() WC.send(WC.encode({ type = "cap", probe = "npchide", v = IV, w = slot, how = how, ok = ok, why = why, fr = fr })) end)
end

function N.distrustNow(why)
    N.distrust = N.distrust or why
    N.trusted, N.frameSeen = false, false
    N.proofKeep(false)                          -- i203: the next load asks for a press again (as the app's own copy does)
    N.unhide()
    emitSoon()
end

-- money moved at a vendor we hide on the app's word alone, and no action of ours moved it
-- i135 (test74, the user: "NPC windows I have set to hidden, but a lot of that stuff is popping up on the top screen again"): the
-- watchdog ran while ANY window of ours was hidden - gold picked up by the game's own auto-loot while the loot window was hidden (no
-- action of ours) dropped the proof for the whole session, and from then on every NPC window (the vendor, the trainer, ...) stayed on
-- the top screen. It judges a vendor's money only, as it was written for: only while the vendor's window is open.
function N.watchMoney()
    if not (N.holding and N.hid > 0 and N.trusted and not N.frameSeen) then return end
    if not isOpen("merchant") then return end
    local now = TN(function() return GetTime() end) or 0
    if now - lastActAt > 2 then N.distrustNow("money") end
end

-- i144 (combat_nav Step 2; the user's decision 2, 2026-11-11): in a fight the loot is the bottom screen's with the D-pad (dimmed, the ENTER
-- wait) even with the Hub's NPC-windows bit off: "If I am looting ... my dpad should not stop working"
function N.fightLoot(doc)
    return type(doc) == "table" and doc.loot ~= nil and inCombat()
end
function N.sync(open, doc)
    N.relDone("sync")           -- i202: out of the lockdown, a pending release is finished before this document holds anything
    N.stale = false
    -- f-inbox-send, THE USER'S PICK (1.0.8, "Confirm on the top"): money or items to someone not a friend or guildmate stop at the
    -- game's own secure dialog on the top screen, which no add-on may answer. Meanwhile the controller (and the game's own mail
    -- window) are the game's; the letter sent or refused takes them back. Unanswered after MAIL.CONFIRM_S, or the player's "Done"
    -- on the bottom screen (ACT.mailresume): back to the bottom screen, the letter as it was.
    if MAIL.status == "confirm" and (TN(function() return GetTime() end) or 0) - (MAIL.confirmAt or 0) > MAIL.CONFIRM_S then
        MAIL.status, MAIL.err = "failed", "Not confirmed on the top screen"
    end
    local letGo = MAIL.status == "confirm" and isOpen("mail")
    if N.mode and open and not inCombat() and not letGo then
        if N.holding then N.check() else N.hold() end
        -- the game's copy goes only once a press has come through the frame (see the header)
        if N.holding and doc and (N.frameSeen or N.trusted) then
            if doc.loot and N.lootDiag then N.lootDiag.by = N.lootDiag.by or "doc" end
            N.hide(doc)
        end
        if doc then for kind in pairs(HIDE) do if doc[kind] then N.hideNote(kind, "doc") end end end
        -- a window's own extra keys (the trainer: + = its Settings menu, as the game's footer shows)
        -- THE LOOT WINDOW LEAVES THE STICKS ALONE (the user on 1.0.2.9-batch2: "looting locks the walking stick, it should remain
        -- unlocked and walking away should close the window as normal"): the grab's stick input took the left stick too while loot
        -- held, so the character could not walk off and let the game close the window. With loot (and its Make Space) the sticks
        -- stay the game's; the right stick's tooltip scroll is the other windows' only.
        N.stickSync(not (doc and doc.loot))
        if N.holding and not G.holder then
            -- the trainer's Settings menu is on SELECT (the user, 2026-10-09: Start opens the pause wheel from every room and pop-up)
            local want = (doc and doc.trainer) and { PADBACK = true }
                or (doc and doc.bank and doc.bank.account) and { PADLSHOULDER = true, PADRSHOULDER = true }
                or (doc and doc.mail) and { PADLSHOULDER = true, PADRSHOULDER = true }
                -- i168: the Sell form's Post is START (the user's pick "Start / Menu"), with the tab row's L / R
                or (doc and doc.auction and AH.tab == "sell" and AH.sell) and { PADLSHOULDER = true, PADRSHOULDER = true, PADFORWARD = true }
                -- i172b: the Browse tab's Select = the favourite star (the trainer's route: held here, so the bar's listener stands aside)
                or (doc and doc.auction and AH.tab == "browse") and { PADLSHOULDER = true, PADRSHOULDER = true, PADBACK = true }
                -- the user (15 Oct): L / R on every tab row, always: so they switch the vendor's and the auction house's tabs too
                or (doc and (doc.merchant or doc.auction)) and { PADLSHOULDER = true, PADRSHOULDER = true }
                -- test50: QuestTrail's setup: LB / RB are its Back / Next
                or (doc and doc.qtsetup) and { PADLSHOULDER = true, PADRSHOULDER = true } or {}
            for k in pairs(N.npcExtra) do
                if not want[k] then pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
            end
            for k in pairs(want) do if not N.npcExtra[k] then padBind(k) end end
            N.npcExtra = want
        end
    elseif (N.mode or N.fightLoot(doc)) and open and doc and inCombat() and not N.holding and not G.holder and not letGo and (N.frameSeen or N.trusted) then
        -- i136: a window open in a fight that we do not hold: dimmed (ours shows), the controller the game's until the ENTER tap or the
        -- fight's end; never released here (a release puts the game's window back)
        for kind in pairs(HIDE) do if doc[kind] then N.fightDim(kind) end end
    elseif not G.holder then
        N.release(letGo and "confirm" or nil)
    end
    if not inCombat() or N.holding then N.fightDimmed = {} end
    -- v10: an NPC / loot window opens in a fight: it waits for the ENTER tap (the app taps when its pop-up shows)
    if (N.mode or N.fightLoot(doc)) and open and inCombat() and not N.holding and not G.holder and not N.npcLeft then N.wantEnter("npc") end
    if not open then
        N.npcLeft = nil                                  -- a window left with B in a fight is not entered again until it closes
        if N.pend and N.pend.id == "npc" then N.pend = nil end
    end
end

-- The companion is, or is no longer, in charge of the NPC windows.
function N.setMode(on)
    N.mode = on and true or false
    if not N.mode and not G.holder then N.release("mode") end
    -- ONE setting for every game window the companion shows: the hub has five bits and this
    -- element holds the last one, so the game's dialogs (Dialogs.lua) follow it
    if type(WC.dialogs) == "table" and type(WC.dialogs.setMode) == "function" then
        pcall(WC.dialogs.setMode, N.mode)
    end
    emitSoon()
    return true
end

-- ---------------------------------------------------------------- controller: the presses

local function navStep(z, ii, d)
    -- walk from item ii in direction d (an index step) to the next one that can be highlighted
    local j = ii + d
    while z.items[j] do
        if z.items[j].ok then return j end
        j = j + d
    end
end

-- THE MAILBOX'S UP / DOWN (the user on test20: "Pressing down on the cursor in the mailbox does not work for moving it to the required
-- fields"). The tab row's Down only knew the vendor's "grid", and the Send Mail form's parts were zones nothing crossed between. One
-- chain per tab, in the order drawn: Inbox = the tab row, the letters; Send Mail = the tab row, To / Subject / the letter, the money
-- row, the attachments, Clear / Send. Up / Down walk a zone's rows, then step into the next zone that way (its first item going down
-- (Send on the last row, when it can send), its last going up; the tab row lands on the open tab; the letters on the open letter).
-- An opened letter's attachments (right of the list) and the bag list keep their own moves.
MAIL.CHAIN = { send = { "tabs", "mform", "mmoney", "msattach", "msend" }, inbox = { "tabs", "mlist" } }
function MAIL.zoneMove(z, ii, dir)
    if dir ~= "up" and dir ~= "down" then return false end
    local chain = (navZoneNamed("mform") and MAIL.CHAIN.send) or (navZoneNamed("mlist") and MAIL.CHAIN.inbox)
    if not chain then return false end
    local at
    for k, n in ipairs(chain) do if n == z.name then at = k end end
    if not at then return false end
    local up = dir == "up"
    if z.name ~= "tabs" then
        local c = z.cols or 1
        local j = ii + (up and -c or c)
        while z.items[j] and not z.items[j].ok do j = j + (up and -c or c) end
        if z.items[j] then N.cur = z.items[j].id; return true end
    end
    local k = at + (up and -1 or 1)
    while chain[k] do
        local nz = navZoneNamed(chain[k])
        if nz and #nz.items > 0 then
            local pick
            if nz.name == "tabs" then pick = "mailtab " .. (MAIL.tab or "inbox")
            elseif nz.name == "mlist" and MAIL.open and navFind("mail " .. MAIL.open) then pick = "mail " .. MAIL.open
            elseif up then for q = #nz.items, 1, -1 do if nz.items[q].ok then pick = nz.items[q].id; break end end
            elseif nz.name == "msend" and nz.items[2] and nz.items[2].ok then pick = nz.items[2].id
            else pick = navFirst(nz) end
            if pick then N.cur = pick; return true end
        end
        k = k + (up and -1 or 1)
    end
    return true             -- the end of the chain: the cursor stays
end

-- 1.0.9: THE SELL TAB's moves. The bags' list down the left; the form's rows on the right (AH.SELLCHAIN, the game's order). Up / Down
-- walk a row zone's rows, then the next row that way (the same column where it has one); Left from a row's first column goes to the
-- item chosen in the list, Right from the list to the form's first row; Up past the top lands on the Sell tab.
AH.SELLCHAIN = { "ahsq", "ahsbo", "ahsbid", "ahsprice", "ahsdur", "ahspost" }
function AH.sellMove(z, ii, dir)
    if not navZoneNamed("ahsbags") then return false end
    local name = z.name
    local function bagsCur()
        local sl = AH.sell
        if sl then
            local id = "ahsitem " .. sl.bag .. " " .. sl.s .. " " .. sl.id
            if navFind(id) then return id end
        end
        return AH.gridLand(navZoneNamed("ahsbags"))
    end
    local function formFirst()
        for _, n in ipairs(AH.SELLCHAIN) do local id = navFirst(navZoneNamed(n)); if id then return id end end
    end
    if name == "tabs" then
        if dir == "down" then N.cur = bagsCur() or N.cur; return true end
        return false
    end
    if name == "ahsbags" then
        -- i167: the grid as drawn (AH.gridRows): Up / Down a row (the same column, or the row's last), Left / Right a cell; Right past a
        -- row's end goes to the form, Up past the first row to the Sell tab
        local rows, id = AH.gridRows or {}, z.items[ii].id
        local r, c
        for ri, row in ipairs(rows) do for ci, x in ipairs(row) do if x == id then r, c = ri, ci end end end
        if not r then N.cur = navFirst(z) or N.cur; return true end
        if dir == "up" or dir == "down" then
            local to = rows[r + ((dir == "up") and -1 or 1)]
            if to then N.cur = to[math.min(c, #to)]
            elseif dir == "up" then N.cur = "ahtab sell" end
        elseif dir == "left" then
            if c > 1 then N.cur = rows[r][c - 1] end
        elseif dir == "right" then
            if c < #rows[r] then N.cur = rows[r][c + 1] else N.cur = formFirst() or N.cur end
        end
        return true
    end
    local at
    for k, n in ipairs(AH.SELLCHAIN) do if n == name then at = k end end
    if not at then return false end
    local c = z.cols or 1
    local col = (ii - 1) % c
    if dir == "left" then
        if col > 0 then local j = navStep(z, ii, -1); if j then N.cur = z.items[j].id end
        else N.cur = bagsCur() or N.cur end
        return true
    elseif dir == "right" then
        if col < c - 1 and z.items[ii + 1] and z.items[ii + 1].ok then N.cur = z.items[ii + 1].id end
        return true
    end
    local k = at + (dir == "up" and -1 or 1)
    while AH.SELLCHAIN[k] do
        local nz = navZoneNamed(AH.SELLCHAIN[k])
        if nz and #nz.items > 0 then
            local pick = nz.items[math.min(col + 1, #nz.items)]
            if not pick.ok then
                pick = nil
                for _, x in ipairs(nz.items) do if x.ok then pick = x; break end end
            end
            if pick then N.cur = pick.id; return true end
        end
        k = k + (dir == "up" and -1 or 1)
    end
    if dir == "up" then N.cur = "ahtab sell" end
    return true
end

-- the cursor on its page: a line's controls Left / Right, the lines Up / Down; Left / Right on a slider or a number steps it
function N.qt.move(z, ii, dir)
    if z.name ~= "qt" and z.name ~= "qtstrip" and z.name ~= "qtmenu" and z.name ~= "qtcats" then return false end
    if z.name == "qtcats" then
        if dir == "up" or dir == "down" then local j = navStep(z, ii, dir == "up" and -1 or 1); if j then N.cur = z.items[j].id end
        elseif dir == "right" then local zq = navZoneNamed("qt"); local id = zq and navFirst(zq); if id then N.cur = id end end
        return true
    end
    if z.name == "qtmenu" then
        if dir == "up" or dir == "down" then local j = navStep(z, ii, dir == "up" and -1 or 1); if j then N.cur = z.items[j].id end end
        return true
    end
    local q = N.qt.lastDoc
    local byId = {}
    for _, it in ipairs(q and q.items or {}) do byId["qt " .. it.id] = it end
    if z.name == "qtstrip" then
        if dir == "left" or dir == "right" then local j = navStep(z, ii, dir == "left" and -1 or 1); if j then N.cur = z.items[j].id end
        elseif dir == "up" then local zq = navZoneNamed("qt"); if zq and #zq.items > 0 then N.cur = zq.items[#zq.items].id end end
        return true
    end
    local me = byId[z.items[ii].id]
    if me and (me.k == "slider" or me.k == "num") and (dir == "left" or dir == "right") then
        pcall(ACT.qt, z.items[ii].id:match("^qt (.+)$"), dir == "left" and "-" or "+")     -- (navRun is declared below this)
        return true
    end
    if dir == "left" or dir == "right" then
        local j = navStep(z, ii, dir == "left" and -1 or 1)
        if j and byId[z.items[j].id] and me and byId[z.items[j].id].row == me.row then N.cur = z.items[j].id
        elseif dir == "left" and q and q.browse and q.i then N.cur = "qtcat " .. q.i end      -- browse: back to the categories
        return true
    end
    -- up / down: the next line's first usable control (the strip below the last line)
    local d = (dir == "up") and -1 or 1
    local j = ii + d
    while z.items[j] and (not z.items[j].ok or (me and byId[z.items[j].id] and byId[z.items[j].id].row == me.row)) do j = j + d end
    if z.items[j] then N.cur = z.items[j].id
    elseif dir == "down" then local zs = navZoneNamed("qtstrip"); if zs and #zs.items > 0 then N.cur = zs.items[1].id end end
    return true
end

function N.move(dir)
    AH.hold = nil                   -- i184: the player moves the cursor: its own place from here
    local zi, ii = navFind(N.cur)
    if not zi and isOpen("auction") and AH.moveHeld(dir) then return end       -- i186: from a held cursor (the list still empty)
    if zi and isOpen("trade") and N.trd.move(N.zones[zi], ii, dir) then return end        -- i137
    if not zi then return end
    local z = N.zones[zi]
    local name = z.name
    if MAIL.zoneMove(z, ii, dir) then return end
    if N.qt.move(z, ii, dir) then return end
    if AH.sellMove(z, ii, dir) then return end
    if name == "trlist" and N.trLines then
        local li, col
        for a, line in ipairs(N.trLines) do for b, id in ipairs(line) do if id == N.cur then li, col = a, b end end end
        if not li then return end
        if dir == "left" and col > 1 then N.cur = N.trLines[li][col - 1]
        elseif dir == "right" and N.trLines[li][col + 1] then N.cur = N.trLines[li][col + 1]
        elseif dir == "up" and li > 1 then local l = N.trLines[li - 1]; N.cur = l[math.min(col, #l)]
        elseif dir == "down" and li < #N.trLines then local l = N.trLines[li + 1]; N.cur = l[math.min(col, #l)] end
        return
    end
    if name == "trmenu" then
        local j = navStep(z, ii, (dir == "up") and -1 or ((dir == "down") and 1 or 0))
        if (dir == "up" or dir == "down") and j then N.cur = z.items[j].id end
        return
    end
    if name == "bkgrid" or name == "bkbags" or name == "bktabs" then
        -- the bank's grid, its page tabs, your bags: left / right cross from one to the next at the same row
        local function rowOf(zz, i) return math.floor((i - 1) / (zz.cols or 1)) end
        local function into(zz, row, fromRight)
            if not zz or #zz.items == 0 then return end
            local c = zz.cols or 1
            local rows = math.floor((#zz.items - 1) / c)
            local r = math.min(row, rows)
            local i = r * c + (fromRight and c or 1)
            i = math.min(i, #zz.items)
            N.cur = zz.items[i].id
        end
        local order = {}
        for _, n in ipairs({ "bkgrid", "bktabs", "bkbags" }) do if navZoneNamed(n) then order[#order + 1] = n end end
        local at
        for k, n in ipairs(order) do if n == name then at = k end end
        local c = z.cols or 1
        local col = (ii - 1) % c
        local row = rowOf(z, ii)
        if dir == "up" and ii - c >= 1 then N.cur = z.items[ii - c].id
        elseif dir == "down" and z.items[ii + c] then N.cur = z.items[ii + c].id
        elseif dir == "down" and row < rowOf(z, #z.items) then N.cur = z.items[#z.items].id
        elseif dir == "left" and col > 0 then N.cur = z.items[ii - 1].id
        elseif dir == "right" and col < c - 1 and z.items[ii + 1] then N.cur = z.items[ii + 1].id
        elseif dir == "right" and at and order[at + 1] then
            local nz = navZoneNamed(order[at + 1])
            into(nz, nz.name == "bktabs" and math.min(row, #nz.items - 1) or row, false)
        elseif dir == "left" and at and order[at - 1] then
            local nz = navZoneNamed(order[at - 1])
            into(nz, nz.name == "bktabs" and math.min(row, #nz.items - 1) or row, true)
        end
        return
    end
    if name == "msde" then
        -- i182: the Disenchant button over Make Space's grid: Down onto the grid's first tile
        if dir == "down" then local f = navFirst(navZoneNamed("msgrid")); if f then N.cur = f end end
        return
    end
    if name == "msgrid" then
        -- Make Space: to the tile drawn that way (never across the end of a row; up / down to the nearest column)
        local me = N.msPos and N.msPos[N.cur]
        if not me then return end
        local best, bestD
        for _, it in ipairs(z.items) do
            local p = N.msPos[it.id]
            if p and it.ok then
                if (dir == "left" and p.r == me.r and p.c == me.c - 1) or (dir == "right" and p.r == me.r and p.c == me.c + 1) then
                    best, bestD = it.id, 0
                elseif (dir == "up" and p.r == me.r - 1) or (dir == "down" and p.r == me.r + 1) then
                    local d = math.abs(p.c - me.c)
                    if not bestD or d < bestD then best, bestD = it.id, d end
                end
            end
        end
        if not best and dir == "up" and navZoneNamed("msde") then best = "lootde" end     -- i182: the top row's Up
        if best then N.cur = best end
        return
    end
    if name == "taxi" then
        local me = TAXI.pos[tonumber(tostring(N.cur):match("%d+") or "")]
        if not me then return end
        local best, bestCost
        for _, it in ipairs(z.items) do
            local p = TAXI.pos[tonumber(it.id:match("%d+") or "")]
            if p and it.id ~= N.cur then
                local dx, dy = p[1] - me[1], p[2] - me[2]
                local along = (dir == "right" and dx) or (dir == "left" and -dx) or (dir == "down" and dy) or -dy
                local side = (dir == "right" or dir == "left") and math.abs(dy) or math.abs(dx)
                if along > 0.001 and side <= along * 2 then
                    local cost = along + 2 * side
                    if not bestCost or cost < bestCost then best, bestCost = it.id, cost end
                end
            end
        end
        if best then N.cur = best end
        return
    end
    if name == "ahcats" or name == "ahright" or name == "ahbar" or (name == "tabs" and navZoneNamed("ahright")) then
        -- i183 (feat/text-input, the user 2026-12-07: "we whould move the search bar in the AH to be above the reset, its so awkward to
        -- get to right now"): the search bar is a row of its own under the tabs, its box over Reset. Down from the tabs lands on the
        -- search box; Up from Reset (the top of the categories) comes back to it, Up from the results' top to Search; Down from the bar goes to Reset
        local bar = navZoneNamed("ahbar")
        if name == "tabs" then
            if dir == "left" or dir == "right" then
                local j = navStep(z, ii, dir == "left" and -1 or 1)
                if j then N.cur = z.items[j].id end
            elseif dir == "down" then
                N.cur = navFirst(bar) or N.ahSel or navFirst(navZoneNamed("ahcats")) or navFirst(navZoneNamed("ahright")) or N.cur
            end
        elseif name == "ahbar" then
            if dir == "left" or dir == "right" then
                local j = navStep(z, ii, dir == "left" and -1 or 1)
                if j then N.cur = z.items[j].id end
            elseif dir == "up" then N.cur = "ahtab " .. AH.tab
            else
                -- the box and Filter stand over the categories (Reset first); Search over the results
                local zc, zr = navZoneNamed("ahcats"), navZoneNamed("ahright")
                if z.items[ii].id == "ahsearch" then N.cur = navFirst(zr) or navFirst(zc) or N.cur
                else N.cur = navFirst(zc) or navFirst(zr) or N.cur end
            end
        elseif dir == "up" or dir == "down" then
            local j = navStep(z, ii, dir == "up" and -1 or 1)
            if j then N.cur = z.items[j].id
            elseif dir == "up" then
                -- the results' top under Search, the categories' top (Reset) under the box
                N.cur = (name == "ahright" and bar and navFind("ahsearch") and "ahsearch") or navFirst(bar) or ("ahtab " .. AH.tab)
            end
        elseif dir == "right" and name == "ahcats" then
            N.cur = navFirst(navZoneNamed("ahright")) or N.cur
        elseif dir == "left" and name == "ahright" and navZoneNamed("ahcats") then
            N.cur = N.ahSel or navFirst(navZoneNamed("ahcats")) or N.cur
        end
        return
    end
    if name == "mlist" then
        if dir == "right" then
            local za = navZoneNamed("mattach")
            if za and #za.items > 0 then N.cur = za.items[1].id end
            return
        end
        local j = navStep(z, ii, (dir == "up") and -1 or ((dir == "down") and 1 or 0))
        if (dir == "up" or dir == "down") and j then N.cur = z.items[j].id end
        return
    end
    if name == "mattach" then
        if dir == "left" and ii == 1 then
            if MAIL.open then N.cur = "mail " .. MAIL.open end
            return
        end
        local j = navStep(z, ii, (dir == "left") and -1 or ((dir == "right") and 1 or 0))
        if (dir == "left" or dir == "right") and j then N.cur = z.items[j].id end
        return
    end
    if name == "mailbar" then
        -- an opened letter's money / take-all: left and right between them, up to the attachments
        local j = navStep(z, ii, (dir == "left") and -1 or ((dir == "right") and 1 or 0))
        if (dir == "left" or dir == "right") and j then N.cur = z.items[j].id end
        if dir == "up" then local gz = navZoneNamed("grid"); if gz and #gz.items > 0 then N.cur = gz.items[#gz.items].id end end
        return
    end
    if name == "buyslot" then
        -- the stable's "buy a slot": up goes back to the last pet slot
        if dir == "up" then
            local gz = navZoneNamed("grid")
            if gz then for j = #gz.items, 1, -1 do if gz.items[j].ok then N.cur = gz.items[j].id; break end end end
        end
        return
    end
    if name == "bar" then
        -- on the Buy / Sell button: left and right are the quantity, up goes back to the list
        if dir == "left" then N.qty = math.max(1, N.qty - 1)
        elseif dir == "right" then N.qty = math.min(N.most, N.qty + 1)
        elseif dir == "up" and N.sel then N.cur = N.sel end
        return
    end
    if name == "act" and N.offer then
        -- a quest offer: A is Accept and B is Decline, so there is nothing to move between
        if dir == "down" then N.scroll = N.scroll + 1
        elseif dir == "up" then N.scroll = math.max(0, N.scroll - 1) end
        return
    end
    if name == "act" then
        if dir == "left" or dir == "right" then
            local j = navStep(z, ii, dir == "left" and -1 or 1)
            if j then N.cur = z.items[j].id
            elseif dir == "left" and navZoneNamed("choices") then N.cur = N.pick or navFirst(navZoneNamed("choices")) end
        elseif navZoneNamed("choices") then
            if dir == "up" then
                local c = navZoneNamed("choices")
                N.cur = N.pick or c.items[#c.items].id
            end
        else
            -- a quest page with only buttons: up and down scroll what is read
            if dir == "down" then N.scroll = N.scroll + 1 else N.scroll = math.max(0, N.scroll - 1) end
        end
        return
    end
    if name == "choices" then
        -- the rewards only: Complete is not a stop (A on the picked reward completes)
        if dir == "up" or dir == "down" then
            local j = navStep(z, ii, dir == "up" and -1 or 1)
            if j then N.cur = z.items[j].id end
        end
        return
    end
    if name == "tabs" then
        if dir == "left" or dir == "right" then
            local j = navStep(z, ii, dir == "left" and -1 or 1)
            if j then N.cur = z.items[j].id end
        elseif dir == "down" then
            N.cur = navFirst(navZoneNamed("grid")) or N.cur
        end
        return
    end
    if z.major == "col" then
        -- the page of lines: entries run DOWN the first column, then down the second
        local rows = (z.cols == 2) and math.ceil(#z.items / 2) or #z.items
        local row = (ii - 1) % rows
        local j
        if dir == "up" and row > 0 then j = navStep(z, ii, -1)
            if j and math.floor((j - 1) / rows) ~= math.floor((ii - 1) / rows) then j = nil end
        elseif dir == "down" and row < rows - 1 then j = navStep(z, ii, 1)
            if j and math.floor((j - 1) / rows) ~= math.floor((ii - 1) / rows) then j = nil end
        elseif dir == "left" and ii - rows >= 1 then j = ii - rows
        elseif dir == "right" and z.cols == 2 and ii <= rows then
            j = math.min(ii + rows, #z.items)
            if j <= rows then j = nil end
        end
        if j and z.items[j] and z.items[j].ok then N.cur = z.items[j].id end
        return
    end
    -- a grid, row-major: the vendor's
    local c = z.cols
    local col = (ii - 1) % c
    if (dir == "left" and col > 0) or (dir == "right" and col < c - 1) then
        -- i209 (issue 763: "grayed items block the cursor"): over the greyed cells to the next one of this row, as Up / Down do
        local d = (dir == "left") and -1 or 1
        local j, last = ii + d, ii + ((dir == "left") and -col or (c - 1 - col))
        while z.items[j] and not z.items[j].ok and j ~= last do j = j + d end
        if z.items[j] and z.items[j].ok then N.cur = z.items[j].id end
    elseif dir == "up" or dir == "down" then
        local j = ii + (dir == "up" and -c or c)
        while z.items[j] and not z.items[j].ok do j = j + (dir == "up" and -c or c) end
        if z.items[j] then N.cur = z.items[j].id
        elseif dir == "down" and z.items[ii + 1] and math.floor((#z.items - 1) / c) > math.floor((ii - 1) / c) then
            -- the last row is short: down from the right-hand column lands on its last item
            if z.items[#z.items].ok then N.cur = z.items[#z.items].id end
        elseif dir == "up" and (name == "grid" or name == "list") and navZoneNamed("tabs") then
            -- up from the top row: onto the tab that is open (the vendor's, or the auction house's)
            if navFind("tab " .. tostring(N.tab)) then N.cur = "tab " .. N.tab
            elseif navFind("ahtab " .. tostring(AH.tab)) then N.cur = "ahtab " .. AH.tab
            else N.cur = navFirst(navZoneNamed("tabs")) or N.cur end
        elseif dir == "down" and name == "grid" and navZoneNamed("buyslot") then
            N.cur = "stableslot"
        elseif dir == "down" and name == "grid" and navZoneNamed("mailbar") then
            N.cur = navFirst(navZoneNamed("mailbar")) or N.cur
        end
    end
end

-- X (PAD3, the left face) lowers the quantity, Y (PAD4, the top face) raises it (user, 2026-09-29:
-- "Maybe put X or Y on the QTY buttons, holding them down counts by 10s, QTY should not go higher
-- than a player can afford"). One step on the press; held past HOLD_FIRST seconds, steps of ten
-- every HOLD_EVERY seconds until it is let go. Never above N.most (purse, stock, the vendor's
-- limit, QTY_MAX), never below 1.
local HOLD_FIRST, HOLD_EVERY = 0.5, 0.25
N.hold10 = nil
function N.qtyKey(key, down)
    local d = (key == "PAD4") and 1 or -1
    if not down then
        if N.hold10 and N.hold10.key == key then N.hold10 = nil end
        return false
    end
    if not (N.sel and N.tab == "buy" and N.most > 1) then return false end
    N.qty = math.max(1, math.min(N.most, N.qty + d))
    local rec = { key = key, at = TN(function() return GetTime() end) or 0 }
    N.hold10 = rec
    local function step()
        if N.hold10 ~= rec or not N.holding then return end
        local t = TN(function() return GetTime() end) or 0
        if t - rec.at >= HOLD_FIRST then
            local q = math.max(1, math.min(N.most, N.qty + 10 * d))
            if q ~= N.qty then N.qty = q; N.n = N.n + 1; emitSoon() end
        end
        pcall(C_Timer.After, HOLD_EVERY, step)
    end
    pcall(C_Timer.After, HOLD_EVERY, step)
    return true
end

-- PRESS-WAIT (the user, 2026-10-07: "some kind of visual for the delay though, to stop the player from spamming after the press";
-- the pick "B: the game's spinner"): a controller action is not run AGAIN while the game has not answered the last run of the same
-- action, i.e. until the game's next event for the open windows (N.busy is cleared there) or for 2 s at most. The app shows the
-- spinner on that button meanwhile. Touch has its own gate in the app.
local function navRun(cmd, count)
    local now = TN(function() return GetTime() end) or 0
    if N.busy and N.busy.cmd == cmd and now < N.busy.till then return end
    quiet = true
    if count and count > 1 then wanted = { k = count, at = GetTime() } end
    LOOT.ranGame = false
    pcall(dispatch, cmd)
    quiet = false
    -- only a run that made a GAME call waits for the game; the add-on's own steps (back, arm, a page) never do
    N.busy = LOOT.ranGame and { cmd = cmd, till = now + 2 } or nil
end

-- A TAB OPENS WHEN THE CURSOR LANDS ON IT (the user, 2026-10-07: "the character tabs auto open to the tab that the cursor is
-- on- I REALLY like this and want to make the other tabs consistent with this behavior"): the vendor's Buy / Sell / Buyback, the
-- auction house's Buy / Auctions, the bank's page tabs. Only a DIFFERENT tab switches (the Auctions tab asks the server for your
-- auctions: once per landing, never again for the tab already open); a bank page waits while the buy-a-tab box is up (A is its Yes)
function N.tabLand(id)
    if type(id) ~= "string" then return end
    local t = id:match("^tab (%a+)$")
    if t then
        if N.tab ~= t then N.tab, N.sel, N.qty = t, nil, 1 end
        return
    end
    local a = id:match("^ahtab (%a+)$")
    if a then
        if AH.tab ~= a then navRun(id) end
        return
    end
    -- f-mailbox-look: the mailbox's Inbox / Send Mail as every room's tab row (D-pad Left / Right on it opens the tab beside)
    local m = id:match("^mailtab (%a+)$")
    if m then
        if MAIL.tab ~= m then navRun(id) end
        return
    end
    local pg = tonumber(id:match("^bkpage (%d+)$") or "")
    if pg and not BANK.box and BANK.page ~= pg then navRun(id) end
end

function N.act()
    if LOOT.QF.on then
        -- i176: A is padPress's hold (the abandon); only the words after an abandon that closed take A here: Okay
        local Q = LOOT.QF
        if Q.said and Q.said.k ~= "still" then navRun("qfback") end
        return
    end
    if N.stableBox and isOpen("stable") then
        -- the game's own purchase box is up: A = Yes, the ONE game action
        N.stableBox = nil
        navRun("stableslot")
        return
    end
    if N.offer then navRun("accept " .. N.offer) return end
    -- i137: the trade's money stepper: A sets the amount
    if N.trd.edit and isOpen("trade") then navRun("trademoney set") return end
    local zi, ii = navFind(N.cur)
    if not zi then return end
    local name, id = N.zones[zi].name, N.cur
    if isOpen("trade") and type(id) == "string" and N.trd.tgtNow() and id ~= "tslot t " .. N.trd.SLOTS and id ~= "tmoney" then
        -- i199 (issue 713): a spell waits for its target: A on your own slots or bags would aim it at your own item. Nothing happens
        N.trd.log("act", { c = "blocked", via = "a" })
        return
    end
    if isOpen("trade") and type(id) == "string" then
        -- i137: A on your filled slot takes it back; on an empty one goes to the bags (the seventh: the next item goes THERE); on the
        -- money opens the stepper; on a bag item puts it in (guarded against the A that opened the trade and a doubled press)
        local side, k = id:match("^tslot (%a) (%d+)$")
        if side == "p" then
            k = tonumber(k)
            local r = R(function() return GetTradePlayerItemInfo(k) end)
            if r and PS(r[1]) then navRun("tradeout " .. k)
            elseif k == N.trd.SLOTS then
                navRun("tradepick " .. k)            -- i139: the seventh opens the list of your soulbound items
            else
                local zg = navZoneNamed("tbags")
                N.cur = (zg and navFirst(zg)) or N.cur
            end
            return
        elseif side == "t" then
            -- the partner's item: its tooltip shows; nothing to do. i199: the seventh while a spell waits is the secure binding's (keeps);
            -- an A that reaches here found it not armed: logged, the game never called from here
            if tonumber(k) == N.trd.SLOTS and N.trd.tgtNow() then N.trd.log("act", { c = "ench7", via = "a", ok = false, why = "not armed" }) end
            return
        elseif id == "tmoney" then
            navRun("trademoney edit")
            return
        elseif id:match("^tradeench ") then
            navRun(id)
            return
        elseif id:match("^tradein ") then
            local t = TN(function() return GetTime() end) or 0
            if t - (N.openAt or -1e9) < GUARD or t - (N.actAt or -1e9) < GUARD then return end
            N.actAt = t
            navRun(id)
            return
        end
    end
    if not N.zones[zi].items[ii].ok then return end
    if name == "tabs" then
        local t = id:match("^tab (%a+)$")
        if t then N.tab, N.sel, N.qty = t, nil, 1 else navRun(id) end
    elseif type(id) == "string" and (id:match("^ahcat ") or id:match("^ahres ") or id:match("^ahrow ") or id == "ahbuy") then
        navRun(id)
    elseif type(id) == "string" and id:match("^loot %d+$") then
        navRun(id)
    elseif type(id) == "string" and id:match("^bag %d+ %d+ %d+$") and isOpen("loot") then
        -- make space: A alone does nothing; A HELD 1 s deletes (handled with the press and the release)
    elseif type(id) == "string" and id:match("^bkslot ") and BANK.box then
        navRun("bkbuy")                     -- the purchase box is up: A is its Yes
    elseif type(id) == "string" and id:match("^bkslot ") then
        local bag, sl = id:match("^bkslot (%-?%d+) (%d+)$")
        if BANK.hand then
            navRun("bkmove " .. BANK.hand[1] .. " " .. BANK.hand[2] .. " " .. bag .. " " .. sl)
        else
            navRun((isBankBag(tonumber(bag)) and "bkwd " or "bkdep ") .. bag .. " " .. sl)
        end
    elseif type(id) == "string" and id:match("^bkpage %d+$") then
        if BANK.box then navRun("bkbuy") else navRun(id) end
    elseif type(id) == "string" and id:match("^taxi %d+$") then
        navRun(id)
    elseif type(id) == "string" and id:match("^ahown %d+$") then
        navRun("ahcancel " .. id:match("%d+"))      -- 1.0.9: Cancel, armed first (the game's confirm and its cost)
    elseif id == "ahsq" then
        navRun("ahsqty max")                        -- 1.0.9: the game's Max button
    elseif type(id) == "string" and (id:match("^mail %d+$") or id:match("^mailtake ") or id:match("^mailmoney ") or id:match("^mailall ")) then
        local t = TN(function() return GetTime() end) or 0
        if id:match("^mail %d+$") then
            local i = tonumber(id:match("%d+"))
            if MAIL.open == i then
                local za = navZoneNamed("mattach")
                if za and #za.items > 0 then N.cur = za.items[1].id end
                return
            end
            navRun(id)                              -- opening a letter takes nothing: no guard
        else
            if t - (N.openAt or -1e9) < GUARD or t - (N.actAt or -1e9) < GUARD then return end
            N.actAt = t
            navRun(id)
        end
    elseif type(id) == "string" and id:match("^pet %d+$") then
        -- A on a pet picks it; A on another slot (empty or not) moves it there, the game's own swap
        local i = tonumber(id:match("%d+"))
        local st = N.lastStable
        local row = st and st.pets and st.pets[i]
        if row and not row.open then return end         -- a locked slot: nothing
        if not N.petFrom and row and not row.name then return end   -- an empty slot with nothing in the hand
        if N.petFrom and N.petFrom ~= i then
            navRun("petmove " .. N.petFrom .. " " .. i)
            N.petFrom = nil
        else
            N.petFrom = (N.petFrom == i) and nil or i
        end
    elseif type(id) == "string" and id:match("^trhead %d+$") then
        local h = tonumber(id:match("%d+"))
        N.trFold[h] = (not N.trFold[h]) or nil       -- the app's look follows nav.folds
    elseif type(id) == "string" and id:match("^trf ") then
        navRun(id)
    elseif (name == "list" or name == "trlist") and type(id) == "string" and id:match("^train ") then
        local t = TN(function() return GetTime() end) or 0
        if t - (N.openAt or -1e9) < GUARD or t - (N.actAt or -1e9) < GUARD then return end
        N.actAt = t
        navRun(id)
    elseif name == "grid" then
        -- ONE PRESS (user, 2026-09-29 11:23; this replaces the pick-then-Buy ruling of 2026-09-28):
        -- A buys the highlighted item (the quantity shown), sells it, or buys it back. Two guards:
        -- not within GUARD seconds of the window opening (the A that talked to the vendor is not a
        -- purchase) nor of the last action here (a bounced or doubled press buys once).
        local t = TN(function() return GetTime() end) or 0
        if t - (N.openAt or -1e9) < GUARD or t - (N.actAt or -1e9) < GUARD then return end
        N.actAt = t
        navRun(id, (N.tab == "buy") and N.qty or 1)
    elseif name == "choices" then
        -- A picks a reward; A on the reward already picked completes the quest with it (the A glyph on Complete)
        if N.pick == id then navRun(id) else N.pick = id end
    elseif id == "complete" then
        if navZoneNamed("choices") and not N.pick then
            ack("reward", false, "pick a reward")
        else
            navRun(N.pick or ("reward " .. tostring(N.sig and N.sig:match("|(%d+)$"))))
        end
    else
        navRun(id)
    end
end

function N.back()
    if LOOT.QF.on then
        -- i175: B = the screen goes (the offer under it stays: never a Decline)
        navRun("qfback")
        return
    end
    if N.qt.open() and not N.qt.top then
        -- 1.0.9 QuestTrail's setup: B closes its menu first, else goes Back a step (the user's pick; the X closes it)
        if N.qt.menu then N.qt.menu = nil; emitSoon() else navRun("qtgo back") end
        return
    end
    if isOpen("trade") then
        -- i199 (issue 713): a spell waiting for its target: B stops the pick (the app taps Bags' /stopspelltarget cell when `stop` moves)
        if N.trd.tgtNow() then
            N.trd.stopSeq = N.trd.stopSeq + 1
            N.trd.log("act", { c = "stop", via = "b" })
            emitSoon()
            return
        end
        -- i137 / i138: the money stepper first (B itself is the secure Cancel otherwise: wantOf, keeps)
        if N.trd.pick7 then N.trd.pick7 = nil                 -- i139: the soulbound list closes first
        elseif N.trd.edit then N.trd.edit = nil end
        emitSoon()
        return
    end
    if N.trMenu and isOpen("trainer") then
        N.trMenu = nil                      -- the trainer's Settings menu closes first
    elseif isOpen("auction") and AH.filtersOpen then
        AH.filtersOpen = false              -- the auction house: the Filter list goes first
    elseif isOpen("auction") and (AH.buy or AH.key or AH.tab ~= "browse" or AH.cancel or AH.fav or #AH.path > 0) then
        navRun("ahback")                    -- the auction house: one level up first
    elseif MAIL.all and isOpen("mail") then
        MAIL.all = nil                         -- i167: a running Open All stops first
    elseif MAIL.open and isOpen("mail") and MAIL.tab ~= "send" then
        MAIL.back, MAIL.open = MAIL.open, nil  -- an opened letter: B goes back to the inbox first, onto it
    elseif MAIL.only and isOpen("mail") and MAIL.tab ~= "send" then
        MAIL.only = nil                        -- i212: one item's letters: every letter again first
    elseif MAIL.pick and isOpen("mail") then
        MAIL.pick = false                      -- Send Mail: the bag list goes first
        MAIL.backFromPick = true               -- i154: onto the attachments
    elseif MAIL.tab == "send" and isOpen("mail") then
        MAIL.tab = "inbox"                     -- then the Send Mail tab, back to the Inbox; the letter written is kept
    elseif LOOT.on() and LOOT.rare then
        LOOT.rare = nil                     -- make space: the blue / purple box says No
    elseif LOOT.on() and LOOT.ms == "craft" then
        LOOT.craftEnd("back")               -- i182: the craft's Make Space: back to the recipe (nothing crafted)
    elseif LOOT.on() then
        -- make space: Back to the loot window (or the quest's page, its action not retried) -- for an accept: accept anyway
        local rt = LOOT.ms == "quest" and LOOT.retry
        LOOT.full, LOOT.hold = false, nil
        if LOOT.ms == "quest" then LOOT.ms, LOOT.retry = nil, nil end
        if rt and rt.anyway then navRun("accept " .. tostring(rt.a) .. " anyway") end
    elseif isOpen("bank") and (BANK.box or BANK.hand) then
        BANK.box, BANK.hand = false, nil    -- the bank: the purchase box, then the item in the hand, go first
    elseif N.stableBox or N.petFrom then
        N.stableBox, N.petFrom = nil, nil   -- the stable: B closes the purchase box / puts the pet back first
    elseif N.offer then
        N.backAt = TN(function() return GetTime() end)
        navRun("decline " .. N.offer)       -- B at an offer is Decline (user, 2026-09-28)
    elseif N.fight and inCombat() then
        -- i146 (combat_nav Step 4): B on a window held through a fight at its top level: never the game's close from our code (i140's
        -- taint); the app taps the LEAVE (a secure click of the window's own close) when doc.fightBack steps
        N.backAt = TN(function() return GetTime() end)
        N.fightBackN = (N.fightBackN or 0) + 1
        emitSoon()
    else
        N.backAt = TN(function() return GetTime() end)
        navRun("close")
    end
end

-- i140 THE NPC WINDOW'S SECURE CLOSE (see the doc build). N.bOwn: B has a step of its own first (N.back's order, before its "close");
-- N.closeAim (out of combat): the window open now -> its own close button -> our secure "click" button aimed at it; nil = B stays
-- ours (a step of our own, no NPC window, no close button found: N.back as before). In a fight the router's leave takes B (i81).
do
    local ORDER = { "quest", "merchant", "gossip", "trainer", "stable", "petition", "book", "mail", "auction", "taxi", "loot", "bank" }
    local function closeOf(slot)
        local f = FRAME[slot] and _G[FRAME[slot]]
        if type(f) ~= "table" then return nil end
        for _, get in ipairs({ function() return f.CloseButton end, function() return f.ClosePanelButton end,
                               function() return f.BorderFrame and f.BorderFrame.CloseButton end,
                               function() return _G[FRAME[slot] .. "CloseButton"] end }) do
            local b = T(get)
            if type(b) == "table" and type(b.GetObjectType) == "function" then return b end
        end
    end
    function N.bOwn()
        if LOOT.QF.on then return true end              -- i175: B is the quest log screen's
        if N.qt.open() and not N.qt.top then return true end
        if isOpen("trade") then return true end
        if N.trMenu and isOpen("trainer") then return true end
        if isOpen("auction") and (AH.filtersOpen or AH.buy or AH.key or AH.tab ~= "browse" or AH.cancel or AH.fav or #AH.path > 0) then return true end
        if isOpen("mail") and ((MAIL.open and MAIL.tab ~= "send") or MAIL.pick or MAIL.only or MAIL.tab == "send") then return true end
        if LOOT.on() then return true end
        if isOpen("bank") and (BANK.box or BANK.hand) then return true end
        if N.stableBox or N.petFrom or N.offer then return true end
        return false
    end
    function N.closeAim()
        if inCombat() then return N.petB end                 -- a fight: nothing changes (no attribute, no binding)
        if G.holder or N.bOwn() then return nil end
        local btn
        for _, slot in ipairs(ORDER) do
            if isOpen(slot) then btn = closeOf(slot); break end
        end
        if not btn then return nil end
        if not N.closeBtn then
            pcall(function()
                local b = CreateFrame("Button", "WowCompanionNpcClose", UIParent, "SecureActionButtonTemplate")
                b:SetAttribute("type", "click")
                -- (Dialogs d21: a binding click reaches a secure button on the press or the release, by the game's key-down option)
                b:RegisterForClicks("AnyDown", "AnyUp")
                b:HookScript("PostClick", function(_, _, down) if down ~= false then pcall(N.closeClicked) end end)
                N.closeBtn = b
                b:HookScript("PreClick", function(_, _, down) if down ~= false then N.closeAny = anyOpenByEvent() end end)
            end)
        end
        if not N.closeBtn then return nil end
        if N.closeAt ~= btn then
            if not pcall(function() N.closeBtn:SetAttribute("clickbutton", btn) end) then return nil end
            N.closeAt = btn
        end
        return "WowCompanionNpcClose"
    end
    -- what ACT.close did besides the game's call: the voice stops, B's time noted, the room told
    function N.closeClicked()
        if N.closeAny ~= false then pcall(function() N.spk.stop("close") end) end      -- (nothing was open: a line playing goes on)
        N.backAt = TN(function() return GetTime() end)
        emitSoon()
    end
end

local lastDirect = {}       -- key .. phase -> when the frame delivered it

local function padPress(key, down, via)
    if not N.holding then return end      -- (i202: a release pending in the fight left N.holding false: our still-bound keys do nothing)
    -- review of i161: the binding route's copy of the release that closed a loot window over a room (the frame's is in direct)
    if via ~= "frame" and N.resumeEaten(key, down) then return end
    local tag = key .. (down and "d" or "u")
    if via == "frame" then
        lastDirect[tag] = GetTime()
        if not N.frameSeen then
            N.frameSeen = true
            if not N.distrust then N.proofKeep(true) end      -- i203 (a session the watchdog distrusted proves nothing for the next)
            emitSoon()          -- whatever this key does: the next document hides the game's window
            guestHide()
        end
    elseif N.fight then
        -- v9: in a fight the room's keys come through the secure header's bindings (the frame is off)
    elseif lastDirect[tag] and GetTime() - lastDirect[tag] < 0.1 then
        return                  -- the same press, heard a second time through the binding
    elseif not down then
        -- i203: a RELEASE is no word on the frame. Its press was heard by the frame, or missed by it and judged right below as it went
        -- down, or never ours: the router's in a fight that has ended since (the frame was off, by design), the game's (B on its window's
        -- close button, the binding changed under the held key). Such a release dropped the proof: the hidden window came back on the top
        -- screen, the app forgot the proof too, and every room of the next login started without it. It still acts, as before
    elseif N.frameSeen or N.trusted then
        N.distrustNow("bind")   -- the frame did not hear this press: it may not hear the next A
    end
    if N.stale then return end      -- taken inside the opening event; the highlight is not built yet
    -- i148 (review of combat_nav; the user's decision 1, 2026-11-11: pop-ups in a fight "should be built on the bottom screen"): while
    -- the app shows a pop-up as its box in a fight, A and B are ITS (DialogView taps the button's own cell) - never also the room's B
    -- chain, the loot cursor's A or the window's leave: one press, one answer
    if N.fight and (key == "PAD1" or key == "PAD2") and type(WC.dialogs) == "table" and type(WC.dialogs.mirrored) == "function"
       and (TN(WC.dialogs.mirrored) or 0) > 0 then return end
    -- i167 (the user 2026-11-19: "if I press b to go back without entering a gold amount it breaks everything"): the app's keyboard closes
    -- on B's PRESS and taps "kbd off"; that tap can land before B's RELEASE, and the release then reached the window's own B chain
    -- (ahback: the item left the form, the cursor jumped) - one B, two steps back. A B pressed while the keyboard was up is the
    -- keyboard's to its release
    if key == "PAD2" and not G.holder then
        if down and N.kbd then N.kbdB = true
        elseif not down and N.kbdB then N.kbdB = nil; return end
    end
    if N.kbd and not G.holder then return end      -- 1.0.8: the app's keyboard has the presses (it reads the controller itself)
    if G.holder then
        -- capture v6: a key the guest asked for on both edges (not while a chord waits)
        if G.spec.both and G.spec.both[key] and not G.chord then
            pcall(G.spec.press, key, down and true or false)
            return
        end
        -- the guest: same timing as ours (a direction on the press, a face button on the release)
        if (PAD_DIR[key] ~= nil) ~= (down and true or false) then return end
        if G.chord then
            -- waiting for a chord: B gives up, the other seven do nothing
            if key == "PAD2" then
                local c = G.chord
                G.chord = nil
                if type(c.cancel) == "function" then pcall(c.cancel) end
            end
            return
        end
        pcall(G.spec.press, key)
        return
    end
    N.last, N.via = key, via
    local dir = PAD_DIR[key]
    if dir then
        if not down then return end
        if N.xHold then
            -- X held on a comparable item: the D-pad scrolls the expanded tooltip, the cursor stays
            if dir == "up" or dir == "down" then
                N.ts = (N.ts or 0) + ((dir == "down") and 1 or -1)
                N.td = (N.td or 0) + ((dir == "down") and 1 or -1)      -- i208: the D-pad's own count (the app reads the sticks itself)
            end
            N.n = N.n + 1
            emitSoon()
            return
        end
        local was = N.cur
        N.move(dir)
        if N.cur ~= was then
            N.ts = 0                            -- another item: its tooltip starts at the top
            N.tabLand(N.cur)                    -- a tab the cursor lands on opens (no A)
        end
    else
        if key == "PAD3" and N.VOICE_FIELD[tostring(N.cur or "")] and not G.holder then
            -- i161 VOICE (the user's pick 2026-11-16: X opens our own voice prompt): X on a words field opens it as A does, flagged
            -- for the app's voice page; before hold-X compare and the windows' own X (a words field is never an item)
            if down then return end
            navRun(N.cur .. " v")
        elseif key == "PAD3" and (N.xHold or (down and N.tipCmp)) then
            -- HOLD X TO COMPARE (user, 2026-09-30: "if the Item is comparable, it should show a button under the
            -- tooltip saying X to compare and then expand the tooltip when held, and then scroll up and down
            -- with the dpad or control stick and then it goes back to normal when not holding X")
            N.xHold = down or nil
            N.ts, N.td = 0, 0
        elseif key == "PAD3" and WINDOWS.loot and isOpen("loot") and not G.holder and not LOOT.full then
            if down then return end
            navRun("lootall")
        elseif (key == "PAD3" or key == "PAD4") and WINDOWS.bank and isOpen("bank") and not G.holder then
            if down then return end
            if key == "PAD3" then navRun("bkbox")
            else
                -- Y: the item under the cursor into the hand (nothing is sent to the game: A puts it down)
                local bag, sl = tostring(N.cur or ""):match("^bkslot (%-?%d+) (%d+)$")
                if bag and bankItem(tonumber(bag), tonumber(sl)) then BANK.hand = { tonumber(bag), tonumber(sl) } end
            end
        elseif key == "PAD1" and LOOT.QF.on and not G.holder and not (LOOT.QF.said and LOOT.QF.said.k ~= "still") then
            -- i176 QUEST LOG FULL: A HELD HOLD_SECONDS on a quest abandons it; shorter = the hint only. i188: it goes the moment the hold
            -- fills, A still held (LOOT.qfPad)
            LOOT.qfPad(down, function() return N.cur end, navRun)
        elseif key == "PAD1" and LOOT.on() and not G.holder then
            local t = TN(function() return GetTime() end) or 0
            if N.cur == "lootde" and not LOOT.rare then
                if not down then navRun("lootde") end       -- i182: A on the Disenchant button (on the release)
            elseif LOOT.rare then
                if not down then local r = LOOT.rare; navRun("lootdel " .. r.bag .. " " .. r.slot .. " " .. r.id .. " rare") end
            else
                -- A held HOLD_SECONDS on an item: the delete on the release, A's key-up (i193: never at the fill; LOOT.msPad)
                LOOT.msPad(down, function() return N.cur end, navRun)
            end
        elseif key == "PAD4" and isOpen("trade") and not G.holder then
            -- i138 (the user: "put the y glyph on the gold menu"): Y opens the gold stepper; in it, Y sets the amount as A does
            if down then return end
            navRun(N.trd.edit and "trademoney set" or "trademoney edit")
        elseif key == "PAD3" and isOpen("trade") and not G.holder then
            return                                   -- X is the secure Trade's binding (N.petX); in the stepper it does nothing
        elseif (key == "PAD3" or key == "PAD4") and isOpen("merchant") and not G.holder
               and tostring(N.cur or ""):match("^tab %a+$") then
            -- on the Buy / Sell / Buyback tabs (no item under the cursor, so no quantity and no compare): X = Repair All,
            -- Y = Sell Junk, the game's own one-call actions (user, 2026-10-01: "Y for sell all junk and X for repair all")
            if down then return end
            navRun((key == "PAD3") and "repair" or "junk")
        elseif key == "PAD3" and WINDOWS.mail and isOpen("mail") and MAIL.open and not G.holder then
            if down then return end
            navRun("mailall " .. MAIL.open)
        elseif key == "PAD3" and WINDOWS.mail and isOpen("mail") and MAIL.tab ~= "send" and not G.holder then
            -- i167: X on the inbox (no letter open) = Open All, as X in a letter is Take All; X again stops it
            if down then return end
            navRun("mailopenall")
        elseif key == "PAD4" and WINDOWS.mail and isOpen("mail") and MAIL.tab ~= "send" and not MAIL.open and not G.holder then
            -- i212: Y on a letter = only the letters with its item; Y again = every letter
            if down then return end
            local i = tostring(N.cur or ""):match("^mail (%d+)$")
            if i or MAIL.only then navRun("mailonly " .. (i or "pick")) end
        elseif key == "PAD3" and WINDOWS.stable and isOpen("stable") and not G.holder then
            if down then return end
            navRun("stablebox")
        elseif key == "PAD4" and WINDOWS.trainer and isOpen("trainer") and not G.holder and not trProfession() then
            if down then return end
            navRun("trspell")
        elseif (key == "PAD3" or key == "PAD4") and AH.tab == "sell" and AH.sell and isOpen("auction") then
            -- 1.0.9: the Sell tab's quantity, one step per press; i168: kept (the user: "keep x as the stack quantity"); i171 (the user's
            -- ruling 2026-11-19: "Y = minus, X = plus" - Y is the left face button on the Thor's Nintendo layout): Y less, X more
            if not down then return end
            navRun((key == "PAD3") and "ahsqty more" or "ahsqty less")
        elseif key == "PAD4" and isOpen("auction") and AH.tab == "browse" and not AH.key and not AH.filtersOpen and not G.holder then
            -- i179 (the user 12-02: "on the AH I want the Y glyph to be tied to the search bar instead of the reset button"): Y = the
            -- search box, the same press as a finger on it (the keyboard opens on the word); Reset keeps its button (a touch, or A on
            -- it). Y with the box already being typed does nothing (its typed words stay)
            if down then return end
            if N.kbd == "ahtext" then return end
            navRun("ahedit text")
        elseif (key == "PAD3" or key == "PAD4") and AH.key and isOpen("auction") then
            -- the auction house: a commodity's quantity (one step per press); a change cancels an armed purchase; i171: Y less, X more
            -- i210: held, by tens (AH.qtyKey)
            if not AH.qtyKey(key, down) then return end
        elseif key == "PAD4" and N.spk.said and isOpen("quest") and not G.holder then
            -- i207: Y on a quest page with a recording = Read aloud / Stop
            if down then return end
            navRun("spkpage")
        elseif key == "PAD3" or key == "PAD4" then
            -- the quantity: on the press, and the release ends a hold. Nothing here closes a
            -- window, so the release still comes to us.
            if not N.qtyKey(key, down) then return end
        else
            -- on the RELEASE, so that the game never sees a button-up whose press it did not see
            if down then return end
            if key == "PAD1" then N.act() elseif key == "PAD2" then N.back()
            elseif key == "PADBACK" and N.npcExtra.PADBACK and isOpen("trainer") then navRun("trmenu")
            elseif key == "PADFORWARD" and N.npcExtra.PADFORWARD and isOpen("auction") and AH.tab == "sell" and AH.sell then
                navRun("ahspost")           -- i168: Start = Post (press 1 the confirm, press 2 posts)
            elseif key == "PADBACK" and N.npcExtra.PADBACK and isOpen("auction") then
                local fc = AH.favCmd()      -- i172b: Select = the favourite star of the row under the cursor (or the item opened)
                if not fc then return end
                navRun(fc)
            elseif (key == "PADLSHOULDER" or key == "PADRSHOULDER") and N.npcExtra[key] and N.qt.open() and not N.qt.top then
                navRun("qtgo " .. ((key == "PADRSHOULDER") and "next" or "back"))
            elseif (key == "PADLSHOULDER" or key == "PADRSHOULDER") and N.npcExtra[key] and isOpen("bank") then
                navRun("bktab " .. ((key == "PADRSHOULDER") and "acct" or "char"))
            elseif (key == "PADLSHOULDER" or key == "PADRSHOULDER") and N.npcExtra[key] and isOpen("merchant") then
                -- the vendor's Buy / Sell / Buyback, one step that way (no wrap, as the game's tab indicators)
                local order, at = { "buy", "sell", "back" }, 1
                for k2, t in ipairs(order) do if t == (N.tab or "buy") then at = k2 end end
                local to = order[at + ((key == "PADRSHOULDER") and 1 or -1)]
                if not to then return end
                local onTabs = type(N.cur) == "string" and N.cur:match("^tab ") ~= nil
                N.tabLand("tab " .. to)
                if onTabs then N.cur = "tab " .. to end
            elseif (key == "PADLSHOULDER" or key == "PADRSHOULDER") and N.npcExtra[key] and isOpen("auction") then
                -- the auction house's tabs in the game's order, one step that way, no wrap (as the vendor's). i171 (the user 2026-11-19:
                -- "l and R in the auction house skips the sell tab"): it was Buy <-> Auctions only (R = owned, L = browse), Sell never visited
                local want = AH.tabStep(AH.tab, (key == "PADRSHOULDER") and 1 or -1)
                if want and AH.tab ~= want then navRun("ahtab " .. want) else return end
            elseif (key == "PADLSHOULDER" or key == "PADRSHOULDER") and N.npcExtra[key] and isOpen("mail") then
                -- f-mailbox-look: LB / RB switch Inbox and Send Mail (the bag list goes with the page it stood on)
                local want = (key == "PADRSHOULDER") and "send" or "inbox"
                if MAIL.tab ~= want then navRun("mailtab " .. want) else return end
            else return end
        end
    end
    N.n = N.n + 1
    emitSoon()
end

padSink:SetScript("OnClick", function(_, key, down) padPress(key, down, "bind") end)

-- A button with the modifiers the game applies to it, as the game writes a binding: "SHIFT-PADRSHOULDER".
-- The buttons that ARE the modifiers (the game's emulated Shift / Ctrl / Alt) give nil.
local function chordOf(button)
    for _, cv in ipairs({ "GamePadEmulateShift", "GamePadEmulateCtrl", "GamePadEmulateAlt" }) do
        if TS(function() return GetCVar(cv) end) == button then return nil end
    end
    local c = button
    if TB(function() return IsShiftKeyDown() end) then c = "SHIFT-" .. c end
    if TB(function() return IsControlKeyDown() end) then c = "CTRL-" .. c end
    if TB(function() return IsAltKeyDown() end) then c = "ALT-" .. c end
    return c
end

local HEARD_MAX = 24
N.passDown = {}             -- capture v15/16: keys of the eight whose press went to the game: { t = press time, told = passed sent }
-- Ours are consumed; everything else (shoulders, triggers, the sticks' clicks) goes on to the game,
-- unless a guest is waiting for a chord: then the next one is the chord, and the game does not get it.
local function direct(down)
    return function(self, button)
        if N.fight then
            -- CAPTURE v8, a room holding through a fight: every button stops here (pass-on was set OFF before the lockdown;
            -- SetPropagateKeyboardInput is BLOCKED in a fight, measured). The room's keys go to the room; B that the room
            -- leaves to the game (spec.back / pass) leaves the room instead, so B always gets the player out.
            if not (G.holder and type(button) == "string") then return end
            return              -- v9: the frame is off in a fight; nothing may act here
        end
        local mine = (PAD_SET[button] and N.holding and keeps(button))
                     or (N.holding and not G.holder and N.npcExtra[button])
                     or (N.holding and G.holder and G.spec and G.spec.extra and G.spec.extra[button]) or false
        -- capture v16 (Home, b90 / b91): a key whose PRESS went to the game (spec.back / pass) is marked. Its release, IF the
        -- frame hears it (it does not while an override binding owns the key: measured b91 23:15), is the game's too, and the
        -- guest is told once (unless backSync already told it, when the window that B closed hid first)
        local skipPassed = false
        if PAD_SET[button] then
            if down then N.passDown[button] = (not mine and G.holder) and { t = TN(function() return GetTime() end) or 0 } or nil
            elseif N.passDown[button] then
                skipPassed = N.passDown[button].told and true or false
                N.passDown[button] = nil
                mine = false
            end
            -- review of i161: the release of the B whose press closed the loot window over the room now resumed goes on as its press
            -- went (the game's, our secure close's), never to the room; a binding copy of it is the same press (lastDirect)
            if N.resumeEaten(button, down) then
                mine, skipPassed = false, true
                lastDirect[button .. "u"] = GetTime()
            end
        end
        local eaten = false
        if not mine and N.holding and type(button) == "string" then
            local chord = chordOf(button)
            if down and chord and not PAD_SET[button] and not N.heard[chord] and N.heardN < HEARD_MAX then
                -- read-only: WHICH other buttons the frame hears on this client, and with which modifiers
                N.heard[chord] = true
                N.heardN = N.heardN + 1
                emitSoon()
            end
            if PAD_SET[button] then
                -- one of the eight that this guest leaves to the game: not a chord, not listed.
                -- The guest is TOLD, on the release, so that it knows a window that closes now was
                -- closed by that key and not by the player walking away.
                if not down and not skipPassed and G.holder and type(G.spec.passed) == "function" then
                    pcall(G.spec.passed, button)
                end
            elseif G.eat == button and not down then
                G.eat, eaten = nil, true            -- the release of the chord's button
            elseif G.holder and G.chord and chord and down then
                local c = G.chord
                G.chord, G.eat, eaten = nil, button, true
                if type(c.done) == "function" then pcall(c.done, chord) end
            end
        end
        pcall(function() self:SetPropagateKeyboardInput(not (mine or eaten)) end)
        if mine then padPress(button, down, "frame") end
    end
end
pcall(function() padGrab:SetScript("OnGamePadButtonDown", direct(true)) end)
pcall(function() padGrab:SetScript("OnGamePadButtonUp", direct(false)) end)

-- THE RIGHT STICK scrolls the tooltip stack (user, 2026-09-30: "I want the right control stick to scroll the
-- tooltips up when this happens to be able to read it all"). Only while an NPC window holds the controller
-- (never for a guest, never in a fight: the hold is let go then). Up / down past half way = one step, then a
-- step every STICK_EVERY seconds while held; `nav.ts` counts the steps (the app scrolls by them). A new
-- tooltip starts at 0. The stick's other uses (the camera) are the game's again when the window closes.
local STICK_EVERY = 0.15
N.ts, N.tsKey, N.stickDir = 0, nil, 0
N.npcExtra = {}             -- keys beyond the eight that the open NPC window uses (the trainer's +)
local function stickStep(d)
    N.ts = (N.ts or 0) + d
    N.n = N.n + 1
    emitSoon()
end
-- Returns true = UNHANDLED: the game gets that stick (Blizzard's own inputBindingAxisListener does the same, in
-- blizzard_gamepadsharedutility/inputbindingstack/inputaxisbinding.lua). So the LEFT stick ("Movement") always walks,
-- even with an NPC window open, as in the game; only the right stick is kept, for the tooltip scroll.
-- i138 (the user on test15: "the right side with all of the items should scroll with the right stick, the left stick should also
-- cover the cursor"): in a TRADE the left stick is the D-pad (a step past half way, then one every TRADE_STICK_EVERY while held; the
-- character does not walk while it is), the right stick scrolls the bags (`nav.bs` counts its steps; the app scrolls by rows)
N.trd.STICK_EVERY = 0.18            -- (on N.trd: the file's main chunk is at Lua's 200-local limit)
N.trd.bs, N.trd.lDir = 0, nil
function N.trd.stick(stick, x, y)
    local left = stick:find("Left") or stick:find("Move")
    if left then
        local dir = nil
        if type(x) == "number" and type(y) == "number" then
            if math.abs(x) >= math.abs(y) then
                if x > 0.5 then dir = "right" elseif x < -0.5 then dir = "left" end
            else
                if y > 0.5 then dir = "up" elseif y < -0.5 then dir = "down" end
            end
        end
        if dir == N.trd.lDir then return false end
        N.trd.lDir = dir
        if not dir then return false end
        local function step() if N.trd.lDir == dir and N.holding and isOpen("trade") then N.move(dir); N.n = N.n + 1; emitSoon() end end
        step()
        local function again()
            if N.trd.lDir ~= dir or not N.holding then return end
            step()
            pcall(C_Timer.After, N.trd.STICK_EVERY, again)
        end
        pcall(C_Timer.After, N.trd.STICK_EVERY * 2, again)
        return false
    end
    local d = (type(y) == "number" and y > 0.5) and -1 or ((type(y) == "number" and y < -0.5) and 1 or 0)
    if d == N.stickDir then return false end
    N.stickDir = d
    if d == 0 then return false end
    local function bstep() N.trd.bs = N.trd.bs + d; N.n = N.n + 1; emitSoon() end
    bstep()
    local function again()
        if N.stickDir ~= d or not N.holding then return end
        bstep()
        pcall(C_Timer.After, STICK_EVERY, again)
    end
    pcall(C_Timer.After, STICK_EVERY * 2, again)
    return false
end
-- i208 (issue 759): X HELD TO COMPARE needs the thumb the right stick needs, so the LEFT stick scrolls then (the app reads it, read only) and
-- the character stands. It is taken only from rest and given back only at rest: the game keeps the last push it was told of, so a stick
-- taken or returned half way would leave the character running (or standing under a pushed stick). True = this event is the tooltip's.
N.LREST = 0.2
function N.leftForTip(x, y)
    local rest = type(x) == "number" and type(y) == "number" and math.abs(x) < N.LREST and math.abs(y) < N.LREST
    if N.lTaken and not N.xHold and (N.lRest or rest) then N.lTaken = nil end       -- X let go and the stick at rest (now, or before this push)
    if N.xHold and N.lRest ~= false and not rest then N.lTaken = true end
    N.lRest = rest
    return N.lTaken == true
end
local function onStick(_, stick, x, y)
    if not N.holding or G.holder then N.lTaken, N.lRest = nil, nil; return true end
    if type(stick) == "string" and isOpen("trade") then return N.trd.stick(stick, x, y) end
    if type(stick) == "string" and (stick:find("Left") or stick:find("Move")) then return not N.leftForTip(x, y) end
    if type(stick) ~= "string" or not (stick:find("Right") or stick:find("Camera") or stick:find("Look")) then return true end
    local d = (type(y) == "number" and y > 0.5) and -1 or ((type(y) == "number" and y < -0.5) and 1 or 0)
    if d == N.stickDir then return false end
    N.stickDir = d
    if d == 0 then return false end
    stickStep(d)
    local function again()
        if N.stickDir ~= d or not N.holding then return end
        stickStep(d)
        pcall(C_Timer.After, STICK_EVERY, again)
    end
    pcall(C_Timer.After, STICK_EVERY * 2, again)
    return false
end
pcall(function() padGrab:SetScript("OnGamePadStick", onStick) end)

-- i190 THE TOOLTIP'S STICK HOLD (feat/tooltip-scroll; the user, 2026-12-08: "I think that there should be a limit on Item tooltip size,
-- where the right stick needs to take over to scroll the whole thing", then "contextual, hold the camera if the tooltip calls for it").
-- A room's item tooltip taller than the app's cap scrolls by the right stick, read on the app's side (read only); without this the same
-- push turned the camera (a room never takes the sticks: the 09-30 ruling above). While such a tooltip shows, the app asks through Book
-- b107's fourth-page code 39 (then 1 = hold, 0 = let go) and the right stick is kept from the camera the way an NPC window keeps it
-- (onStick above): an invisible frame of ours with stick input on, its handler answering FALSE (handled) for the RIGHT stick only and
-- TRUE for the left, which still walks. EnableGamePadStick is a protected call: made once, out of a fight; after it only Show / Hide
-- (they work in fights). A LEASE: it lets go at the app's 0, and TTL s after the last 1 (the app says it again every 4 s while the
-- tooltip shows), so a lost 0 or a gone app never leaves the camera held. No binding, no CVar, nothing saved. Fields of N: the main
-- chunk is at Lua's 200-local limit.
N.tipHold = { TTL = 10, at = nil, f = nil, on = false, shown = false }
function N.tipHold.sync()
    local t = N.tipHold
    local now = TN(function() return GetTime() end) or 0
    if t.at and now - t.at > t.TTL then t.at = nil end
    local want = t.at ~= nil
    if want and not t.f and type(CreateFrame) == "function" then
        local ok, f = pcall(CreateFrame, "Frame", "WowCompanionTipStickCatch", UIParent)
        if ok and type(f) == "table" then
            t.f = f
            pcall(f.Hide, f)
            pcall(f.SetAllPoints, f, UIParent)
            pcall(f.EnableMouse, f, false)
            pcall(f.SetScript, f, "OnGamePadStick", function(_, stick)
                if type(stick) == "string" and (stick:find("Right") or stick:find("Camera") or stick:find("Look")) then return false end
                return true
            end)
        end
    end
    if want and t.f and not t.on and not inCombat() then
        local ok = pcall(t.f.EnableGamePadStick, t.f, true)
        local okE, en = pcall(t.f.IsGamePadStickEnabled, t.f)
        t.on = (ok and okE and en == true) and true or false
    end
    local show = (want and t.on) and true or false
    if show ~= t.shown and t.f then
        if show then pcall(t.f.Show, t.f) else pcall(t.f.Hide, t.f) end
        t.shown = show
    end
end
WC.tipStickHold = function(on)
    local t = N.tipHold
    t.at = (on == true) and (TN(function() return GetTime() end) or 0) or nil
    pcall(t.sync)
    if t.at and C_Timer and C_Timer.After then pcall(C_Timer.After, t.TTL + 0.1, function() pcall(t.sync) end) end
    return t.shown
end

-- /wci mode on|off   for the harness and the PC client; on the Thor the hub's layout tap does it
function ACT.mode(a)
    if a ~= "on" and a ~= "off" then return false, "on or off" end
    N.setMode(a == "on")
    return true
end

do
    local cf = CreateFrame("Frame")
    cf:SetScript("OnEvent", function(_, event)
        if event == "PLAYER_REGEN_DISABLED" then
            N.relDone("regen")              -- i202: (a fight's end never heard) a pending release cleared before the next fight's rules
            N.fightNow = true
            pcall(N.spk.shut)               -- i207: Spoken's compendium closes as a fight starts
            N.rearmRooms(true)              -- i203 (5): the rooms' open cells carry no action through the fight
            N.fightStartAt = TN(function() return GetTime() end) or 0     -- i202: see capture.take (a noFight take after this let-go)
            if N.bar.bound and pcall(function() ClearOverrideBindings(selOwner) end) then N.bar.bound = false end
            -- i161 (capture v21): a room suspended under its own loot window goes as before (lost "npc"); the loot window holds on
            if LOOT.ms == "craft" then LOOT.craftEnd("fight") end    -- i182: the craft's Make Space goes with the fight's start
            N.lootUnderDrop("npc")
            local who = G.holder
            -- i144 (combat_nav Step 2; the user's decision 1, 2026-11-11): every pull keeps what holds - a room whatever the Hub's
            -- NPC-windows bit (N.mode only says the companion is in charge of the GAME's windows: an "npc" hold needs it, a room does
            -- not); the hold armed again here before the lockdown (it was armed out of combat already). ONLY the game menu open gives
            -- the pad to the game (PadMap m134 keeps the router aside then): whatever holds lets go
            local ra = FIGHT_KEEP and N.routerArm()
            local menu = TB(function() return _G.GameMenuFrame:IsShown() end) == true
            local armed = ra and not menu and not (G.spec and G.spec.noFight) and (G.holder ~= nil or N.mode)
            N.fightMenu = menu or nil
            if menu and not N.gmHooked then
                -- the menu's own show / hide sends a document (insecure post-hooks on an unprotected window: nothing of the game's runs as ours)
                N.gmHooked = pcall(function()
                    _G.GameMenuFrame:HookScript("OnHide", function() emitSoon() end)
                    _G.GameMenuFrame:HookScript("OnShow", function() emitSoon() end)
                end)
            end
            if armed and N.holding and N.fightArm() then         -- a room OR an NPC window (item 10)
                -- CAPTURE v8 (user, 2026-10-01: "I don't want the game to take the controller at all, I want the room that
                -- I am in to flash red, and then going back home by what ever means, engages the combat transition"):
                -- the room KEEPS the controller through the fight. Before the lockdown: our bindings go (so they never sit
                -- over Spells' fight face, and nothing is left to clear in the fight), and the frame stops passing
                -- anything on. Only when the frame route is proven this session; otherwise today's release.
                pcall(function() ClearOverrideBindings(padOwner) end)
                pcall(function()
                    padGrab:EnableGamePadButton(false)
                    padGrab:EnableGamePadStick(false)
                    padGrab:SetPropagateKeyboardInput(true)
                    padGrab:Hide()
                end)
                N.stickOn = false
                N.routerMode("room")
                N.fight = "router"
                N.fightNo = 0
                emitSoon()
            else
                guestLost("combat")
                N.release("combat", who)         -- before the lockdown: the fight gets every button
            end
        elseif event == "UPDATE_BINDINGS" then
            -- v5: the Select listener, taken back if the game re-bound Select (bounded like the eight)
            if N.bar.bound and not inCombat() and N.bar.re < 40
               and TS(function() return GetBindingAction("PADBACK", true) end) ~= SEL_BIND then
                N.bar.re = N.bar.re + 1
                pcall(function() SetOverrideBindingClick(selOwner, true, "PADBACK", "WowCompanionInteractSel", "PADBACK") end)
            end
            -- somebody changed a binding: if it was the game taking a key of ours, take it back now,
            -- not at the next document. Our own change comes through here too and finds nothing to do.
            if N.holding then
                local before = N.lost
                if G.holder then N.reasserts = 0 end    -- the guest has no documents to bound it by
                N.check()
                if N.lost ~= before and not G.holder then emitSoon() end
            end
            return
        end
        if event == "PLAYER_REGEN_ENABLED" then
            N.relDone("regen")              -- i202: the release left pending in the fight: the bindings cleared now, once
            N.fightStartAt = nil
            N.fightMenu = nil
            N.fcFor = nil
            N.fightBackN = nil                  -- i146: the next fight's B asks count from 1 (the app's baseline resets with fightMode)
            N.fightHomeN, N.fightHomeWho = nil, nil   -- i151: the same for the rooms' B -> Home asks
            -- i147 (Step 5a): what the fight's leave left behind is the out-of-combat path's again: an NPC window held again (the bottom
            -- screen's, B closes it), anything else released (its alpha back) by the document this event sends
            local fb = N.fightBehind
            N.fightBehind = nil
            for _, e in ipairs(fb and fb.list or {}) do                         -- i203 (6): a room's, not an NPC window's; (11) both rooms'
                if e.id then N.leftAdd(e.id, { hide = e.hide }) end
            end
            N.fc = nil
            N.pend = nil
            N.npcLeft = nil
            if F.leave then pcall(function() F.leave:SetAttribute("type", nil) end) end
            N.routerMode(nil)
            if N.fight then
                -- v9: the room held to the fight's end: back to the frame + its bindings, as before the fight
                N.fight = nil
                -- i144 (combat_nav Step 2): an "npc" holder (a loot window held through the fight) gets its bindings and the grab
                -- back too (audit item 11), then N.check() takes back what the game re-bound meanwhile
                -- i148 (review of combat_nav, the user 2026-11-11: "If I am in combat and press B I should be able to fully navigate
                -- everything like normal"): the stray ENTER's "app" holder lives for the fight only (its press does nothing and nobody
                -- releases it out of combat): it goes here, never re-bound, so the controller is the game's again after the fight
                if N.holding and G.holder == "app" then
                    G.holder, G.spec, G.chord, G.eat, G.bnext = nil, nil, nil, nil, nil
                    N.release("closed", "app")
                end
                if N.holding then
                    for _, k in ipairs(PAD_KEYS) do padBind(k) end
                    for _, k in ipairs(extraKeys()) do padBind(k) end
                    pcall(function() padGrab:Show(); padGrab:EnableGamePadButton(true) end)
                    N.reasserts = 0
                    N.check()
                end
            end
            pcall(N.modeHeal, "regen")      -- i152: after the reset (a room mode written meanwhile never outlives the fight)
            N.fightNow = nil
            N.rearmRooms(true)              -- i203 (5)
        end
        emitSoon()              -- after the fight the open window takes them again, through sync()
    end)
    pcall(function() cf:RegisterEvent("PLAYER_REGEN_DISABLED") end)
    pcall(function() cf:RegisterEvent("PLAYER_REGEN_ENABLED") end)
    pcall(function() cf:RegisterEvent("UPDATE_BINDINGS") end)
end

-- ---------------------------------------------------------------- the shared capture
-- OWNER: the interact session. FROZEN 2026-09-28 (AGENT_LOG); bags is the first guest.
--   capture.take(id, spec) -> ok, why     spec.press(key)  PADDUP/DOWN/LEFT/RIGHT on the press,
--                                                          PAD1..PAD4 on the release
--                                         spec.hide = { names }   alpha 0 while held, once the
--                                                          capture is proven or trusted
--                                         spec.lost(why)   "combat" | "npc": we let go by ourselves
--   capture.release(id)
--   capture.state() -> { holder, proven, trusted, bad }    holder "npc" = the NPC windows
--   capture.chord(id, onChord, onCancel)  one shot: the next button that is not one of the eight,
--                                         as the game's chord string; B cancels
WC.interactMode = function() return N.mode end

-- defined here, where G and N are known; buildDoc() above calls it
WC.bnextOf = function()
    local dlg = type(WC.dialogs) == "table" and type(WC.dialogs.open) == "function" and WC.dialogs.open() or 0
    if N.qt.open() and not N.qt.top then return "back" end
    if G.holder then
        if dlg > 0 then return "back" end
        return G.bnext
    end
    if N.holding and N.mode then
        if dlg > 0 then return "back" end
        -- B steps back inside the window first wherever N.back does (the Home disc shows B, and a TOUCH on it closes the
        -- window, only when B would really go Home: the user, 2026-10-01, "Yes, everywhere it shows B")
        if N.cur == "go" then return "back" end
        if N.trMenu and isOpen("trainer") then return "back" end
        if isOpen("auction") and (AH.buy or AH.key or AH.tab ~= "browse" or AH.cancel or AH.fav or #AH.path > 0) then return "back" end
        if (MAIL.open or MAIL.only and MAIL.tab ~= "send") and isOpen("mail") then return "back" end
        if LOOT.on() then return "back" end
        if isOpen("bank") and (BANK.box or BANK.hand) then return "back" end
        if N.stableBox or N.petFrom then return "back" end
        return "home"
    end
    return nil
end
WC.interactPoke = function() emitSoon() end

-- v18: the doc's "b2": the guest's back (w) and what B is bound to now (b: that name, or "room" = the guest's own)
function N.capDoc(doc)
    -- i186: the pre-hides so far, the last one's end and whether one is on now (a Thor log tells whether the window was dark at once)
    if N.preN then doc.pre = { n = N.preN, e = N.preEnded, on = N.pre and N.pre.id or nil } end
    local sp = G.holder and G.spec
    if sp and sp.backWant then doc.b2 = { w = sp.backWant, b = sp.back or "room" } end
    -- i98 READ-ONLY PROBE (b94 Professions: SmartNavigation.lua:611, activeInfo nil on the next show): the game's controller
    -- navigation state, while a room holds or the game's navigation has any panel: sn = { a = the active panel's frame,
    -- n = how many panels, p = the first four }. Fields are only READ (never written: no taint).
    local sn = _G.SmartNavigation
    if type(sn) ~= "table" then return end
    local function nm(f)
        local n = type(f) == "table" and TS(function() return f:GetName() end)
        return n or "?"
    end
    local ai = T(function() return sn.activeInfo end)
    local ps = T(function() return sn.activePanels end)
    local n = type(ps) == "table" and #ps or 0
    if type(ai) ~= "table" and n == 0 and not G.holder then return end
    local list = {}
    for i = 1, math.min(n, 4) do
        local pi = ps[i]
        list[#list + 1] = type(pi) == "table" and nm(pi.frame) or "?"
    end
    doc.sn = { a = type(ai) == "table" and nm(ai.frame) or "-", n = n, p = list }
end

-- v14: B follows whether the guest's back closes a shown window now (bound to it, or the guest's own)
function N.backSync()
    local sp = G.holder and G.spec
    if not (sp and sp.backWant) or not N.holding or inCombat() then return end
    local pd = N.passDown.PAD2
    local now = TN(function() return GetTime() end) or 0
    if pd and now - (pd.t or 0) > 0.5 then N.passDown.PAD2, pd = nil, nil end      -- v16: a mark never outlives its press (0.5 s)
    local b = F.closes(sp.backWant, 0, sp.hide) and sp.backWant or nil
    if b == sp.back then return end
    local was = sp.back
    sp.back = b
    padBind("PAD2")
    -- v16: B pressed through the binding just closed the guest's window (the frame may never hear B's release while the binding
    -- owns it): the guest is told now, once, and the release (if heard) is the game's and tells nothing more
    if was and not b and pd and not pd.told then
        pd.told = true
        if type(sp.passed) == "function" then pcall(sp.passed, "PAD2") end
    end
end
-- the guest's windows (spec.hide) showing / hiding re-run it a frame later (a post-hook, once per window; nothing of theirs runs ours)
F.hooked = {}
function F.hookShow(hide)
    for _, name in ipairs(type(hide) == "table" and hide or {}) do
        local f = type(name) == "string" and _G[name]
        if type(f) == "table" and not F.hooked[name] then
            F.hooked[name] = true
            local later = function() C_Timer.After(0, function() N.backSync() end) end
            pcall(function() f:HookScript("OnShow", later); f:HookScript("OnHide", later) end)
        end
    end
end

-- v13: the holder-change listeners (WC.capture.onChange)
N.capListeners = {}
function N.capCheck()
    local can = N.canHide()                 -- i203 (5): the rooms' open cells follow it; (9) and an NPC window's hold
    if can ~= N.canWas then N.canWas = can; N.rearmRooms()
    elseif N.okWas ~= nil and WC.roomWindowOk() ~= N.okWas then N.rearmRooms("npc") end
    local k = tostring(G.holder or (N.holding and "npc") or "") .. "|" .. tostring(N.fight or "")
    if k == N.capKey then return end
    N.capKey = k
    for _, fn in ipairs(N.capListeners) do pcall(fn) end
    if not G.holder and not N.holding then N.freeTell() end                 -- i203
end

WC.interactStage = "cap"
WC.capture = {
    version = 26,                    -- v26 (i198): rolls(on) = a loot roll is open out of a fight: no holder's pass leaves A / B / X to the
                                     --      game (B = a click on the holder's leave when it closes a window, else the sink); state().pass
                                     --      says only the keys really left; a yielding take never pre-empts Home's bar cursor
                                     -- v25 (i197): spec.yield = any room's take pre-empts this holder (lost("taken")); a yielding take never
                                     --      displaces a waiter (refused "busy"); state().pass = the keys the holder leaves to the game
                                     -- v24 (i186): preHide(id, names, secs) = the game windows [names] dark NOW, before the guest [id]
                                     --      takes (a window the game opened that the room will show); back after [secs] without its
                                     --      take, at preHide(id, nil), or with the proof gone; the take's own spec.hide holds them after
                                     -- v23 (i182): space(id, req) = Make Space for the holder's craft, the holder suspended under it and
                                     --      resumed with spec.resumed("craft", res) ("room" / "back" / "de" / "fight")
                                     -- v22 (i181): spec.lootPass(auto) "own" = the holder shows ANY loot window itself (no pop-up, no late
                                     --      hand-over); capture.lootPop(id) hands that window to the ordinary pop-up (bags full)
                                     -- v21 (i161): spec.lootUnder() true = a loot window the room opened itself is shown OVER the room:
                                     --      the room is suspended under it and resumes when it closes (spec.resumed("loot")), not lost
                                     --      and spec.lootPass() true = the holder keeps the pad through an AUTO loot window (i161d)
                                     -- v20: spec.overlay: one level over a holding room; the room is suspended and resumed, not lost
                                     -- v19: spec.a (A = a click on that button, as back for B); spec.noFight (let go at a fight's start)
                                     -- v18: a back button counts while a guest window holding it shows; doc.b2 says B's binding
                                     -- v17: a back button the game hides (controller mode) counts while its window is visible
                                     -- v16: passed("PAD2") when B through spec.back hid the window (the release may never be heard)
                                     -- v15: a key's release follows its press (to the game, with passed) even if B was re-bound between
                                     -- v14: spec.back / spec.leave count only while a click on them closes a shown window
                                     -- v13: onChange(fn): called at once whenever the holder (or the fight's room mode) changes                    -- v10: the fight hold on the router; a take in a fight returns ok but PENDING (doc.enter)
                                     -- v11: a take refused "busy" / "npc" is QUEUED (ok; granted when the holder lets go)
    -- v22 (i181): the loot window the holder [id] keeps as its own ("own") to the ordinary pop-up (Make Space when the bags are full)
    lootPop = function(id)
        if type(id) ~= "string" or id == "" then return false, "bad id" end
        return N.lootPop(id)
    end,
    take = function(id, spec)
        if WC.gone == true then return false, "idle" end       -- i204: nobody shows a room after the goodbye
        if type(id) ~= "string" or id == "" or id == "npc" then return false, "bad id" end
        if type(spec) ~= "table" or type(spec.press) ~= "function" then return false, "bad spec" end
        -- version 2: `back` must name a button that exists; `pass` must name keys of the eight
        local back, pass = spec.back, nil
        if back ~= nil and (type(back) ~= "string" or type(_G[back]) ~= "table") then return false, "bad spec" end
        -- version 19: `a` names the button A clicks (like `back` for B): the dialogs' guest answers a pop-up the game did not
        -- give the controller's focus (the user, 2026-10-07: "All such pop-ups")
        local aBtn = spec.a
        if aBtn ~= nil and (type(aBtn) ~= "string" or type(_G[aBtn]) ~= "table") then return false, "bad spec" end
        -- version 9: `leave` names the button a leave clicks (the window's close), when it is not `back`
        local leave = spec.leave
        if leave ~= nil and (type(leave) ~= "string" or type(_G[leave]) ~= "table") then return false, "bad spec" end
        if spec.pass ~= nil then
            if type(spec.pass) ~= "table" then return false, "bad spec" end
            pass = {}
            for _, k in ipairs(spec.pass) do
                if not PAD_SET[k] then return false, "bad spec" end
                pass[k] = true
            end
        end
        -- version 4: `extra` names buttons beyond the eight, from EXTRA_OK
        local extra = nil
        if spec.extra ~= nil then
            if type(spec.extra) ~= "table" then return false, "bad spec" end
            extra = {}
            for _, k in ipairs(spec.extra) do
                if not EXTRA_OK[k] then return false, "bad spec" end
                extra[k] = true
            end
            if not next(extra) then extra = nil end
        end
        -- version 6 (Bags, 2026-09-30: "X tapped = More, X held = Compare"): `both` names keys of the eight whose PRESS
        -- and RELEASE both go to the guest, as press(key, true) / press(key, false); the rest keep today's timing.
        -- A list of names ({ "PAD3" }) or a set ({ PAD3 = true }).
        local both = nil
        if spec.both ~= nil then
            if type(spec.both) ~= "table" then return false, "bad spec" end
            both = {}
            for k, v in pairs(spec.both) do
                local name = (type(k) == "number") and v or (v == true and k) or nil
                if not PAD_SET[name] then return false, "bad spec" end
                both[name] = true
            end
            if not next(both) then both = nil end
        end
        if inCombat() then
            -- capture v10: in a fight a take is PENDING until the app taps the ENTER cell (doc.enter)
            local cspec = { press = spec.press, lost = spec.lost, hide = spec.hide, back = back and F.closes(back, 0, spec.hide) and back or nil,
                            backWant = back, leave = spec.leave, pass = pass, a = aBtn, noFight = spec.noFight == true or nil,
                            extra = extra, both = both, passed = type(spec.passed) == "function" and spec.passed or nil,
                            lootUnder = type(spec.lootUnder) == "function" and spec.lootUnder or nil,            -- v21
                            resumed = type(spec.resumed) == "function" and spec.resumed or nil,
                            lootPass = type(spec.lootPass) == "function" and spec.lootPass or nil }     -- v21 (review of i161): kept past the fight
            -- capture v12 (Home, 2026-10-06, the rooms consistency pass): HOME'S BAR CURSOR is PRE-EMPTED in a fight too, while the
            -- router is in room mode. Both reach the pad through the same sink, so it is only the holder that changes: no binding,
            -- no attribute, nothing protected (guestLost re-binds keys only out of a fight; SetAlpha and our own shields are free).
            -- i145 (combat_nav_design Step 3): ROOM TO ROOM IN A FIGHT IS AN IN-PLACE SWAP, for every guest holder (a room, a Home
            -- module, the bar, the stray ENTER's "app"): the new room holds at once and the old one is told lost("taken"). Nothing is
            -- written (the router stays in room mode), and the old room's game window stays hidden by alpha (no N.unhide mid-fight)
            if G.holder and G.holder ~= id and N.fight == "router" and N.holding then
                local old, ospec = G.holder, G.spec
                N.leftAdd(old, ospec, "taken")  -- i203 (6): dark through the fight as ever; after it the app closes it
                if N.lend == old then N.lend = nil end
                G.holder, G.spec, G.chord, G.eat, G.bnext = id, cspec, nil, nil, "home"
                if ospec and type(ospec.lost) == "function" then pcall(ospec.lost, "taken") end
                N.relN = N.relN + 1
                N.rel = { n = N.relN, by = "taken", who = old }
                if N.wait and N.wait.id == id then N.wait = nil end
                if N.pend and N.pend.id == id then N.pend = nil end
                N.takeAt = TN(function() return GetTime() end) or 0
                guestHide()
                emitSoon()
                return true
            end
            if (G.holder and G.holder ~= id) or (N.holding and not G.holder) then return N.queue(id, spec) end
            if not G.holder and not N.holding and N.wantEnter(id, cspec) then
                if type(spec.hide) == "table" then N.preHide(id, spec.hide, N.PRE_MAX_S) end      -- i203 (5): dark until the ENTER lands
                return true, "pending"      -- v10: ok, but NOT held until the app's ENTER tap lands
            end
            return false, "combat"
        end
        -- i202: out of the lockdown a release still pending from the fight is finished first (cleared), so this take binds after it
        N.relDone("take")
        -- i202: a take that must let go at a fight's start (spec.noFight) is refused in the moment between PLAYER_REGEN_DISABLED (this
        -- file let everything go there, before the lockdown) and the lockdown itself: the dialogs' rolls hold, re-taken by Dialogs' own
        -- handler of the same event, was then let go IN the lockdown at its next look - a ClearOverrideBindings the game blocks (734's
        -- battleground with loot rolls). Bounded (N.FIGHT_START_S) in case the lockdown or PLAYER_REGEN_ENABLED is never seen
        if spec.noFight == true and N.fightStartAt and (TN(function() return GetTime() end) or 0) - N.fightStartAt <= N.FIGHT_START_S then
            return false, "combat"
        end
        -- capture v7 (Home, 2026-10-01: the 08:57 race, the bar's free lost to padstray so a room's take hit a bar still
        -- holding): HOME'S BAR CURSOR ("pad:bar") is a transient picker that always closes when it picks, so a room's take
        -- PRE-EMPTS it: the bar is told "taken" and the room holds. Every other holder still answers "busy". Not in a fight
        -- (the take refused "combat" above).
        -- capture v20 (Quests / Home, 2026-10-09: Start opens the pause wheel over EVERY room): an OVERLAY take (spec.overlay) while
        -- a ROOM guest holds is granted at once and the room is SUSPENDED, not lost: no lost() / leave / back click, its hidden
        -- windows stay hidden, its extra keys give way. The overlay's release resumes it exactly as it was. One level only: under
        -- an NPC window or another overlay it is queued as before; in a fight (above) as before.
        if G.under and G.under.holder == id then
            G.under.retake = spec           -- the suspended room takes again: applied when it resumes
            guestHide()                     -- i203 (11): its window has just opened, under the wheel
            return true, "suspended"
        end
        local suspended = false
        if spec.overlay == true and G.holder and G.holder ~= id and not G.under and not (G.spec and G.spec.overlay) then
            G.under = { holder = G.holder, spec = G.spec, bnext = G.bnext, takeAt = N.takeAt }
            G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
            suspended = true
        end
        local preempted = false
        -- capture v9 (Home, 2026-10-01, uniform rooms): a take for a GAME WINDOW the game just opened (spec.window) pre-empts
        -- the room that holds, as the bar cursor always was: that room is told lost("taken") and the new one holds
        -- v25 (i197, review of Dialogs d40): a holder that YIELDS (the dialogs' rolls hold, which only keeps A / B / X from the game's
        -- hidden roll frame) is pre-empted the same way by any room's take: a room opened while rolls wait gets its keys at once; the
        -- rolls hold is told lost("taken") and queues behind the room (the room's own sink keeps A / B / X from the roll frame meanwhile)
        -- v26 (i198, review of i197): a YIELDING take never pre-empts Home's bar cursor either: the rolls hold queues behind the bar (before,
        -- its take at every Dialogs poll pushed the bar aside and the bar took again: the bar flapped open / closed while rolls were open)
        if G.holder and G.holder ~= id and ((G.holder == "pad:bar" and spec.yield ~= true) or spec.window or (G.spec and G.spec.yield and spec.yield ~= true)) then
            local old = G.holder
            guestLost("taken")
            N.relN = N.relN + 1
            N.rel = { n = N.relN, by = "taken", who = old }
            preempted = true
        end
        -- capture v11 (Home, 2026-10-02: Chat's free lost behind Bags' take left Bags on screen with nobody holding): a take that
        -- finds another holder is QUEUED, not refused. The latest requester wins (an earlier waiter is told lost("taken")); it is
        -- granted the moment the holder lets go (at the next document); its own release gives it up.
        if not suspended and ((G.holder and G.holder ~= id) or (not preempted and not G.holder and N.holding and N.lend ~= id)) then
            return N.queue(id, spec)
        end
        local again = G.holder == id
        local oldExtra = again and G.spec and G.spec.extra or nil
        if not N.holding then N.hold() end
        if not N.holding then return false, "no way in" end
        -- our own copy: the guest's table is not ours to change, and cannot change under us
        -- v14: B is bound to `back` only while a click on it would close a shown window (else B is the guest's own, relayed
        -- to press); N.backSync follows it at every document, so a window shown after the take gets its B then
        G.spec = { press = spec.press, lost = spec.lost, hide = spec.hide, back = back and F.closes(back, 0, spec.hide) and back or nil, backWant = back,
                   leave = leave, pass = pass, extra = extra, both = both, a = aBtn, noFight = spec.noFight == true or nil,
                   overlay = spec.overlay == true or nil, yield = spec.yield == true or nil,       -- v25
                   lootUnder = type(spec.lootUnder) == "function" and spec.lootUnder or nil,            -- v21
                   resumed = type(spec.resumed) == "function" and spec.resumed or nil,
                   passed = type(spec.passed) == "function" and spec.passed or nil,
                   lootPass = type(spec.lootPass) == "function" and spec.lootPass or nil }     -- v21 (i161)
        if back then F.hookShow(spec.hide) end
        G.holder, G.chord, G.eat = id, nil, nil
        if N.wait and N.wait.id == id then N.wait = nil end      -- v11: a waiter that got it another way waits no more
        if not again then N.takeAt = TN(function() return GetTime() end) or 0 end
        N.stickSync(false)      -- a room never takes the sticks: the character still moves
        N.selSync()             -- v5: the bar's Select listener stands aside before the guest's keys are bound
        if not again then G.bnext = "home" end
        N.stale = false
        emitSoon()          -- one document: the app learns that B now leads where the guest says
        for _, k in ipairs(PAD_KEYS) do padBind(k) end
        -- a take again replaces the extra list: what left it goes back to the game
        if oldExtra then
            for k in pairs(oldExtra) do
                if not (extra and extra[k]) then pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
            end
        end
        -- v20: the suspended room's extra keys give way to the overlay's
        if suspended and G.under.spec and G.under.spec.extra then
            for k in pairs(G.under.spec.extra) do
                if not (extra and extra[k]) then pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
            end
        end
        for _, k in ipairs(extraKeys()) do padBind(k) end
        -- the holder takes again: what left its list is visible again; all within this call, so nothing flashes
        if again then N.unhide() end
        guestHide()
        C_Timer.After(0, function() if N.backSync then N.backSync() end end)     -- v17: B checked again a frame later
        return true
    end,
    -- why: "B" when the player left with B (the app then shows Home); anything else, or nothing, is "guest"
    release = function(id, why)
        if N.pend and N.pend.id == id and id ~= nil then N.pend = nil; emitSoon(); return true end     -- a pending enter given up
        if N.wait and N.wait.id == id and id ~= nil then N.wait = nil; emitSoon(); return true end     -- v11: a queued take given up
        if G.under and G.under.holder == id and id ~= nil then
            -- v20: the suspended room lets go: dropped, its windows come back; the overlay carries on
            local wasLoot = G.under.loot
            N.leftAdd(id, G.under.spec, why)    -- i203 (6)
            N.leftAdd(id, G.under.retake, why)
            G.under = nil
            N.unhide()
            guestHide()
            -- v21 (i161): under the loot window nobody is a guest (guestHide does nothing): the loot window is dimmed again in this
            -- same call, so it never shows on the top screen while ours holds
            if wasLoot and not G.holder and N.holding and isOpen("loot") and (N.frameSeen or N.trusted) then N.hide({ loot = true }) end
            emitSoon()
            return true
        end
        if G.holder ~= id or id == nil then return false, "not the holder" end
        if G.under then
            -- v20: the overlay lets go (its B too): the suspended room RESUMES exactly as it was, told nothing. In a fight only the
            -- holder changes (nothing is bound there: the router routes by holder, as v12's swap)
            local u, ovExtra = G.under, G.spec and G.spec.extra
            G.under = nil
            G.holder, G.spec, G.chord, G.eat, G.bnext = u.holder, u.spec, nil, nil, u.bnext
            if N.holding and not N.fight and not inCombat() then
                for _, k in ipairs(PAD_KEYS) do padBind(k) end
                if ovExtra then
                    for k in pairs(ovExtra) do
                        if not (G.spec and G.spec.extra and G.spec.extra[k]) then pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
                    end
                end
                for _, k in ipairs(extraKeys()) do padBind(k) end
            end
            guestHide()
            N.relN = N.relN + 1
            N.rel = { n = N.relN, by = "resume", who = id, to = u.holder }     -- never "B": the app stays on the room
            emitSoon()
            if u.retake and not inCombat() then pcall(WC.capture.take, u.holder, u.retake) end
            return true
        end
        -- v10: in a fight only the secure leave button gives the pad back: the app taps doc.fightLeave
        -- i151 (the user, 2026-11-12: "ALL ROOMS SHOULD ALWAYS GO HOME WITH B EVEN IN COMBAT"): the holder letting go with B is the player's
        -- B at the room's top level (its sub-screens step back first, in the room's own code): the app is asked to go Home (doc.fightHome),
        -- and Home's LEAVE tap (PadOwnerSync) is what lets go. Insecure fields only: nothing protected in the lockdown
        if N.fight then
            if why == "B" and G.holder == id then
                N.fightHomeN, N.fightHomeWho = (N.fightHomeN or 0) + 1, id
                emitSoon()
            end
            return false, "tap leave"
        end
        if N.lend == id then
            N.lend = nil
            if why == "trainer" and isOpen("trainer") and N.holding and not inCombat() then
                -- back to the trainer WITHOUT letting go (no flash of its window on the top screen): the keys are
                -- the trainer's again at once, the guest's extra keys go back to the game
                local spec = G.spec
                G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
                for _, k in ipairs(PAD_KEYS) do padBind(k) end
                if spec and spec.extra then
                    for k in pairs(spec.extra) do pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
                end
                N.stickSync(true)
                N.relN = N.relN + 1
                N.rel = { n = N.relN, by = "trainer", who = id }
                emitSoon()
                return true
            end
            if why == "trainer" then why = "B" end      -- the trainer closed meanwhile: as B, Home
        end
        N.leftAdd(id, G.spec, why)              -- i203 (6): the room lets go with its window still open
        G.holder, G.spec, G.chord, G.eat = nil, nil, nil, nil
        N.release(PS(why) or "guest", id)
        emitSoon()          -- one document, so that the app learns why the controller came back
        return true
    end,
    -- version 26 (i198): Dialogs says whether a loot roll is open out of a fight (with the companion in charge): while it is, no
    -- holder's pass leaves A / B / X to the game (N.rollKept); the holder's keys are bound again when that changes (out of a fight)
    rolls = function(on)
        on = on == true
        if (N.rollsOpen == true) == on then return true end
        N.rollsOpen = on
        if G.holder and N.holding and not N.fight and not inCombat() then
            for _, k in ipairs(PAD_KEYS) do padBind(k) end
        end
        emitSoon()
        return true
    end,
    -- version 2: change, while holding, which of the eight go to the game untouched ({} = none).
    -- For a guest whose B is its own inside a menu and the game's own at the top level.
    pass = function(id, keys)
        if G.holder ~= id or id == nil then return false, "not the holder" end
        if type(keys) ~= "table" then return false, "bad spec" end
        if inCombat() then return false, "combat" end
        local pass = {}
        for _, k in ipairs(keys) do
            if not PAD_SET[k] then return false, "bad spec" end
            pass[k] = true
        end
        G.spec.pass = next(pass) and pass or nil
        for _, k in ipairs(PAD_KEYS) do padBind(k) end
        return true
    end,
    -- version 4: change, while holding, which buttons beyond the eight are the guest's ({} = none).
    -- Delivered to spec.press(key) on the release, like the face buttons; kept from the game while
    -- listed; given back to the game when they leave the list, at release and in combat.
    extra = function(id, keys)
        if G.holder ~= id or id == nil then return false, "not the holder" end
        if type(keys) ~= "table" then return false, "bad spec" end
        local extra = {}
        for _, k in ipairs(keys) do
            if not EXTRA_OK[k] then return false, "bad spec" end
            extra[k] = true
        end
        if inCombat() then return false, "combat" end
        local old = G.spec.extra or {}
        G.spec.extra = next(extra) and extra or nil
        for k in pairs(old) do
            if not extra[k] then pcall(function() SetOverrideBinding(padOwner, true, k, nil) end) end
        end
        for _, k in ipairs(extraKeys()) do padBind(k) end
        return true
    end,
    -- version 23 (i182): Make Space for the holder's craft (LOOT.craftFirst); true = it is up and the holder is suspended under it
    space = function(id, req)
        return LOOT.craftFirst(id, req)
    end,
    -- i203 (6): does the capture keep the game's window [name] dark now (the holder's, a suspended room's, a pre-hidden or a left one)?
    isDark = function(name)
        local f = type(name) == "string" and _G[name]
        return type(f) == "table" and hidden[f] ~= nil and N.canHide() and (N.left[name] ~= nil or N.winOwned(name)) or false
    end,
    -- version 24 (i186): see N.preHide
    preHide = function(id, names, secs, own)
        return N.preHide(id, names, secs, own)
    end,
    state = function()
        return { holder = G.holder or (N.holding and "npc") or nil, proven = N.frameSeen or false,
                 combat = (N.fight and G.holder) and true or nil, fightN = (N.fight and G.holder) and (N.fightNo or 0) or nil,
                 trusted = N.trusted or false, bad = N.distrust,
                 under = G.under and G.under.holder or nil,        -- v20: the room suspended under an overlay
                 -- v25 (i197): the keys the holder leaves to the game ({ PAD2 = true } ...; nil = none)
                 -- v26: the keys really left to the game (a roll open out of a fight keeps A / B / X: N.rollKept)
                 pass = (G.holder and G.spec and G.spec.pass) and (function() local o = {}; for k in pairs(G.spec.pass) do if not N.rollKept(k) then o[k] = true end end; return next(o) and o or nil end)() or nil }
    end,
    -- version 3: where the guest's next B leads, "home" or "back" (a menu open, an item picked);
    -- the guest calls it whenever that changes. The app shows B on the Home button for "home".
    bnext = function(id, where)
        if G.holder ~= id or id == nil then return false, "not the holder" end
        if where ~= "home" and where ~= "back" then return false, "bad spec" end
        if G.bnext ~= where then
            G.bnext = where
            emitSoon()
        end
        return true
    end,
    -- version 8: the room refused an action because of the fight ("in combat"): Home pulses the red flash once
    refused = function(id)
        if G.holder ~= id or id == nil then return false, "not the holder" end
        if not N.fight then return false, "no fight" end
        N.fightNo = (N.fightNo or 0) + 1
        emitSoon()
        return true
    end,
    -- version 13 (Spells, 2026-10-06, the rooms consistency pass): fn() is called (pcall'd, no arguments: read state())
    -- right after anything changes state().holder or the fight's room mode, so a key owner can re-check at once
    onChange = function(fn)
        if type(fn) ~= "function" then return false, "bad spec" end
        N.capListeners[#N.capListeners + 1] = fn
        return true
    end,
    chord = function(id, onChord, onCancel)
        if G.holder ~= id or id == nil then return false, "not the holder" end
        if type(onChord) ~= "function" then return false, "bad spec" end
        G.chord = { done = onChord, cancel = onCancel }
        return true
    end,
}

-- The companion says it is in charge through the hub's ONE layout tap (Hub.lua): element
-- "dialogs" hidden = the companion shows the NPC windows and the controller drives them there.
if type(WC.hub) == "table" and type(WC.hub.element) == "function" then
    pcall(WC.hub.element, "dialogs", {
        hide = function() return N.setMode(true) end,
        show = function() return N.setMode(false) end,
        hidden = function() return N.mode end,
        combatOk = true,        -- in combat only the flag changes; the buttons wait for the fight to end
    })
end
-- i204 THE GOODBYE (Safety dr2, out of a fight; Hub has set the mode off). The proof goes from this session's flags, not from the kept
-- one: N.helloProof has it back at the next hello. The rooms are told "B" (the player left), the one word none of them takes again after
if type(WC.onBye) == "function" then pcall(WC.onBye, function()
    if N.mode then N.setMode(false) end
    N.trusted, N.frameSeen = false, false
    N.bar.want, N.lend, N.pend, N.pre, N.left = false, nil, nil, nil, {}
    N.tipHold.at = nil
    pcall(N.tipHold.sync)
    if N.qt.on() then pcall(ACT.qtmode, "off") end
    local w, u = N.wait, G.under
    N.wait, G.under = nil, nil
    if G.holder then guestLost("B") end
    for _, sp in ipairs({ u and u.spec or false, w and w.spec or false }) do
        if type(sp) == "table" and type(sp.lost) == "function" then pcall(sp.lost, "B") end
    end
    N.release("gone", "npc")
    N.unhide()
    N.selSync()
    emitSoon()
end) end

-- ---------------------------------------------------------------- the tap pad rows
if WC.pad and type(WC.pad.op) == "function" then
    local function viaPad(key)
        quiet = true
        -- an unknown column arrives as key == nil: a tap on a cell nothing is assigned to
        if type(key) ~= "string" then ack("?", false, "nothing on that cell")
        else pcall(dispatch, key) end
        quiet = false
    end
    for _, ns in ipairs(NS) do pcall(WC.pad.op, ns, ns, viaPad) end
    N.spk.tap = viaPad
    -- the quantity row never changes: column k-1 is "k purchases", claimed once and kept
    if pcall(WC.pad.op, "iqty", "iqty", viaPad) and type(WC.pad.slotFor) == "function" then
        for k = 1, QTY_MAX do pcall(WC.pad.slotFor, "iqty", "qty " .. k) end
    end
    -- a new UI scale moves every cell: re-publish the geometry at once, not at the next change
    if type(WC.pad.onLayout) == "function" then
        WC.pad.onLayout(function() if lastJson ~= nil then emitSoon() end end)
    end
end

SLASH_WCI1 = "/wci"
SlashCmdList["WCI"] = function(arg)
    arg = (arg or ""):lower():gsub("^%s+", ""):gsub("%s+$", "")
    if arg == "" then
        emitNow(true)
        say("interact " .. IV .. "  gossip=" .. tostring(isOpen("gossip")) ..
            " quest=" .. tostring(isOpen("quest")) .. " merchant=" .. tostring(isOpen("merchant")))
        return
    end
    dispatch(arg)
end

-- i153 (#183): the last line ran (see WC.interactStage at the top)
WC.interactStage = "end"
WC.interactIV = IV
