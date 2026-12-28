-- WowCompanionQuests / Quests.lua
-- The QUESTS room: the whole quest log, with objective progress, on the bottom screen.
--
-- WHY A SEPARATE ADDON FOLDER. Several sessions work on WowCompanion in parallel and each pushes
-- its own files to the Thor. Living in its own folder means this feed never has to touch the
-- shared .toc or Core.lua, and a push of it can never overwrite anyone else's file. It uses the
-- core addon's safety kernel and sink (## Dependencies guarantees load order).
--
-- WHAT IT SENDS: one {"type":"quests"} document, only when the log actually changed. Killing a
-- kobold costs one flush; standing still costs nothing. It also rides the core addon's 15 s
-- heartbeat for free (see the snapshot hook at the bottom), which is how the app gets the list
-- back after the log rotates.
--
-- DISTANCE IS DELIBERATELY NOT IN THE CHANGE TEST. It changes with every step, so including it
-- would turn an event-driven feed into a per-step one. The app computes live distance itself
-- from the position stream it already gets; `dist` here is only a fallback for quests whose
-- objective is on another map.
--
-- Every value goes through S()/SN() (the T* wrappers below), so nothing raw is ever
-- concatenated, and secrecy on this build cannot silently kill the whole line.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.S) ~= "function" or type(WC.send) ~= "function" then return end
local S, SN, CALL = WC.S, WC.SN, WC.CALL

local QV = "q88"    -- bump on every change; q87 READ ALOUD (2026-12-23; the owner's pick after a player asked for "a button to read out quests from the quest log"): each quest of the list says whether Spoken has a recording of it (spk 1; 2 = it is speaking), pfocus column 33 reads the picked quest or stops it (WC.spk); columns 34 / 35 are Interact's (Spoken's compendium, the NPC's page: WC.spkTap); q86 THE MAP'S NODES BY OBJECT ID (2026-12-21, found on issue 742; the owner's pick "Small finds"): herbs, ore, mailboxes, forges and anvils are asked from QuestieDB by id, our English names kept as the second way (its name index is in the client's language: a game in another language had none of them), and Forever's own nodes are on the list (the starting zones' Poor Copper Vein, Stunted Silverleaf, Wilted Peacebloom, Teldrassil's ambers, Hyjal's three); and QuestieDB's spots are taken as they are: its Forever data is already in this game's map percentages, our EraToForever moved every spot in Stormwind, Mulgore, Redridge and the Eastern Plaguelands once more (by 110 to 450 yards); read only as before; q85 THE ONE DUNGEON JOURNAL (feat/dungeon-journal; the user, 2026-12-10: "also it needs their pictures- same thing in the journal tab- which should be named dungeon journal, everything in there needs a facelift its missing boss pictures and icons"): WC.djt also goes out while the map guest is taken (the Map room's Dungeons button opens the same Dungeon Journal), its header rows carry the dungeon's icon file id, its boss rows the boss's npc id, its portrait picture's path inside the AddOns folder (the journal's own baked portrait, read by the app from the player's install) and an icon file id, its item rows their icon file ids; still read only; q84 THE DUNGEON JOURNAL TAB (feat/dj-pad; the user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"; picks: Boss loot, Dungeon quests, Current dungeon first, Mirror DJ's own tabs): WC.djt below - while the quests room shows and the DungeonJournal add-on is loaded, {"type":"djt"} (its dungeons, the current one, its page buttons' words) and one {"type":"djtd"} per dungeon (bosses and drops, quests and rewards, a quest's map spot), read at runtime from the player's own install, nothing of it shipped; its items' tooltips as qrtip on the app's ask (WC.djt.tips); read only; q83 THE QUESTIE TAB (feat/questie-tab; the user, 2026-12-08: "I want to add a tab to the quests room for questie where I can veiw the quest chains and my complete quests and stuff."; their picks, all four: Quest chains, Completed quests, Available here, Zone progress): WC.qie below - while the quests room shows (the quests guest is held) and QuestieDB is loaded, the tab's documents: {"type":"qie"} (zone progress, the completed list's and the chains' page counts), {"type":"qiedone"} pages (this character's completed quests, C_QuestLog.GetAllCompletedQuestIDs) and {"type":"qiechain"} pages (the chains of the log's, the map's available and the completed quests, QuestieDB's preQuestSingle / preQuestGroup / nextQuestInChain), built in slices (sliced, calm) and sent one page a frame; the background index also keeps each quest's zone, prerequisites and whether this character can take it (WC.qie.seen); qdbavail's entries name their giver (gn); read only: no cell, no row, no CVar / binding / macro, nothing saved; q82 q82 THE DUNGEON ATLAS BACK (test 1613; the user's words: "Start the atlas", after they picked "Rework the atlas so those names are read from the player's own game files at runtime"): feat/dungeon-atlas's q77 (the qdbdq dungeon quests) is back, its dungeons now QuestieDB's own zone ids (Map.lua dg2's WC.dungeon.AREAS, a set: no map id); q81 (1610 without the atlas) and q79 (feat/quest-item-status) as their notes say
--   q79 EVERY QUEST ITEM SAYS WHERE IT STANDS (feat/quest-item-status; the user, 2026-12-08, on test 1609: "I have a bunch of quest Items that don't have a quest name listed. Does that mean there's no quest active for it? Can we make that more clear somehow?"): WC.questsForItem now answers a status too (its second value: "log" / "start" / "notlog" / "done" / "none"; Bags sends it as the row's qst) and its list says more: the quest the item begins is listed even when it is in the log (ws = "log") or already done (ws = "done"), marked st; with QuestieDB installed and no quest of the log matched, the item's relatedQuests out of the log are listed (nl, up to QFI_NOTLOG_MAX, each dn when C_QuestLog.IsQuestFlaggedCompleted says done, the title the game's else QuestieDB's); nothing known at all = "none" (the app's grey "No quest in your log uses this"), never claimed in a fight (no tooltip read there: no status); read only, cached per quest-log change as q77; no cell, no row, no CVar / binding / macro; q78 THE 1609 TEST BUILD MERGE: fix/player-menu-move and feat/bags-trash each took q77; both kept, their notes below
--   q77 THE LEADER'S UNINVITE / PROMOTE ON SECURE CELLS (fix/player-menu-move; the user, 2026-12-07: "I tried to remove someone from the group and promote someone in the context menu and it didnt work when I was the leader"): the player menu's Uninvite and Promote to Leader were plain calls from our tap's handler (C_PartyInfo.UninviteUnit / UninviteUnit with the full name, the bare global PromoteToLeader(unit)); they now run as the game's own unit menu runs them, from a secure click: pfocus grows to 33 cells (col 31 Uninvite, col 32 Promote; no new pad row), at rest with no action; the cell's PreClick, out of combat only, writes type "macro" with the game's own slash command for the menu's player (the /uninvite of GetUnitName(unit, true), the /promote of the unit), checked against the GUID the menu was read for; the PostClick empties the cell, answers pmenurun (who, or "Not in combat" / "Menu changed") and reads the menu again; the entries still ask first (cf) and are greyed in a fight ("Not in combat"); an assistant's promote is not this entry; no macro saved, no binding, no CVar; q76 THE PLAYER'S OWN PICK IS TOLD (issue 650, the user's ruling 2026-12-02 "Manual track wins": when the player tracks / focuses a quest themselves, Polestar's focus sync stops re-pushing its step until the Polestar row is picked again): a change of the game's focus that no code of ours made (no super-track tag of ours) and that q73 counts as the player's (a quest just tracked as Manual, or no quest event near it) goes into the quests document as pk = {q, n}; a report only, nothing set or tapped; no cell, no row, no CVar / binding / macro; q75 THE PLAYER'S TRACKING WINS (issue 650, 1.0.45: "unable to keep a quest tracked longer than a few moments"; tracking from the game's quest log "does nothing", from the Map view it "reverts back to zero quests tracked"): OPS.watch puts a MANUAL watch on (AddQuestWatch(id, Enum.QuestWatchType.Manual), as the game's own Track; the bare call made an Automatic one, the kind the game takes back by itself; a build refusing the type gets the plain call); q73's hold no longer takes a tracker change (QUEST_WATCH_LIST_CHANGED) for the game's auto-track, and a focus that moves to a quest the player just tracked (added, Manual) is the player's own choice: the hold ends, nothing is set back over it; q72's unfocus on the GAME's untrack acts only when the quest's watch at the last look was Manual (the player's own), never when the game took an Automatic watch back; no cell, no row, no CVar / binding / macro; q74 THE int/1549 TAG (test build 1549): q73's file exactly as fix/untrack-unfocus wrote it, one tag above every branch's; no code changed; q73 THE PICK STAYS THE FOCUS (the user, 2026-11-30: "For some reason my game is struggling with focusing the quests that I am trying to focus"): the game super-tracks a quest on its own on an objective update or an accept (PolestarFocusSync's note), so the app's pick jumped back; the quest the app made the focus (OPS.track, any room, the default push, the Polestar sync) is kept: a change of the game's focus to ANOTHER quest that comes within KEEP_LOG_S of a quest event (QUEST_LOG_UPDATE, QUEST_ACCEPTED, QUEST_WATCH_LIST_CHANGED, QUEST_TURNED_IN, QUEST_REMOVED, UNIT_QUEST_LOG_CHANGED) is the game's and the pick is set again (checked KEEP_AFTER_S after the change), at most KEEP_MAX times a minute; a change with no quest event near it is the player's own (a click in the game) and ends the hold, as do an unfocus, an untrack, a quest out of the log; never a change to none (a turn-in's order), never while a route pin of ours stands (Map.lua owns those flips) or the player's own pin is tracked; WC.focusKeep is read only by the tests; no cell, no row, no CVar / binding / macro; q72 UNTRACKING THE FOCUSED QUEST UNFOCUSES IT (the user, 2026-11-30: "When untracking a quest it shiuld not remain focused."): an unwatch of the quest the game super-tracks (the app's X / Untrack from Home, the Map room, the Quests room: OPS.unwatch; or the game itself: QUEST_WATCH_LIST_CHANGED) clears the game's focus too, and a route pin of ours standing for that quest goes without giving the quest its super-track back (WC.routeWp.clear(false): its saved copy goes with it, so a reload or a crash brings nothing back); the compass, the route and the app follow the game's focus, so all of them let go at once; the app's default focus then picks the next tracked quest. Never a pin of the player's own, never the app's custom pin (Map.lua cpin, no super-track), never a quest that left the log; the unwatch answer carries unf = 1 when it did; no cell, no row, no CVar / binding / macro; q71 SELECT STAYS OFF THE GAME UNDER THE PAUSE WHEEL (feat/exit-now, the user 2026-11-24: the pause wheel's power button on Select / Minus, Edit on X; the branch changed this file without a bump, numbered in the 1528 test build): the radial guest's extra keys gain PADBACK, so Select never reaches the game while the pause or consumables wheel holds (X, a face button, is held already); nothing else changed; q70 THE WHEEL'S CONFIRMED RUNS LAND (the user on test 1505: Abandon Pet "Nothing after Yes"; the log: "ask Release: yes", party:35, qact:26 qact:26, then no answer at all): a run id goes in as two base-8 digit taps (33 - digit), and an id whose two digits are the SAME (0, 9, 18, 27, 36, 45, 54, 63 = Abandon Pet's 7,7) taps one cell twice; TapPad's REPEAT guard (pad5b, 0.25 s: the tap's own second press) dropped the second, so the run never started and nothing answered. The app now spaces such a pair (PlayerMenu.RUN_GAP_MS); here a first digit that waits in vain answers "Tap lost" (RUN_WAIT), a pair split by a new menu read answers "Menu changed" (never another entry), and Abandon Pet (63) is resolved again AT THE RUN from the pet out now and the pet the menu named (name + GUID, kept past a re-read for ABANDON_TTL), checked again (no fight, the same pet, still abandonable), every refusal answered ("In combat", "No pet", "Another pet", "Cannot abandon", "Menu gone"); the app shows the reason; q69 THE PET'S RENAME (the user on test 1502: "renaming my pet is still grayed out"): the game's own Rename entry on the pet's menu had no run here (WC.pmenu.actFor had no rename, so the row went greyed: not the game's state, not a protected call); it now runs: a hunter's pet the game lets rename (the menu's CanShow = PetCanBeAbandoned(), and PetCanBeRenamed() where this build has it), out of combat, opens Chat's borrowed field (WC.chatField, chat22) with the pet's name, max 12 (RENAME_PET's maxLetters); the app's keyboard types it and Done hands it here, where the name goes to C_PetInfo.PetRename(name) as the game's PETRENAMECONFIRM OnAccept does (PetRename() on a build without it), after the same checks again (no fight, the same pet by GUID, still renameable); never StaticPopup_Show("RENAME_PET") or any menu code; a pet the game will not rename (already renamed) or a fight greys the row with its reason (`wy`: "Can't rename this pet" / "Not in combat"); run id 62 (RENAME_OFF, fixed: the two base-8 digits reach 63 at most, so the menu's own entries now stop at 61) closes the field (the app's B); the field closes itself after RENAME_TTL; the app asks every `cf` entry (Abandon Pet, Uninvite, Promote) in its own Yes / No pop-up now (nothing here changed for it); q68 q68 ABANDON PET (the user, 2026-11-19: "I dont have a way to permanently abandon a pet"): the pet's wheels (Party mode's pet slot, the target wheel on your pet) gain Abandon Pet next to Dismiss Pet - a hunter's pet only (the game's own test for its PET menu entry: PetCanBeAbandoned() and PetHasActionBar(), the player a HUNTER), never a taming quest's beast or a demon; it does what the game's RELEASE_PET popup does on OK: C_PetInfo.PetAbandon() (PetAbandon() on a build without it), NOT protected in this client (PetInfoDocumentation: no IsProtectedFunction / HasRestrictions), so a plain call from our run, never Blizzard's popup or menu code; the app asks first (cf "Abandon <name>? Permanent.", A again = yes, B = no); refused in a fight (the row greyed and the run refuses), and the run refuses when the pet out is not the one the menu named (its name and GUID); its run id is FIXED (63, WC.pmenu.ABANDON_ID: the game's entries take 0..62), so a stale id from an older menu can never land on it; the game's own greyed Abandon entry hidden on the pet's menu (ours leads); no cell, no row, no CVar / binding / macro; q67 THE 1489 TEST BUILD MERGE: fix/bugs-b's q66 (Dismiss Pet for any live pet, #461) and fix/target-invite's q66 (Invite / Whisper / Add Friend by the game's full Name-Realm, here q66b), both kept; q66 DISMISS FOR ANY PET (#461, the player on 1.0.32: "when doing quest to obtain pet for hunter i cant dismiss pet or remove bear from me. only was i was able to remove boar and cat was to die an reset ui"; the user approved the fix 2026-11-18 for test build 1489): a Taming the Beast quest's beast is a temporary pet and a low-level hunter does not know Dismiss Pet (2641), so q56's Dismiss row (shown only with the spell known) and q61's hidden game Dismiss left no way to let it go; the pet's wheel now offers Dismiss Pet for ANY live pet out (as the game's own pet frame does: a warlock's demon too), and pfocus col 6 is the game's own secure /petdismiss (the game picks: the Dismiss Pet spell for a pet that can be abandoned, else its plain dismiss) instead of "/cast Dismiss Pet"; no new cell, no new row; q66b THE TARGET WHEEL'S INVITE BY THE FULL NAME (the user, 2026-11-18: "inviting other players from the wheel is not working"; the log: "pick Invite" -> "menu run: done", no invite): the run called C_PartyInfo.InviteUnit with UnitName's bare name (the realm dropped), so another realm's player was never found; Invite / Uninvite / Add Friend / Whisper now pass the name the game's own /invite uses (GetUnitName(unit, true): "Name-Realm" for another realm, "Name" for yours), read at the pick, and the run's answer says whom (`to`); the menu document carries that full name too (`fnm`, read with the menu) so the app's Whisper opens the Chat room to Name-Realm (the Chat room's own name rules decide, else the bare nm); q65 THE QUEST ITEM BY TAP (the user, 2026-11-17: "make the quest item usable by tap out of combat"): pfocus grows one cell (col 30, no new pad row); the app taps the quest's qpick column then it, and the cell's PreClick - out of combat only - sets type "item" / item "item:<id>" (the quest's item, the tracker's read, in the bags) on our own secure button for that one click, its PostClick empties it again; in a fight nothing is touched or used ("In combat"); no macro, no binding, never UseQuestLogSpecialItem from add-on code; questack "useitem"; q64 THE QUEST'S ITEM (the user, 2026-11-17: "I didnt want the rewards on the quests in the home page I think that adds way too much clutter, just in the actual full quest views. one thing that does make sense though on the home screen quests is showing the Icon for if there is a usable quest Item that needs to be used for the quest"): each quest carries si (the item the game's tracker shows beside it: id, icon, charges, its cooldown as seconds left; GetQuestLogSpecialItemInfo / GetQuestLogSpecialItemCooldown by log index, nothing selected or used), shown while not complete or showItemWhenComplete; BAG_UPDATE_COOLDOWN asks for the document while one is in the log; q63 THE QUEST'S REWARDS (the user, 2026-11-17: "The quests don't show rewards at all anywhere"): each quest carries rw (money, XP, honor, the fixed items, the choose-one items, the spells; WC.questRewards, read by questID only - nothing selected), cached per quest and read again on QUEST_LOG_UPDATE / PLAYER_LEVEL_UP / a late item name (GET_ITEM_INFO_RECEIVED); rwMode "ignored" drops them when every quest answers alike; each new reward item's tooltip once in {"type":"qrtip"}, two a second, never in a fight; q62 THE PET'S AUTOCAST ON ITS WHEELS (the user, 2026-11-16: "hunters need to be able to visually see when their pets abilities are active like growl, and a way to turn it off from those radials"): the pet's abilities that may cast themselves (GetPetActionInfo autoCastAllowed) join the pet's wheel (Party mode's pet slot, the target wheel on your pet) after the q56 rows, each with its state (au) and slot (as); A = its cast (pfocus 10-19, type pet = the pet bar's left-click), X / a long press = its autocast toggle (pfocus 20-29, the game's own /petautocasttoggle on OUR button = the pet bar's right-click); pfocus grows to 30 cells (no new pad row), its pet cells built again out of combat when the pet's abilities change, a toggle cell naming another pet's spell never offered; {"type":"petauto"} on PET_BAR_UPDATE / PET_BAR_UPDATE_COOLDOWN / UNIT_PET / the pet's health, only when it changes; q61 (the user on build 1462: "holding on the pet bar does not open the pet inspect"): WC.pmenu.ctx("pet") reads the game's PET menu (Party mode's pet slot, PadMap m157 col 7), not the PARTY one, and its own Dismiss is hidden (our Dismiss Pet row leads it); q60 (the user, 2026-11-13: "I dont like the res pet being in the player radial, thats silly, I just want it to be done when touching a dead pet slot in the party mode section."): Revive Pet off every wheel (WC.pmenu.PET drops it, pfocus col 7 left empty; petSeen / petLast and their pet-event frame removed, the radial alone used them); Smart Res's tap on the dead pet slot stays the one Revive Pet; q59 (review of 1.0.30 code 1454, ActionBar cb2b): WC.questsSoon, the coalesced quests document on demand, so a pad row registered mid-session (the lazy castbar row) reaches Home's pad copy at once; q58 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/bags-actions's q56b next to q57, both kept; q56b: WC.questNeedItems, read only - the item ids QuestieDB's item objectives name and the game's item objectives' words for every quest in the log, for the Bags Destroy picker (the user's pick 2026-11-13: Suggested never offers "items a tracked quest objective needs"); q55: the target wheel's Trade = the game's own /trade on a secure cell (pfocus col 4; the user: "opening trade still not working" - InitiateTrade(guid) from add-on code answered nothing); q54: the re-read after a run says again = 1 (the user: Trade "doesn't work" - the app took the re-read for a new Y press and opened the wheel again); q53: the menu is read AS THE GAME OPENS IT (UnitPopupManager:OpenMenu): its entries by menu:AssembleMenuEntries(contextData), and the contextData the entries test (name / surname by UnitNameUnmodified, playerLocation, accountInfo, isMobile, fromTargetFrame) - the user on test25: "so many options are still not showing up things like trade"; an entry whose test needed a missing field hid itself; q52: the target radial on a PARTY member reads that member's own menu (party1..4: the game's party entries want the party unit; the user on test24: "showing half of it blank for my party members"); Inspect / Set Focus in the radial always act on the target; q51: the TARGET's menu for the app's target radial (src "radial"; the user, 2026-11-07: "Instead of that menu opening a drop down I want to design a radial for it"): which = SELF / PARTY / PLAYER / ENEMY_PLAYER / TARGET by the unit; Invite, Duel, Add Friend as plain calls; Inspect = the secure "/inspect" (pfocus col 2: the game's own slash command, no taint); Set Focus on the target = pfocus col 3; q50: the party menu's Trade passes the member's GUID (this build's InitiateTrade); the app shows it, so a stale build is visible. q49: the player menu for a PARTY unit (Party mode, PARTY_BUILD.md 1.6); q57: THE PET'S WHEEL, TWO HOLES (the user, 2026-11-13: "The pet inspect radial should include some of the pet actions like dismiss or feed pet."): Revive Pet also on the wheel of YOURSELF as the target (UnitIsUnit target / player), and the pet's name kept from the game's pet events (UNIT_PET / PET_BAR_UPDATE / PLAYER_ENTERING_WORLD / UNIT_NAME_UPDATE), not only from a menu read, so its body offers Revive after a login with no menu opened; q56: THE PET'S WHEEL CARRIES ITS ACTIONS (the user, 2026-11-13: "The pet inspect radial should include some of the pet actions like dismiss or feed pet."; the picker: Feed Pet, Dismiss Pet, Revive / Mend Pet, Train pet): the pet's menu (Party mode's pet cell, unit "pet"; the target wheel on your pet) gains our own rows first - Feed Pet (greyed in a fight), Dismiss Pet, Mend Pet (alive) or Revive Pet (dead), Beast Training - each only when the character knows the spell, each a plain /cast on our own secure pfocus cells 5-9 (set up out of combat; the game opens its own training window); Revive Pet alone on your own wheel with no pet out and on your dead pet's body (its name as last seen); each row carries its spell's icon (`ic`); the re-read after a pfocus cell says again = 1 (q54's rule: the wheel is never opened again by it); q55: the target wheel's Trade = the game's own /trade on a secure cell (pfocus col 4; the user: "opening trade still not working" - InitiateTrade(guid) from add-on code answered nothing); q54: the re-read after a run says again = 1 (the user: Trade "doesn't work" - the app took the re-read for a new Y press and opened the wheel again); q53: the menu is read AS THE GAME OPENS IT (UnitPopupManager:OpenMenu): its entries by menu:AssembleMenuEntries(contextData), and the contextData the entries test (name / surname by UnitNameUnmodified, playerLocation, accountInfo, isMobile, fromTargetFrame) - the user on test25: "so many options are still not showing up things like trade"; an entry whose test needed a missing field hid itself; q52: the target radial on a PARTY member reads that member's own menu (party1..4: the game's party entries want the party unit; the user on test24: "showing half of it blank for my party members"); Inspect / Set Focus in the radial always act on the target; q51: the TARGET's menu for the app's target radial (src "radial"; the user, 2026-11-07: "Instead of that menu opening a drop down I want to design a radial for it"): which = SELF / PARTY / PLAYER / ENEMY_PLAYER / TARGET by the unit; Invite, Duel, Add Friend as plain calls; Inspect = the secure "/inspect" (pfocus col 2: the game's own slash command, no taint); Set Focus on the target = pfocus col 3; q50: the party menu's Trade passes the member's GUID (this build's InitiateTrade); the app shows it, so a stale build is visible. q49: the player menu for a PARTY unit (Party mode, PARTY_BUILD.md 1.6)
--   q77 THE BAG ITEM'S QUESTS (bags-trash1, the user 2026-12-07: "when looking at a quest Item I want to be able to see what quest that its for (and that quest needs to be color coded so I know if its a low level quest"): WC.questsForItem(id, name, bag, slot, startQid), read only, for the Bags room's tooltip - the quests in the log the item is for (its tooltip's quest-title lines, the tracker item, the item objectives' words, QuestieDB's item objectives / relatedQuests / startQuest when installed) and the quest it begins, each { id, t, lv, tv }; indexed once per quest-log change; no tooltip read in a fight; no screen read, no cell, no row, no CVar / binding / macro; q76 THE PLAYER'S OWN PICK IS TOLD (issue 650, the user's ruling 2026-12-02 "Manual track wins": when the player tracks / focuses a quest themselves, Polestar's focus sync stops re-pushing its step until the Polestar row is picked again): a change of the game's focus that no code of ours made (no super-track tag of ours) and that q73 counts as the player's (a quest just tracked as Manual, or no quest event near it) goes into the quests document as pk = {q, n}; a report only, nothing set or tapped; no cell, no row, no CVar / binding / macro; q75 THE PLAYER'S TRACKING WINS (issue 650, 1.0.45: "unable to keep a quest tracked longer than a few moments"; tracking from the game's quest log "does nothing", from the Map view it "reverts back to zero quests tracked"): OPS.watch puts a MANUAL watch on (AddQuestWatch(id, Enum.QuestWatchType.Manual), as the game's own Track; the bare call made an Automatic one, the kind the game takes back by itself; a build refusing the type gets the plain call); q73's hold no longer takes a tracker change (QUEST_WATCH_LIST_CHANGED) for the game's auto-track, and a focus that moves to a quest the player just tracked (added, Manual) is the player's own choice: the hold ends, nothing is set back over it; q72's unfocus on the GAME's untrack acts only when the quest's watch at the last look was Manual (the player's own), never when the game took an Automatic watch back; no cell, no row, no CVar / binding / macro; q74 THE int/1549 TAG (test build 1549): q73's file exactly as fix/untrack-unfocus wrote it, one tag above every branch's; no code changed; q73 THE PICK STAYS THE FOCUS (the user, 2026-11-30: "For some reason my game is struggling with focusing the quests that I am trying to focus"): the game super-tracks a quest on its own on an objective update or an accept (PolestarFocusSync's note), so the app's pick jumped back; the quest the app made the focus (OPS.track, any room, the default push, the Polestar sync) is kept: a change of the game's focus to ANOTHER quest that comes within KEEP_LOG_S of a quest event (QUEST_LOG_UPDATE, QUEST_ACCEPTED, QUEST_WATCH_LIST_CHANGED, QUEST_TURNED_IN, QUEST_REMOVED, UNIT_QUEST_LOG_CHANGED) is the game's and the pick is set again (checked KEEP_AFTER_S after the change), at most KEEP_MAX times a minute; a change with no quest event near it is the player's own (a click in the game) and ends the hold, as do an unfocus, an untrack, a quest out of the log; never a change to none (a turn-in's order), never while a route pin of ours stands (Map.lua owns those flips) or the player's own pin is tracked; WC.focusKeep is read only by the tests; no cell, no row, no CVar / binding / macro; q72 UNTRACKING THE FOCUSED QUEST UNFOCUSES IT (the user, 2026-11-30: "When untracking a quest it shiuld not remain focused."): an unwatch of the quest the game super-tracks (the app's X / Untrack from Home, the Map room, the Quests room: OPS.unwatch; or the game itself: QUEST_WATCH_LIST_CHANGED) clears the game's focus too, and a route pin of ours standing for that quest goes without giving the quest its super-track back (WC.routeWp.clear(false): its saved copy goes with it, so a reload or a crash brings nothing back); the compass, the route and the app follow the game's focus, so all of them let go at once; the app's default focus then picks the next tracked quest. Never a pin of the player's own, never the app's custom pin (Map.lua cpin, no super-track), never a quest that left the log; the unwatch answer carries unf = 1 when it did; no cell, no row, no CVar / binding / macro; q71 SELECT STAYS OFF THE GAME UNDER THE PAUSE WHEEL (feat/exit-now, the user 2026-11-24: the pause wheel's power button on Select / Minus, Edit on X; the branch changed this file without a bump, numbered in the 1528 test build): the radial guest's extra keys gain PADBACK, so Select never reaches the game while the pause or consumables wheel holds (X, a face button, is held already); nothing else changed; q70 THE WHEEL'S CONFIRMED RUNS LAND (the user on test 1505: Abandon Pet "Nothing after Yes"; the log: "ask Release: yes", party:35, qact:26 qact:26, then no answer at all): a run id goes in as two base-8 digit taps (33 - digit), and an id whose two digits are the SAME (0, 9, 18, 27, 36, 45, 54, 63 = Abandon Pet's 7,7) taps one cell twice; TapPad's REPEAT guard (pad5b, 0.25 s: the tap's own second press) dropped the second, so the run never started and nothing answered. The app now spaces such a pair (PlayerMenu.RUN_GAP_MS); here a first digit that waits in vain answers "Tap lost" (RUN_WAIT), a pair split by a new menu read answers "Menu changed" (never another entry), and Abandon Pet (63) is resolved again AT THE RUN from the pet out now and the pet the menu named (name + GUID, kept past a re-read for ABANDON_TTL), checked again (no fight, the same pet, still abandonable), every refusal answered ("In combat", "No pet", "Another pet", "Cannot abandon", "Menu gone"); the app shows the reason; q69 THE PET'S RENAME (the user on test 1502: "renaming my pet is still grayed out"): the game's own Rename entry on the pet's menu had no run here (WC.pmenu.actFor had no rename, so the row went greyed: not the game's state, not a protected call); it now runs: a hunter's pet the game lets rename (the menu's CanShow = PetCanBeAbandoned(), and PetCanBeRenamed() where this build has it), out of combat, opens Chat's borrowed field (WC.chatField, chat22) with the pet's name, max 12 (RENAME_PET's maxLetters); the app's keyboard types it and Done hands it here, where the name goes to C_PetInfo.PetRename(name) as the game's PETRENAMECONFIRM OnAccept does (PetRename() on a build without it), after the same checks again (no fight, the same pet by GUID, still renameable); never StaticPopup_Show("RENAME_PET") or any menu code; a pet the game will not rename (already renamed) or a fight greys the row with its reason (`wy`: "Can't rename this pet" / "Not in combat"); run id 62 (RENAME_OFF, fixed: the two base-8 digits reach 63 at most, so the menu's own entries now stop at 61) closes the field (the app's B); the field closes itself after RENAME_TTL; the app asks every `cf` entry (Abandon Pet, Uninvite, Promote) in its own Yes / No pop-up now (nothing here changed for it); q68 q68 ABANDON PET (the user, 2026-11-19: "I dont have a way to permanently abandon a pet"): the pet's wheels (Party mode's pet slot, the target wheel on your pet) gain Abandon Pet next to Dismiss Pet - a hunter's pet only (the game's own test for its PET menu entry: PetCanBeAbandoned() and PetHasActionBar(), the player a HUNTER), never a taming quest's beast or a demon; it does what the game's RELEASE_PET popup does on OK: C_PetInfo.PetAbandon() (PetAbandon() on a build without it), NOT protected in this client (PetInfoDocumentation: no IsProtectedFunction / HasRestrictions), so a plain call from our run, never Blizzard's popup or menu code; the app asks first (cf "Abandon <name>? Permanent.", A again = yes, B = no); refused in a fight (the row greyed and the run refuses), and the run refuses when the pet out is not the one the menu named (its name and GUID); its run id is FIXED (63, WC.pmenu.ABANDON_ID: the game's entries take 0..62), so a stale id from an older menu can never land on it; the game's own greyed Abandon entry hidden on the pet's menu (ours leads); no cell, no row, no CVar / binding / macro; q67 THE 1489 TEST BUILD MERGE: fix/bugs-b's q66 (Dismiss Pet for any live pet, #461) and fix/target-invite's q66 (Invite / Whisper / Add Friend by the game's full Name-Realm, here q66b), both kept; q66 DISMISS FOR ANY PET (#461, the player on 1.0.32: "when doing quest to obtain pet for hunter i cant dismiss pet or remove bear from me. only was i was able to remove boar and cat was to die an reset ui"; the user approved the fix 2026-11-18 for test build 1489): a Taming the Beast quest's beast is a temporary pet and a low-level hunter does not know Dismiss Pet (2641), so q56's Dismiss row (shown only with the spell known) and q61's hidden game Dismiss left no way to let it go; the pet's wheel now offers Dismiss Pet for ANY live pet out (as the game's own pet frame does: a warlock's demon too), and pfocus col 6 is the game's own secure /petdismiss (the game picks: the Dismiss Pet spell for a pet that can be abandoned, else its plain dismiss) instead of "/cast Dismiss Pet"; no new cell, no new row; q66b THE TARGET WHEEL'S INVITE BY THE FULL NAME (the user, 2026-11-18: "inviting other players from the wheel is not working"; the log: "pick Invite" -> "menu run: done", no invite): the run called C_PartyInfo.InviteUnit with UnitName's bare name (the realm dropped), so another realm's player was never found; Invite / Uninvite / Add Friend / Whisper now pass the name the game's own /invite uses (GetUnitName(unit, true): "Name-Realm" for another realm, "Name" for yours), read at the pick, and the run's answer says whom (`to`); the menu document carries that full name too (`fnm`, read with the menu) so the app's Whisper opens the Chat room to Name-Realm (the Chat room's own name rules decide, else the bare nm); q65 THE QUEST ITEM BY TAP (the user, 2026-11-17: "make the quest item usable by tap out of combat"): pfocus grows one cell (col 30, no new pad row); the app taps the quest's qpick column then it, and the cell's PreClick - out of combat only - sets type "item" / item "item:<id>" (the quest's item, the tracker's read, in the bags) on our own secure button for that one click, its PostClick empties it again; in a fight nothing is touched or used ("In combat"); no macro, no binding, never UseQuestLogSpecialItem from add-on code; questack "useitem"; q64 THE QUEST'S ITEM (the user, 2026-11-17: "I didnt want the rewards on the quests in the home page I think that adds way too much clutter, just in the actual full quest views. one thing that does make sense though on the home screen quests is showing the Icon for if there is a usable quest Item that needs to be used for the quest"): each quest carries si (the item the game's tracker shows beside it: id, icon, charges, its cooldown as seconds left; GetQuestLogSpecialItemInfo / GetQuestLogSpecialItemCooldown by log index, nothing selected or used), shown while not complete or showItemWhenComplete; BAG_UPDATE_COOLDOWN asks for the document while one is in the log; q63 THE QUEST'S REWARDS (the user, 2026-11-17: "The quests don't show rewards at all anywhere"): each quest carries rw (money, XP, honor, the fixed items, the choose-one items, the spells; WC.questRewards, read by questID only - nothing selected), cached per quest and read again on QUEST_LOG_UPDATE / PLAYER_LEVEL_UP / a late item name (GET_ITEM_INFO_RECEIVED); rwMode "ignored" drops them when every quest answers alike; each new reward item's tooltip once in {"type":"qrtip"}, two a second, never in a fight; q62 THE PET'S AUTOCAST ON ITS WHEELS (the user, 2026-11-16: "hunters need to be able to visually see when their pets abilities are active like growl, and a way to turn it off from those radials"): the pet's abilities that may cast themselves (GetPetActionInfo autoCastAllowed) join the pet's wheel (Party mode's pet slot, the target wheel on your pet) after the q56 rows, each with its state (au) and slot (as); A = its cast (pfocus 10-19, type pet = the pet bar's left-click), X / a long press = its autocast toggle (pfocus 20-29, the game's own /petautocasttoggle on OUR button = the pet bar's right-click); pfocus grows to 30 cells (no new pad row), its pet cells built again out of combat when the pet's abilities change, a toggle cell naming another pet's spell never offered; {"type":"petauto"} on PET_BAR_UPDATE / PET_BAR_UPDATE_COOLDOWN / UNIT_PET / the pet's health, only when it changes; q61 (the user on build 1462: "holding on the pet bar does not open the pet inspect"): WC.pmenu.ctx("pet") reads the game's PET menu (Party mode's pet slot, PadMap m157 col 7), not the PARTY one, and its own Dismiss is hidden (our Dismiss Pet row leads it); q60 (the user, 2026-11-13: "I dont like the res pet being in the player radial, thats silly, I just want it to be done when touching a dead pet slot in the party mode section."): Revive Pet off every wheel (WC.pmenu.PET drops it, pfocus col 7 left empty; petSeen / petLast and their pet-event frame removed, the radial alone used them); Smart Res's tap on the dead pet slot stays the one Revive Pet; q59 (review of 1.0.30 code 1454, ActionBar cb2b): WC.questsSoon, the coalesced quests document on demand, so a pad row registered mid-session (the lazy castbar row) reaches Home's pad copy at once; q58 THE 1.0.30 TEST BUILD MERGE (code 1453): feat/bags-actions's q56b next to q57, both kept; q56b: WC.questNeedItems, read only - the item ids QuestieDB's item objectives name and the game's item objectives' words for every quest in the log, for the Bags Destroy picker (the user's pick 2026-11-13: Suggested never offers "items a tracked quest objective needs"); q55: the target wheel's Trade = the game's own /trade on a secure cell (pfocus col 4; the user: "opening trade still not working" - InitiateTrade(guid) from add-on code answered nothing); q54: the re-read after a run says again = 1 (the user: Trade "doesn't work" - the app took the re-read for a new Y press and opened the wheel again); q53: the menu is read AS THE GAME OPENS IT (UnitPopupManager:OpenMenu): its entries by menu:AssembleMenuEntries(contextData), and the contextData the entries test (name / surname by UnitNameUnmodified, playerLocation, accountInfo, isMobile, fromTargetFrame) - the user on test25: "so many options are still not showing up things like trade"; an entry whose test needed a missing field hid itself; q52: the target radial on a PARTY member reads that member's own menu (party1..4: the game's party entries want the party unit; the user on test24: "showing half of it blank for my party members"); Inspect / Set Focus in the radial always act on the target; q51: the TARGET's menu for the app's target radial (src "radial"; the user, 2026-11-07: "Instead of that menu opening a drop down I want to design a radial for it"): which = SELF / PARTY / PLAYER / ENEMY_PLAYER / TARGET by the unit; Invite, Duel, Add Friend as plain calls; Inspect = the secure "/inspect" (pfocus col 2: the game's own slash command, no taint); Set Focus on the target = pfocus col 3; q50: the party menu's Trade passes the member's GUID (this build's InitiateTrade); the app shows it, so a stale build is visible. q49: the player menu for a PARTY unit (Party mode, PARTY_BUILD.md 1.6); q57: THE PET'S WHEEL, TWO HOLES (the user, 2026-11-13: "The pet inspect radial should include some of the pet actions like dismiss or feed pet."): Revive Pet also on the wheel of YOURSELF as the target (UnitIsUnit target / player), and the pet's name kept from the game's pet events (UNIT_PET / PET_BAR_UPDATE / PLAYER_ENTERING_WORLD / UNIT_NAME_UPDATE), not only from a menu read, so its body offers Revive after a login with no menu opened; q56: THE PET'S WHEEL CARRIES ITS ACTIONS (the user, 2026-11-13: "The pet inspect radial should include some of the pet actions like dismiss or feed pet."; the picker: Feed Pet, Dismiss Pet, Revive / Mend Pet, Train pet): the pet's menu (Party mode's pet cell, unit "pet"; the target wheel on your pet) gains our own rows first - Feed Pet (greyed in a fight), Dismiss Pet, Mend Pet (alive) or Revive Pet (dead), Beast Training - each only when the character knows the spell, each a plain /cast on our own secure pfocus cells 5-9 (set up out of combat; the game opens its own training window); Revive Pet alone on your own wheel with no pet out and on your dead pet's body (its name as last seen); each row carries its spell's icon (`ic`); the re-read after a pfocus cell says again = 1 (q54's rule: the wheel is never opened again by it); q55: the target wheel's Trade = the game's own /trade on a secure cell (pfocus col 4; the user: "opening trade still not working" - InitiateTrade(guid) from add-on code answered nothing); q54: the re-read after a run says again = 1 (the user: Trade "doesn't work" - the app took the re-read for a new Y press and opened the wheel again); q53: the menu is read AS THE GAME OPENS IT (UnitPopupManager:OpenMenu): its entries by menu:AssembleMenuEntries(contextData), and the contextData the entries test (name / surname by UnitNameUnmodified, playerLocation, accountInfo, isMobile, fromTargetFrame) - the user on test25: "so many options are still not showing up things like trade"; an entry whose test needed a missing field hid itself; q52: the target radial on a PARTY member reads that member's own menu (party1..4: the game's party entries want the party unit; the user on test24: "showing half of it blank for my party members"); Inspect / Set Focus in the radial always act on the target; q51: the TARGET's menu for the app's target radial (src "radial"; the user, 2026-11-07: "Instead of that menu opening a drop down I want to design a radial for it"): which = SELF / PARTY / PLAYER / ENEMY_PLAYER / TARGET by the unit; Invite, Duel, Add Friend as plain calls; Inspect = the secure "/inspect" (pfocus col 2: the game's own slash command, no taint); Set Focus on the target = pfocus col 3; q50: the party menu's Trade passes the member's GUID (this build's InitiateTrade); the app shows it, so a stale build is visible. q49: the player menu for a PARTY unit (Party mode, PARTY_BUILD.md 1.6)
--   q77 THE DUNGEON ATLAS'S QUESTS (feat/dungeon-atlas): the background index also groups the quests of the atlas's dungeon areas (Map.lua's WC.dungeon.AREAS, by QuestieDB's zoneOrSort) and sends them once in {"type":"qdbdq"} (WC.qdbDungeonQuests); QuestieDB read only, nothing set; no cell, no row, no CVar / binding / macro (older notes as above)

local function say(s)
    if DEFAULT_CHAT_FRAME then DEFAULT_CHAT_FRAME:AddMessage("|cffffd100WowCompanion|r " .. s) end
end

local function real(v)
    return v ~= nil and v ~= WC.ABSENT and v ~= WC.SECRET and v ~= WC.THREW
end

-- S() that also counts sentinel hits, so a shift in the secrecy map under a patch shows up on
-- the wire (`sec`) instead of as a quietly emptier room. ABSENT is not counted: nil is a
-- legitimate answer for most of these.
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

local function superTracked()
    -- the route's pin (Map.lua b-route-waypoint) stands for this quest: still the focus while the game super-tracks the pin
    local R = WC.routeWp
    if R and R.active and R.qid and R.qid > 0 then return R.qid end
    local id = TN(function() return C_SuperTrack.GetSuperTrackedQuestID() end)
    if id and id > 0 then return id end
end

-- Objective positions on the player's current map, keyed by questID. Only quests with a POI
-- here get one; the rest carry waypoint text instead.
local function onMapPositions(mapID)
    local pos = {}
    if not mapID then return pos end
    local ok, list = CALL(function() return C_QuestLog.GetQuestsOnMap(mapID) end)
    if ok and type(list) == "table" then
        for _, q in ipairs(list) do
            local id = SN(function() return q.questID end)
            local x = SN(function() return q.x end)
            local y = SN(function() return q.y end)
            if id and x and y then pos[id] = { x, y } end
        end
    end
    return pos
end

local function objectives(qid)
    local out = {}
    local ok, objs = CALL(function() return C_QuestLog.GetQuestObjectives(qid) end)
    if ok and type(objs) == "table" then
        for _, o in ipairs(objs) do
            out[#out + 1] = {
                t = TS(function() return o.text end),
                k = TS(function() return o.type end),
                f = TB(function() return o.finished end),
                have = TN(function() return o.numFulfilled end),
                need = TN(function() return o.numRequired end),
            }
        end
    end
    return out
end

-- ---------------------------------------------------------------- q63 THE QUEST'S REWARDS
-- The user (2026-11-17): "The quests don't show rewards at all anywhere". Each quest of the list carries
--   rw = { m = copper, xp = n, hon = n, ch = {item...} (choose one), it = {item...} (always given), sp = {{n, ic, id}} (spells) }
--   item = { n = name, ic = icon fileID, c = count, q = quality, id = itemID, u = false only when the character cannot use it }
-- or no rw at all (no rewards, or the game says not to show them). The camelot client loads the MAINLINE QuestInfo
-- (Blizzard_UIPanels_Game.toc 100: [Family]\QuestInfo.lua), whose log reader works on the SELECTED quest (QuestInfo.lua 630-640:
-- GetNumQuestLogRewards(), GetQuestLogRewardMoney(), ...). This reader never selects anything: it uses the forms the game's own
-- code calls WITH A questID (QuestUtils.lua 771 GetQuestLogRewardXP(questID), 814 GetQuestLogRewardHonor(questID), 821
-- GetQuestLogRewardMoney(questID), 1017-1028 GetNumQuestLogRewards / GetQuestLogRewardInfo(i, questID) / GetNumQuestLogChoices /
-- GetQuestLogChoiceInfo(i, questID); QuestInfo.lua 622 / 661 C_QuestInfoSystem.GetQuestRewardSpells(questID) /
-- GetQuestRewardSpellInfo(questID, spellID), 631 C_QuestLog.ShouldShowQuestRewards(questID)). Plain reads only: no selection, no
-- frame, nothing the game sees; every value through S() (no tally: a cached quest would make `sec` differ between two reads).
-- The title reward (GetQuestLogRewardTitle) takes no questID on this client (QuestInfo.lua 639), so it is left out.
-- CACHED per questID; emptied on QUEST_LOG_UPDATE and PLAYER_LEVEL_UP (the XP shown falls with the level), in a fight only when it
-- ends (PLAYER_REGEN_ENABLED: nothing is read again mid-fight but a quest new to the log). A read that missed an
-- item's name (the client has not loaded the item yet) is not kept, and GET_ITEM_INFO_RECEIVED asks for the document again.
local RW_MAX = 10           -- items per group at most (the game's log shows far fewer)
local rwCache = {}          -- questID -> rw, or false (none)
local rwWaiting = false     -- a read this pass missed an item's name
local rwStale = false       -- the log changed during a fight: read again when it ends
local function RN(fn) local v = S(fn); if type(v) == "number" then return v end end
local function plainOf(n, ok, ...)
    if not ok then return nil end
    local t = {}
    for k = 1, n do
        local v = select(k, ...)
        if type(v) ~= "nil" and WC.isPlain(v) then t[k] = v end
    end
    return t
end
-- GetQuestLog*Info(i, questID) -> name, texture, count, quality, isUsable, itemID
local function rewardItem(fn)
    local r = plainOf(6, CALL(fn))
    if not r then return nil, false end
    local name = type(r[1]) == "string" and r[1] ~= "" and r[1] or nil
    local it = { n = name, ic = type(r[2]) == "number" and r[2] or nil, c = type(r[3]) == "number" and r[3] or nil,
                 q = type(r[4]) == "number" and r[4] or nil, id = type(r[6]) == "number" and r[6] or nil }
    if r[5] == false then it.u = false end
    if not (it.n or it.id) then return nil, false end
    return it, name ~= nil
end
function WC.questRewards(qid)
    local hit = rwCache[qid]
    if hit ~= nil then return hit or nil end
    if S(function() return C_QuestLog.ShouldShowQuestRewards(qid) end) == false then rwCache[qid] = false; return nil end
    local whole, rw = true, {}
    local m = RN(function() return GetQuestLogRewardMoney(qid) end)
    if m and m > 0 then rw.m = m end
    local xp = RN(function() return (GetQuestLogRewardXP(qid)) end)
    if xp and xp > 0 then rw.xp = xp end
    local hon = RN(function() return GetQuestLogRewardHonor(qid) end)
    if hon and hon > 0 then rw.hon = hon end
    for _, g in ipairs({ { "ch", GetNumQuestLogChoices, GetQuestLogChoiceInfo }, { "it", GetNumQuestLogRewards, GetQuestLogRewardInfo } }) do
        local count, info = g[2], g[3]
        local n = RN(function() return count(qid) end) or 0
        local out = {}
        for i = 1, math.min(n, RW_MAX) do
            local it, named = rewardItem(function() return info(i, qid) end)
            if it then out[#out + 1] = it end
            if not named then whole = false end
        end
        if #out > 0 then rw[g[1]] = out end
    end
    local okS, spells = CALL(function() return C_QuestInfoSystem.GetQuestRewardSpells(qid) end)
    if okS and type(spells) == "table" then
        local out = {}
        for k = 1, math.min(RN(function() return #spells end) or 0, 4) do
            local sid = RN(function() return spells[k] end)
            if sid and sid > 0 then
                local okI, si = CALL(function() return C_QuestInfoSystem.GetQuestRewardSpellInfo(qid, sid) end)
                -- the game's own rule (QuestInfo.lua 665-668): only a spell the character does not know yet
                local known = S(function() return C_SpellBook.IsSpellInSpellBook(sid, Enum.SpellBookSpellBank.Player, true) end) == true
                if okI and type(si) == "table" and not known then
                    local nm = S(function() return si.name end)
                    local ic = RN(function() return si.texture end)
                    if type(nm) == "string" and nm ~= "" then out[#out + 1] = { n = nm, ic = ic, id = sid } else whole = false end
                end
            end
        end
        if #out > 0 then rw.sp = out end
    end
    if next(rw) == nil then rw = false end
    if whole then rwCache[qid] = rw else rwWaiting = true end
    return rw or nil
end
WC.questRewardsReset = function() rwCache = {}; rwStale = false end

-- ---------------------------------------------------------------- q64 THE QUEST'S ITEM
-- The user (2026-11-17): "one thing that does make sense though on the home screen quests is showing the Icon for if there is a usable
-- quest Item that needs to be used for the quest". The item the game's tracker shows beside a quest (QuestObjectiveItemButtonTemplate),
-- read the tracker's own way, BY LOG INDEX (nothing selected): Blizzard_ObjectiveTrackerShared.lua 107 GetQuestLogSpecialItemInfo
-- (link, item = icon, charges, showItemWhenComplete), 120 GetQuestLogSpecialItemCooldown (start, duration, enable; 125 enable 0 with a
-- length = the dimmed icon); shown only while the quest is not complete or the game says showItemWhenComplete (QuestUtils.lua 369
-- QuestUtil.QuestShowsItemByIndex). Per quest  si = { id = itemID (from the link), ic = icon fileID, c = charges (> 0), cd = { d, s, h } }
-- where s (the game's clock) stands in the change test only: emitQuests swaps it for l, the seconds left, as it sends (dist's way).
-- Plain reads only (CALL + isPlain): nothing used, nothing selected, no range read (it moves with every step).
local siAny = false         -- a quest in the log carries an item: BAG_UPDATE_COOLDOWN asks for the document
local function questItem(i, done)
    local r = plainOf(4, CALL(function() return GetQuestLogSpecialItemInfo(i) end))
    if not (r and type(r[1]) == "string") then return nil end
    local id = tonumber(r[1]:match("item:(%d+)"))
    if not id then return nil end
    if done and r[4] ~= true then return nil end
    local si = { id = id, ic = type(r[2]) == "number" and r[2] or nil }
    if type(r[3]) == "number" and r[3] > 0 then si.c = r[3] end
    local cd = plainOf(3, CALL(function() return GetQuestLogSpecialItemCooldown(i) end))
    if cd and type(cd[1]) == "number" and type(cd[2]) == "number" and cd[1] > 0 and cd[2] > 1.5 then
        si.cd = { d = math.floor(cd[2] * 10 + 0.5) / 10, s = math.floor(cd[1] * 10 + 0.5) / 10 }
        if cd[3] == 0 or cd[3] == false then si.cd.h = true end
    end
    return si
end

-- q63: THE REWARD ITEMS' TOOLTIPS for the room's cursor: each NEW reward item's game tooltip goes out ONCE, in its own document
-- {"type":"qrtip", id = itemID, tip = {key, lines}}, cached by the app (the chat links' way, Chat.lua's linkTips): Interact's reader
-- (WC.tipOf "link item:<id>", read-only; nw: no worn pieces read, and the compare is dropped). TIP_PER_TICK a second, never in a fight
-- (what a fight holds back goes after it); WC.send only, so it rides the next flush.
local TIP_PER_TICK, TIP_KEEP = 2, 300
local tipSeen, tipSeenN, tipWant, tipRunning = {}, 0, {}, false
local function tipTick()
    tipRunning = false
    if #tipWant == 0 or type(WC.tipOf) ~= "function" then return end
    local okC, fight = pcall(InCombatLockdown)
    if okC and fight then tipRunning = true; C_Timer.After(2, tipTick); return end
    for _ = 1, TIP_PER_TICK do
        local id = table.remove(tipWant, 1)
        if not id then break end
        local ok, tip = pcall(WC.tipOf, "link item:" .. id, { nw = true })
        if ok and type(tip) == "table" and not tip.none and type(tip.lines) == "table" then
            WC.send(WC.encode({ type = "qrtip", v = QV, id = id, tip = { key = tip.key, lines = tip.lines } }))
        end
    end
    if #tipWant > 0 then tipRunning = true; C_Timer.After(1, tipTick) end
end
local function wantRewardTips(list)
    for _, q in ipairs(list) do
        local rw = q.rw
        if type(rw) == "table" then
            for _, g in ipairs({ rw.ch or {}, rw.it or {} }) do
                for _, it in ipairs(g) do
                    if type(it.id) == "number" and not tipSeen[it.id] then
                        if tipSeenN >= TIP_KEEP then tipSeen, tipSeenN = {}, 0 end
                        tipSeen[it.id] = true; tipSeenN = tipSeenN + 1
                        tipWant[#tipWant + 1] = it.id
                    end
                end
            end
        end
    end
    if #tipWant > 0 and not tipRunning then tipRunning = true; C_Timer.After(1, tipTick) end
end

-- q38: the words of the quest-log headers that are the player's own class or professions (the class's name, the professions' names)
function WC.ownHeaders()
    local out = {}
    local cl = TS(function() return (UnitClass("player")) end)
    if cl then out[#out + 1] = cl end
    pcall(function()
        local list = { GetProfessions() }
        for k = 1, 7 do
            local ix = list[k]
            if type(ix) == "number" then
                local name = GetProfessionInfo(ix)
                if type(name) == "string" and WC.isPlain(name) and name ~= "" then out[#out + 1] = name end
            end
        end
    end)
    return out
end

-- Returns the document and, separately, the distances (kept out of the change test).
-- q87 READ ALOUD: Spoken's own public story API (Spoken 3.13: HasStory / PlayStory / IsPlayingStory / StopStory, kind "quest"), every
-- call guarded; no Spoken, its quests part off or no recording: no `spk` on the quest, and the app draws nothing. HasStory looks a
-- quest up in every voice pack, so its answer is KEPT per quest: asked once, again only for a quest accepted / removed / turned in,
-- for all of them when a part of Spoken is switched, its voice packs have loaded, or a login / reload. Nothing is saved, no CVar, no
-- binding, no macro; Spoken's calls are plain Lua, so a fight changes nothing.
WC.spk = { has = {}, now = nil }
function WC.spk.api()
    local sp = rawget(_G, "Spoken")
    if type(sp) ~= "table" then return nil end
    for _, k in ipairs({ "Supports", "HasStory", "PlayStory", "IsPlayingStory", "StopStory", "StopAll" }) do
        if type(sp[k]) ~= "function" then return nil end
    end
    local ok, yes = pcall(sp.Supports, sp, "story:quest")       -- its quests part has not registered yet: nothing is asked, nothing kept
    return ok and yes == true and sp or nil
end
-- quest [qid]: nil = nothing to read, 1 = a recording, 2 = speaking now
function WC.spk.of(qid)
    local sp = WC.spk.api()
    if not sp then return nil end
    local has = WC.spk.has[qid]
    if has == nil then
        local ok, yes = pcall(sp.HasStory, sp, "quest", qid)
        has = ok and yes == true
        WC.spk.has[qid] = has
        -- first known now: it may be speaking already (an offer just accepted), and Spoken says nothing more until its end
        if has and WC.spk.now == nil then
            local okP, on = pcall(sp.IsPlayingStory, sp, "quest", qid)
            if okP and on == true then WC.spk.now = qid end
        end
    end
    if not has then return nil end
    return WC.spk.now == qid and 2 or 1
end
-- which of the known quests speaks now; true = it changed. Only the quest the speaking line names is asked: IsPlayingStory looks the quest
-- up in the voice packs before it compares, and this runs at every line of Spoken's (greetings, zones, bosses; in a fight too)
function WC.spk.look()
    local sp, now = WC.spk.api(), nil
    local ok, clip = pcall(function() return sp and sp.GetNowPlaying and sp:GetNowPlaying() end)
    if sp and ok and type(clip) == "table" then
        local story = type(clip.story) == "table" and clip.story.kind == "quest" and clip.story.id      -- PlayStory's own tag
        local qid = type(clip.questID) == "number" and clip.questID or story
        if qid and WC.spk.has[qid] == true then
            local okP, on = pcall(sp.IsPlayingStory, sp, "quest", qid)
            if okP and on == true then now = qid end
        end
    end
    local was = WC.spk.now
    WC.spk.now = now
    return was ~= now
end
-- one press: the quest that speaks is stopped; any other is read NOW (PlayStory alone would queue it behind the line speaking)
function WC.spk.press(qid)
    local sp = WC.spk.api()
    if not sp then return false, "Spoken is not loaded" end
    WC.spk.has[qid] = nil                       -- the player asks: asked afresh
    WC.spk.look()
    local okI, on = pcall(sp.IsPlayingStory, sp, "quest", qid)
    if okI and on == true then
        pcall(sp.StopStory, sp, "quest", qid)
        WC.spk.look()
        return true
    end
    if not WC.spk.of(qid) then return false, "No recording" end
    pcall(sp.StopAll, sp)
    local ok, yes = pcall(sp.PlayStory, sp, "quest", qid)
    WC.spk.look()
    if ok and yes == true then return true end
    return false, "Spoken could not play it"    -- all of the game's sound off, for one
end

-- q72: the focus and whether the tracker had it at the last look (WC.collectQuests): the rule for an event with no quest id
local focusSeen = { id = nil, watched = false }
-- q75 (issue 650): keep.wseen = each tracked quest's watch type at the last look (qid -> the game's QuestWatchType number);
-- keep.manual() = the game's "the player tracked it" watch type (Blizzard's own Track: Enum.QuestWatchType.Manual; 1 where the enum is
-- absent). An Automatic watch (0) is the one the game puts on and takes back by itself. (Fields of keep, no new file locals: the
-- 200-local cap of the main chunk.)
-- q73: the quest the app made the focus (id), when the last quest event came (logAt), the restores in this minute (n from winAt);
-- q75: the last quest ADDED to the tracker (addId at addAt), for the player's own Track in the game
local keep = { id = nil, logAt = -100, n = 0, winAt = -100, addId = nil, addAt = -100, ownQ = nil, ownN = 0, wseen = {} }
function keep.manual()
    local v = TN(function() return Enum.QuestWatchType.Manual end)
    return v or 1
end
WC.questWatchSeen = keep.wseen                          -- (for the harness)
WC.focusKeep = keep
local KEEP_LOG_S, KEEP_AFTER_S, KEEP_MAX, KEEP_WIN_S = 2, 0.3, 3, 60
local keepCheck                                         -- (defined with the quest actions, below)
-- q76 (issue 650, the user's ruling "Manual track wins"): the player's own picks of a focus in the GAME (its quest log): the last one
-- (keep.ownQ) and how many so far this session (keep.ownN), in the quests document as pk = {q, n}; the app's Polestar sync stops
-- re-pushing on a new one. Fields of keep and a function on keep (keep.pickCheck, defined below), never new file locals (the 200 cap).

function WC.collectQuests()
    tally = { secret = 0, threw = 0 }
    rwWaiting = false
    siAny = false
    local mapID = SN(function() return C_Map.GetBestMapForUnit("player") end)
    local here = onMapPositions(mapID)
    local focus = superTracked()
    local list, dist = {}, {}
    local zone

    local okN, nEntries = CALL(function() return C_QuestLog.GetNumQuestLogEntries() end)
    if okN and type(nEntries) == "number" then
        for i = 1, nEntries do
            local ok, info = CALL(function() return C_QuestLog.GetInfo(i) end)
            if ok and type(info) == "table" then
                if TB(function() return info.isHeader end) then
                    zone = TS(function() return info.title end)
                elseif not TB(function() return info.isHidden end) then
                    local qid = TN(function() return info.questID end)
                    if qid then
                        local q = {
                            id = qid, i = i, zone = zone,
                            title = TS(function() return info.title end)
                                or TS(function() return C_QuestLog.GetTitleForQuestID(qid) end),
                            lv = TN(function() return C_QuestLog.GetQuestDifficultyLevel(qid) end)
                                or TN(function() return info.level end),
                            grp = TN(function() return info.suggestedGroup end),
                            freq = TN(function() return info.frequency end),
                            done = TB(function() return C_QuestLog.IsComplete(qid) end),
                            ready = TB(function() return C_QuestLog.ReadyForTurnIn(qid) end),
                            failed = TB(function() return C_QuestLog.IsFailed(qid) end),
                            trivial = TB(function() return C_QuestLog.IsQuestTrivial(qid) end),
                            watch = TN(function() return C_QuestLog.GetQuestWatchType(qid) end),
                            focus = (focus == qid) or nil,
                            canAbandon = TB(function() return C_QuestLog.CanAbandonQuest(qid) end),
                            -- the game's own "can be shared" (QuestMapFrame greys Share Quest without it); with `party` below
                            push = (TB(function() return C_QuestLog.IsPushableQuest(qid) end) == true) or nil,
                            wp = TS(function() return C_QuestLog.GetNextWaypointText(qid) end),
                            obj = objectives(qid),
                            rw = WC.questRewards(qid),              -- q63
                        }
                        q.si = questItem(i, q.done)                 -- q64
                        if q.si then siAny = true end
                        q.spk = WC.spk.of(qid)                      -- q87
                        local p = here[qid]
                        if p then q.x, q.y = p[1], p[2] end
                        -- the quest's column on the tap pad (stable while it is in the log)
                        if WC.pad then q.slot = WC.pad.slotFor("quest", qid) end
                        -- Description + objective summary BY LOG INDEX, so the player's quest-log
                        -- selection is never changed behind their back. If this build ignores
                        -- the index argument, every quest comes back with the same text; that is
                        -- detected below and the texts are dropped rather than shown wrongly.
                        local okT, desc, objText = CALL(function() return GetQuestLogQuestText(i) end)
                        if okT then
                            if type(desc) == "string" and WC.isPlain(desc) and desc ~= "" then q.desc = desc end
                            if type(objText) == "string" and WC.isPlain(objText) and objText ~= "" then q.otext = objText end
                        end
                        local okd, d2 = CALL(function() return C_QuestLog.GetDistanceSqToQuest(qid) end)
                        if okd and type(d2) == "number" and WC.isPlain(d2) and d2 >= 0 then
                            dist[qid] = math.floor(math.sqrt(d2))
                        end
                        list[#list + 1] = q
                    end
                end
            end
        end
    end

    -- the index-ignored check (see above)
    local descMode = "index"
    if #list > 1 then
        local first, same = list[1].desc, true
        for k = 2, #list do if list[k].desc ~= first then same = false break end end
        if same and first ~= nil then
            descMode = "ignored"
            for _, q in ipairs(list) do q.desc = nil; q.otext = nil end
        end
    end

    -- q63: the same guard for the rewards: a build that ignored the questID would answer the SELECTED quest's rewards for every
    -- quest; every quest with the same rewards = not believed (dropped, never shown on the wrong quest): three or more alike with
    -- items in them (no two quests hand out the same items), or five or more alike with money / XP alone (a chain can pay alike)
    local rwMode = "id"
    do
        local first, same, n, items = nil, true, 0, false
        for _, q in ipairs(list) do
            if q.rw then
                n = n + 1
                local k = WC.encode(q.rw)
                if first == nil then first = k; items = (q.rw.ch or q.rw.it) ~= nil elseif k ~= first then same = false end
            end
        end
        if n == #list and same and ((n >= 3 and items) or n >= 5) then
            rwMode = "ignored"
            for _, q in ipairs(list) do q.rw = nil end
        end
    end

    -- free the pad columns of quests that left the log (quarantined, never reused at once)
    if WC.pad then
        local present = {}
        for _, q in ipairs(list) do present[q.id] = true end
        WC.pad.retain("quest", present)
    end

    -- q72: what the next untrack compares with
    focusSeen.id, focusSeen.watched = focus, false
    for _, q in ipairs(list) do if q.id == focus then focusSeen.watched = q.watch ~= nil end end
    -- q75: the watch types of this look (the next untrack by the game compares with them)
    for k in pairs(keep.wseen) do keep.wseen[k] = nil end
    for _, q in ipairs(list) do if q.watch ~= nil then keep.wseen[q.id] = q.watch end end

    local okR, range = CALL(function() return UnitQuestTrivialLevelRange("player") end)
    local doc = {
        pad = WC.pad and WC.pad.describe() or nil,
        v = QV,
        n = #list,
        list = list,
        focus = focus,
        mapID = mapID,
        plv = SN(function() return UnitLevel("player") end),
        -- q38: the map module's portrait (name, class file, the class's own word) and the log headers that are the player's class or
        -- professions (its untracked tabs sort them after the zone's)
        me = { n = TS(function() return (UnitName("player")) end), c = TS(function() return (select(2, UnitClass("player"))) end),
               cl = TS(function() return (UnitClass("player")) end) },
        own = WC.ownHeaders(),
        trivRange = (okR and type(range) == "number" and WC.isPlain(range)) and range or nil,
        cb = TB(function() return UnitAffectingCombat("player") end),
        -- in a party or raid: the other half of the game's rule for Share Quest (IsPushableQuest AND IsInGroup)
        party = TB(function() return IsInGroup() end),
        descMode = descMode,
        rwMode = rwMode,
        maxQ = SN(function() return C_QuestLog.GetMaxNumQuestsCanAccept() end),
        sec = { secret = tally.secret, threw = tally.threw },
        pk = (keep.ownN > 0) and { q = keep.ownQ, n = keep.ownN } or nil,     -- q76
    }
    return doc, dist
end

-- ---------------------------------------------------------------- QuestieDB's spots (q19)
-- THE READER (the user's sign-off 2026-10-06 on the look: "Looks good, build it"). QuestieDB (Questie's data-only add-on, OPTIONAL:
-- read only when the user installed it) fills in where the GAME shows nothing. Each quest of the list gets
--   qdb = { src = "qdb", turnin = {{m, x, y, n}}, obj = {{m, x, y, i}, ...} }   and the document  qdbMaps = { ["<uiMapID>"] = name }
-- turnin: the finisher's name and its spot nearest the player. obj (only for a quest the game shows no point for): per GAME
-- objective number i (matched to QuestieDB's objectives by name), the spots on the player's map nearest first (up to QDB_TRACKED
-- for a tracked quest, 1 otherwise), or else ONE spot elsewhere (the room says "in <zone>"). Spawns are percentages of the zone's map,
-- mapped to uiMaps with QuestieDB's own areaId -> uiMapID table. They are WoW Forever's percentages ALREADY (q86, 2026-12-21: its docs,
-- and Stormwind's keep lands where the game has it): never through its EraToForever, which is for a consumer's own Era points. Until
-- q86 they went through it, and stood 110 to 450 yards off in the four zones whose map this game cut anew. The static data is read once
-- per quest per session; the order is recomputed on each emit (kept OUT of the change test, like the distances, so walking never
-- re-sends the document). Every call is guarded: a missing or odd QuestieDB just means no qdb fields.
local QDB_TRACKED = 8           -- spots per objective on the player's map, for a tracked quest (the map's layer)
local QDB_MAX_SPOTS = 400       -- spots read per objective at most (a common mob can have hundreds)
local QDB_MAX_DROPPERS = 8      -- NPCs / objects that drop an item objective, at most
local qdb = { ok = nil, cache = {} }

local function qdbReady()
    if qdb.ok ~= nil then return qdb.ok end
    qdb.ok = false
    local L = _G.LibQuestieDB
    if type(L) ~= "table" or type(L.RequireContract) ~= "function" then return false end
    local okC, okR = pcall(L.RequireContract, 1)
    if not (okC and okR == true) then return false end
    qdb.L = L
    qdb.Q = type(L.QuestDB) == "table" and L.QuestDB or _G.QuestDB
    qdb.N = type(L.NpcDB) == "table" and L.NpcDB or _G.NpcDB
    qdb.O = type(L.ObjectDB) == "table" and L.ObjectDB or _G.ObjectDB
    qdb.I = type(L.ItemDB) == "table" and L.ItemDB or _G.ItemDB
    -- areaId -> uiMapID: QuestieDB's support data, a Lua chunk in a string (as Questie's own ZoneDB loads it); the override wins
    local area2map = {}
    local okZ, zdb = pcall(function() return L.Support.Get("ZoneDB") end)
    for _, key in ipairs({ "areaIdToUiMapId", "areaIdToUiMapIdOverride" }) do
        local src = okZ and type(zdb) == "table" and type(zdb.private) == "table" and zdb.private[key] or nil
        local t = nil
        if type(src) == "string" then
            local f = (loadstring or load)(src)
            if f then local okT, tt = pcall(f); if okT and type(tt) == "table" then t = tt end end
        elseif type(src) == "table" then
            t = src
        end
        if t then for k, v in pairs(t) do if type(k) == "number" and type(v) == "number" then area2map[k] = v end end end
    end
    qdb.area2map = area2map
    qdb.ok = type(qdb.Q) == "table" and type(qdb.N) == "table" and next(area2map) ~= nil
    return qdb.ok
end

local function qdbCall(db, fn, id)
    if type(db) ~= "table" or type(db[fn]) ~= "function" then return nil end
    local ok, v = pcall(db[fn], id)
    if ok then return v end
end

-- a spawns table ({[areaId] = {{x, y}, ...}}) as { m = uiMapID, x, y (0..1) }
local function spawnsFrom(sp, into)
    if type(sp) ~= "table" then return end
    for area, coords in pairs(sp) do
        local m = qdb.area2map[area]
        if type(m) == "number" and m > 0 and type(coords) == "table" then
            for _, c in ipairs(coords) do
                if #into >= QDB_MAX_SPOTS then return end
                local x, y = type(c) == "table" and c[1], type(c) == "table" and c[2]
                if type(x) == "number" and type(y) == "number" and x >= 0 and y >= 0 then
                    into[#into + 1] = { m = m, x = x / 100, y = y / 100 }
                end
            end
        end
    end
end
-- one NPC's / object's spawns
local function spawnsOf(db, id, into) spawnsFrom(qdbCall(db, "spawns", id), into) end

local function lower(v) return type(v) == "string" and v ~= "" and v:lower() or nil end

-- QuestieDB's objectives, matched to the GAME's objective numbers by name (the game's text names the mob / item / object)
local function matchObjectives(qid, gameObjs)
    local qo = qdbCall(qdb.Q, "objectives", qid)
    if type(qo) ~= "table" then qo = {} end
    local cands = {}
    for _, c in ipairs(type(qo[1]) == "table" and qo[1] or {}) do
        cands[#cands + 1] = { kind = "npc", ids = { c[1] }, name = lower(c[2]) or lower(qdbCall(qdb.N, "name", c[1])) }
    end
    for _, c in ipairs(type(qo[2]) == "table" and qo[2] or {}) do
        cands[#cands + 1] = { kind = "obj", ids = { c[1] }, name = lower(c[2]) or lower(qdbCall(qdb.O, "name", c[1])) }
    end
    for _, c in ipairs(type(qo[3]) == "table" and qo[3] or {}) do
        cands[#cands + 1] = { kind = "item", ids = { c[1] }, name = lower(c[2]) or lower(qdbCall(qdb.I, "name", c[1])) }
    end
    for _, c in ipairs(type(qo[5]) == "table" and qo[5] or {}) do          -- kill credit: several NPCs count as one
        local ids = {}
        if type(c[1]) == "table" then for _, n in ipairs(c[1]) do ids[#ids + 1] = n end end
        if c[2] then ids[#ids + 1] = c[2] end
        cands[#cands + 1] = { kind = "npc", ids = ids, name = lower(c[3]) or lower(qdbCall(qdb.N, "name", c[2])) }
    end
    -- q33: a "scout" objective (Questie's triggerEnd: its text and its spot(s) per zone, e.g. "Scout through the Fargodeep Mine")
    local te = qdbCall(qdb.Q, "triggerEnd", qid)
    if type(te) == "table" and type(te[2]) == "table" then
        cands[#cands + 1] = { kind = "spot", ids = {}, sp = te[2], name = lower(te[1]) }
    end
    local out, used, open = {}, {}, {}
    for i, g in ipairs(gameObjs) do
        local t = lower(g.t)
        local hit = false
        if t then
            for k, c in ipairs(cands) do
                if not used[k] and c.name and t:find(c.name, 1, true) then out[i] = c; used[k] = true; hit = true; break end
            end
        end
        if not hit then open[#open + 1] = i end
    end
    -- one game objective and one QuestieDB objective left over (a renamed item / mob): they belong together
    local rest = {}
    for k = 1, #cands do if not used[k] then rest[#rest + 1] = cands[k] end end
    if #open == 1 and #rest == 1 then out[open[1]] = rest[1] end
    return out
end

local function spotsFor(c)
    local pts = {}
    if c.kind == "npc" then
        for _, id in ipairs(c.ids) do spawnsOf(qdb.N, id, pts) end
    elseif c.kind == "obj" then
        for _, id in ipairs(c.ids) do spawnsOf(qdb.O, id, pts) end
    elseif c.kind == "spot" then
        spawnsFrom(c.sp, pts)
    else                                                                -- an item: whoever drops it
        local npcs = qdbCall(qdb.I, "npcDrops", c.ids[1])
        if type(npcs) == "table" then for k, n in ipairs(npcs) do if k > QDB_MAX_DROPPERS then break end; spawnsOf(qdb.N, n, pts) end end
        local objs = qdbCall(qdb.I, "objectDrops", c.ids[1])
        if type(objs) == "table" then for k, o in ipairs(objs) do if k > QDB_MAX_DROPPERS then break end; spawnsOf(qdb.O, o, pts) end end
    end
    return pts
end

-- the static part, once per quest per session
-- q39 THE OBJECTIVES' WORDS AS THE GAME GIVES THEM NOW (device logs test15 / test18 / qdb: right after login the game's objective
-- texts come WITHOUT the creature's name - "4/4   slain" - until its name cache fills; the name match then found nothing and was kept
-- for the whole session, so no quest ever got its QuestieDB objective areas). The match is made again whenever the words change.
local function objSig(q)
    local t = {}
    for i, g in ipairs(q.obj or {}) do t[i] = g.t or "" end
    return table.concat(t, "|")
end
local function qdbQuest(q)
    local c = qdb.cache[q.id]
    local sig = objSig(q)
    if c and c.sig ~= sig then
        c.obj, c.cand, c.areas, c.sig = {}, {}, nil, sig
        for i, cand in pairs(matchObjectives(q.id, q.obj or {})) do c.obj[i] = spotsFor(cand); c.cand[i] = cand end
    end
    if c then return c end
    c = { obj = {}, cand = {}, sig = sig }
    local fin = qdbCall(qdb.Q, "finishedBy", q.id)
    if type(fin) == "table" then
        local npc = type(fin[1]) == "table" and fin[1][1] or nil
        local obj = type(fin[2]) == "table" and fin[2][1] or nil
        local pts = {}
        if npc then spawnsOf(qdb.N, npc, pts); c.turnName = qdbCall(qdb.N, "name", npc)
        elseif obj then spawnsOf(qdb.O, obj, pts); c.turnName = qdbCall(qdb.O, "name", obj) end
        if type(c.turnName) ~= "string" then c.turnName = nil end
        c.turnPts = pts
    end
    for i, cand in pairs(matchObjectives(q.id, q.obj or {})) do c.obj[i] = spotsFor(cand); c.cand[i] = cand end
    qdb.cache[q.id] = c
    return c
end

-- a map's size in yards (C_Map.GetMapWorldSize), once per map: on ONE map, distance = the normalized offset scaled by it, so the
-- spots never need a world conversion each (a common mob has hundreds); 1 x 1 if the client has no such call
local mapSize = {}
local function sizeOf(m)
    local sz = mapSize[m]
    if not sz then
        local ok, w, h = pcall(function() return C_Map.GetMapWorldSize(m) end)
        sz = (ok and type(w) == "number" and type(h) == "number" and w > 0 and h > 0) and { w, h } or { 1, 1 }
        mapSize[m] = sz
    end
    return sz[1], sz[2]
end

local function r4(v) return math.floor(v * 10000 + 0.5) / 10000 end

-- QuestieDB's blocks onto the document's quests (after the change test: the order follows the player)
local function attachQdb(doc)
    if not qdbReady() then return end
    local pm = doc.mapID
    local px, py = nil, nil
    if pm then
        local ok, pos = pcall(function() return C_Map.GetPlayerMapPosition(pm, "player") end)
        if ok and pos then
            local okXY, x, y = pcall(function() return pos:GetXY() end)
            if okXY and type(x) == "number" and type(y) == "number" and WC.isPlain(x) and WC.isPlain(y) then px, py = x, y end
        end
    end
    local w, h = 1, 1
    if pm then w, h = sizeOf(pm) end
    -- squared yards to a spot ON THE PLAYER'S MAP (anything else is "elsewhere")
    local function d2(pt)
        if pt.m ~= pm or not px then return math.huge end
        return ((pt.x - px) * w) ^ 2 + ((pt.y - py) * h) ^ 2
    end
    local maps = {}
    local function out(pt, extra)
        maps[pt.m] = true
        local e = { m = pt.m, x = r4(pt.x), y = r4(pt.y) }
        if extra then for k, v in pairs(extra) do e[k] = v end end
        return e
    end
    -- the nearest spot on the player's map, or else the first one (elsewhere: only its map's name is shown)
    local function nearest(pts)
        local best, bd = nil, math.huge
        for _, pt in ipairs(pts) do local d = d2(pt); if not best or d < bd then best, bd = pt, d end end
        return best
    end
    -- q38 THE GAME'S POINT IS THE QUEST'S OWN ONLY WHEN IT IS IN THIS ZONE (the user after test20, D's diagnosis: in Elwynn the game
    -- gives Westfall's quests a point CLAMPED to Elwynn's border, e.g. 92744 "Murloc Gills" at 0.018, 0.729, so QuestieDB's real spots
    -- were never attached): own = the quest log's zone is this map, or QuestieDB puts one of its objectives on this map, or QuestieDB
    -- knows none of its objectives. Otherwise the point moves aside (`ex` / `ey`, `edge`: the direction hint) and the quest gets
    -- QuestieDB's spots as if the game showed none, so the room and the map show them "in Westfall" / on their own map
    local pmName = pm and TS(function() local i = C_Map.GetMapInfo(pm); return i and i.name end) or nil
    local function ownPoint(q, c)
        if q.zone and pmName and q.zone == pmName then return true end
        local any = false
        for _, pts in pairs(c.obj) do
            for _, pt in ipairs(pts) do any = true; if pt.m == pm then return true end end
        end
        if any then return false end
        -- q39 (D's real-data check: 92742 "Testing the Wells", log zone Westfall, clamped at 0.144, 0.819, QuestieDB knows no spot): with
        -- nothing from QuestieDB, a point of ANOTHER zone's quest in this map's border band is the clamp, not a place here
        local edge = math.min(q.x, 1 - q.x, q.y, 1 - q.y) < 0.2
        return not (q.zone and pmName and q.zone ~= pmName and edge)
    end
    for _, q in ipairs(doc.list) do
        local c = qdbQuest(q)
        if q.x and q.y and not ownPoint(q, c) then
            q.ex, q.ey, q.edge = q.x, q.y, true
            q.x, q.y = nil, nil
        end
        local block = { src = "qdb" }
        if c.turnName and c.turnPts and #c.turnPts > 0 then
            local pt = nearest(c.turnPts)
            if pt then block.turnin = { out(pt, { n = c.turnName }) } end
        end
        -- q39 (the user, a GENERAL rule for every quest: "it points to the right place but the quest area is undefined"): the game gives
        -- a point at most, never an area, so EVERY quest gets QuestieDB's objective spots; a game point stays the arrow's target
        do
            local objs, cap = {}, (q.watch ~= nil) and QDB_TRACKED or 1
            for i, pts in pairs(c.obj) do
                local here = {}
                for _, pt in ipairs(pts) do if pt.m == pm then here[#here + 1] = pt end end
                if #here > 0 then
                    table.sort(here, function(a, b) return d2(a) < d2(b) end)
                    for k = 1, math.min(cap, #here) do objs[#objs + 1] = out(here[k], { i = i }) end
                elseif #pts > 0 then
                    local pt = nearest(pts)
                    if pt then objs[#objs + 1] = out(pt, { i = i }) end
                end
            end
            if #objs > 0 then block.obj = objs end
        end
        if block.turnin or block.obj then q.qdb = block end
    end
    local names = {}
    for m in pairs(maps) do
        local ok, info = pcall(function() return C_Map.GetMapInfo(m) end)
        local n = ok and type(info) == "table" and TS(function() return info.name end) or nil
        if n then names[tostring(m)] = n end
    end
    if next(names) then doc.qdbMaps = names end
end
WC.questieAttach = attachQdb        -- for the harness

-- q47 (Spells' Smart Y, PadMap m74; the user: "if there is a quest Item that I am supposed to use on them and map that to the smart y
-- automatically"): READ ONLY. The active quests that carry a usable quest item (the game's own: GetQuestLogSpecialItemInfo), each with
-- the NPCs / objects its objectives name - QuestieDB's ids when it is installed (the npcs, the objects, the kill-credit groups) - and
-- the objectives' own words (a name to match when QuestieDB is not there). -> { { q, i (log index), item, icon, focus, npc = {id=true},
-- obj = {id=true}, words = {"lower text", ...} }, ... }
WC.questItemTargets = function()
    local out = {}
    local focus = superTracked()
    local okN, nEntries = CALL(function() return C_QuestLog.GetNumQuestLogEntries() end)
    if not (okN and type(nEntries) == "number") then return out end
    local have = qdbReady()
    for i = 1, nEntries do
        local ok, info = CALL(function() return C_QuestLog.GetInfo(i) end)
        local qid = ok and type(info) == "table" and not TB(function() return info.isHeader end) and TN(function() return info.questID end)
        if qid then
            local okI, link, icon = CALL(function() return GetQuestLogSpecialItemInfo(i) end)
            local item = okI and type(link) == "string" and tonumber(link:match("item:(%d+)")) or nil
            if item then
                local e = { q = qid, i = i, item = item, icon = type(icon) == "number" and icon or nil, focus = (qid == focus) or nil,
                            npc = {}, obj = {}, words = {} }
                if have then
                    local qo = qdbCall(qdb.Q, "objectives", qid)
                    if type(qo) == "table" then
                        for _, c in ipairs(type(qo[1]) == "table" and qo[1] or {}) do if c[1] then e.npc[c[1]] = true end end
                        for _, c in ipairs(type(qo[2]) == "table" and qo[2] or {}) do if c[1] then e.obj[c[1]] = true end end
                        for _, c in ipairs(type(qo[5]) == "table" and qo[5] or {}) do
                            if type(c[1]) == "table" then for _, n in ipairs(c[1]) do e.npc[n] = true end end
                            if c[2] then e.npc[c[2]] = true end
                        end
                    end
                end
                local okO, objs = CALL(function() return C_QuestLog.GetQuestObjectives(qid) end)
                for _, o in ipairs(okO and type(objs) == "table" and objs or {}) do
                    local t = TS(function() return o.text end)
                    if t then e.words[#e.words + 1] = t:lower() end
                end
                out[#out + 1] = e
            end
        end
    end
    return out
end
-- q56 (bags-act1, the user's pick 2026-11-13: the Destroy picker's Suggested list never offers "items a tracked quest objective needs"):
-- READ ONLY. What the quests in the log ask you to carry: the item ids of QuestieDB's item objectives (qo[3]) when it is installed,
-- and the game's own item objectives' words (lower case, "wolf meat: 3/8") for a name match without it. Every quest in the log
-- counts, tracked or not (an untracked quest's item is no safer to delete). -> { ids = { [itemID] = true }, words = { "..." } }
WC.questNeedItems = function()
    local out = { ids = {}, words = {} }
    local okN, nEntries = CALL(function() return C_QuestLog.GetNumQuestLogEntries() end)
    if not (okN and type(nEntries) == "number") then return out end
    local have = qdbReady()
    for i = 1, math.min(nEntries, 100) do
        local ok, info = CALL(function() return C_QuestLog.GetInfo(i) end)
        local qid = ok and type(info) == "table" and not TB(function() return info.isHeader end) and TN(function() return info.questID end)
        if qid then
            if have then
                local qo = qdbCall(qdb.Q, "objectives", qid)
                if type(qo) == "table" and type(qo[3]) == "table" then
                    for _, c in ipairs(qo[3]) do if type(c) == "table" and type(c[1]) == "number" then out.ids[c[1]] = true end end
                end
            end
            local okO, objs = CALL(function() return C_QuestLog.GetQuestObjectives(qid) end)
            for _, o in ipairs(okO and type(objs) == "table" and objs or {}) do
                if TS(function() return o.type end) == "item" then
                    local t = TS(function() return o.text end)
                    if t then out.words[#out.words + 1] = t:lower() end
                end
            end
        end
    end
    return out
end
-- q77 THE BAG ITEM'S QUESTS (bags-trash1; the user, 2026-12-07: "when looking at a quest Item I want to be able to see what quest that its
-- for (and that quest needs to be color coded so I know if its a low level quest"): READ ONLY, for the Bags room's tooltip.
-- WC.questsForItem(id, name, bag, slot, startQid) -> { { id, t = title, lv = the game's difficulty level, tv = trivial }, ... }: the quests
-- the item is for, from the game's own data only - the item's tooltip lines of the quest-title kind (Enum.TooltipDataLineType.QuestTitle,
-- matched to the log by title), the quest whose tracker item it is (GetQuestLogSpecialItemInfo), the log's item objectives (the item's name
-- in the objective's own words), QuestieDB when it is installed (the quest's item objectives, the item's relatedQuests / startQuest) and the
-- quest the item begins (startQid: C_Container.GetContainerItemQuestInfo). A quest out of the log is listed only for the quest the item
-- begins (its title and level from the game or QuestieDB). The log's index is built once per quest-log change (QUEST_LOG_UPDATE /
-- QUEST_ACCEPTED / QUEST_REMOVED / QUEST_TURNED_IN / PLAYER_LEVEL_UP); the tooltip is never read in a fight. Nothing known = an empty
-- list. No screen read, no cell, no row, no CVar / binding / macro.
-- q79 (the user, 2026-12-08: "I have a bunch of quest Items that don't have a quest name listed. Does that mean there's no quest active
-- for it? Can we make that more clear somehow?"): the second value is the item's STATUS, so the app never shows a blank -
--   "log"    a quest of the log uses it (the entries above);
--   "start"  it begins a quest: that entry has st, and ws = "log" when the quest is in the log, "done" when the game flags it completed
--            (C_QuestLog.IsQuestFlaggedCompleted, read only), nil when not taken yet;
--   "notlog" no quest of the log matched, but QuestieDB (installed) names quests for it (the item's relatedQuests): entries { id, t, nl },
--            up to QFI_NOTLOG_MAX, each dn when the game flags it completed;
--   "done"   as "notlog", every one of them done;
--   "none"   nothing at all (without QuestieDB: no quest of the log, no quest it begins; with it: QuestieDB knows none either).
-- In a fight (no tooltip read) "none" is never claimed: no status, asked again after it.
do
    local QFI_NOTLOG_MAX = 4            -- q79: QuestieDB's quests out of the log listed for one item, at most
    local qfi = { dirty = true, log = {}, byTitle = {}, ids = {}, words = {}, cache = {} }
    function qfi.add(map, k, qid)
        local l = map[k]
        if not l then l = {}; map[k] = l end
        l[#l + 1] = qid
    end
    function qfi.build()
        qfi.dirty = false
        qfi.log, qfi.byTitle, qfi.ids, qfi.words, qfi.cache = {}, {}, {}, {}, {}
        local okN, nEntries = CALL(function() return C_QuestLog.GetNumQuestLogEntries() end)
        if not (okN and type(nEntries) == "number") then return end
        local have = qdbReady()
        for i = 1, math.min(nEntries, 100) do
            local ok, info = CALL(function() return C_QuestLog.GetInfo(i) end)
            local qid = ok and type(info) == "table" and not TB(function() return info.isHeader end) and TN(function() return info.questID end)
            if qid then
                local e = { id = qid, t = TS(function() return info.title end) or TS(function() return C_QuestLog.GetTitleForQuestID(qid) end),
                            lv = TN(function() return C_QuestLog.GetQuestDifficultyLevel(qid) end) or TN(function() return info.level end),
                            tv = TB(function() return C_QuestLog.IsQuestTrivial(qid) end) or nil }
                qfi.log[qid] = e
                if e.t then qfi.byTitle[e.t:lower()] = qid end
                local okI, link = CALL(function() return GetQuestLogSpecialItemInfo(i) end)
                local item = okI and type(link) == "string" and WC.isPlain(link) and tonumber(link:match("item:(%d+)")) or nil
                if item then qfi.add(qfi.ids, item, qid) end
                if have then
                    local qo = qdbCall(qdb.Q, "objectives", qid)
                    if type(qo) == "table" and type(qo[3]) == "table" then
                        for _, c in ipairs(qo[3]) do if type(c) == "table" and type(c[1]) == "number" then qfi.add(qfi.ids, c[1], qid) end end
                    end
                end
                local okO, objs = CALL(function() return C_QuestLog.GetQuestObjectives(qid) end)
                for _, o in ipairs(okO and type(objs) == "table" and objs or {}) do
                    if TS(function() return o.type end) == "item" then
                        local t = TS(function() return o.text end)
                        if t then qfi.words[#qfi.words + 1] = { w = t:lower(), q = qid } end
                    end
                end
            end
        end
    end
    -- the quest titles the item's own tooltip names (the game's line kind; none on a build without the kind)
    function qfi.tipTitles(bag, slot)
        local out = {}
        if type(bag) ~= "number" or type(slot) ~= "number" or not (C_TooltipInfo and C_TooltipInfo.GetBagItem) then return out end
        local kind = SN(function() return Enum.TooltipDataLineType.QuestTitle end)
        if type(kind) ~= "number" then return out end
        local ok, data = CALL(function() return C_TooltipInfo.GetBagItem(bag, slot) end)
        local lines = ok and type(data) == "table" and S(function() return data.lines end)
        for _, ln in ipairs(type(lines) == "table" and lines or {}) do
            if type(ln) == "table" and SN(function() return ln.type end) == kind then
                local t = TS(function() return ln.leftText end)
                if t then out[#out + 1] = t end
            end
        end
        return out
    end
    -- q79: a quest out of the log: its title (the game's, else QuestieDB's), its level (the same), whether the game flags it done
    function qfi.title(qid)
        local t = TS(function() return C_QuestLog.GetTitleForQuestID(qid) end)
        if not t and qdbReady() then
            local v = qdbCall(qdb.Q, "name", qid)
            if type(v) == "string" and v ~= "" then t = v end
        end
        return t
    end
    function qfi.level(qid)
        local lv = TN(function() return C_QuestLog.GetQuestDifficultyLevel(qid) end)
        if not lv and qdbReady() then
            local v = qdbCall(qdb.Q, "questLevel", qid)
            if type(v) == "number" and v > 0 then lv = v end
        end
        return lv
    end
    function qfi.done(qid) return S(function() return C_QuestLog.IsQuestFlaggedCompleted(qid) end) == true end
    function qfi.find(id, name, bag, slot, startQid)
        local out, seen = {}, {}
        local function put(qid, e)
            if seen[qid] or not (e and e.t) then return end
            seen[qid] = true
            out[#out + 1] = { id = qid, t = e.t, lv = e.lv, tv = e.tv }
        end
        local function inLog(qid) if type(qid) == "number" then put(qid, qfi.log[qid]) end end
        for _, t in ipairs(qfi.tipTitles(bag, slot)) do
            local qid = qfi.byTitle[t:lower()]
            if qid then inLog(qid) elseif not seen[t] then seen[t] = true; out[#out + 1] = { t = t } end
        end
        for _, qid in ipairs(qfi.ids[id] or {}) do inLog(qid) end
        local rel = nil
        if qdbReady() then
            rel = qdbCall(qdb.I, "relatedQuests", id)
            if type(rel) == "table" then for _, qid in ipairs(rel) do inLog(qid) end else rel = nil end
        end
        local n = type(name) == "string" and name ~= "" and name:lower() or nil
        if n then for _, w in ipairs(qfi.words) do if w.w:find(n, 1, true) then inLog(w.q) end end end
        -- the quest the item begins: its title and level from the game, else QuestieDB; q79: labelled as begun (st) wherever it stands -
        -- in the log (ws "log", the log's own entry), done (ws "done"), or not taken yet
        local sq = startQid
        if type(sq) ~= "number" and qdbReady() then sq = qdbCall(qdb.I, "startQuest", id) end
        if type(sq) == "number" and sq > 0 then
            local e = qfi.log[sq]
            if e then
                local had = false
                for _, q in ipairs(out) do if q.id == sq then q.st = true; q.ws = "log"; had = true end end
                if not had then seen[sq] = true; out[#out + 1] = { id = sq, t = e.t, lv = e.lv, tv = e.tv, st = true, ws = "log" } end
            elseif not seen[sq] then
                seen[sq] = true
                local done = qfi.done(sq)
                out[#out + 1] = { id = sq, t = qfi.title(sq), lv = (not done) and qfi.level(sq) or nil, st = true, ws = done and "done" or nil }
            end
        end
        local logged, starts = false, false
        for _, q in ipairs(out) do if q.st then starts = true else logged = true end end
        -- q79: no quest of the log matched: the quests QuestieDB names for the item, out of the log (grey in the app), done or not
        local notlog, alldone = 0, true
        if not logged and rel then
            for _, qid in ipairs(rel) do
                if notlog >= QFI_NOTLOG_MAX then break end
                if type(qid) == "number" and qid > 0 and not seen[qid] then
                    seen[qid] = true
                    notlog = notlog + 1
                    local done = qfi.done(qid)
                    if not done then alldone = false end
                    out[#out + 1] = { id = qid, t = qfi.title(qid), nl = true, dn = done or nil }
                end
            end
        end
        local st = logged and "log" or starts and "start" or notlog > 0 and (alldone and "done" or "notlog") or "none"
        return out, st
    end
    WC.questsForItem = function(id, name, bag, slot, startQid)
        if type(id) ~= "number" then return {}, nil end
        if qfi.dirty then qfi.build() end
        local fight = InCombatLockdown()
        local key = table.concat({ id, name or "", bag or "", slot or "", startQid or "" }, ":")
        local got = qfi.cache[key]
        if got then return got[1], got[2] end
        local list, st = qfi.find(id, name, (not fight) and bag or nil, (not fight) and slot or nil, startQid)
        if fight then
            if st == "none" then st = nil end               -- q79: no tooltip read in a fight, so "none" is not known there
        else
            qfi.cache[key] = { list, st }                   -- a fight's answer (no tooltip read) is asked again after it
        end
        return list, st
    end
    local fr = CreateFrame("Frame")
    for _, e in ipairs({ "QUEST_LOG_UPDATE", "QUEST_ACCEPTED", "QUEST_REMOVED", "QUEST_TURNED_IN", "PLAYER_LEVEL_UP" }) do
        pcall(fr.RegisterEvent, fr, e)
    end
    -- q88 (issue 767, a player: "All quest items in bags show as they do not have a quest associated with them"): the bags were matched to
    -- the log only when a bag changed, so items read before the log had loaded, or before its quest was taken, kept "none". The bags are now
    -- asked for again (WC.bagsAgain) when the log changed in a way that matters to them - its quests, or the words of their item objectives
    -- without the counts (a kill or a pick-up changes only those) -, looked at once a second at most, in a fight only after it
    function qfi.sig()
        local out = {}
        local okN, n = CALL(function() return C_QuestLog.GetNumQuestLogEntries() end)
        for i = 1, math.min(okN and type(n) == "number" and n or 0, 100) do
            local ok, info = CALL(function() return C_QuestLog.GetInfo(i) end)
            local qid = ok and type(info) == "table" and not TB(function() return info.isHeader end) and TN(function() return info.questID end)
            if qid then
                out[#out + 1] = qid
                local okO, objs = CALL(function() return C_QuestLog.GetQuestObjectives(qid) end)
                for _, o in ipairs(okO and type(objs) == "table" and objs or {}) do
                    if TS(function() return o.type end) == "item" then out[#out + 1] = ((TS(function() return o.text end) or ""):gsub("%d+", "")) end
                end
            end
        end
        return table.concat(out, "|")
    end
    function qfi.look()
        qfi.due = nil
        if InCombatLockdown() then qfi.late = true return end
        qfi.late = nil
        local s = qfi.sig()
        if s == qfi.sigWas then return end
        qfi.sigWas = s
        qfi.dirty = true
        if type(WC.bagsAgain) == "function" then WC.bagsAgain("questlog") end
    end
    function qfi.lookSoon()
        if qfi.due then return end
        qfi.due = true
        C_Timer.After(1, function() pcall(qfi.look) end)
    end
    pcall(fr.RegisterEvent, fr, "PLAYER_REGEN_ENABLED")
    pcall(fr.SetScript, fr, "OnEvent", function(_, e)
        if e == "PLAYER_REGEN_ENABLED" then if qfi.late then qfi.lookSoon() end return end
        qfi.dirty = true
        qfi.lookSoon()
    end)
end
WC.questieReset = function() qdb.ok = nil; qdb.cache = {}; for k in pairs(mapSize) do mapSize[k] = nil end end

-- ---------------------------------------------------------------- emission

local lastKey = nil
local areasSend                         -- q33 (below): QuestieDB's objective areas, after each quests document

-- Collect, and send if changed (or forced). Returns true when something was written.
-- Does NOT push: callers decide, so a heartbeat ride-along costs no flush of its own.
local function emitQuests(force)
    local doc, dist = WC.collectQuests()
    local key = WC.encode(doc)
    if key == lastKey and not force then return false end
    lastKey = key
    for _, q in ipairs(doc.list) do q.dist = dist[q.id] end
    -- q64: the item's cooldown goes as the seconds left (the game's clock stays here, in the change test above)
    local now = GetTime()
    for _, q in ipairs(doc.list) do
        local cd = q.si and q.si.cd
        if cd and cd.s then
            local l = math.floor((cd.s + cd.d - now) * 10 + 0.5) / 10
            cd.s = nil
            if l > 0 then cd.l = l elseif not cd.h then q.si.cd = nil end
        end
    end
    pcall(attachQdb, doc)               -- q19: QuestieDB's spots, outside the change test (they follow the player)
    WC.send(WC.encode({ type = "quests", q = doc }))
    if areasSend then pcall(areasSend, doc) end      -- q33: sent only when the map or the unfinished objectives changed
    pcall(wantRewardTips, doc.list)                  -- q63: the new reward items' tooltips, a few a second
    return true
end

-- QUEST_LOG_UPDATE arrives in bursts (several per frame on a kill), so coalesce.
local queued = false
local function soon()
    if queued then return end
    queued = true
    C_Timer.After(0.25, function()
        queued = false
        if emitQuests(false) then WC.push() end
    end)
end
-- q59: another add-on that registers a pad row mid-session (ActionBar cb2b's lazy castbar row) asks for the document again: Home's
-- pad copy rides on it (emitQuests sends only when the document, the pad's rows with it, really changed)
WC.questsSoon = soon
-- q87: Spoken's own word that the queue changed (a line started, ended, was stopped) or a part was switched; what the quests' events
-- make of the kept answers. After an event the quest is asked again a moment later too: Spoken learns of it by the same event
function WC.spk.listen()
    local sp = rawget(_G, "Spoken")
    if WC.spk.on or type(sp) ~= "table" or type(sp.RegisterCallback) ~= "function" then return end
    local function all() WC.spk.has = {}; soon() end
    WC.spk.on = pcall(function()
        sp:RegisterCallback("AUDIO_CHANGED", function()
            if WC.spk.due then return end
            WC.spk.due = true
            C_Timer.After(0.1, function() WC.spk.due = nil; if WC.spk.look() then soon() end end)
        end)
        sp:RegisterCallback("PART_SWITCHED", all)
        sp:RegisterCallback("VOICE_PACKS_LOADED", all)
    end)
end
do
    local sf = CreateFrame("Frame")
    sf:SetScript("OnEvent", function(_, e, a1, a2)
        WC.spk.listen()
        if not WC.spk.on then return end
        local function again()
            if e == "PLAYER_LOGIN" or e == "PLAYER_ENTERING_WORLD" then WC.spk.has = {}
            else for _, id in pairs({ a1, a2 }) do if type(id) == "number" then WC.spk.has[id] = nil end end end
        end
        if e == "PLAYER_ENTERING_WORLD" and not (a1 or a2) then return end      -- a loading screen: nothing new
        again()
        C_Timer.After(1.5, function() again(); soon() end)
    end)
    for _, e in ipairs({ "PLAYER_LOGIN", "PLAYER_ENTERING_WORLD", "QUEST_ACCEPTED", "QUEST_REMOVED", "QUEST_TURNED_IN" }) do
        pcall(function() sf:RegisterEvent(e) end)
    end
end

-- q72: the focus let go when its quest leaves the tracker (defined with the quest actions, below)
local unfocusUntracked

local f = CreateFrame("Frame")
f:SetScript("OnEvent", function(_, e, a1, a2)
    -- q73: a quest event (the game's auto-track comes with one); a super-track change is looked at a moment later.
    -- q75 (issue 650): a TRACKER change is no longer one of them - the player's own Track in the game's quest log changes the
    -- tracker, and was taken for the game's auto-track (the player's pick put back: "nothing happens"); the game's own auto-watch on
    -- an objective update still comes with its UNIT_QUEST_LOG_CHANGED / QUEST_LOG_UPDATE. A quest ADDED is remembered (addId).
    if e == "QUEST_LOG_UPDATE" or e == "QUEST_ACCEPTED" or e == "QUEST_TURNED_IN"
        or e == "QUEST_REMOVED" or e == "UNIT_QUEST_LOG_CHANGED" then
        keep.logAt = GetTime()
    elseif e == "QUEST_WATCH_LIST_CHANGED" then
        if type(a1) == "number" and a2 == true then keep.addId, keep.addAt = a1, GetTime() end
    elseif e == "SUPER_TRACKING_CHANGED" then
        if keep.id and keepCheck then C_Timer.After(KEEP_AFTER_S, function() pcall(keepCheck) end) end
        -- q76: whose change it was, looked at once q73's hold had its say (its restore is ours, tagged)
        if keep.pickCheck then C_Timer.After(KEEP_AFTER_S, function() pcall(keep.pickCheck) end) end
    end
    -- q72: the game's own untrack (its tracker's menu, a shift-click) of the focused quest unfocuses it; QUEST_WATCH_LIST_CHANGED
    -- names the quest and added (false: removed); a build that names none: the focus of the last look, if the tracker had it then.
    -- q75: only a watch the PLAYER had put on (Manual at the last look): an Automatic watch the game takes back by itself is not the
    -- player's untrack, and the focus the player chose stays
    if e == "QUEST_WATCH_LIST_CHANGED" and unfocusUntracked then
        if type(a1) == "number" then
            if a2 ~= true then pcall(unfocusUntracked, a1, "the game's untrack", true) end
        elseif focusSeen.watched and focusSeen.id then
            pcall(unfocusUntracked, focusSeen.id, "the game's untrack", true)
        end
    end
    -- q63: the rewards are read again after a log change or a new level; an item the client had not loaded yet asks once more
    -- in a fight the rewards read before it stand (a kill's QUEST_LOG_UPDATE reads nothing again); they are read after it
    if e == "QUEST_LOG_UPDATE" or e == "PLAYER_LEVEL_UP" then
        local okC, fight = pcall(InCombatLockdown)
        if okC and fight then rwStale = true else rwCache = {} end
    end
    if e == "PLAYER_REGEN_ENABLED" and rwStale then rwStale = false; rwCache = {} end
    if e == "GET_ITEM_INFO_RECEIVED" then
        if not rwWaiting then return end
        rwWaiting = false
    end
    if e == "BAG_UPDATE_COOLDOWN" and not siAny then return end      -- q64: only while a quest's item could show a cooldown
    soon()
end)
local WANT = {
    "PLAYER_ENTERING_WORLD", "QUEST_LOG_UPDATE", "QUEST_ACCEPTED", "QUEST_REMOVED",
    "QUEST_TURNED_IN", "QUEST_WATCH_LIST_CHANGED", "SUPER_TRACKING_CHANGED",
    -- q73: a quest objective's update (the game's auto-track rides it)
    "UNIT_QUEST_LOG_CHANGED",
    "ZONE_CHANGED_NEW_AREA", "PLAYER_LEVEL_UP",
    -- joining or leaving a group changes whether Share Quest can be used
    "GROUP_ROSTER_UPDATE",
    -- combat state gates the app's buttons (no injected commands in combat)
    "PLAYER_REGEN_DISABLED", "PLAYER_REGEN_ENABLED",
    -- q63: a reward item's name the client had not loaded yet
    "GET_ITEM_INFO_RECEIVED",
    -- q64: a quest item's cooldown started or ended (the tracker's own event for its item button)
    "BAG_UPDATE_COOLDOWN",
}
local missing = {}
for _, e in ipairs(WANT) do
    local ok, registered = pcall(function() return f:RegisterEvent(e) end)
    if not ok or registered == false then missing[#missing + 1] = e end
end
if #missing > 0 then
    pcall(function() WC.send(WC.encode({ type = "cap", quests = QV, missingEvents = missing })) end)
end

-- QUESTIEDB (q18; the user's picks 2026-10-06 via tracking: "Read Questie in the game", "QuestieDB only, nothing of Questie's on
-- top"). An OPTIONAL data source: the data-only add-on behind Questie (github.com/Questie/QuestieDB, GPLv3), read only when the user
-- has installed it; `## OptionalDeps: QuestieDB` loads it before us. Nothing of it is bundled, and nothing of Questie is drawn.
-- This version only PROBES it, once, read-only, a few seconds into the world: is it there, its data contract, its memory, how long
-- a lookup takes, and how many quests of the player's own log it knows (its docs: the original quests with Forever coordinates,
-- plus some Forever-new zones). One "questiedb" document; without it, present = false. Nothing is shown from it yet.
local QDB_PROBE_DELAY = 5
local function questieProbe()
    local L = _G.LibQuestieDB
    local out = { type = "questiedb", v = QV, present = type(L) == "table" }
    if out.present then
        out.contract = TN(function() return L.contractVersion end)
        local okC, okReq, msg = pcall(function() return L.RequireContract(1) end)
        out.ok = (okC and okReq == true) and true or false
        if not out.ok then out.why = tostring(okC and msg or okReq) end
        pcall(function() UpdateAddOnMemoryUsage() end)
        out.memKB = TN(function() return math.floor(GetAddOnMemoryUsage("QuestieDB") + 0.5) end)
        local Q = type(L.QuestDB) == "table" and L.QuestDB or _G.QuestDB
        if out.ok and type(Q) == "table" and type(Q.name) == "function" then
            local function knows(id)
                local okN, name = pcall(Q.name, id)
                return okN and type(name) == "string" and name ~= ""
            end
            -- the player's own log: how much of it the database knows
            local known, total, unknown = 0, 0, {}
            local n = TN(function() return C_QuestLog.GetNumQuestLogEntries() end) or 0
            for i = 1, n do
                local okI, info = CALL(function() return C_QuestLog.GetInfo(i) end)
                if okI and type(info) == "table" and not info.isHeader and type(info.questID) == "number" then
                    total = total + 1
                    if knows(info.questID) then known = known + 1 elseif #unknown < 8 then unknown[#unknown + 1] = info.questID end
                end
            end
            out.log = { known = known, total = total, unknown = unknown }
            -- two samples: an original quest, and a Forever-new id seen in this player's log on 2026-10-06
            out.sample = { [1] = knows(15), [2] = knows(94466) }
            -- one lookup's cost
            if type(Q.startedBy) == "function" then
                local t0 = debugprofilestop()
                pcall(Q.startedBy, 15)
                out.lookupMs = math.floor((debugprofilestop() - t0) * 100 + 0.5) / 100
            end
        end
    end
    pcall(function() WC.send(WC.encode(out)); WC.push() end)
    return out
end
WC.questieProbe = questieProbe          -- for the harness

-- QUESTIEDB'S MAP DATA, MEASURED FOR MAP (q20; the user's pick 2026-10-06 via tracking: "Try QuestieDB's NPC + node data first";
-- this add-on stays the ONE QuestieDB reader). A second probe document, "questiedbmap", once per session right after the first,
-- never on the regular feed. On the player's current uiMap: NPC services per type (count + QDB_SAMPLES samples), rares, and a
-- list of named objects (mailbox, herbs, ore, chests), plus what the full passes cost. Core's coordinate self test comes first.
-- It runs as a coroutine with QDB_SCAN_MS of work per frame, so the one-time pass over every NPC never hitches the game; nothing
-- that can yield sits inside a pcall (Lua 5.1 cannot yield across one): the coroutine itself is the guard, and an error still
-- sends what was gathered. Afterwards QuestieDB's field caches are dropped (InvalidateCache), so the pass leaves nothing behind.
local QDB_SCAN_MS = 4          -- work per frame, ms
local QDB_SAMPLES = 3
-- + BATTLEMASTER, PETITIONER (the guild master), TABARD_DESIGNER (Map, 2026-10-12, approved via tracking: the map's NPC icons give
-- them the game's own icons, and a seen one is classified by these flags)
local QDB_SERVICES = { "VENDOR", "REPAIR", "TRAINER", "FLIGHT_MASTER", "INNKEEPER", "BANKER", "AUCTIONEER", "STABLEMASTER",
    "SPIRIT_HEALER", "BATTLEMASTER", "PETITIONER", "TABARD_DESIGNER" }
-- Classic's npcFlags, used only when QuestieDB's own enum is unreadable (Forever's flavour falls back to Classic's rules)
local QDB_FLAGS_CLASSIC = { VENDOR = 4, FLIGHT_MASTER = 8, TRAINER = 16, SPIRIT_HEALER = 32, INNKEEPER = 128, BANKER = 256,
    AUCTIONEER = 4096, STABLEMASTER = 8192, REPAIR = 16384, PETITIONER = 512, TABARD_DESIGNER = 1024, BATTLEMASTER = 2048 }
local QDB_OBJECTS = { "Mailbox", "Peacebloom", "Silverleaf", "Earthroot", "Mageroyal", "Briarthorn", "Copper Vein", "Tin Vein",
    "Silver Vein", "Battered Chest", "Solid Chest" }
-- Classic's flags have ONE trainer bit; the subname ("Warrior Trainer") tells a class trainer from the rest
local QDB_CLASSES = { Warrior = true, Paladin = true, Hunter = true, Rogue = true, Priest = true, Shaman = true, Mage = true,
    Warlock = true, Druid = true }

local function hasBit(v, b) return type(b) == "number" and b > 0 and v % (2 * b) >= b end
local function r4(v) return math.floor(v * 10000 + 0.5) / 10000 end

-- the service flag values: QuestieDB's own enum for this flavour (its rules' table when the flavour has none), else Classic's
local function flagBits()
    local L = qdb.L
    local bits, from = {}, "builtin"
    local okF, t, src = pcall(function()
        local E, fl = L.Enum.byExpansion, L.flavor
        local e = E[fl.expansion] and E[fl.expansion].npcFlags
        if type(e) == "table" then return e, fl.expansion end
        return fl.rules and E[fl.rules] and E[fl.rules].npcFlags, fl.rules
    end)
    if okF and type(t) == "table" then from = tostring(src) end
    for _, k in ipairs(QDB_SERVICES) do
        local b = okF and type(t) == "table" and t[k]
        bits[k] = type(b) == "number" and b or QDB_FLAGS_CLASSIC[k]
    end
    return bits, from
end

local function isService(f, bits)
    if type(f) ~= "number" or f <= 0 then return false end
    for _, k in ipairs(QDB_SERVICES) do if hasBit(f, bits[k]) then return true end end
    return false
end

-- runs body(st) as a coroutine, QDB_SCAN_MS of work per frame (body yields through st.pause / st.phase), and calls
-- finish(result, err) once. With st.calm it waits, not resuming, while the player is in a fight. Nothing that yields may sit
-- inside a pcall (Lua 5.1): the coroutine is the guard.
local function sliced(st, body, finish)
    st.phase, st.slice, st.cpu, st.frames = st.phase or "start", 0, {}, {}
    st.pause = function() if debugprofilestop() - st.slice > QDB_SCAN_MS then coroutine.yield() end end
    st.phaseTo = function(p) coroutine.yield(); st.phase = p end
    local co = coroutine.create(function() return body(st) end)
    local function step()
        if st.calm then
            local okC, fight = pcall(InCombatLockdown)
            if okC and fight then C_Timer.After(0.5, step); return end
        end
        st.slice = debugprofilestop()
        local ok, res = coroutine.resume(co)
        local p = st.phase
        st.cpu[p] = (st.cpu[p] or 0) + (debugprofilestop() - st.slice)
        st.frames[p] = (st.frames[p] or 0) + 1
        if not ok then finish(nil, res)
        elseif coroutine.status(co) == "dead" then finish(res)
        else C_Timer.After(0, step) end
    end
    C_Timer.After(0, step)
end

-- one NPC's / object's spawns on the areas of ONE uiMap: the count, and the first as a 0..1 spot
local function spotHere(db, id, here)
    local sp = qdbCall(db, "spawns", id)
    if type(sp) ~= "table" then return nil, 0 end
    local first, n = nil, 0
    for area, coords in pairs(sp) do
        if here[area] and type(coords) == "table" then
            for _, c in ipairs(coords) do
                local x, y = type(c) == "table" and c[1], type(c) == "table" and c[2]
                if type(x) == "number" and type(y) == "number" and x >= 0 and y >= 0 then
                    n = n + 1
                    if not first then first = { x = r4(x / 100), y = r4(y / 100) } end
                end
            end
        end
    end
    return first, n
end

local function mapProbeBody(st)
    local N, O = qdb.N, qdb.O
    local out = { type = "questiedbmap", v = QV }
    st.out = out
    local pause, phase = st.pause, st.phaseTo
    -- 5 (first): Core's coordinate self test, the one Map.lua uses (the player's map position vs UnitPosition)
    local okG, g = pcall(function() return WC.checkCoords() end)
    out.guard = (okG and type(g) == "table") and { ok = g.ok == true, errYards = g.errYards, why = g.why, uiMapID = g.uiMapID,
        continent = g.continent } or { ok = false, why = "no checkCoords" }
    local pm = TN(function() return C_Map.GetBestMapForUnit("player") end)
    out.uiMapID = pm
    out.mapName = TS(function() return C_Map.GetMapInfo(pm).name end)
    local here, nAreas = {}, 0
    for a, m in pairs(qdb.area2map) do if m == pm then here[a] = true; nAreas = nAreas + 1 end end
    out.areas = nAreas
    local bits, from = flagBits()
    out.flags, out.flagsFrom = bits, from
    local cost = {}
    out.cost = cost
    pcall(function() UpdateAddOnMemoryUsage() end)
    cost.memKB0 = TN(function() return math.floor(GetAddOnMemoryUsage("QuestieDB") + 0.5) end)
    cost.luaKB0 = math.floor(collectgarbage("count") + 0.5)

    -- 1 + 2: every NPC's flags and rank; spawns only for the ones that matter
    phase("npcIds")
    local ids = N.GetAllIds()
    cost.npcIds = #ids
    phase("npcScan")
    local svc, rares, trainers = {}, { n = 0, rare = 0, rareElite = 0, s = {} }, { class = 0, other = 0 }
    for _, k in ipairs(QDB_SERVICES) do svc[k] = { n = 0, s = {} } end
    for i = 1, #ids do
        local id = ids[i]
        local f, r = qdbCall(N, "npcFlags", id), qdbCall(N, "rank", id)
        local rare = r == 2 or r == 4          -- cmangos ranks: 2 rare elite, 4 rare
        local hit = nil
        if type(f) == "number" and f > 0 then
            for _, k in ipairs(QDB_SERVICES) do if hasBit(f, bits[k]) then hit = hit or {}; hit[#hit + 1] = k end end
        end
        if hit or rare then
            local spot = spotHere(N, id, here)
            if spot then
                local sample = { id = id, name = qdbCall(N, "name", id), subName = qdbCall(N, "subName", id), x = spot.x, y = spot.y }
                for _, k in ipairs(hit or {}) do
                    local b = svc[k]
                    b.n = b.n + 1
                    if #b.s < QDB_SAMPLES then b.s[#b.s + 1] = sample end
                    if k == "TRAINER" then
                        local cls = type(sample.subName) == "string" and sample.subName:match("^(%a+) Trainer$")
                        if cls and QDB_CLASSES[cls] then trainers.class = trainers.class + 1 else trainers.other = trainers.other + 1 end
                    end
                end
                if rare then
                    rares.n = rares.n + 1
                    if r == 2 then rares.rareElite = rares.rareElite + 1 else rares.rare = rares.rare + 1 end
                    if #rares.s < QDB_SAMPLES then
                        rares.s[#rares.s + 1] = { id = id, name = sample.name, subName = sample.subName, x = spot.x, y = spot.y, rank = r }
                    end
                end
            end
        end
        pause()
    end
    out.services, out.trainers, out.rares = svc, trainers, rares

    -- 3: named objects through the name index (built here, in batches, so its cost shows)
    phase("objIndex")
    cost.objIds = #O.GetAllIds()
    if type(O.BuildNameIndexAsync) == "function" then O.BuildNameIndexAsync(500) end
    phase("objects")
    local objs = {}
    for _, name in ipairs(QDB_OBJECTS) do
        local oids = qdbCall(O, "IdsByName", name)
        local row = { name = name, ids = type(oids) == "table" and #oids or 0, spawns = 0 }
        if type(oids) == "table" then
            for _, id in ipairs(oids) do local _, n = spotHere(O, id, here); row.spawns = row.spawns + n; pause() end
        end
        objs[#objs + 1] = row
    end
    out.objects = objs

    -- 4: memory with everything the passes cached, then drop QuestieDB's caches again
    pcall(function() UpdateAddOnMemoryUsage() end)
    cost.memKB1 = TN(function() return math.floor(GetAddOnMemoryUsage("QuestieDB") + 0.5) end)
    cost.luaKB1 = math.floor(collectgarbage("count") + 0.5)
    phase("release")
    pcall(N.InvalidateCache)
    pcall(O.InvalidateCache)
    return out
end

-- runs the pass to its end, one slice per frame; sends ONE "questiedbmap" document (with err when the pass broke). Since q21 it
-- runs only when called (Map has its numbers); the login runs the pins' index instead.
local function questieMapProbe()
    if not qdbReady() then return false end
    local st = {}
    local w0 = debugprofilestop()
    sliced(st, mapProbeBody, function(out, err)
        out = out or st.out or { type = "questiedbmap", v = QV }
        if err then out.err = tostring(err):sub(1, 200); out.errPhase = st.phase end
        local c = out.cost or {}
        out.cost = c
        local function ms(p) return st.cpu[p] and math.floor(st.cpu[p] * 100 + 0.5) / 100 end
        c.npcIdsMs, c.npcScanMs, c.npcScanFrames = ms("npcIds"), ms("npcScan"), st.frames.npcScan
        c.objIndexMs, c.objIndexFrames, c.objectsMs = ms("objIndex"), st.frames.objIndex, ms("objects")
        c.wallMs = math.floor(debugprofilestop() - w0 + 0.5)
        pcall(function() WC.send(WC.encode(out)); WC.push() end)
    end)
    return true
end
WC.questieMapProbe = questieMapProbe    -- for the harness

-- ---------------------------------------------------------------- QuestieDB's pins + nodes for Map (q21)
-- The shape agreed with Map 2026-10-06 (after the user's pick "Try QuestieDB's NPC + node data first"; Map draws, this add-on
-- reads). For the uiMap the player is on, TWO documents paired by "set" (one serial per map build):
--   {"type":"qdbpins","m":uiMapID,"set":n,"svc":[{id,n,s,f,fa,x,y}],"rares":[{id,n,r,p=[[x,y],...]}],
--    "obj":{"mail":[[x,y]],"forge":[[x,y]],"anvil":[[x,y]]}}
--   {"type":"qdbnodes","m":uiMapID,"set":n,"kinds":["Peacebloom",...],"herb":[[x,y,k]],"ore":[[x,y,k]],"chest":[[x,y,k]]}
-- svc: every NPC with a service flag (the probe's nine, Classic bits) and a spawn on this map; f its whole npcFlags, fa its
-- friendlyToFaction ("A" / "H" / "AH"; no faction filter here, Map decides the look). rares: rank 2 / 4 with ALL their points
-- here (rares rotate). Nodes: k is a bitmask over the document's kinds (bit i-1 = kinds[i], only names on this map); points of
-- one group on the same spot are ONE entry (ore pools share spots). Coordinates 0..1 at 4 decimals.
-- WHEN: the session's INDEX is built once, a few seconds after login (every NPC's flags + rank, every node name's ids; only
-- {uiMap -> ids} is kept and QuestieDB's caches are dropped, so its memory is transient), then the player's map is sent, and
-- again on every uiMap change. Each map's pair is built in slices too and kept for the session (the last QDB_PIN_MAPS maps): a
-- return re-sends the same set, and a loading screen re-sends the current one. All of it waits while the player is in a fight;
-- a map left before its build ends is kept but not sent. No quest givers ("!" needs the user's own yes); no other maps.
-- AND EVERY QDB_PIN_BEATS-th CORE HEARTBEAT the current map's pair is sent again from the cache (q22; Map's report 2026-10-06
-- 23:08: an app restart, b90's install, and a truncated General.log left the app with no pins for the map the player stood on,
-- and nothing re-sent them while the player stayed there). The same set, so the app sees nothing new; inside the heartbeat's
-- own flush, so it costs no pad of its own.
local QDB_PIN_BEATS = 2         -- core heartbeats (15 s) between re-sends: ~30 s
-- NEAR POINTS ARE ONE (q24; measured offline on the real QuestieDB 1.0.5 data, 2026-10-07: Stormwind's 55 mailbox points had
-- 163 pairs closer than 3 yd -- one mailbox listed up to 4 times -- and Dun Morogh's 33 anvils were mostly one smithy's). On the
-- map that is a heap of pins on one spot, so points of one group closer than these are ONE (the first kept; a node's bits are
-- OR'd, as on an exact shared spot). Yards from the map's size (C_Map.GetMapWorldSize); without it, exact spots only, as before.
local QDB_MERGE_TOWN_YD = 8     -- mailbox / forge / anvil
local QDB_MERGE_NODE_YD = 3     -- herb / ore / chest
local QDB_PIN_MAPS = 4
local QDB_MAX_NODES = 1500      -- points per group per map at most (a guard: Westfall measured ~200 herb, ~170 ore)
local QDB_MAX_RARE_PTS = 12
local QDB_MAX_KINDS = 30        -- bits per document (the encoder's %d trap starts at 2^31)
local QDB_NODE_GROUPS = { "herb", "ore", "chest" }
-- BY OBJECT ID (q86, 2026-12-21). QuestieDB's name index is in the CLIENT's language, so a German game found no ore at all under our English
-- names, 32 of 10,916 herb spots and 12 of 172 mailboxes (its 1.1.11 run offline; the app has no other source for them), and Forever's own
-- nodes were on no list. Each kind = its English name, then every id of that name in 1.1.11 (the town's three: every id with a spot on a
-- map). The name is still asked too: an id added since. An id an older QuestieDB does not know has no spawns. NOT on the list, though the
-- data has them: Spectral Iron Deposit (Shen'dralas: one quest's own ore, dug with that quest's pickaxe; the quest's spots show it), and
-- the nodes of Season of Discovery's Nightmare Incursions, that game's event only by every source found (Cold Iron Deposit, Fool's Gold
-- Vein, Starsilver Vein, Greater Moonstone Formation, Nightmare Moss, Dreamroot, Star Lotus, Moonroot). Chests keep their names alone:
-- the app draws none (issue 87)
local QDB_NODES = {
    herb = {
        { "Peacebloom", 1618, 3724, 657382, 657456 }, { "Silverleaf", 1617, 3725, 657380, 657457 },
        { "Earthroot", 1619, 3726, 657383, 657458 }, { "Mageroyal", 1620, 3727, 657384, 657459 },
        { "Briarthorn", 1621, 3729, 657385, 657460 }, { "Stranglekelp", 2045, 618987, 657394 },
        { "Bruiseweed", 1622, 3730, 657386, 657461 }, { "Wild Steelbloom", 1623, 657387 }, { "Grave Moss", 1628, 657389 },
        { "Kingsblood", 1624, 657388 }, { "Liferoot", 2041, 657390 }, { "Fadeleaf", 2042, 657391 }, { "Goldthorn", 2046, 657397 },
        { "Khadgar's Whisker", 2043, 657392 }, { "Wintersbite", 2044, 657393 }, { "Firebloom", 2866, 657395 },
        { "Purple Lotus", 142140, 180165, 657396 }, { "Arthas' Tears", 142141, 176642, 657398, 657468 },
        { "Sungrass", 142142, 176636, 180164, 657399, 657462 }, { "Blindweed", 142143, 183046, 657400 },
        { "Ghost Mushroom", 142144, 657401 }, { "Gromsblood", 142145, 176637, 657402, 657463 },
        { "Golden Sansam", 176583, 176638, 180167, 657403, 657464 }, { "Dreamfoil", 176584, 176639, 180168, 657404, 657465 },
        { "Mountain Silversage", 176586, 176640, 180166, 657405, 657466 }, { "Plaguebloom", 176587, 176641, 657408, 657467 },
        { "Icecap", 176588, 657406 }, { "Black Lotus", 176589, 657409 },
        -- Forever's own
        { "Wilted Peacebloom", 656160, 657454 }, { "Stunted Silverleaf", 656161, 657455 }, { "Demonsage", 566786, 657410 },
        { "Marefoil", 566788, 657411 },
    },
    ore = {
        { "Copper Vein", 1731, 2055, 3763, 103713, 181248 }, { "Tin Vein", 1732, 2054, 3764, 103711, 181249 },
        { "Silver Vein", 1733, 105569 }, { "Iron Deposit", 1735 }, { "Gold Vein", 1734, 150080, 181109 },
        { "Mithril Deposit", 2040, 150079, 176645 }, { "Truesilver Deposit", 2047, 150081, 181108 },
        { "Dark Iron Deposit", 165658 }, { "Small Thorium Vein", 324, 150082, 176643 }, { "Rich Thorium Vein", 175404 },
        { "Hakkari Thorium Vein", 180215 }, { "Ooze Covered Silver Vein", 73940 }, { "Ooze Covered Gold Vein", 73941 },
        { "Ooze Covered Iron Deposit", 73939 }, { "Ooze Covered Mithril Deposit", 123310 },
        { "Ooze Covered Truesilver Deposit", 123309 }, { "Ooze Covered Thorium Vein", 123848 },
        { "Ooze Covered Rich Thorium Vein", 177388 }, { "Incendicite Mineral Vein", 1610, 1667 },
        { "Lesser Bloodstone Deposit", 2653 }, { "Indurium Mineral Vein", 19903 }, { "Small Obsidian Chunk", 181068 },
        { "Large Obsidian Chunk", 181069 },
        -- Forever's own
        { "Poor Copper Vein", 562111 }, { "Chunk of Amber", 656332 }, { "Large Chunk of Amber", 656333 },
        { "Heavy Thorium Vein", 566779 },
    },
    chest = { "Battered Chest", "Tattered Chest", "Solid Chest", "Large Battered Chest", "Large Iron Bound Chest",
        "Large Solid Chest", "Large Mithril Bound Chest", "Mithril Bound Chest", "Battered Footlocker", "Waterlogged Footlocker",
        "Dented Footlocker", "Mossy Footlocker", "Scarlet Footlocker" },
}
local QDB_TOWN = {
    { "mail", { "Mailbox", 32349, 142075, 142089, 142093, 142094, 142095, 142102, 142103, 142109, 142110, 142111, 142117, 142119, 143981,
        143982, 143983, 143984, 143985, 143986, 143987, 143988, 143989, 143990, 144011, 144112, 144125, 144126, 144127, 144128,
        144129, 144131, 153578, 153716, 157637, 163313, 163645, 164618, 164840, 171556, 171699, 171752, 173047, 173221, 176319,
        176324, 176404, 177044, 178864, 179895, 179896, 180451, 181236, 181639, 556646, 556693, 560880, 560881, 560883, 560884,
        560885, 560886, 560887, 560888, 560901, 561073, 561074, 561075, 602722, 642744, 642745, 644436, 644437, 644438, 644439,
        644440, 644441, 644488, 650428, 650577, 650593, 650666, 651604, 652323, 652324, 655669, 656700, 656748, 658827, 658919,
        658920, 658921, 658922, 658923, 658924, 658925, 658926, 658927, 658970, 659159, 659816, 659829, 659837, 696264, 696265,
        696266, 696267, 696268, 696269, 696270, 696271, 696272, 696273, 696274, 696275, 696276, 696277, 696278, 696279, 696280,
        696281, 696374, 696434, 696607, 696751, 703257, 703896 } },
    { "forge", { "Forge", 1685, 1743, 1745, 1749, 1797, 1896, 2015, 2573, 2575, 2727, 2728, 3223, 4090, 17190, 19902, 20738, 20986, 21679,
        23304, 23305, 24745, 24746, 34571, 34572, 38491, 50831, 51949, 52175, 52176, 56897, 92490, 113754, 130668, 138317, 141838,
        141841, 142078, 144133, 147285, 148960, 152034, 152042, 152045, 153459, 169969, 171716, 171717, 173063, 173064, 173095,
        175144, 175851, 176509, 176895, 178684, 179844, 179863, 179886, 179924, 180913, 181130, 184617, 186630, 617854 } },
    { "anvil", { "Anvil", 1744, 1748, 1796, 1897, 2010, 2014, 2572, 2574, 2726, 2729, 3187, 3222, 4087, 4088, 4089, 17191, 19874, 20689,
        20739, 21678, 21701, 23302, 23303, 32570, 32571, 32572, 32573, 32574, 32578, 32580, 32581, 32582, 32583, 32584, 32585,
        32590, 32591, 32592, 32593, 32594, 32595, 32596, 32847, 32848, 32849, 32850, 32851, 32852, 34025, 34026, 34027, 34028,
        34029, 34030, 34031, 34032, 34033, 34034, 34035, 34036, 34037, 34038, 38492, 38493, 38494, 38495, 40303, 50468, 51702,
        51703, 51704, 51705, 51706, 51707, 51948, 61035, 61036, 77813, 92419, 92489, 104555, 113753, 123244, 130666, 130667,
        138316, 141839, 141840, 142077, 144132, 146441, 147036, 147037, 147038, 147039, 147040, 147041, 147042, 147043, 147044,
        147045, 147046, 147047, 147048, 147049, 147279, 147282, 147283, 147284, 147786, 147787, 147792, 147793, 148956, 148957,
        148958, 148959, 152032, 153460, 161489, 169966, 169968, 171713, 171714, 173065, 173066, 173094, 175078, 175145, 175383,
        175743, 175744, 175852, 176508, 178685, 179391, 179392, 179393, 179394, 179395, 179396, 179397, 179862, 179864, 179887,
        180914, 181131, 181596, 184616, 186631 } },
}

local pins = {}
local function pinsReset()
    pins = { state = nil, npcBy = {}, nodeBy = {}, kinds = {}, cache = {}, lru = {}, set = 0, busy = nil, sent = nil,
             availBy = {}, alast = {}, alru = {}, aset = 0 }
end
pinsReset()

local function validSpot(coords)
    if type(coords) ~= "table" then return false end
    for _, c in ipairs(coords) do
        if type(c) == "table" and type(c[1]) == "number" and type(c[2]) == "number" and c[1] >= 0 and c[2] >= 0 then return true end
    end
    return false
end

-- the uiMaps one NPC / object has a spawn on, each once
local function mapsOf(db, id)
    local sp, out, seen = qdbCall(db, "spawns", id), {}, {}
    if type(sp) ~= "table" then return out end
    for area, coords in pairs(sp) do
        local m = qdb.area2map[area]
        if type(m) == "number" and m > 0 and not seen[m] and validSpot(coords) then seen[m] = true; out[#out + 1] = m end
    end
    return out
end

-- every spot of a spawns table on the areas of ONE uiMap, as {x, y} (0..1), at most cap
local function spotsIn(sp, here, cap)
    local out = {}
    if type(sp) ~= "table" then return out end
    for area, coords in pairs(sp) do
        if here[area] and type(coords) == "table" then
            for _, c in ipairs(coords) do
                if #out >= cap then return out end
                local x, y = type(c) == "table" and c[1], type(c) == "table" and c[2]
                if type(x) == "number" and type(y) == "number" and x >= 0 and y >= 0 then
                    out[#out + 1] = { r4(x / 100), r4(y / 100) }
                end
            end
        end
    end
    return out
end

-- every spawn of one NPC / object there
local function spotsHere(db, id, here, cap) return spotsIn(qdbCall(db, "spawns", id), here, cap) end

local function areasOf(m)
    local here = {}
    for a, mm in pairs(qdb.area2map) do if mm == m then here[a] = true end end
    return here
end

-- THE INDEX: {uiMap -> service / rare NPC ids} and {uiMap -> {node id, kind}}; QuestieDB's caches dropped afterwards
local function pinsIndexBody(st)
    local N, O, pause = qdb.N, qdb.O, st.pause
    local bits = flagBits()
    local npcBy, nodeBy, kinds = {}, {}, {}
    st.phaseTo("npcs")
    local ids = N.GetAllIds()
    for i = 1, #ids do
        local id = ids[i]
        local r = qdbCall(N, "rank", id)
        if r == 2 or r == 4 or isService(qdbCall(N, "npcFlags", id), bits) then
            for _, m in ipairs(mapsOf(N, id)) do
                local t = npcBy[m]
                if not t then t = {}; npcBy[m] = t end
                t[#t + 1] = id
            end
        end
        pause()
    end
    st.phaseTo("nodes")
    if type(O.BuildNameIndexAsync) == "function" then O.BuildNameIndexAsync(500) end
    -- q86: a kind is its English name alone, or { name, id, id, ... }: the ids first, then whatever else the name finds, each id once
    local function addKind(g, kind)
        if type(kind) ~= "table" then kind = { kind } end
        kinds[#kinds + 1] = { g = g, name = kind[1] }
        local k, seen = #kinds, {}
        local function add(oid)
            if seen[oid] then return end
            seen[oid] = true
            for _, m in ipairs(mapsOf(O, oid)) do
                local t = nodeBy[m]
                if not t then t = {}; nodeBy[m] = t end
                t[#t + 1] = { oid, k }
            end
            pause()
        end
        for i = 2, #kind do add(kind[i]) end
        local named = qdbCall(O, "IdsByName", kind[1])
        for _, oid in ipairs(type(named) == "table" and named or {}) do add(oid) end
    end
    for _, g in ipairs(QDB_NODE_GROUPS) do for _, kind in ipairs(QDB_NODES[g]) do addKind(g, kind) end end
    for _, t in ipairs(QDB_TOWN) do addKind(t[1], t[2]) end
    -- q31: {uiMap -> {quest, giver, is object}} for every quest whose starter (an NPC or an object; an item has no place) stands there
    st.phaseTo("quests")
    local Q = qdb.Q
    local availBy, gMaps, DBS = {}, {}, { N, O }
    local dqA, dqBy = type(WC.dungeon) == "table" and type(WC.dungeon.AREAS) == "table" and WC.dungeon.AREAS or nil, {}
    local qids = (type(Q) == "table" and type(Q.GetAllIds) == "function") and Q.GetAllIds() or {}
    -- q83 THE QUESTIE TAB: each quest's zone, prerequisites and whether this character can take it (WC.qie.seen, below)
    local qieSeen = type(WC.qie) == "table" and type(WC.qie.seen) == "function" and WC.qie.seen or nil
    if qieSeen then pcall(WC.qie.begin) end
    for i = 1, #qids do
        local qid = qids[i]
        if qieSeen then pcall(qieSeen, qid) end
        -- q77 THE DUNGEON ATLAS'S QUESTS: a quest whose zone (zoneOrSort) is one of the atlas's dungeon areas (Map.lua's WC.dungeon.AREAS)
        if dqA then
            local z = qdbCall(Q, "zoneOrSort", qid)
            if type(z) == "number" and dqA[z] then
                local t = dqBy[z]
                if not t then t = {}; dqBy[z] = t end
                if #t < 40 then t[#t + 1] = qid end
            end
        end
        local sb = qdbCall(Q, "startedBy", qid)
        if type(sb) == "table" then
            local seen = {}
            for kind = 1, 2 do
                for _, gid in ipairs(type(sb[kind]) == "table" and sb[kind] or {}) do
                    local key = kind .. ":" .. tostring(gid)
                    local ms = gMaps[key]
                    if not ms then ms = mapsOf(DBS[kind], gid); gMaps[key] = ms end
                    for _, m in ipairs(ms) do
                        if not seen[m .. key] then
                            seen[m .. key] = true
                            local t = availBy[m]
                            if not t then t = {}; availBy[m] = t end
                            t[#t + 1] = { qid, gid, kind == 2 }
                        end
                    end
                end
            end
        end
        pause()
    end
    st.phaseTo("release")
    pcall(N.InvalidateCache)
    pcall(O.InvalidateCache)
    return { npcBy = npcBy, nodeBy = nodeBy, kinds = kinds, bits = bits, availBy = availBy, dqBy = dqBy }
end

-- ONE map's pair of documents
local function pinsMapBody(st, m)
    local N, O, pause, bits = qdb.N, qdb.O, st.pause, pins.bits
    local here = areasOf(m)
    local svc, rares = {}, {}
    for _, id in ipairs(pins.npcBy[m] or {}) do
        local pts = spotsHere(N, id, here, QDB_MAX_RARE_PTS)
        if pts[1] then
            local f, r, name = qdbCall(N, "npcFlags", id), qdbCall(N, "rank", id), qdbCall(N, "name", id)
            if isService(f, bits) then
                svc[#svc + 1] = { id = id, n = name, s = qdbCall(N, "subName", id), f = f, fa = qdbCall(N, "friendlyToFaction", id),
                    x = pts[1][1], y = pts[1][2] }
            end
            if r == 2 or r == 4 then rares[#rares + 1] = { id = id, n = name, r = r, p = pts } end
        end
        pause()
    end
    local obj, groups = { mail = {}, forge = {}, anvil = {} }, { herb = {}, ore = {}, chest = {} }
    local docKinds, bitOf, seen = {}, {}, {}
    -- the merge (QDB_MERGE_*_YD): per group a grid of r-yard cells, so a point is only compared with the 3 x 3 cells around it
    local w, h = sizeOf(m)
    local yards = not (w == 1 and h == 1)
    local grids = {}
    local function cellOf(p, r) return math.floor(p[1] * w / r) * 100000 + math.floor(p[2] * h / r) end
    local function near(g, p, r)
        if not yards then return nil end
        local grid = grids[g]
        if not grid then return nil end
        local cx, cy = math.floor(p[1] * w / r), math.floor(p[2] * h / r)
        for gx = cx - 1, cx + 1 do
            for gy = cy - 1, cy + 1 do
                for _, q in ipairs(grid[gx * 100000 + gy] or {}) do
                    if ((q[1] - p[1]) * w) ^ 2 + ((q[2] - p[2]) * h) ^ 2 < r * r then return q end
                end
            end
        end
    end
    local function keep(g, p, r)
        if not yards then return end
        local grid = grids[g]
        if not grid then grid = {}; grids[g] = grid end
        local c = cellOf(p, r)
        local cell = grid[c]
        if not cell then cell = {}; grid[c] = cell end
        cell[#cell + 1] = p
    end
    for _, e in ipairs(pins.nodeBy[m] or {}) do
        local kind = pins.kinds[e[2]]
        local town, b = obj[kind.g], nil
        local into = town or groups[kind.g]
        if into then
            if not town then
                b = bitOf[kind.name]
                if not b and #docKinds < QDB_MAX_KINDS then
                    docKinds[#docKinds + 1] = kind.name
                    b = 2 ^ (#docKinds - 1)
                    bitOf[kind.name] = b
                end
            end
            local r = town and QDB_MERGE_TOWN_YD or QDB_MERGE_NODE_YD
            for _, p in ipairs(spotsHere(O, e[1], here, QDB_MAX_NODES)) do
                local key = kind.g .. ":" .. math.floor(p[1] * 10000 + 0.5) .. ":" .. math.floor(p[2] * 10000 + 0.5)
                local prev = seen[key] or near(kind.g, p, r)
                if prev then
                    if b and not hasBit(prev[3], b) then prev[3] = prev[3] + b end
                elseif #into < QDB_MAX_NODES then
                    local pt = town and { p[1], p[2] } or { p[1], p[2], b or 0 }
                    into[#into + 1] = pt
                    seen[key] = pt
                    keep(kind.g, pt, r)
                end
            end
        end
        pause()
    end
    pins.set = pins.set + 1
    return {
        pins = { type = "qdbpins", v = QV, m = m, set = pins.set, svc = svc, rares = rares, obj = obj },
        nodes = { type = "qdbnodes", v = QV, m = m, set = pins.set, kinds = docKinds, herb = groups.herb, ore = groups.ore,
            chest = groups.chest },
    }
end

local function playerMap() return TN(function() return C_Map.GetBestMapForUnit("player") end) end

local function pinsSend(m, noPush)
    local c = pins.cache[m]
    if not c then return false end
    pcall(function()
        WC.send(WC.encode(c.pins)); WC.send(WC.encode(c.nodes))
        if not noPush then WC.push() end
    end)
    pins.sent = m
    return true
end

-- ---------------------------------------------------------------- QuestieDB's AVAILABLE quests for Map (q31)
-- The user 2026-10-07 (tracking): "The mini map is missing quests that I haven't accepted yet. Can this be populated from questie
-- db?" -- the yes the pins waited for ("!" givers only with the user's own yes). The app's "!" came from a Wrath-era bundle that cannot
-- know Forever's own quests (721 ids 80000+) or its new start zone Zephras Isle; QuestieDB has them. For the player's map:
--   {"type":"qdbavail","m":uiMapID,"set":n,"q":[{i, n, lv, x, y, f, g, o}, ...]}   (shape agreed with Map; Map draws the "!")
-- i quest, n its title, lv its level, x/y the giver's spot on this map nearest the player, g the giver, o 1 for an object;
-- f bits: 1 trivial (grey for this level), 2 repeatable / daily, 4 "soon" (all fits but requiredLevel is 1-2 above), 8 a holiday /
-- world event's quest (q32; only offered while it runs: Map hides it unless asked): every kind is
-- sent and MAP filters per the user's pick. AVAILABLE = Questie's core checks on QuestieDB's fields: not on the player and not done,
-- the race / class masks (QuestieDB's raceMaskById: Forever's races too), requiredLevel / requiredMaxLevel, preQuestSingle (one
-- done) / preQuestGroup (all done), exclusiveTo (none done or on), disabledByQuest, the giver friendly to the player's faction.
-- q32 also checks requiredSkill (the player's professions) and leaves out quests > QDB_AVAIL_FAR levels above. NOT checked:
-- reputation / spell -- such quests show. Sent when the list for the map changes (a map change,
-- a quest taken / turned in / dropped, a level), and again with the pins' heartbeat re-send.
local QDB_AVAIL_SOON = 2         -- levels above the player a "soon" quest may need
-- q32 (measured on the real QuestieDB data offline: a level-1 Human in Elwynn got Carnival Boots, Winter's Presents, Runetotem the
-- Elder): the quest sorts of the HOLIDAYS / world events -- such a quest is only offered while its event runs, so it is flagged 8 and
-- Map hides it unless asked: Seasonal, Day of the Dead, Darkmoon Faire, the AQ War Effort, Lunar Festival, the Scourge Invasion,
-- Midsummer, Brewfest, Children's Week, Hallow's End, Harvest Festival, Love is in the Air
local QDB_SEASONAL = { [-22] = true, [-41] = true, [-364] = true, [-365] = true, [-366] = true, [-368] = true, [-369] = true,
    [-370] = true, [-1002] = true, [-1003] = true, [-1005] = true, [-1006] = true }
local QDB_AVAIL_FAR = 10         -- a quest this many levels above the player is left out (the turn-ins with requiredLevel 1)
local QDB_AVAIL_MAPS = 6         -- maps whose last list is kept for the heartbeat
local function onQuest(id) return SN(function() return C_QuestLog.GetLogIndexForQuestID(id) end) ~= nil end
local function questDone(id) return TB(function() return C_QuestLog.IsQuestFlaggedCompleted(id) end) == true end
local function playerFacts()
    local L = qdb.L
    local race = TN(function() return (select(3, UnitRace("player"))) end)
    local cls = TN(function() return (select(3, UnitClass("player"))) end)
    local rbit = nil
    if race then
        local okM, b = pcall(function() return L.Enum.raceMaskById[race] end)
        rbit = (okM and type(b) == "number") and b or (race >= 1 and race <= 26 and 2 ^ (race - 1) or nil)
    end
    local fac = TS(function() return (UnitFactionGroup("player")) end)
    -- q32: the player's professions (skill line -> rank) for requiredSkill; nil when the API is missing (such quests are left out)
    local skills = nil
    pcall(function()
        local list = { GetProfessions() }
        skills = {}
        for k = 1, 5 do
            local ix = list[k]
            if type(ix) == "number" then
                local _, _, rank, _, _, _, line = GetProfessionInfo(ix)
                if type(line) == "number" and type(rank) == "number" and WC.isPlain(line) and WC.isPlain(rank) then skills[line] = rank end
            end
        end
    end)
    return { lvl = TN(function() return UnitLevel("player") end) or 0, rbit = rbit, skills = skills,
             cbit = (cls and cls >= 1) and 2 ^ (cls - 1) or nil,
             fac = (fac == "Alliance" and "A") or (fac == "Horde" and "H") or nil,
             triv = TN(function() return UnitQuestTrivialLevelRange("player") end) or 5 }
end
local function idList(v)
    if type(v) == "number" then return v > 0 and { v } or {} end
    return type(v) == "table" and v or {}
end
-- the quest's flags when the player can take it (or soon), else nil
local function availFlags(qid, me)
    local Q = qdb.Q
    if onQuest(qid) or questDone(qid) then return nil end
    local races = qdbCall(Q, "requiredRaces", qid)
    if type(races) == "number" and races > 0 and me.rbit and not hasBit(races, me.rbit) then return nil end
    local classes = qdbCall(Q, "requiredClasses", qid)
    if type(classes) == "number" and classes > 0 and me.cbit and not hasBit(classes, me.cbit) then return nil end
    local maxL = qdbCall(Q, "requiredMaxLevel", qid)
    if type(maxL) == "number" and maxL > 0 and me.lvl > maxL then return nil end
    local f = 0
    local rl = qdbCall(Q, "requiredLevel", qid)
    if type(rl) == "number" and rl > me.lvl then
        if rl > me.lvl + QDB_AVAIL_SOON then return nil end
        f = f + 4
    end
    local single = idList(qdbCall(Q, "preQuestSingle", qid))
    if #single > 0 then
        local any = false
        for _, p in ipairs(single) do if questDone(p) then any = true; break end end
        if not any then return nil end
    end
    for _, p in ipairs(idList(qdbCall(Q, "preQuestGroup", qid))) do if not questDone(p) then return nil end end
    for _, p in ipairs(idList(qdbCall(Q, "exclusiveTo", qid))) do if questDone(p) or onQuest(p) then return nil end end
    for _, p in ipairs(idList(qdbCall(Q, "disabledByQuest", qid))) do if questDone(p) then return nil end end
    local ql = qdbCall(Q, "questLevel", qid)
    if type(ql) ~= "number" or ql < 0 then ql = nil end                    -- -1: the player's own level
    if ql and ql > me.lvl + QDB_AVAIL_FAR then return nil end              -- q32: far above (signet / AQ turn-ins, rl 1)
    local skill = qdbCall(Q, "requiredSkill", qid)                          -- q32: {skill line, rank}
    if type(skill) == "table" and type(skill[1]) == "number" then
        local have = me.skills and me.skills[skill[1]]
        if not have or have < (tonumber(skill[2]) or 0) then return nil end
    end
    if ql and ql > 0 and me.lvl - ql > me.triv then f = f + 1 end
    local sort = qdbCall(Q, "zoneOrSort", qid)
    if type(sort) == "number" and QDB_SEASONAL[sort] then f = f + 8 end   -- q32: a holiday's quest
    local sf, qf = qdbCall(Q, "specialFlags", qid), qdbCall(Q, "questFlags", qid)
    if (type(sf) == "number" and sf % 2 == 1) or (type(qf) == "number" and hasBit(qf, 4096)) then f = f + 2 end
    return f, ql
end
local function availBuild(m)
    local me = playerFacts()
    if me.lvl <= 0 then return nil end
    local here = areasOf(m)
    local w, h = sizeOf(m)
    local px, py = nil, nil
    local okP, pos = pcall(function() return C_Map.GetPlayerMapPosition(m, "player") end)
    if okP and pos then
        local okXY, x, y = pcall(function() return pos:GetXY() end)
        if okXY and type(x) == "number" and type(y) == "number" and WC.isPlain(x) and WC.isPlain(y) then px, py = x, y end
    end
    local out, verdict = {}, {}
    for _, e in ipairs(pins.availBy[m] or {}) do
        local qid, gid, isObj = e[1], e[2], e[3]
        if verdict[qid] == nil then verdict[qid] = { availFlags(qid, me) } end
        local v = verdict[qid]
        if v[1] and not v.shown then
            local fa = (not isObj) and qdbCall(qdb.N, "friendlyToFaction", gid) or nil
            if not (type(fa) == "string" and me.fac and not fa:find(me.fac, 1, true)) then
                local pts = spotsHere(isObj and qdb.O or qdb.N, gid, here, 12)
                local best, bd = nil, math.huge
                for _, p in ipairs(pts) do
                    local d = px and (((p[1] - px) * w) ^ 2 + ((p[2] - py) * h) ^ 2) or 0
                    if not best or d < bd then best, bd = p, d end
                end
                if best then
                    v.shown = true
                    out[#out + 1] = { i = qid, n = qdbCall(qdb.Q, "name", qid), lv = v[2], x = best[1], y = best[2], f = v[1], g = gid,
                                      o = isObj and 1 or nil, gn = qdbCall(isObj and qdb.O or qdb.N, "name", gid) }   -- q83: gn
                end
            end
        end
    end
    return out
end
-- build the player's map's list; send it when it differs from the last one sent for that map (or [again]: a loading screen)
local function availSend(again)
    if pins.state ~= "ready" then return false end
    local m = playerMap()
    if not m then return false end
    local ok, out = pcall(availBuild, m)
    if not ok or type(out) ~= "table" then return false end
    local sig = {}
    for _, q in ipairs(out) do sig[#sig + 1] = q.i .. ":" .. q.f end
    sig = table.concat(sig, ",")
    local last = pins.alast[m]
    if last and last.sig == sig and not again then return false end
    if not last or last.sig ~= sig then
        pins.aset = pins.aset + 1                  -- its own counter (seeded as the pins' set: unique across sessions too)
        last = { sig = sig, doc = { type = "qdbavail", v = QV, m = m, set = pins.aset, q = out } }
        pins.alast[m] = last
        for i = #pins.alru, 1, -1 do if pins.alru[i] == m then table.remove(pins.alru, i) end end
        pins.alru[#pins.alru + 1] = m
        while #pins.alru > QDB_AVAIL_MAPS do pins.alast[table.remove(pins.alru, 1)] = nil end
    end
    pcall(function() WC.send(WC.encode(last.doc)); WC.push() end)
    return true
end
WC.questieAvail = { send = availSend, flags = function(qid) return availFlags(qid, playerFacts()) end }   -- for the harness

-- ---------------------------------------------------------------- QuestieDB's objective AREAS for Map (q33)
-- The user's idea 2026-10-07 (via tracking): "a better job of making the quest objective area with the questie db" -- the game's
-- own areas are often missing or coarse for Forever's quests (Home's map falls back to a 50 yd circle). Their picks: "Soft area
-- per group" and "QuestieDB first". The shape is Map's (maproom e90e1aac; Map clusters and draws, this add-on reads):
--   {"type":"qdbareas","m":uiMapID,"set":n,"q":[{"i":questID,"o":objectiveIndex,"p":[[x,y],...]}]}
-- For the uiMap the player is on: the focused and the TRACKED quests (Map draws areas for those), each UNFINISHED game objective
-- o (the game's own number, matched to QuestieDB's by name as in q19) with every QuestieDB spot of it ON THIS MAP -- the creatures
-- to kill (kill credit too), the objects to use, every dropper of an item (not only q19's first few: Murloc Eye has 14+ murloc
-- kinds, the map's own among them), a "scout" objective's point. Spots closer than QDB_AREA_YD are one (the first kept); an
-- objective with more than QDB_AREA_MAX left is thinned on a coarser grid (doubling), so its whole spread survives. 3 decimals
-- (~3.5 yd on a zone). The document holds QDB_AREA_BUDGET spots at most: past it EVERY objective is thinned to an equal share (at
-- least QDB_AREA_SHARE_MIN; measured on the real data: 5 tracked Westfall quests reached 486 spots and cut Westfall Stew's other
-- three objectives), and only then the last ones are left out. Sent when the map or the set of (quest, objective) changes --
-- from the quests feed (accept / abandon / track / an objective done / a new map) and on a uiMap change of its own -- and again
-- every QDB_PIN_BEATS-th heartbeat (the same set: the app redraws nothing). Each quest's spots are read once per map per session.
local QDB_AREA_YD = 10           -- yards: near spots of one objective are one
local QDB_AREA_MAX = 150         -- spots per objective at most
local QDB_AREA_BUDGET = 500      -- spots per document at most (~7 KB)
local QDB_AREA_SHARE_MIN = 20    -- an objective's share is never thinned below this
local QDB_AREA_DROPPERS = 40     -- NPCs / objects read per item objective
local areas = { set = 0, last = nil, doc = nil, beats = 0 }

local function r3(v) return math.floor(v * 1000 + 0.5) / 1000 end

-- near spots are one; too many: a coarser grid until they fit (yards from the map's size; without it, Map's 0.004 cells)
local function areaThin(pts, w, h, max)
    max = max or QDB_AREA_MAX
    local r = QDB_AREA_YD
    while true do
        local sx = (w > 1) and r / w or 0.0004 * r
        local sy = (h > 1) and r / h or 0.0004 * r
        local out, seen = {}, {}
        for _, p in ipairs(pts) do
            local key = math.floor(p[1] / sx) .. ":" .. math.floor(p[2] / sy)
            if not seen[key] then seen[key] = true; out[#out + 1] = { r3(p[1]), r3(p[2]) } end
        end
        if #out <= max then return out end
        if r >= 5000 then while #out > max do out[#out] = nil end; return out end
        r = r * 2
    end
end

-- one matched objective's spots on the areas of ONE uiMap (all of them; thinned by the caller)
local function areaSpots(c, here)
    local pts = {}
    local function add(sp)
        for _, p in ipairs(spotsIn(sp, here, QDB_MAX_SPOTS)) do
            if #pts >= QDB_MAX_SPOTS * 4 then return end
            pts[#pts + 1] = p
        end
    end
    if c.kind == "npc" then
        for _, id in ipairs(c.ids) do add(qdbCall(qdb.N, "spawns", id)) end
    elseif c.kind == "obj" then
        for _, id in ipairs(c.ids) do add(qdbCall(qdb.O, "spawns", id)) end
    elseif c.kind == "spot" then
        add(c.sp)
    else                                                                -- an item: every NPC / object that drops it
        for _, k in ipairs({ { "npcDrops", qdb.N }, { "objectDrops", qdb.O } }) do
            local list = qdbCall(qdb.I, k[1], c.ids[1])
            if type(list) == "table" then
                for n, id in ipairs(list) do
                    if n > QDB_AREA_DROPPERS then break end
                    add(qdbCall(k[2], "spawns", id))
                end
            end
        end
    end
    return pts
end

local function areasBuild(doc, m)
    if not qdbReady() then return nil end
    local here, w, h = nil, sizeOf(m)
    local order = {}
    for _, q in ipairs(doc.list or {}) do
        if (q.focus or q.watch ~= nil) and not q.done and not q.ready and type(q.obj) == "table" then
            order[#order + 1] = { q = q, rank = q.focus and 1 or 2, n = #order }
        end
    end
    table.sort(order, function(a, b) if a.rank ~= b.rank then return a.rank < b.rank end return a.n < b.n end)
    local list, total = {}, 0
    for _, e in ipairs(order) do
        local q = e.q
        local c = qdbQuest(q)
        c.areas = c.areas or {}
        local byMap = c.areas[m]
        if not byMap then byMap = {}; c.areas[m] = byMap end
        for i, g in ipairs(q.obj) do
            local cand = c.cand and c.cand[i]
            if cand and g.f ~= true then
                local pts = byMap[i]
                if not pts then
                    here = here or areasOf(m)
                    pts = areaThin(areaSpots(cand, here), w, h)
                    byMap[i] = pts
                end
                if #pts > 0 then list[#list + 1] = { i = q.id, o = i, p = pts }; total = total + #pts end
            end
        end
    end
    -- too many: every objective down to an equal share first, then the last ones out
    local share = (total > QDB_AREA_BUDGET) and math.max(QDB_AREA_SHARE_MIN, math.floor(QDB_AREA_BUDGET / #list)) or nil
    local out, used = {}, 0
    for _, e in ipairs(list) do
        if share and #e.p > share then e.p = areaThin(e.p, w, h, share) end
        if used + #e.p <= QDB_AREA_BUDGET then out[#out + 1] = e; used = used + #e.p end
    end
    return out
end

-- [doc]: the quests document just built (nil: the last one, on a uiMap change of its own); [again]: send even if unchanged
areasSend = function(doc, again)
    if doc then areas.doc = doc end
    if not areas.doc then return false end
    local m = playerMap()
    if not m then return false end
    local ok, out = pcall(areasBuild, areas.doc, m)
    if not ok or type(out) ~= "table" then return false end
    local sig = { m }
    for _, e in ipairs(out) do sig[#sig + 1] = e.i .. "." .. e.o end
    sig = table.concat(sig, ",")
    local last = areas.last
    if last and last.sig == sig and not again then return false end
    if not last or last.sig ~= sig then
        if areas.set == 0 then                         -- unique across sessions, as the pins' set (q23)
            local okT, t = pcall(GetServerTime)
            if not (okT and type(t) == "number") then okT, t = pcall(time) end
            areas.set = (okT and type(t) == "number") and (math.floor(t) % 1000000) * 1000 or 0
        end
        areas.set = areas.set + 1
        last = { sig = sig, m = m, doc = { type = "qdbareas", v = QV, m = m, set = areas.set, q = out } }
        areas.last = last
    end
    pcall(function() WC.send(WC.encode(last.doc)) end)
    return true
end

-- the heartbeat's re-send: the last document, while the player is still on its map
local function areasBeat()
    areas.beats = areas.beats + 1
    if areas.beats < QDB_PIN_BEATS then return end
    areas.beats = 0
    local last = areas.last
    if last and last.m == playerMap() then pcall(function() WC.send(WC.encode(last.doc)) end) end
end
WC.questieAreas = { send = function(doc, again) return areasSend(doc, again) end, thin = areaThin,
                    budget = function(n) QDB_AREA_BUDGET = n or 500 end,
                    reset = function() areas = { set = 0, last = nil, doc = nil, beats = 0 } end }   -- for the harness

-- the heartbeat's re-send (see QDB_PIN_BEATS): only the pair already sent for the map the player is on still
local pinBeats = 0
local function pinsBeat()
    if pins.state ~= "ready" or not pins.sent then return end
    pinBeats = pinBeats + 1
    if pinBeats < QDB_PIN_BEATS then return end
    pinBeats = 0
    if playerMap() == pins.sent then pinsSend(pins.sent, true) end
    -- q31: the available quests' last list for the map the player is on, too (the same flush)
    local a = pins.alast[playerMap() or -1]
    if a then pcall(function() WC.send(WC.encode(a.doc)) end) end
end

local function pinsKeep(m, res)
    pins.cache[m] = res
    for i = #pins.lru, 1, -1 do if pins.lru[i] == m then table.remove(pins.lru, i) end end
    pins.lru[#pins.lru + 1] = m
    while #pins.lru > QDB_PIN_MAPS do pins.cache[table.remove(pins.lru, 1)] = nil end
end

-- the player's map, from the cache or built; one build at a time, the newest map wins
local function pinsNext()
    if pins.state ~= "ready" or pins.busy then return end
    local m = playerMap()
    if not m or m == pins.sent then return end
    if pins.cache[m] then pinsKeep(m, pins.cache[m]); pinsSend(m); return end
    pins.busy = m
    local gen = pins
    sliced({ calm = true }, function(st) return pinsMapBody(st, m) end, function(res, err)
        if gen ~= pins then return end        -- a reset since (the harness)
        pins.busy = nil
        if res then
            pinsKeep(m, res)
            if playerMap() == m then pinsSend(m) end
        else
            pins.sent = m                      -- not retried until the player's map changes
            pcall(function() WC.send(WC.encode({ type = "qdbpins", v = QV, m = m, err = tostring(err):sub(1, 200) })); WC.push() end)
        end
        pinsNext()
    end)
end

local function pinsStart()
    if pins.state then return pins.state end
    if not qdbReady() then pins.state = "off"; return "off" end
    pins.state = "indexing"
    -- "set" is unique ACROSS sessions too (q23, Map: its cache outlives a game reload and is keyed by m + set, so a fresh build
    -- numbered from 1 again could be taken for the old one): this session's numbers start at the server's second, so a later
    -- session always counts from higher up. (seconds mod 10^6) x 1000 stays below 2^31, so the app reads it as a plain int.
    local okT, t = pcall(GetServerTime)
    if not (okT and type(t) == "number") then okT, t = pcall(time) end
    pins.set = (okT and type(t) == "number") and (math.floor(t) % 1000000) * 1000 or 0
    pins.aset = pins.set
    local gen = pins
    sliced({ calm = true }, pinsIndexBody, function(res, err)
        if gen ~= pins then return end
        if not res then
            pins.state = "off"
            pcall(function() WC.send(WC.encode({ type = "qdbpins", v = QV, err = tostring(err):sub(1, 200) })); WC.push() end)
            return
        end
        pins.npcBy, pins.nodeBy, pins.kinds, pins.bits = res.npcBy, res.nodeBy, res.kinds, res.bits
        pins.availBy = res.availBy or {}
        pins.state = "ready"
        pins.dqBy = res.dqBy or {}
        pcall(WC.qdbDungeonQuests)
        pinsNext()
        availSend()
        if type(WC.qie) == "table" then pcall(WC.qie.ready) end      -- q83: the Questie tab, when the quests room shows
    end)
    return "indexing"
end
WC.questiePins = { start = pinsStart, reset = pinsReset, state = function() return pins.state end }   -- for the harness
-- q77 THE DUNGEON ATLAS'S QUESTS (feat/dungeon-atlas; the user, 2026-12-07: "Add QuestieDB quests per dungeon when present"): once the
-- index is built, ONE document {"type":"qdbdq","v":QV,"a":{"<area>":[[quest, name, quest level, required level], ...]}} for the atlas's
-- dungeon areas (at most 40 quests an area), read from QuestieDB only (nothing of the game's, nothing set); the app keeps it for the
-- Map room's Dungeons pages. Nothing without QuestieDB (the index never runs)
WC.qdbDungeonQuests = function()
    local Q = qdb.Q
    if type(Q) ~= "table" or type(pins.dqBy) ~= "table" then return false end
    local a = {}
    for z, qs in pairs(pins.dqBy) do
        local l = {}
        for _, qid in ipairs(qs) do
            local nm = qdbCall(Q, "name", qid)
            if type(nm) == "string" then
                local ql, rl = qdbCall(Q, "questLevel", qid), qdbCall(Q, "requiredLevel", qid)
                l[#l + 1] = { qid, nm, type(ql) == "number" and ql or 0, type(rl) == "number" and rl or 0 }
            end
        end
        if l[1] then a[tostring(z)] = l end
    end
    pcall(function() WC.send(WC.encode({ type = "qdbdq", v = QV, a = a })); WC.push() end)
    return true
end

local pf = CreateFrame("Frame")
pf.fbRun = function(ev)
    if ev == "PLAYER_ENTERING_WORLD" then pins.sent = nil end     -- a loading screen: send the current map again
    pinsNext()
    availSend(ev == "PLAYER_ENTERING_WORLD")                      -- q31: the map's available quests (sent when they changed)
    local okA, sentA = pcall(areasSend, nil, ev == "PLAYER_ENTERING_WORLD")   -- q33: the objective areas of the new map
    if okA and sentA then pcall(WC.push) end
end
-- fb10 (fix/addon-frame-budget): ZONE_CHANGED fires on every sub-zone and door; the zone events coalesced, one pass 0.5 s after
-- the first (the loading screen's PLAYER_ENTERING_WORLD at once, as before)
pf:SetScript("OnEvent", function(_, ev)
    if ev == "PLAYER_ENTERING_WORLD" then pf.fbRun(ev) return end
    if pf.fbQ then return end
    pf.fbQ = true
    C_Timer.After(0.5, function() pf.fbQ = false; pf.fbRun(ev) end)
end)
for _, e in ipairs({ "PLAYER_ENTERING_WORLD", "ZONE_CHANGED_NEW_AREA", "ZONE_CHANGED", "ZONE_CHANGED_INDOORS" }) do
    pcall(function() pf:RegisterEvent(e) end)
end
-- q31: what the player can take changes with the quest log and the level -- the map's list again, once things settle (0.5 s)
local availQueued = false
local af = CreateFrame("Frame")
af:SetScript("OnEvent", function()
    if availQueued then return end
    availQueued = true
    C_Timer.After(0.5, function() availQueued = false; availSend() end)
end)
for _, e in ipairs({ "QUEST_ACCEPTED", "QUEST_TURNED_IN", "QUEST_REMOVED", "PLAYER_LEVEL_UP" }) do
    pcall(function() af:RegisterEvent(e) end)
end

local qdbProbed = false
local qf = CreateFrame("Frame")
qf:SetScript("OnEvent", function()
    if qdbProbed then return end
    qdbProbed = true
    C_Timer.After(QDB_PROBE_DELAY, function() pcall(questieProbe); pcall(pinsStart) end)
end)
pcall(function() qf:RegisterEvent("PLAYER_ENTERING_WORLD") end)

-- RIDE THE CORE HEARTBEAT. WC.snapshot() emits and schedules its push for the end of the
-- frame; anything sent in this post-hook lands in that same pad burst, so re-sending the whole
-- list every 15 s costs nothing extra. Only on reasons that always emit -- ACTIONBAR_* events
-- also call snapshot() and are usually deduped, and riding those would buy a flush each.
local RIDE = { heartbeat = true, login = true, zone = true, manual = true }
if type(WC.snapshot) == "function" then
    pcall(WC.onSnapshot or function(_, fn) hooksecurefunc(WC, "snapshot", fn) end, "quests", function(reason)
        if RIDE[reason] then emitQuests(true) end
        if reason == "heartbeat" then pcall(pinsBeat); pcall(areasBeat) end   -- q22 / q33: the current map's documents again
    end)
end

-- ---------------------------------------------------------------- commands from the app
-- The app drives these through the tap pad (TapPad.lua) with a PAIR of taps: `qpick` takes a quest's
-- column and only remembers the quest, `qact` takes an action's column and acts on it (see the pad
-- rows below). IN A FIGHT TOO (q13, SPEC_COMBAT item 4, the user's agreed spec: "everything the game itself allows in combat"):
-- these are engine calls, not protected ones, so nothing here refuses because of the fight any more; what the GAME refuses is
-- reported as before, and in a fight it also flashes Home red (refused, below). The /wcq
-- slash commands remain for manual use and testing only -- typed chat from the app is broken on the
-- device (Android's keyboard swallows the characters).
--   /wcq                 force a quest push and print a summary
--   /wcq watch <id> / unwatch <id>   add to / remove from the objective tracker -- this is
--                        what the game's own "Track" button does, and what the room's TRACK uses
--   /wcq track <id>      make it the super-tracked ("focused") quest, the on-screen waypoint
--   /wcq untrack         clear super-tracking (no button uses these two yet)
--   /wcq abandon <id>    abandon, after checking the game's own abandon selection matches

-- Pad taps answer on the wire only; the app shows the result. Slash commands also answer in chat.
local quiet = false

local function ack(op, id, ok, why, extra)
    local out = { type = "questack", op = op, id = id, ok = ok and true or false, why = why, v = QV }
    if extra then for k, v in pairs(extra) do out[k] = v end end
    WC.send(WC.encode(out))
    -- q48 (fix/focus-latency, test50): the quests document right behind the answer, in the same flush, instead of 0.25 s later: the
    -- app's focus and the route's pin follow the answer at once. After a REFUSAL it goes even when unchanged, so the app's retry reads
    -- its columns from a fresh list (a stale column is the usual reason). soon() still follows the game's own events.
    pcall(emitQuests, not ok)
    soon()
    WC.push()
    if not quiet then
        say("quest " .. op .. (id and (" " .. tostring(id)) or "") .. ": " ..
            (ok and "|cff8fc47aok|r" or ("|cffff5555refused|r " .. tostring(why or ""))))
    end
end

-- (defined with the guests, below) a result the GAME refused, in a fight: the holder's capture.refused (Home's red flash)
local refusedInFight

-- the answer to an action the game carried out or refused; a refusal in a fight also flashes Home red
local function result(op, id, ok, why, extra)
    if not ok and InCombatLockdown() and refusedInFight then refusedInFight() end
    ack(op, id, ok, why, extra)
end

local function inLog(id)
    return SN(function() return C_QuestLog.GetLogIndexForQuestID(id) end) ~= nil
end

local OPS = {}

function OPS.track(id)
    if not id or not inLog(id) then return ack("track", id, false, "not in log") end
    -- test22 (the user: "Track the checkpoint"): while the ROUTE's pin holds the game's super-track (Map.lua WC.routeWp), the app's
    -- focus push must not take it back: SetSuperTrackedQuestID fired SUPER_TRACKING_CHANGED, Map read it as "the player chose
    -- another" and cleared the route's pin, and the app set it again (a fight). The pin now just stands for the new quest
    -- (the app re-plans the route for it and moves the pin); the quest's own super-track comes back when the route ends.
    local R = WC.routeWp
    if R and R.active then
        R.qid = id
        if type(WowCompanionDB) == "table" and type(WowCompanionDB.routeWp) == "table" then WowCompanionDB.routeWp.qid = id end
        -- q48: no SUPER_TRACKING_CHANGED fires for this, so the map document (superTracked) is sent at once too
        if type(WC.snapshotSoon) == "function" then pcall(WC.snapshotSoon, "supertrack") end
        keep.id, keep.n = id, 0                                   -- q73: held
        return result("track", id, true, nil)
    end
    if type(WC.stTag) == "function" then WC.stTag("the app's focus push") end
    CALL(function() C_SuperTrack.SetSuperTrackedQuestID(id) end)
    local now = superTracked()
    if now == id then keep.id, keep.n = id, 0 end                -- q73: held against the game's own auto-track
    result("track", id, now == id, now ~= id and "did not take" or nil)
end

function OPS.untrack()
    keep.id = nil                                                -- q73
    if type(WC.stTag) == "function" then WC.stTag("the app's untrack") end
    CALL(function() C_SuperTrack.SetSuperTrackedQuestID(0) end)
    if superTracked() then CALL(function() C_SuperTrack.ClearAllSuperTracked() end) end
    local now = superTracked()
    result("untrack", nil, now == nil, now and "still tracked" or nil)
end

-- SHARE one quest with the group: the game's own Share Quest (QuestMapQuestOptions_ShareQuest: QuestLogPushQuest(logIndex)),
-- only under the game's rule (the quest can be shared AND the player is in a group); the reason otherwise, in the game's words
-- where it has them. The game answers the party itself (its chat lines); the reply here only says the share was sent.
function OPS.share(id)
    if not id or not inLog(id) then return ack("share", id, false, "not in log") end
    if TB(function() return IsInGroup() end) ~= true then return ack("share", id, false, "You are not in a party.") end   -- ERR_QUEST_PUSH_NOT_IN_PARTY_S
    if TB(function() return C_QuestLog.IsPushableQuest(id) end) ~= true then return ack("share", id, false, "That quest cannot be shared.") end   -- ERR_QUEST_PUSH_NOT_ALLOWED_S
    local idx = SN(function() return C_QuestLog.GetLogIndexForQuestID(id) end)
    if not idx then return ack("share", id, false, "not in log") end
    local ok = CALL(function() QuestLogPushQuest(idx) end)
    result("share", id, ok and true or false, (not ok) and "the game refused" or nil)
end

-- UNFOCUS one quest (the Map room's A on the focused quest, the user's quest-list feedback): clears the game's focus, but
-- ONLY while that quest is the focused one -- a tap made from a slightly stale document must not drop a newer focus.
function OPS.unfocus(id)
    if not id or not inLog(id) then return ack("untrack", id, false, "not in log") end
    if superTracked() ~= id then return ack("untrack", id, false, "not the focused quest") end
    keep.id = nil                                                -- q73
    if type(WC.stTag) == "function" then WC.stTag("the app's unfocus") end
    CALL(function() C_SuperTrack.SetSuperTrackedQuestID(0) end)
    if superTracked() then CALL(function() C_SuperTrack.ClearAllSuperTracked() end) end
    local now = superTracked()
    result("untrack", id, now == nil, now and "still focused" or nil)
end

-- q75 (issue 650): the player's Track from the app is the player's own choice, so it goes in as the game's own Track puts it: a MANUAL
-- watch (AddQuestWatch(id, Enum.QuestWatchType.Manual)). The bare AddQuestWatch(id) made an AUTOMATIC one - the kind the game itself
-- puts on and takes back - so a quest tracked from the Map / Quests room left the tracker again moments later ("works for a few
-- moments, then reverts back to zero quests tracked"). A build that refuses the type gets the plain call.
function OPS.watch(id)
    if not id or not inLog(id) then return ack("watch", id, false, "not in log") end
    local man = keep.manual()
    CALL(function() C_QuestLog.AddQuestWatch(id, man) end)
    local wt = TN(function() return C_QuestLog.GetQuestWatchType(id) end)
    if wt == nil then
        CALL(function() C_QuestLog.AddQuestWatch(id) end)
        wt = TN(function() return C_QuestLog.GetQuestWatchType(id) end)
    end
    if wt ~= nil then keep.wseen[id] = wt end
    result("watch", id, wt ~= nil)
end

-- q72 UNTRACKING THE FOCUSED QUEST UNFOCUSES IT (the user, 2026-11-30: "When untracking a quest it shiuld not remain focused."):
-- quest [id], in the log and no longer in the tracker, loses the game's focus if it has it - its own super-track, or a route pin of
-- ours standing for it (cleared WITHOUT giving the quest its super-track back; the pin's saved copy goes too, so a reload or a crash
-- restores nothing). The player's own pin is never touched (the game super-tracks a waypoint that is not ours: left alone), nor
-- the app's custom pin (Map.lua cpin: no super-track at all). True when the focus was let go. [by] tags the super-track change.
-- q75 (issue 650): [game] = the GAME's own tracker change (QUEST_WATCH_LIST_CHANGED), acted on only when the quest's watch at the last
-- look was the player's (Manual): an Automatic watch the game took back by itself never costs the player the focus they chose.
unfocusUntracked = function(id, by, game)
    if type(id) ~= "number" or id <= 0 or not inLog(id) then return false end
    if TN(function() return C_QuestLog.GetQuestWatchType(id) end) ~= nil then return false end      -- still tracked
    local was = keep.wseen[id]
    keep.wseen[id] = nil
    if game and was ~= keep.manual() then return false end                                          -- not the player's untrack
    local R = WC.routeWp
    local route = type(R) == "table" and R.active == true and R.qid == id
    if not route then
        local okU, onPin = CALL(function() return C_SuperTrack.IsSuperTrackingUserWaypoint() end)
        if okU and onPin == true then return false end                                              -- a pin, not ours: the player's
        if TN(function() return C_SuperTrack.GetSuperTrackedQuestID() end) ~= id then return false end
    end
    if keep.id == id then keep.id = nil end                      -- q73
    if type(WC.stTag) == "function" then WC.stTag(by or "the untrack of the focused quest") end
    if route and type(R.clear) == "function" then pcall(R.clear, false, "its quest was untracked") end
    if TN(function() return C_SuperTrack.GetSuperTrackedQuestID() end) == id then
        CALL(function() C_SuperTrack.SetSuperTrackedQuestID(0) end)
        if TN(function() return C_SuperTrack.GetSuperTrackedQuestID() end) == id then
            CALL(function() C_SuperTrack.ClearAllSuperTracked() end)
        end
    end
    -- (as q48: the map document's superTracked goes at once, not only on SUPER_TRACKING_CHANGED)
    if type(WC.snapshotSoon) == "function" then pcall(WC.snapshotSoon, "supertrack") end
    return superTracked() ~= id
end
WC.unfocusUntracked = unfocusUntracked

-- q73 THE PICK STAYS THE FOCUS (the user, 2026-11-30: "For some reason my game is struggling with focusing the quests that I am trying
-- to focus"): KEEP_AFTER_S after the game's focus changed, while the app's pick (keep.id) is held. Another quest focused within
-- KEEP_LOG_S of a quest event = the game's auto-track: the pick set again (KEEP_MAX a minute, then the game's stays). Another quest
-- with no quest event near it = the player's own choice in the game: the hold ends. None (a turn-in's order) / the pick itself / a pin:
-- nothing done.
keepCheck = function()
    local id = keep.id
    if not id then return end
    if not inLog(id) then keep.id = nil return end
    local R = WC.routeWp
    if type(R) == "table" and R.active then return end                 -- the route's pin: Map.lua's own rules
    local okU, onPin = CALL(function() return C_SuperTrack.IsSuperTrackingUserWaypoint() end)
    if okU and onPin == true then return end                           -- the player's own pin: theirs
    local st = TN(function() return C_SuperTrack.GetSuperTrackedQuestID() end)
    if not st or st <= 0 or st == id then return end
    local now = GetTime()
    -- q75 (issue 650): the newly focused quest was just put in the tracker as the PLAYER puts it (Manual: the game's own Track, or ours)
    -- = the player's own choice, whatever quest event came with it: theirs, and the hold ends (never set back over it)
    if keep.addId == st and now - keep.addAt <= KEEP_LOG_S + KEEP_AFTER_S
        and TN(function() return C_QuestLog.GetQuestWatchType(st) end) == keep.manual() then
        keep.id = nil
        return
    end
    if now - keep.logAt > KEEP_LOG_S + KEEP_AFTER_S then keep.id = nil return end
    if now - keep.winAt > KEEP_WIN_S then keep.winAt, keep.n = now, 0 end
    if keep.n >= KEEP_MAX then return end
    keep.n = keep.n + 1
    if type(WC.stTag) == "function" then WC.stTag("the app's pick kept (the game's auto-track to " .. st .. ")") end
    CALL(function() C_SuperTrack.SetSuperTrackedQuestID(id) end)
    if type(WC.snapshotSoon) == "function" then pcall(WC.snapshotSoon, "supertrack") end
    soon()
end

-- q76 THE PLAYER'S OWN PICK IN THE GAME (issue 650; the user's ruling 2026-12-02, "Manual track wins"): a change of the game's focus
-- to a quest that nobody of ours made (no super-track tag of ours within WC.ST_BY_S: the app's focus push - the Polestar sync's
-- included -, q73's restore, the route pin, q72's unfocus all tag theirs), not a pin, and the player's by q73's own rules (the quest
-- just added to the tracker as Manual, or no quest event near the change: not the game's auto-track): counted in pk = {q, n}. A
-- report only: nothing is set, nothing tapped. Polestar's own arrow moving its step's quest is reported too; the app drops a pick on
-- the step's own quest.
keep.pickCheck = function()
    local st = TN(function() return C_SuperTrack.GetSuperTrackedQuestID() end)
    if not st or st <= 0 or not inLog(st) then return end
    if type(WC.stSource) == "function" and WC.stSource() ~= "the game" then return end        -- a change of ours
    local okU, onPin = CALL(function() return C_SuperTrack.IsSuperTrackingUserWaypoint() end)
    if okU and onPin == true then return end
    local now = GetTime()
    local added = keep.addId == st and now - keep.addAt <= KEEP_LOG_S + KEEP_AFTER_S
        and TN(function() return C_QuestLog.GetQuestWatchType(st) end) == keep.manual()
    if not added and now - keep.logAt <= KEEP_LOG_S + KEEP_AFTER_S then return end             -- the game's auto-track
    keep.ownQ, keep.ownN = st, keep.ownN + 1
    soon()
end

function OPS.unwatch(id)
    if not id or not inLog(id) then return ack("unwatch", id, false, "not in log") end
    CALL(function() C_QuestLog.RemoveQuestWatch(id) end)
    local off = TN(function() return C_QuestLog.GetQuestWatchType(id) end) == nil
    -- q72: the focus goes with it, before the answer (its quests document then says the focus is gone)
    local unf = off and unfocusUntracked(id, "the app's untrack of the focused quest") or false
    result("unwatch", id, off, nil, unf and { unf = 1 } or nil)
end

function OPS.abandon(id)
    if not id or not inLog(id) then return ack("abandon", id, false, "not in log") end
    if S(function() return C_QuestLog.CanAbandonQuest(id) end) ~= true then
        return ack("abandon", id, false, "game says it cannot be abandoned")
    end
    CALL(function() C_QuestLog.SetSelectedQuest(id) end)
    CALL(function() C_QuestLog.SetAbandonQuest() end)
    -- The game abandons whatever its abandon slot holds. Refuse unless that is exactly the
    -- quest the app asked for, so a selection quirk can never drop the wrong quest.
    local pending = SN(function() return C_QuestLog.GetAbandonQuest() end)
    if pending ~= id then
        return ack("abandon", id, false, "abandon slot holds " .. tostring(pending or "nothing"))
    end
    CALL(function() C_QuestLog.AbandonQuest() end)
    -- The removal is server-confirmed, so check a moment later rather than trusting the call.
    local wasQuiet = quiet
    C_Timer.After(1.0, function()
        local gone = not inLog(id)
        local q0 = quiet; quiet = wasQuiet
        result("abandon", id, gone, (not gone) and "still in log after 1 s" or nil)
        quiet = q0
    end)
end

-- ABANDON IS TWO TAPS. The first (arm) only makes the addon NAME the quest it would drop; the app
-- shows that name in its confirm bar, and only the second tap (confirm) abandons -- whatever is
-- armed, if it was armed in the last ARM_SECONDS. So the confirm the player reads is the addon's
-- own understanding of the target, not the app's.
local ARM_SECONDS = 10
local armed = nil

function OPS.arm(id)
    if not id or not inLog(id) then return ack("arm", id, false, "not in log") end
    if S(function() return C_QuestLog.CanAbandonQuest(id) end) ~= true then
        return ack("arm", id, false, "game says it cannot be abandoned")
    end
    armed = { id = id, at = GetTime() }
    ack("arm", id, true, nil, { title = TS(function() return C_QuestLog.GetTitleForQuestID(id) end),
                                secs = ARM_SECONDS })
end

function OPS.confirm()
    local a = armed
    armed = nil
    if not a then return ack("abandon", nil, false, "nothing armed") end
    if GetTime() - a.at > ARM_SECONDS then return ack("abandon", a.id, false, "confirm came too late") end
    OPS.abandon(a.id)
end

-- ---------------------------------------------------------------- the tap pad rows
-- TWO ROWS since q5 (the user's yes 2026-09-30: the shared pad was nearly full; q4 used five rows).
--   `qpick` (namespace "quest"):    a quest's column. It only REMEMBERS the quest: no game action, no reply.
--   `qact`  (namespace "questact"): the column is the ACTION, done to the picked quest:
--                                   0 watch, 1 unwatch, 2 focus (replies "track"), 3 arm, 4 confirm (replies "abandon")
-- The app sends the pair back to back. A pick serves ONE action and only for PICK_SECONDS, so an action
-- whose own pick was lost is refused ("no quest picked") instead of landing on an older pick. The reply
-- names the quest that was acted on, and the app checks it against the one it meant.
-- Confirm needs no pick: it abandons what `arm` named (see ABANDON IS TWO TAPS above).
-- "questact" is never keyed (no slotFor), so the handler reads the column.
local PICK_SECONDS = 2
local picked = nil

local ACTS = {
    [0] = { op = "watch", fn = OPS.watch },
    [1] = { op = "unwatch", fn = OPS.unwatch },
    -- FOCUS (home's request, 2026-09-28): make this quest the game's focused ("super-tracked") quest, the one the
    -- game draws the waypoint for. Home does not tap the quest that is already focused (user: "do nothing"); if it
    -- ever does, setting the same focus again is harmless.
    [2] = { op = "track", fn = OPS.track },
    [3] = { op = "arm", fn = OPS.arm },
    [4] = { op = "abandon", fn = OPS.confirm, nopick = true },
    -- QUEST ACTIONS GROW DOWN FROM 39, the guests grow UP from 8 (new guest ids go on the END), so neither ever lands on
    -- the other's columns. UNFOCUS (Home's request for the Map room, 2026-09-30): replies "untrack" with the quest's id.
    [39] = { op = "untrack", fn = OPS.unfocus },
    -- SHARE (the user's Quests rework, 2026-09-30: the game's More menu): replies "share" with the quest's id
    [38] = { op = "share", fn = OPS.share },
}

-- ---------------------------------------------------------------- the generic controller guests (Home's item-5 decision)
-- LATER item 5, the user's pick 2026-09-30: every room holds the controller while it shows, and B goes Home unless it has a
-- nearer job. Rooms with an addon of their own are guests of interact's shared capture (WC.capture) themselves (Social,
-- Calendar, ...). Rooms WITHOUT one (Quests, Map, Settings, Chat until its session joins) share THIS facility, on the spare
-- columns of `qact`, so the pad needs no new row and the combat / NPC rules live in one place:
--   5 leave with B      the holder lets go with why "B" (the capture's document tells the app, whose route shows Home)
--   6 / 7 B leads home / back   capture.bnext for the holder: the Home button shows B when it leads home
--   8 + 2i hold, 9 + 2i free   for GUESTS[i + 1], in this FIXED order (Home's spec): quests, map, settings, chat, bar, home, radial
--                              (new ids only ever go on the END, so no guest's columns move)
-- A guest's presses come back as {"type":"guestpad", id, k, n} (the D-pad on the press, A / B / X / Y on the release, as the
-- capture gives them), and a lost hold as {"type":"guestpad", id, lost}. No game action anywhere here.
-- IN A FIGHT (q13, SPEC_COMBAT items 4 / 7 / 9 with interact's capture i81): a room that holds KEEPS the controller; a take
-- answers ok and stays PENDING (guestack hold ok, why "pending") until Home's tap lands on the ENTER cell (then "entered");
-- a pending take the fight's end drops is taken again for real; the holder's free / leave answers "tap leave" (only interact's
-- secure leave gives the pad back in a fight: Home taps it) and is NEVER retried here. A leave by the player (lost "B" in a
-- fight, "left" out of one) means the room is no longer wanted. An older capture still answers "combat": wanted, taken later.
-- THE TAKE QUEUE (q14, interact's i82 = capture v11, Home 2026-10-02): a take that finds another holder (a room or an NPC
-- window) answers ok and WAITS; the capture grants it once the holder lets go (in a fight as the pending ENTER). So ANY ok take
-- that does not hold yet is pending here, in or out of a fight, and turns into held when the capture names us (or at our first
-- press: only the holder gets presses). A newer waiter wins: we are told lost("taken") and the room is no longer wanted.
local GUESTS = { "quests", "map", "settings", "chat", "bar", "home", "radial", "tool", "class" }
-- class (q44, b-class-takeover; the user, 1.0.9-test17: "Stick still moves screen", the game's own class radial not taking the stick):
-- the app's class wheel holds the controller while it shows (hold 24 / free 25): the chord's buttons and Start kept from the game,
-- the camera held still by Spells' stick catch (Radial.lua r13), the cast through ActionBar's "classr" row   -- home: Home's buff / debuff list (the user, 2026-09-30)
-- tool (the user, 2026-10-16: "instead of A and X as left and right click, can we use ZL and ZR"): Home's Track Pad & Keyboard, its own
-- guest (hold 22 / free 23) so ITS extras can keep ZL / ZR (the clicks) from the game without Home's other modules taking them
-- radial (q15, 2026-10-06): the user's consumables radial (Home's D-pad up, the signed bronze wheel v4); hold 20 / free 21
-- buttons beyond the eight a guest keeps from the game (capture v4 `extra`; delivered on the release like the face
-- buttons). The Map room zooms with the shoulders (Home's item-5 plan, tracking's call 2026-09-30); the bar selector
-- (LATER item 7, the user: "Yes, both as drawn") keeps Select, so Select closes it while it holds, and the bumpers and
-- triggers (LATER item 23, the user: "I want the L and R bumpers and triggers to move it as well"; LB / LT = left, RB / RT = right).
-- q35 (the user's rulings 2026-10-09 via Home): START OPENS THE APP'S PAUSE WHEEL FROM EVERY ROOM while the DS WoW toolbar is on, so
-- EVERY guest keeps Start (PADFORWARD) from the game -- whose own radial would open over the room -- and the app reads Start itself
-- (it ignores the relayed press). With the toolbar off Start stays the game's own wheel: the app taps G_START_GAME and the guests
-- let it through (startFor). The rooms' old Start actions moved to Select (PADBACK): Home's map Filter and Chat's filter menu.
local EXTRA = {
    quests = { "PADFORWARD" },
    -- the Settings room's tabs (board f-settings-tabs, the user's approved plan 2026-10-15): L / R switch them, as in every tabbed room
    settings = { "PADLSHOULDER", "PADRSHOULDER", "PADFORWARD" },
    map = { "PADLSHOULDER", "PADRSHOULDER", "PADFORWARD" },
    bar = { "PADBACK", "PADLSHOULDER", "PADRSHOULDER", "PADLTRIGGER", "PADRTRIGGER", "PADFORWARD" },
    -- Home's chat module cycles its filters with LB / RB, as the Chat room does (the user: "I want to have LB and RB as
    -- shortcuts in here to basically cycle filters on the top"); Home holds "home" for the module and its buff list.
    -- q30 (the user's answer via Home, 2026-10-07): Start opens the Filter of Home's open map module
    home = { "PADLSHOULDER", "PADRSHOULDER", "PADFORWARD", "PADBACK" },          -- q35: Select = the map module's Filter
    -- the Chat room, the same shortcut (the chat session's request, AGENT_LOG 659ff04)
    -- q28 (Chat's rework, Home's pick 2026-10-07: "chat" stays the chat module's guest): Start opens its filter menu;
    -- q29 (the user's pick via tracking: LT = the keyboard's Backspace, RT = its Shift)
    chat = { "PADLSHOULDER", "PADRSHOULDER", "PADFORWARD", "PADLTRIGGER", "PADRTRIGGER", "PADBACK" },   -- q35: Select = the filter menu
    -- the consumables radial pages with LB / RB (the user's signed design, tracking 2026-10-06); q34 (Home's ask 2026-10-08, the user's
    -- signed radial PAUSE menu, which reuses this guest): Start while either wheel is open closes it -- the capture keeps Start from
    -- the game (whose own radial would open over the wheel) and hands it to the app as a press
    -- the pause wheel's corners (the app's, 2026-11-24): Select / Minus = its power button, so Select never reaches the game while
    -- either wheel holds (X, a face button, is held already)
    radial = { "PADLSHOULDER", "PADRSHOULDER", "PADFORWARD", "PADBACK" },
    -- the Track Pad & Keyboard: LB / RB its tabs, ZL / ZR the left / right click (never a game action while the tool holds)
    tool = { "PADLSHOULDER", "PADRSHOULDER", "PADLTRIGGER", "PADRTRIGGER", "PADFORWARD" },
    -- q44: the class wheel (the chord itself, and Start, never reach the game while the app's wheel holds)
    class = { "PADLSHOULDER", "PADRSHOULDER", "PADLTRIGGER", "PADRTRIGGER", "PADFORWARD" },
}
-- B FREES IN-GAME (q17): the guests whose B, while their bnext is "home", lets go of the controller right here (see leaveInGame)
local BFREE = { radial = true }

-- THE GAME'S QUEST LOG BEHIND THE QUESTS ROOM (q25; the user's answer 2026-10-07 via tracking, "The Quests room (Recommended)"): this
-- game's quest-log key opens the SAME window as the map (WorldMapFrame with its quest list), and on THAT route the Quests room comes up
-- (M brings the Map room: Map.lua's). Map owns WorldMapFrame's hooks and its open / close cells (its mr1). Here:
--   * the ROUTE STAMP: a post-hook on ToggleQuestLog (what the quest-log key's binding and QuestLogMicroButton's OnClick run) sets
--     WC.questLogAt; Map.lua's one-frame-late OnShow reads it to tell the quest-log route from M;
--   * the quests guest's take carries the window, as every room's does (the user's ruling: "every room opens the game's window behind
--     it"): spec.hide WorldMapFrame (alpha 0 while held), spec.leave = Map's WowCompanionMapClose (the world map's own close, by
--     reference), spec.back the same while the room's B leads Home -- re-taken when the app moves bnext (Social's pattern: the
--     capture's back does not look at bnext) -- and spec.window while the game's window shows out of a fight (a window the game
--     opened pre-empts the holder, capture v9);
--   * B that closed the game's window through spec.back (capture v16 says so as passed "PAD2") = the player left the room: let go
--     with "B" right here (the app's route Home), as the radial's B does (q17).
-- Nothing here opens or closes a window by a call (the taint rule, 2026-09-28): a post-hook, the capture's alpha, secure clicks.
local MAP_CLOSE = "WowCompanionMapClose"
local function worldMapShown()
    local ok, shown = CALL(function() return WorldMapFrame:IsShown() end)
    return ok and shown == true
end
if type(hooksecurefunc) == "function" and type(_G.ToggleQuestLog) == "function" then
    pcall(hooksecurefunc, "ToggleQuestLog", function() WC.questLogAt = GetTime() end)
end
-- q26 (the user's answer 2026-10-07 via tracking: the radial's map entry -> "The Map room"): that entry is the SAME game button as the
-- quest log, QuestLogMicroButton, whose OnClick runs ToggleQuestLog. A post-hook on the button's OnClick runs after ToggleQuestLog's
-- stamp, in the same frame and before Map.lua's one-frame-late decision, and takes the stamp away: a click on the button (the radial,
-- or Map's own open cell, whose own mark wins anyway) falls to the Map room. The quest-log KEY (its binding calls ToggleQuestLog
-- itself, no button) keeps the stamp: the Quests room.
local hookedMicro = false
local function hookMicro()
    local b = _G.QuestLogMicroButton
    if hookedMicro or type(b) ~= "table" or type(b.HookScript) ~= "function" then return end
    hookedMicro = true
    pcall(b.HookScript, b, "OnClick", function() WC.questLogAt = nil end)
end
hookMicro()
local G_LEAVE_B, G_BNEXT_HOME, G_BNEXT_BACK, G_FIRST = 5, 6, 7, 8
local G_REFUSED = 37        -- quest-side codes grow DOWN from 39 (39 unfocus, 38 share, 37 this), the guests UP from 8
-- q35: where Start goes while a room holds: 36 = the rooms keep it (the app's pause wheel; the default), 35 = the game (the toolbar off)
local G_START_ROOMS, G_START_GAME = 36, 35
-- q38 / q41 (the map session, 2026-10-16; the user: the map module's portrait, "selecting it opens the menu options as if I was to
-- normally open my character portrait menu", then "no not the menu on the top screen, I want a replication of the menu on the bottom
-- screen basically that the controller still drives"): 34 READS the game's own player menu (the portrait's) and sends it as a
-- {"type":"pmenu"} document; 26..33 are the two base-8 digits of the entry to run (see WC.pmenu below). Below Start's 35 / 36.
local G_PLAYER_MENU = 34
local startToRooms = true
local startDirty = false      -- changed in a fight: the holding room is re-taken with its new keys when the fight ends
local guest = {}
for _, id in ipairs(GUESTS) do guest[id] = { want = false, held = false, pending = false, n = 0, bnext = "home" } end

local function capture()
    local c = WC.capture
    if type(c) == "table" and (c.version or 0) >= 3 and type(c.take) == "function" and type(c.release) == "function" then return c end
end
local function capId(id) return "pad:" .. id end
local function gack(id, op, ok, why, to)
    WC.send(WC.encode({ type = "guestack", id = id, op = op, ok = ok and true or false, why = why, to = to, v = QV }))
    WC.push()
end
-- the guest the CAPTURE names as its holder (q36: with v20's overlay a room can be suspended under the wheel, still "held" here, and
-- must never answer the wheel's leave / bnext / refusal); without a readable capture, the first held guest as before
local function guestOf(capHolder)
    for _, id in ipairs(GUESTS) do if capId(id) == capHolder then return id end end
end
local function holder()
    local c = capture()
    if c then
        local okS, st = pcall(c.state)
        if okS and type(st) == "table" then return guestOf(st.holder) end
    end
    for _, id in ipairs(GUESTS) do if guest[id].held then return id end end
end
-- after a release: the room the capture handed back to, if it is one of ours (v20 resumes a suspended room under the wheel)
local function resumedTo()
    local c = capture()
    if not c then return nil end
    local okS, st = pcall(c.state)
    return okS and type(st) == "table" and guestOf(st.holder) or nil
end
-- a guest starts holding: a fresh hold's B leads home (the capture's own default after a take)
local function nowHeld(g)
    if not g.held then g.bnext = "home" end
    g.pending, g.held = false, true
end

-- B FREES IN-GAME (q17, Home 2026-10-06: the user found the radial's close "SUPER delayed": 3 of 21 closes needed re-sent free taps,
-- the worst held the controller 2 s). For a guest in BFREE, B while its bnext is "home" lets go of the controller HERE, at the B
-- itself (the capture hands a guest B on its release), instead of the app's free tap afterwards. The press is relayed first, so the
-- app closes as before; the capture's own report says "B" (the app's route Home), and the answer is guestack leave "B in-game".
-- The app keeps bnext right with the existing columns: 6 (home) where B closes, 7 (back) where B is the room's own (the radial's
-- slot chooser: back to the picker).
-- q37 CLOSE FIRST (RC3, the user: "sometimes when closing the quests room the map opens on the top screen"): letting the quests guest
-- go restores the alpha of the game's world map (the capture's unhide), so a let-go while WorldMapFrame still SHOWS puts the open map
-- on the top screen -- a close tap that strayed and a later free, a free from an app that missed "shown". While the map shows, the
-- quests guest is NOT let go: the answer is ok false, why "close first" (the map stays invisible, the keys stay captured) and the app
-- taps the map's close cell; the window's OnHide then lets go (questWinHidden), the alpha coming back on a CLOSED map. Not in a fight:
-- there only interact's secure leave gives the pad back anyway.
local function closeFirst(id)
    return id == "quests" and guest[id].held and worldMapShown() and not InCombatLockdown()
end

-- (not leaveInGame below: it runs on B's passed("PAD2"), i.e. after the game's own close button was clicked through spec.back)
local function leaveInGame(id)
    local g = guest[id]
    local c = capture()
    g.want = false
    local okC, ok, why = false, false, nil
    if c then okC, ok, why = pcall(c.release, capId(id), "B") end
    if okC and ok then g.held = false; return gack(id, "leave", true, "B in-game", resumedTo()) end
    gack(id, "leave", false, (okC and type(why) == "string") and why or "refused")
end

-- a guest's extra buttons: Start only while it goes to the rooms (q35)
local function extraFor(id)
    local ex = EXTRA[id]
    if not ex or startToRooms then return ex end
    local out = {}
    for _, k in ipairs(ex) do if k ~= "PADFORWARD" then out[#out + 1] = k end end
    return #out > 0 and out or nil
end
local function specFor(id)
    local spec = {
        extra = extraFor(id),
        -- q36 (capture v20, Interact i107; the user's ruling 2026-10-09: Start opens the pause wheel over EVERY room): the wheels open OVER
        -- a room that holds -- the room is suspended (no lost, no leave, its hidden window stays hidden) and resumed exactly as it was when
        -- the wheel lets go. An older capture just queues the take, as before
        overlay = (id == "radial") or nil,
        press = function(k)
            local g = guest[id]
            nowHeld(g)                               -- only the holder gets presses: the ENTER landed / the queue granted us
            g.n = g.n + 1
            WC.send(WC.encode({ type = "guestpad", id = id, k = type(k) == "string" and k or nil, n = g.n, v = QV }))
            WC.push()
            if k == "PAD2" and BFREE[id] and g.bnext == "home" then leaveInGame(id) end
        end,
        lost = function(why)
            local g = guest[id]
            g.held, g.pending = false, false
            -- the player left the room (B, the generic leave), or another room took it / queued after us: never taken again
            if why == "B" or why == "left" or why == "taken" then g.want = false end
            WC.send(WC.encode({ type = "guestpad", id = id, lost = type(why) == "string" and why or "lost", n = g.n, v = QV }))
            WC.push()
        end,
    }
    if id == "quests" then                                  -- q25: the game's quest log behind the room (see MAP_CLOSE above)
        spec.hide = { "WorldMapFrame" }
        local close = type(_G[MAP_CLOSE]) == "table" and MAP_CLOSE or nil
        spec.leave = close
        if close and guest[id].bnext == "home" then spec.back = close end
        if worldMapShown() and not InCombatLockdown() then spec.window = true end
        spec.passed = function(k) if k == "PAD2" and guest[id].held then leaveInGame(id) end end
    end
    return spec
end
local function holdsNow(c, id)
    local okS, st = pcall(c.state)
    return okS and type(st) == "table" and st.holder == capId(id)
end
local function takeFor(id)
    local c = capture()
    if not c then return false, "no controller capture" end
    local g = guest[id]
    local okC, ok, why = pcall(c.take, capId(id), specFor(id))
    if not okC then g.held, g.pending = false, false; return false, "capture failed" end
    if not ok then g.held, g.pending = false, false; return false, type(why) == "string" and why or "refused" end
    -- ok: held now, or pending: in a fight until Home's tap lands on the ENTER cell (i81), or queued behind the holder (i82)
    if not holdsNow(c, id) then
        g.held, g.pending = false, true
        return true, "pending"
    end
    nowHeld(g)
    return true
end
local function nobodyHolds(c)
    local okS, st = pcall(c.state)
    return okS and type(st) == "table" and st.holder == nil
end
-- a pending take turns into a hold when the capture names us (the ENTER landed, or the queue granted us). Out of a fight a
-- pending take with NOBODY holding is let go here and taken again at once by retake: the fight's end dropped the pending ENTER,
-- or the queue has not granted it yet -- taking now is safe either way (the capture's own wait for us is then cleared).
local function sync()
    local c = capture()
    if not c then return end
    for _, id in ipairs(GUESTS) do
        local g = guest[id]
        if g.pending then
            if holdsNow(c, id) then
                nowHeld(g)
                gack(id, "hold", true, "entered")
            elseif not InCombatLockdown() and nobodyHolds(c) then
                g.pending = false
            end
        end
    end
end

-- one guest's hold / free: the qact columns' code and (q16) the in-game call below; each answers with ONE guestack and returns
-- what it answered (ok, why)
local function answer(id, op, ok, why) gack(id, op, ok, why); return ok and true or false, why end
local function holdGuest(id)
    local g = guest[id]
    g.want = true
    sync()
    if id == "quests" and type(WC.qie) == "table" then pcall(WC.qie.shown) end     -- q83: the Questie tab's documents
    -- q84: the Dungeon Journal tab's documents; q85: the Map room's Dungeons too (the one Dungeon Journal)
    if (id == "quests" or id == "map") and type(WC.djt) == "table" then pcall(WC.djt.shown) end
    if g.held then return answer(id, "hold", true, "already held") end
    if g.pending then return answer(id, "hold", true, "pending") end
    local ok, why = takeFor(id)
    return answer(id, "hold", ok, why)  -- refused (busy, an older capture in combat): still WANTED, so taken again later
end
local function freeGuest(id)
    local g = guest[id]
    g.want = false
    sync()
    if closeFirst(id) then return answer(id, "free", false, "close first") end     -- q37: the map first
    local c = capture()
    if g.pending then
        if c then pcall(c.release, capId(id)) end              -- gives the pending ENTER up
        g.pending = false
        return answer(id, "free", true, "pending given up")
    end
    if g.held then
        local okC, ok, why = false, false, nil
        if c then okC, ok, why = pcall(c.release, capId(id)) end
        -- in a fight only interact's secure leave gives the pad back (Home taps it): the room keeps holding until it lands
        if okC and not ok and why == "tap leave" then return answer(id, "free", false, "tap leave") end
        g.held = false
        if okC and ok then gack(id, "free", true, nil, resumedTo()); return true end   -- q36: to = the room the wheel handed back to
    end
    return answer(id, "free", true)
end
local GACT = {}
for i, id in ipairs(GUESTS) do
    GACT[G_FIRST + 2 * (i - 1)] = function() holdGuest(id) end          -- hold
    GACT[G_FIRST + 2 * (i - 1) + 1] = function() freeGuest(id) end      -- free
end
GACT[G_LEAVE_B] = function()
    sync()
    local id = holder()
    if not id then return gack(nil, "leave", false, "no guest holds the controller") end
    if closeFirst(id) then guest[id].want = false; return gack(id, "leave", false, "close first") end     -- q37
    local c = capture()
    guest[id].want = false
    local okC, ok, why = false, false, nil
    if c then okC, ok, why = pcall(c.release, capId(id), "B") end
    if okC and not ok and why == "tap leave" then return gack(id, "leave", false, "tap leave") end    -- in a fight: never retried
    guest[id].held = false
    gack(id, "leave", true, nil, resumedTo())          -- q36: to = the room a wheel handed back to
end
local function bnext(where)
    local id = holder()
    if not id then return gack(nil, "bnext", false, "no guest holds the controller") end
    local c = capture()
    local okC, ok = false, false
    -- q25: the quests guest's B closes the game's quest log only while it leads Home: re-taken with or without spec.back first
    -- (out of a fight; a take in one would turn pending)
    if c and id == "quests" and not InCombatLockdown() then guest[id].bnext = where; takeFor(id) end
    if c and type(c.bnext) == "function" then okC, ok = pcall(c.bnext, capId(id), where) end
    if okC and ok then guest[id].bnext = where end          -- q17: B frees in-game only while it leads home
    gack(id, "bnext", okC and ok, (not (okC and ok)) and "refused" or nil)
end
GACT[G_BNEXT_HOME] = function() bnext("home") end
GACT[G_BNEXT_BACK] = function() bnext("back") end

-- REFUSED IN A FIGHT (capture contract v8, interact's i74: a room keeps the controller through a fight; when it refuses something
-- because of the fight it says so, and Home pulses the red flash). The app taps this when its room turns a press down for combat;
-- the quest actions below do it themselves when a tap reaches them in combat. No answer of its own: the flash is the answer.
refusedInFight = function()
    local id = holder()
    if not id then return end
    local c = capture()
    if c and type(c.refused) == "function" then pcall(c.refused, capId(id)) end
end
GACT[G_REFUSED] = refusedInFight

-- q35 START: to the rooms (the app's pause wheel) or to the game (its own wheel). The room holding now is re-taken with its new keys at
-- once (out of a fight; in one, when it ends); every later take follows. One guestack: op "start", why "rooms" | "game".
local function startTo(rooms)
    startToRooms = rooms
    local id = holder()
    if id then
        if InCombatLockdown() then startDirty = true else takeFor(id) end
    end
    gack(nil, "start", true, rooms and "rooms" or "game")
end
-- THE PLAYER MENU, MIRRORED (q41 read, q43 run). The game's unit popup menu for "SELF" (the menu the player's portrait opens) is
-- Blizzard Lua, so the binary cannot name its API: whichever this build has is tried (UnitPopupManager:GetMenu, else
-- UnitPopupMenus.SELF; the entries through GetEntries or GetMenuButtons). Each entry the game would show (CanShow) goes out with its
-- own words (GetText), enabled (IsEnabled) and checked (IsChecked) state, and its sub-menus (IsMenu).
-- q43 (test10: the entries' own OnClick, run from here, ran Blizzard's menu code TAINTED: Reset all instances' StaticPopup then had
-- the gamepad code's SetPreferredGamepadInteractTarget() forbidden, blamed on this add-on; the toggles did nothing). NOTHING of
-- Blizzard's menu code is ever run now. An entry is known by its mixin's global name (UnitPopup...Mixin, found once in _G; never by
-- its words, so any language works) and done with the game's plain engine call for it (SetRaidTarget, SetPVP, SetOptOutOfLoot,
-- SetLootMethod, SetLootThreshold, ResetInstances, LeaveParty), the app asking first on the bottom screen where the game would ask
-- (`cf`); Set / Clear Focus through the secure row "pfocus" (a SecureActionButton, type focus / clearfocus, unit player; no macro).
-- Self Highlight is a CVar: not offered (hidden). Any other entry is shown greyed with its key (`k`) so it can be mapped later.
-- {"type":"pmenu", v, shape, items = {{t, k, i?, en, ck?, ttl?, sub?, cf?, sc?}, ...}} ; a run answers guestack op "pmenurun".
-- q49 PARTY MODE (PARTY_BUILD.md 1.6, the lead's contract): read(unit, src) - a party member's menu ("PARTY", unit "party1".."party4"),
-- read for Party mode (src "party": the app routes it to its party menu) or the map module's portrait (no src, "SELF"). The doc gains
-- unit, which, nm (the member's name), src. Set Focus on a party unit = the PARTY row's focus cell (scr "party", sc = its column);
-- Whisper = WC.chatLastTell set to the member (the Chat room's typed Reply goes there; ap "whisper": the app opens the Chat room);
-- Trade / Follow / Promote / Uninvite are the game's plain engine calls with that unit; Inspect stays greyed (InspectUnit taints).
WC.pmenu = { list = {}, d1 = nil, d1at = 0, mix = nil }
function WC.pmenu.ctx(unit)
    unit = (type(unit) == "string" and unit ~= "") and unit or "player"
    local which = unit == "player" and "SELF" or "PARTY"
    -- q61 (the user on build 1462: "holding on the pet bar does not open the pet inspect"): Party mode's pet slot reads YOUR PET's menu,
    -- the one the game opens on the pet's own frame ("PET"), not a party member's (Whisper / Trade / Follow are no pet's)
    if unit == "pet" then which = "PET" end
    -- q51: the target's own menu, as the game picks it for the target frame (you; a party member; a player, friend or foe; an NPC)
    if unit == "target" then
        if T(function() return UnitIsUnit("target", "player") end) == true then which = "SELF"
        elseif T(function() return UnitInParty("target") end) == true then
            which = "PARTY"
            -- q52: the member's own party unit (the game's PARTY entries are written for party1..4; read as "target" half of them hid)
            for i = 1, 4 do
                if T(function() return UnitIsUnit("target", "party" .. i) end) == true then unit = "party" .. i break end
            end
        elseif T(function() return UnitIsPlayer("target") end) == true then
            which = (T(function() return UnitCanCooperate("player", "target") end) == true) and "PLAYER" or "ENEMY_PLAYER"
        else which = "TARGET" end
    end
    local c = { unit = unit, which = which, name = TS(function() return (UnitName(unit)) end),
                guid = TS(function() return UnitGUID(unit) end), fromTargetFrame = (unit == "target") or nil }
    -- q53: the fields the game's own OpenMenu adds before the entries test themselves (unitpopupshared.lua): without them an entry
    -- that reads one (Whisper's playerLocation, Add Friend's accountInfo ...) errored, and an error read as "not shown"
    local okN, nm, sur = pcall(UnitNameUnmodified, unit)
    if okN and type(nm) == "string" and nm ~= "" and WC.isPlain(nm) then c.name = nm; c.surname = sur end
    local U = _G.UnitPopupSharedUtil
    if type(U) == "table" then
        if type(U.TryCreatePlayerLocation) == "function" then local ok, v = pcall(U.TryCreatePlayerLocation, c); if ok then c.playerLocation = v end end
        if type(U.GetBNetAccountInfo) == "function" then local ok, v = pcall(U.GetBNetAccountInfo, c); if ok then c.accountInfo = v end end
        if type(U.GetIsMobile) == "function" then local ok, v = pcall(U.GetIsMobile, c); if ok then c.isMobile = v end end
    end
    return c
end
function WC.pmenu.entries(obj, ctx)
    -- q53: the game assembles a menu's entries for its context (AssembleMenuEntries: the PLAYER menu's sections); an entry's own list
    -- is GetEntries
    for _, fn in ipairs({ "AssembleMenuEntries", "GetEntries", "GetMenuButtons" }) do
        if type(obj) == "table" and type(obj[fn]) == "function" then
            local ok, r = pcall(obj[fn], obj, ctx)
            if ok and type(r) == "table" then return r, fn end
        end
    end
    return nil
end
-- the menu's mixins by name, read once (reading globals runs nothing)
function WC.pmenu.mixins()
    local P = WC.pmenu
    if P.mix then return P.mix end
    P.mix = {}
    for k, v in pairs(_G) do
        if type(k) == "string" and type(v) == "table" and k:sub(1, 9) == "UnitPopup" and k:sub(-5) == "Mixin" then P.mix[#P.mix + 1] = { k, v } end
    end
    return P.mix
end
-- an entry's key: its mixin's name less "UnitPopup" and "ButtonMixin" (an entry made FROM a mixin: the one whose own OnClick it has)
function WC.pmenu.keyOf(e)
    local m = WC.pmenu.mixins()
    local name = nil
    for _, kv in ipairs(m) do if kv[2] == e then name = kv[1] break end end
    if not name then
        local oc = e.OnClick
        if oc ~= nil then for _, kv in ipairs(m) do if rawget(kv[2], "OnClick") == oc then name = kv[1] break end end end
    end
    if not name then return nil end
    return (name:gsub("^UnitPopup", ""):gsub("ButtonMixin$", ""):gsub("Mixin$", ""))
end
-- q66: a player unit's full name as the game's own /invite reads it (GetUnitName(unit, true), composed here from UnitName so no
-- Blizzard UI code runs): "Name-Realm" when UnitName gives a realm (another realm's player), else "Name"; nil when unreadable
function WC.pmenu.fullName(unit)
    local ok, n, r = pcall(UnitName, unit)
    if not ok or type(n) ~= "string" or n == "" or not WC.isPlain(n) or not real(n) then return nil end
    if type(r) == "string" and r ~= "" and WC.isPlain(r) and real(r) then return n .. "-" .. r end
    return n
end
-- what the companion does for an entry with key [key]: { fn, ck?, cf? } (a plain engine call), { sc = col } (the secure row),
-- "hide", or nil (not known: greyed)
function WC.pmenu.actFor(key, text, unit, src)
    if not key then return nil end
    local k = key:lower()
    unit = (type(unit) == "string" and unit ~= "") and unit or "player"
    local isSelf = unit == "player"
    local function onOff(set, get)
        if k:find("enable") or k:find("on$") or k:find("yes") then return { fn = function() set(true) end, ck = function() return get() == true end } end
        if k:find("disable") or k:find("off$") or k:find("no$") then return { fn = function() set(false) end, ck = function() return get() == false end } end
        return { fn = function() set(not get()) end, ck = function() return get() == true end }
    end
    if k:find("selfhighlight") or k:find("findyourself") then return "hide" end
    -- q61: the pet's own menu: its Dismiss is our Dismiss Pet row (WC.pmenu.PET, a secure /cast), never a second greyed one
    if unit == "pet" and k:find("dismiss") then return "hide" end
    -- q68: and its Abandon (shown greyed: Blizzard's popup is never run from here) - our Abandon Pet row leads it
    if unit == "pet" and (k:find("abandon") or k:find("releasepet")) then return "hide" end
    -- q69: its Rename: our keyboard and the game's own C_PetInfo.PetRename (WC.pmenu.renameAct), never the RENAME_PET popup
    if k:find("rename") and (unit == "pet" or T(function() return UnitIsUnit(unit, "pet") end) == true) then return WC.pmenu.renameAct() end
    -- q51: the TARGET's Inspect = the game's own "/inspect" (InspectUnit("target")) on a secure cell: the click is the hardware event and
    -- the slash command runs untainted; everywhere else greyed as before (q49: InspectUnit from add-on code taints)
    if k:find("inspect") then if src == "radial" and not isSelf then return { sc = 2 } end return nil end   -- q52: the radial's own target
    -- q55 (the user on 1.0.18-test2: "opening trade still not working"; the log: the run "done", no trade): the radial's Trade is the
    -- game's own /trade (InitiateTrade("target") in the slash command, a secure click) - the wheel is always about the target
    if k:find("trade") and src == "radial" and not isSelf then return { sc = 4 } end
    local n = k:match("raidtarget(%d)") or k:match("raidtargeticon(%d)")
    if n then
        n = tonumber(n)
        return { fn = function() SetRaidTarget(unit, n) end, ck = function() return GetRaidTargetIndex(unit) == n end }
    end
    if k:find("raidtarget") and k:find("none") then return { fn = function() SetRaidTarget(unit, 0) end } end
    if k:find("clearfocus") then return { sc = 1 } end
    if (k:find("setfocus") or k == "focus") and src == "radial" and not isSelf then return { sc = 3 } end   -- q51 / q52: focus the target
    if k:find("setfocus") or k == "focus" then
        -- q49: on a party unit (or read for Party mode) the PARTY row's focus cell for that unit (PadMap m77's; FocusUnit is protected)
        if not isSelf or src == "party" then
            local cols = type(WC.padMap) == "table" and type(WC.padMap.party) == "table" and WC.padMap.party.cols or nil
            local base = cols and type(cols.focus) == "number" and cols.focus or 12
            local i = isSelf and 0 or tonumber(unit:match("^party(%d)$"))
            if i then return { sc = base + i, scr = "party" } end
            return nil
        end
        return { sc = 0 }
    end
    if not isSelf then
        local nm = TS(function() return (UnitName(unit)) end)
        -- q66 (the user, 2026-11-18: "inviting other players from the wheel is not working"): the name a party / friend call takes is
        -- the game's own full name, read at the pick: "Name-Realm" for another realm's player (the bare name finds nobody), "Name" for yours
        local function full() return WC.pmenu.fullName(unit) or nm or unit end
        if k:find("whisper") then
            -- q66: the reply target is the game's full name, read at the pick ("Name-Realm" for another realm, as the game's own
            -- CHAT_MSG_WHISPER sender is); the run's answer says it (`to`)
            return { fn = function() local who = full(); WC.chatLastTell = who; return who end, ap = "whisper" }
        end
        -- q50 (the trade window, Interact i137): this build's InitiateTrade takes the player's GUID ("Usage: InitiateTrade(guid)");
        -- the unit on a build that still takes one
        if k:find("trade") then return { fn = function()
                                     local g = UnitGUID(unit)
                                     if not (g and pcall(InitiateTrade, g)) then InitiateTrade(unit) end
                                 end } end
        if k:find("follow") then return { fn = function() FollowUnit(unit) end } end
        -- q51 (the target radial): invite, duel, add friend - the game's plain calls with that unit / name
        if k:find("invite") and not k:find("uninvite") then return { fn = function()
                                     local who = full()
                                     if C_PartyInfo and type(C_PartyInfo.InviteUnit) == "function" then C_PartyInfo.InviteUnit(who) else InviteUnit(who) end
                                     return who
                                 end } end
        if k:find("duel") then return { fn = function() StartDuel(unit) end } end
        if k:find("addfriend") then return { fn = function()
                                     local who = full()
                                     if C_FriendList and type(C_FriendList.AddFriend) == "function" then C_FriendList.AddFriend(who) else AddFriend(who) end
                                     return who
                                 end } end
        -- q77 THE LEADER'S ACTIONS ON SECURE CELLS (the user, 2026-12-07: "I tried to remove someone from the group and promote someone
        -- in the context menu and it didnt work when I was the leader"): Promote / Uninvite were plain calls from our tap's handler
        -- (PromoteToLeader(unit), C_PartyInfo.UninviteUnit(name)); now they run the way the game's own unit menu does them, from a
        -- secure click: pfocus cols 31 / 32 (WC.pmenu.LEAD), their PreClick writes the game's own slash command for this menu's player
        -- (out of combat only). Promote to Leader only: an assistant's promote is not this entry
        if k:find("promote") and not k:find("assist") then return WC.pmenu.leadAct("promote", text) end
        if k:find("uninvite") or k:find("removefromgroup") or k == "kick" then return WC.pmenu.leadAct("kick", text) end
        return nil                                          -- the self-only entries below are never offered for another unit
    end
    if k:find("pvp") then
        return onOff(function(on) SetPVP(on and 1 or 0) end, function() local ok, v = pcall(GetPVPDesired); return ok and (v == true or v == 1) end)
    end
    if k:find("optout") or k:find("passonloot") or k:find("lootpass") then
        return onOff(function(on) SetOptOutOfLoot(on) end, function() local ok, v = pcall(GetOptOutOfLoot); return ok and v == true end)
    end
    for pat, method in pairs({ freeforall = "freeforall", roundrobin = "roundrobin", master = "master", needbeforegreed = "needbeforegreed",
                               grouploot = "group" }) do
        if k:find(pat) then
            return { fn = function() if method == "master" then SetLootMethod(method, UnitName("player")) else SetLootMethod(method) end end,
                     ck = function() local ok, v = pcall(GetLootMethod); return ok and v == method end }
        end
    end
    if k:find("threshold") or k:find("lootquality") then
        for pat, q in pairs({ uncommon = 2, rare = 3, epic = 4 }) do
            if k:find(pat) then return { fn = function() SetLootThreshold(q) end, ck = function() local ok, v = pcall(GetLootThreshold); return ok and v == q end } end
        end
    end
    if k:find("resetinstances") or k:find("resetallinstances") then return { fn = function() ResetInstances() end, cf = (text or "Reset all instances") .. "?" } end
    if k:find("leaveparty") or k:find("leavegroup") or k:find("partyleave") or k:find("leaveinstancegroup") then
        return { fn = function() if C_PartyInfo and type(C_PartyInfo.LeaveParty) == "function" then C_PartyInfo.LeaveParty() else LeaveParty() end end,
                 cf = (text or "Leave the group") .. "?" }
    end
    return nil
end
-- q56 THE PET'S ACTIONS (the user, 2026-11-13: "The pet inspect radial should include some of the pet actions like dismiss or feed
-- pet."; the picker: Feed Pet, Dismiss Pet, Revive / Mend Pet, Train pet). Our own rows, laid FIRST in the pet's menu (the wheel's
-- empty places take them in this order), each a SECURE /cast on Quests' own pfocus cells 5-9 (static attributes set out of combat, the
-- click is the hardware event; no Blizzard open call: Beast Training's cast is the game opening its own window). Shown only when the
-- character knows the spell (any rank) and it applies: Feed / Dismiss / Mend / Train with the pet out and alive (Feed greyed in a
-- fight: the game refuses it there). q60 (the user, 2026-11-13: "I dont like the res pet being in the player radial, thats silly, I
-- just want it to be done when touching a dead pet slot in the party mode section."): NO Revive Pet on any wheel (your own, yourself
-- as the target, the dead pet's body, the pet's own wheel while dead); Revive Pet is ONLY Smart Res's tap on the dead pet's slot in
-- the Party mode section (PadMap PM.petDeadRec / the pet's cell). A dead pet's wheel offers no pet rows. Plain facts only
-- (UnitExists / UnitIsDeadOrGhost / UnitIsUnit / the spell book).
WC.pmenu.PET = {
    { k = "PetFeed", id = 6991, col = 5, en = "Feed Pet" },
    -- q66 (#461): `any` = offered for ANY live pet (a taming quest's beast, a demon: no Dismiss Pet spell known), `line` = the cell's
    -- own secure slash command, the game's /petdismiss (it chooses the Dismiss Pet spell or the plain dismiss itself)
    { k = "PetDismiss", id = 2641, col = 6, en = "Dismiss Pet", any = true, line = "/petdismiss" },
    { k = "PetMend", id = 136, col = 8, en = "Mend Pet", ranks = { 136, 3111, 3661, 3662, 13542, 13543, 13544 } },
    { k = "PetTrain", id = 5149, col = 9, en = "Beast Training" },
}
function WC.pmenu.petName(p)
    return TS(function() return C_Spell.GetSpellName(p.id) end) or TS(function() return (GetSpellInfo(p.id)) end) or p.en
end
function WC.pmenu.petKnows(p)
    for _, id in ipairs(p.ranks or { p.id }) do
        if T(function() return IsPlayerSpell(id) end) == true or T(function() return IsSpellKnown(id) end) == true then return true end
    end
    return false
end
-- q68 ABANDON PET (the user, 2026-11-19: "I dont have a way to permanently abandon a pet"). A hunter's pet only, as the game's own PET
-- menu decides (UnitPopupPetAbandonButtonMixin:CanShow = PetCanBeAbandoned() and PetHasActionBar(); a taming quest's beast and a demon
-- answer false), the player a HUNTER. The act is the game's RELEASE_PET popup's OnAccept: C_PetInfo.PetAbandon() - not protected in this
-- client (PetInfoDocumentation lists no IsProtectedFunction / HasRestrictions), so a plain call from our run after the APP's ask (cf);
-- never Blizzard's StaticPopup or menu code (q43: run from here it taints). Its run id is FIXED (ABANDON_ID): the game's entries take
-- 0..62, so an old menu's id can never become this one. The run checks again: no fight, the same pet (name, GUID), still abandonable.
WC.pmenu.ABANDON_ID = 63
WC.pmenu.ABANDON_ICON = 1515        -- the row's picture: Tame Beast's (the game's)
function WC.pmenu.canAbandon()
    if T(function() return PetCanBeAbandoned() end) ~= true then return false end
    if T(function() return PetHasActionBar() end) ~= true then return false end
    return TS(function() return select(2, UnitClass("player")) end) == "HUNTER"
end
function WC.pmenu.abandonRow()
    local P = WC.pmenu
    P.abandonAct = nil
    if not P.canAbandon() then return nil end
    local name = TS(function() return (UnitName("pet")) end)
    if not (name and WC.isPlain(name)) then return nil end
    local guid = TS(function() return UnitGUID("pet") end)
    local fight = T(function() return InCombatLockdown() end) == true
    -- q70: the pet this menu named, kept past a re-read of another menu (ABANDON_TTL): the run resolves again from it and the pet out
    P.abandonFor = { name = name, guid = guid, at = TN(function() return GetTime() end) or 0 }
    P.abandonAct = { fn = function() return P.abandonDo(name, guid) end }
    local t = TS(function() return PET_ABANDON end)
    if not (t and WC.isPlain(t)) then t = "Abandon Pet" end
    local ic = TN(function() return C_Spell.GetSpellTexture(P.ABANDON_ICON) end) or TN(function() return GetSpellTexture(P.ABANDON_ICON) end)
    return { t = t, k = "PetAbandon", i = P.ABANDON_ID, cf = "Abandon " .. name .. "? Permanent.", en = fight and 0 or 1, ic = ic }
end
-- q70: why the pet named [name] / [guid] cannot be abandoned NOW (nil = it can): the checks the run makes at the run itself
function WC.pmenu.abandonWhy(name, guid)
    local P = WC.pmenu
    if T(function() return InCombatLockdown() end) == true then return "In combat" end
    if T(function() return UnitExists("pet") end) ~= true then return "No pet" end
    if TS(function() return (UnitName("pet")) end) ~= name then return "Another pet" end
    if guid and TS(function() return UnitGUID("pet") end) ~= guid then return "Another pet" end
    if not P.canAbandon() then return "Cannot abandon" end
end
function WC.pmenu.abandonDo(name, guid)
    local P = WC.pmenu
    local why = P.abandonWhy(name, guid)
    if why then error(why, 0) end
    if type(C_PetInfo) == "table" and type(C_PetInfo.PetAbandon) == "function" then C_PetInfo.PetAbandon() else PetAbandon() end
    P.abandonFor = nil
end
-- q70: id 63's run, resolved AT THE RUN: the pet the last pet menu named (abandonFor, younger than ABANDON_TTL), never a menu's list
WC.pmenu.ABANDON_TTL = 120
function WC.pmenu.abandonRun()
    local P = WC.pmenu
    local w = P.abandonFor
    local now = TN(function() return GetTime() end) or 0
    if type(w) ~= "table" or not w.name or now - (w.at or 0) > P.ABANDON_TTL then P.abandonFor = nil; error("Menu gone", 0) end
    return P.abandonDo(w.name, w.guid)
end
-- q69 THE PET'S RENAME (the user on test 1502: "renaming my pet is still grayed out"). The game's PET menu shows Rename when
-- PetCanBeAbandoned() (this client's UnitPopupPetRenameButtonMixin:CanShow); its OnClick is StaticPopup_Show("RENAME_PET"), whose edit
-- box (maxLetters 12) leads to PETRENAMECONFIRM, whose OnAccept is C_PetInfo.PetRename(newName, petNumber). PetRename is no protected
-- call (PetInfoDocumentation: SecretArguments AllowedWhenUntainted - our name is a plain string). So: the app's keyboard types the name
-- into Chat's borrowed field (WC.chatField, chat22) and its Done hands it to renameDone, which calls C_PetInfo.PetRename(name) after
-- the checks again; never Blizzard's popup or menu code. RENAME_OFF (a fixed run id: the menu's entries stop at 61, 63 is Abandon's) closes it.
WC.pmenu.RENAME_OFF = 62
WC.pmenu.RENAME_MAX = 12
WC.pmenu.RENAME_TTL = 180
WC.pmenu.RENAME_FIELD = "petrename"
function WC.pmenu.canRename()
    if T(function() return PetCanBeAbandoned() end) ~= true then return false end
    if type(_G.PetCanBeRenamed) == "function" and T(function() return PetCanBeRenamed() end) == false then return false end
    return TS(function() return select(2, UnitClass("player")) end) == "HUNTER"
end
function WC.pmenu.renameAct()
    local P = WC.pmenu
    local name = TS(function() return (UnitName("pet")) end)
    local guid = TS(function() return UnitGUID("pet") end)
    local act = { ap = "rename", fn = function() return P.renameOpen(name, guid) end }
    if not (name and WC.isPlain(name)) or not P.canRename() then act.en, act.wy = 0, "Can't rename this pet"
    elseif T(function() return InCombatLockdown() end) == true then act.en, act.wy = 0, "Not in combat" end
    return act
end
-- the checks a rename makes at the pick and again at Done: no fight, the same pet out (by GUID), still one the game renames
function WC.pmenu.renameWhy(guid)
    local P = WC.pmenu
    if T(function() return InCombatLockdown() end) == true then return "Not in combat" end
    if T(function() return UnitExists("pet") end) ~= true then return "No pet" end
    if guid and TS(function() return UnitGUID("pet") end) ~= guid then return "Another pet" end
    if not P.canRename() then return "Can't rename this pet" end
end
function WC.pmenu.renameOpen(name, guid)
    local P = WC.pmenu
    local why = P.renameWhy(guid)
    if why then error(why, 0) end
    local f = WC.chatField
    if type(f) ~= "table" or type(f.open) ~= "function" then error("the Chat add-on is too old", 0) end
    local at = TN(function() return GetTime() end) or 0
    P.renaming = { guid = guid, at = at }
    local ok = f.open({ name = P.RENAME_FIELD, text = name or "", max = P.RENAME_MAX,
        holds = function()
            local r = P.renaming
            return r ~= nil and ((TN(function() return GetTime() end) or 0) - r.at) < P.RENAME_TTL
        end,
        done = function(t) return P.renameDone(t) end })
    if not ok then P.renaming = nil; error("the keyboard did not open", 0) end
    C_Timer.After(P.RENAME_TTL + 1, function() if P.renaming and P.renaming.at == at then P.renameClose() end end)
end
function WC.pmenu.renameClose()
    local P = WC.pmenu
    P.renaming = nil
    local f = WC.chatField
    if type(f) == "table" and type(f.name) == "function" and f.name() == P.RENAME_FIELD then pcall(f.close) end
end
-- Done: the typed name (Chat's field hands it over); true = renamed (the field closes), else false and why (the field stays)
function WC.pmenu.renameDone(t)
    local P = WC.pmenu
    local r = P.renaming
    if not r then return false, "Not renaming" end
    t = (type(t) == "string") and t:match("^%s*(.-)%s*$") or ""
    if t == "" then return false, "Type a name" end
    if #t > P.RENAME_MAX then return false, "Too long" end
    local why = P.renameWhy(r.guid)
    if why then
        if why ~= "Not in combat" then P.renameClose() end
        return false, why
    end
    local ok = pcall(function()
        if type(C_PetInfo) == "table" and type(C_PetInfo.PetRename) == "function" then C_PetInfo.PetRename(t) else PetRename(t) end
    end)
    if not ok then return false, "The game refused it" end
    P.renameClose()
    C_Timer.After(0.5, function() pcall(P.read, P.lastUnit, P.lastSrc, true) end)   -- the wheel's name follows (q54: again)
    return true
end
-- q62 THE PET'S AUTOCAST ON ITS WHEELS (the user, 2026-11-16: "hunters need to be able to visually see when their pets abilities are
-- active like growl, and a way to turn it off from those radials"). The pet's abilities that may cast themselves (the game's pet bar:
-- GetPetActionInfo's autoCastAllowed; a hunter's Growl, a warlock's Firebolt / Blood Pact ...) join the pet's wheel after the q56 rows,
-- each with its autocast state (`au`, the game's autoCastEnabled), and the app draws the game's look (the corners; the marching gold
-- border while it is on). The press MIRRORS THE PET BAR: its left-click casts (A on the slice: our cast cell, type pet = the game's
-- CastPetAction of that bar slot), its right-click toggles autocast (X on the slice, or a long press: our toggle cell, the game's own
-- secure "/petautocasttoggle <name>" in-memory macro text on OUR button - nothing saved, the pet bar untouched: leave no trace).
-- Cells on Quests' own secure row pfocus (no new pad row: the row budget): 10-19 = pet bar slots 1-10's cast, 20-29 their toggle.
-- STATIC, set out of combat (TapPad's rule); a toggle cell names its spell, so a cell built for another pet (a demon summoned in a
-- fight) is never offered (`ac` only while the cell names what the slot holds now): the app says "Not in combat" until the fight ends,
-- when the row is built again. EVENT-DRIVEN: PET_BAR_UPDATE (the game fires it on every autocast change) / PET_BAR_UPDATE_COOLDOWN /
-- UNIT_PET / the pet's health (its death) - one scan of the ten slots, coalesced; a {"type":"petauto"} document only when the state
-- changes, so an open wheel follows the game. Plain facts only: a secret value keeps the ability's last known state (by slot AND name,
-- so a new pet's ability in that slot never inherits the old one's). No pet out = no rows
-- (the doc says pet 0); a dead pet = no rows (q60's rule), the doc says dead 1.
WC.pmenu.AUTO = { cast = 10, tog = 20, n = 10 }
-- q65: pfocus col 30 = the quest item by tap (WC.pmenu.qiInit below); the row's cells = 31
WC.pmenu.QITEM = 30
-- q77: pfocus cols 31 / 32 = the leader's Uninvite / Promote to Leader (WC.pmenu.leadInit below); the row's cells = 33
WC.pmenu.LEAD = { kick = 31, promote = 32 }
-- q87: pfocus cols 33-35 = Spoken's: read (Read aloud on the picked quest: WC.spk.press), book / page = Interact's (Spoken's compendium,
-- the NPC's quest page: WC.spkTap, here because Interact's own rows are full at the auction house); the row's cells = 36
WC.pmenu.SPK = { read = 33, book = 34, page = 35 }
WC.pmenu.NCOLS = 36
-- the entry: its secure cell, the game's question first (the app's Yes / No), greyed in a fight (the cell's PreClick cannot write then)
function WC.pmenu.leadAct(op, text)
    local a = { sc = WC.pmenu.LEAD[op], cf = (text or (op == "kick" and "Uninvite" or "Promote to Party Leader")) .. "?" }
    if TB(function() return InCombatLockdown() end) == true then a.en = 0; a.wy = "Not in combat" end
    return a
end
-- the macro line the cell runs for the menu's player (P.leadUnit, still the same GUID): the game's own slash commands, which call
-- what its unit menu calls - Uninvite: UninviteUnit with the full name (GetUnitName(unit, true): the game's GetFullPlayerName),
-- Promote: PromoteToLeader with the unit. nil, why when it cannot be said
function WC.pmenu.leadLine(op)
    local P = WC.pmenu
    local u = P.leadUnit
    local g = type(u) == "string" and TS(function() return UnitGUID(u) end) or nil
    if not g or g ~= P.leadGuid then return nil, "Menu changed" end
    local function slash(key, dflt)
        local v = rawget(_G, key)
        return (type(v) == "string" and v:sub(1, 1) == "/" and WC.isPlain(v) and not v:find("%s")) and v or dflt
    end
    if op == "kick" then
        local who = P.fullName(u)
        if not who then return nil, "No name" end
        return slash("SLASH_UNINVITE1", "/uninvite") .. " " .. who, who
    end
    if not u:match("^party%d$") and not u:match("^raid%d+$") and u ~= "target" then return nil, "Not available here" end
    return slash("SLASH_PROMOTE1", "/promote") .. " " .. u, TS(function() return (UnitName(u)) end)
end
WC.pmenu.auto = { want = {}, frozen = {}, cast = {}, sig = nil, last = nil, soon = false, dirty = false, on = {} }
function WC.pmenu.autoScan()
    local A = WC.pmenu.auto
    if T(function() return UnitExists("pet") end) ~= true then return nil end
    local list = {}
    local n = TN(function() return NUM_PET_ACTION_SLOTS end) or 10
    if n > WC.pmenu.AUTO.n then n = WC.pmenu.AUTO.n end
    for i = 1, n do
        -- name, texture, isToken, isActive, autoCastAllowed, autoCastEnabled, spellID
        local r = { CALL(GetPetActionInfo, i) }
        local name, tex, tok, allowed, enabled, sid = r[2], r[3], r[4], r[6], r[7], r[8]
        if r[1] == true and type(name) == "string" and WC.isPlain(name) and name ~= "" and name:find("^PET_") == nil
            and WC.isPlain(tok) and tok ~= true and WC.isPlain(allowed) and allowed == true then
            local key = i .. "=" .. name                 -- review: the last known state is the ABILITY's (a new pet in the slot starts unknown)
            local on = A.on[key]
            if WC.isPlain(enabled) then on = enabled == true end
            local id = (type(sid) == "number" and WC.isPlain(sid)) and sid or nil
            local ic = (type(tex) == "number" and WC.isPlain(tex)) and tex or nil
            if not ic and id then ic = TN(function() return C_Spell.GetSpellTexture(id) end) end
            A.on[key] = on
            list[#list + 1] = { s = i, n = name, on = on == true, id = id, ic = ic }
        end
    end
    return list
end
-- a slot's cells, only while the built cell is what the slot holds now
function WC.pmenu.autoCells(e)
    local A, C = WC.pmenu.auto, WC.pmenu.AUTO
    return (A.cast[e.s] == e.n) and (C.cast + e.s - 1) or nil, (A.frozen[e.s] == e.n) and (C.tog + e.s - 1) or nil
end
function WC.pmenu.autoInit(btn, col)
    local A, C = WC.pmenu.auto, WC.pmenu.AUTO
    if col >= C.cast and col < C.cast + C.n then
        local s = col - C.cast + 1
        local nm = A.want[s]
        A.cast[s] = nm
        btn:SetAttribute("type", nm and "pet" or nil)
        btn:SetAttribute("action", nm and s or nil)
        return true
    end
    if col >= C.tog and col < C.tog + C.n then
        local s = col - C.tog + 1
        local nm = A.want[s]
        A.frozen[s] = nm
        btn:SetAttribute("type", nm and "macro" or nil)
        btn:SetAttribute("macrotext", nm and ("/petautocasttoggle " .. nm) or nil)
        -- the cells are built when TapPad can (its geometry; a fight's end): the document then names them
        if s == C.n then WC.pmenu.autoSoon(0.05) end
        return true
    end
    return false
end
-- one scan: the cells built again when the pet's abilities changed (out of combat), and the document when anything changed
function WC.pmenu.autoSend()
    local P, A = WC.pmenu, WC.pmenu.auto
    local list = P.autoScan()
    local want, parts = {}, {}
    for _, e in ipairs(list or {}) do want[e.s] = e.n; parts[#parts + 1] = e.s .. "=" .. e.n end
    local sig = table.concat(parts, ",")
    local fight = T(function() return InCombatLockdown() end) == true
    if sig ~= A.sig then
        if fight then A.dirty = true
        elseif type(P.focusInit) == "function" and WC.pad and type(WC.pad.secureRow) == "function" then
            A.want = want
            local ok, row = pcall(WC.pad.secureRow, "pfocus", P.NCOLS, P.focusInit, P.focusClick)
            if ok and type(row) == "number" then A.sig = sig; A.dirty = false; P.focusRow = row end
        end
    end
    local s = {}
    for _, e in ipairs(list or {}) do
        local sc, ac = P.autoCells(e)
        s[#s + 1] = { s = e.s, n = e.n, on = e.on and 1 or 0, sc = sc, ac = ac }
    end
    -- review: `fight` only with a pet out, so a character with no pet (the user's Shaman) sends nothing at a fight's start or end
    local doc = { type = "petauto", v = QV, pet = list and 1 or 0, s = s, fight = (fight and list) and 1 or nil,
                  dead = (list and T(function() return UnitIsDeadOrGhost("pet") end) == true) and 1 or nil }
    local ok, line = pcall(WC.encode, doc)
    if ok and type(line) == "string" and line ~= A.last then
        A.last = line
        pcall(function() WC.send(line); WC.push() end)
    end
end
function WC.pmenu.autoSoon(after)
    local A = WC.pmenu.auto
    if A.soon then return end
    A.soon = true
    C_Timer.After(after or 0.1, function() A.soon = false; pcall(WC.pmenu.autoSend) end)
end
function WC.pmenu.petRows(unit)
    local P = WC.pmenu
    local out = T(function() return UnitExists("pet") end) == true
    if not out then return nil end
    local me = unit == "player" or T(function() return UnitIsUnit(unit, "player") end) == true
    local isPet = unit == "pet" or ((not me) and T(function() return UnitIsUnit(unit, "pet") end) == true)
    if not isPet or T(function() return UnitIsDeadOrGhost("pet") end) == true then return nil end    -- q60: a dead pet: nothing here
    local rows = {}
    for _, p in ipairs(P.PET) do
        if p.any or P.petKnows(p) then                      -- q66: Dismiss for any live pet
            local en = 1
            if p.k == "PetFeed" and T(function() return InCombatLockdown() end) == true then en = 0 end
            local ic = TN(function() return C_Spell.GetSpellTexture(p.id) end) or TN(function() return GetSpellTexture(p.id) end)
            rows[#rows + 1] = { t = P.petName(p), k = p.k, sc = p.col, en = en, ic = ic }
        end
        if p.k == "PetDismiss" then                         -- q68: Abandon Pet next to Dismiss Pet (a hunter's pet only)
            local okA, ab = pcall(P.abandonRow)
            if okA and ab then rows[#rows + 1] = ab end
        end
    end
    -- q62: the abilities that may cast themselves, in the pet bar's order: A casts (sc), X toggles (ac), `au` its state, `as` its slot
    local okA, list = pcall(P.autoScan)
    for _, e in ipairs((okA and list) or {}) do
        local sc, ac = P.autoCells(e)
        rows[#rows + 1] = { t = e.n, k = "PetAuto", sc = sc, ac = ac, au = e.on and 1 or 0, as = e.s, en = 1, ic = e.ic }
    end
    return #rows > 0 and rows or nil
end
function WC.pmenu.read(unit, src, again)
    local P = WC.pmenu
    -- q68: Abandon Pet's act lives only as long as this menu (q70: its run resolves from abandonFor); q70: a first digit waiting is
    -- NOT dropped silently any more: the menu's generation moves on, and the pair's second digit answers "Menu changed" (P.digit)
    P.list = {}; P.abandonAct = nil; P.gen = (P.gen or 0) + 1
    local ctx = P.ctx(unit)
    src = (src == "party" or src == "radial") and src or nil       -- q51: "radial" = the app's target radial
    P.lastUnit, P.lastSrc = ctx.unit, src                    -- q49: a run / a focus re-reads THIS menu
    P.leadUnit, P.leadGuid = ctx.unit, ctx.guid              -- q77: whom the leader's cells act on (checked again at the click)
    local menu, shape = nil, "none"
    local mgr = _G.UnitPopupManager
    if type(mgr) == "table" and type(mgr.GetMenu) == "function" then
        local ok, m = pcall(mgr.GetMenu, mgr, ctx.which); if ok and type(m) == "table" then menu = m end
    end
    if not menu and type(_G.UnitPopupMenus) == "table" and type(_G.UnitPopupMenus[ctx.which]) == "table" then menu = _G.UnitPopupMenus[ctx.which] end
    local function call(e, fn, dflt)
        if type(e[fn]) ~= "function" then return dflt end
        local ok, v = pcall(e[fn], e, ctx)
        if not ok then return nil end
        return v
    end
    local function walk(es, depth)
        local out = {}
        for _, e in ipairs(es) do
            if type(e) == "table" and #P.list < P.RENAME_OFF then      -- q68: 63 is Abandon Pet's; q69: 62 the rename's close
                local show = call(e, "CanShow", true)
                local t = call(e, "GetText", nil)
                if show == true and type(t) == "string" and WC.isPlain(t) and t ~= "" then
                    local row = { t = t, k = P.keyOf(e) }
                    if call(e, "IsTitle", false) == true then row.ttl = 1; out[#out + 1] = row
                    else
                        local sub = (depth < 2 and call(e, "IsMenu", false) == true) and P.entries(e, ctx) or nil
                        local act = (not sub) and P.actFor(row.k, t, ctx.unit, src) or nil
                        if act ~= "hide" then
                            local live = call(e, "IsEnabled", true) == true
                            if sub then row.sub = walk(sub, depth + 1); row.en = live and 1 or 0
                            elseif type(act) == "table" and act.sc then
                                row.sc = act.sc; row.scr = act.scr; row.en = live and 1 or 0
                                row.cf = act.cf; if act.en == 0 then row.en = 0 end; row.wy = act.wy     -- q77: a secure entry may ask first / grey
                            elseif type(act) == "table" then
                                P.list[#P.list + 1] = act; row.i = #P.list - 1; row.cf = act.cf; row.ap = act.ap; row.en = live and 1 or 0
                                if act.en == 0 then row.en = 0 end; row.wy = act.wy          -- q69: our own greying, with its reason
                            else row.en = 0 end
                            local ck = nil
                            if type(act) == "table" and act.ck then local okC, v = pcall(act.ck); if okC then ck = v end
                            else ck = call(e, "IsChecked", nil) end
                            if type(ck) == "boolean" then row.ck = ck and 1 or 0 end
                            out[#out + 1] = row
                        end
                    end
                end
            end
        end
        return out
    end
    local items = {}
    if menu then
        local es, how = P.entries(menu, ctx)
        if es then shape = how; items = walk(es, 0) end
    end
    -- q56: the pet's actions first (the wheel's places fill in the menu's order)
    local okP, pets = pcall(P.petRows, ctx.unit)
    if okP and type(pets) == "table" then for i = #pets, 1, -1 do table.insert(items, 1, pets[i]) end end
    pcall(function() WC.send(WC.encode({ type = "pmenu", v = QV, shape = shape, items = items, focus = WC.pmenu.focusRow and 1 or nil,
                                         unit = ctx.unit, which = ctx.which, nm = ctx.name, fnm = P.fullName(ctx.unit), src = src,
                                         again = again and 1 or nil })); WC.push() end)
end
-- an entry the app chose: its plain engine call (never Blizzard's menu code)
function WC.pmenu.run(id)
    local P = WC.pmenu
    -- q69: 62 = the rename field closes (the app's B): no re-read
    if id == P.RENAME_OFF then P.renameClose(); return gack(nil, "pmenurun", true) end
    -- q68: 63 = Abandon Pet (a fixed id); q70: resolved again here from the pet the menu named and the pet out now (P.abandonRun)
    local a = (id == P.ABANDON_ID) and { fn = P.abandonRun } or P.list[id + 1]
    if type(a) ~= "table" or type(a.fn) ~= "function" then return gack(nil, "pmenurun", false, "Menu changed") end
    local ok, err = pcall(a.fn)
    -- q66: a run that names its player (Invite / Uninvite / Add Friend) says whom, so the app's log reads it
    local to = (ok and type(err) == "string" and WC.isPlain(err)) and err or nil
    gack(nil, "pmenurun", ok and true or false, (not ok) and tostring(err):sub(1, 120) or nil, to)
    C_Timer.After(0.3, function() pcall(P.read, P.lastUnit, P.lastSrc, true) end)  -- the checks follow what it did (q49: that unit's menu; q54: again)
end
-- Set / Clear Focus: FocusUnit is protected, so a SECURE cell does it (the click on it is the hardware event), static attributes
if WC.pad and type(WC.pad.secureRow) == "function" then
    -- q51: col 2 = the target's Inspect (the game's own /inspect), col 3 = Set Focus on the target; q56: cols 5-9 = the pet's
    -- actions (WC.pmenu.PET: the game's own /cast of the spell by its name, the top rank)
    -- q62: cols 10-29 = the pet's abilities (WC.pmenu.autoInit: 10-19 cast, 20-29 autocast toggle), built again when they change;
    -- their click asks for a fresh scan (the petauto document), never the menu again (the wheel stays open on a toggle)
    -- q65 THE QUEST ITEM BY TAP (the user, 2026-11-17: "make the quest item usable by tap out of combat"): pfocus col 30. The app taps
    -- the quest's qpick column, then this cell. At rest the cell has NO action. Its PreClick (insecure, before the secure handler;
    -- allowed only OUT OF COMBAT) reads the pick, finds that quest's item the tracker's way (questItem: GetQuestLogSpecialItemInfo by
    -- log index) and, with the item in the bags, sets type "item" / item "item:<id>" on our own button - the secure template then uses
    -- it on this hardware click (the game's own /use path, never UseQuestLogSpecialItem from add-on code). The release's PostClick
    -- empties the cell again (a lost release: a second later). In a fight the cell is never touched: nothing is used, "In combat".
    -- No macro saved, no binding, nothing selected. Answers questack "useitem" with the quest's id.
    local qiArm = nil           -- this tap's verdict: { qid, item } (set) or { qid, why } (refused), read by both edges
    local function qiClear(btn)
        if TB(function() return InCombatLockdown() end) == true then return end
        pcall(btn.SetAttribute, btn, "type", nil)
        pcall(btn.SetAttribute, btn, "item", nil)
        pcall(btn.SetAttribute, btn, "unit", nil)
    end
    local function qiPre(btn)
        if qiArm then return end                        -- the tap's second edge: the first decided
        local p = picked
        picked = nil
        if TB(function() return InCombatLockdown() end) == true then
            qiArm = { qid = p and p.id, why = "In combat" }; return
        end
        if not (p and p.id) or GetTime() - p.at > PICK_SECONDS then qiArm = { why = "No quest picked" }; return end
        local i = TN(function() return C_QuestLog.GetLogIndexForQuestID(p.id) end)
        local si = i and questItem(i, false) or nil
        local have = si and TN(function()
            if type(C_Item) == "table" and type(C_Item.GetItemCount) == "function" then return C_Item.GetItemCount(si.id) end
            return GetItemCount(si.id)
        end) or 0
        if not si or have <= 0 then qiArm = { qid = p.id, why = "No item" }; return end
        if not pcall(function() btn:SetAttribute("type", "item"); btn:SetAttribute("item", "item:" .. si.id)
                btn:SetAttribute("unit", type(WC.place) == "table" and WC.place.unit(si.id) or nil) end) then      -- issue 758
            qiArm = { qid = p.id, why = "Refused" }; qiClear(btn); return
        end
        qiArm = { qid = p.id, item = si.id }
        C_Timer.After(1, function() if qiArm == nil then qiClear(btn) end end)    -- a release that never came
    end
    local function qiPost(btn, _, down)
        if down then return end
        local a = qiArm
        qiArm = nil
        qiClear(btn)
        if not a then return end
        quiet = true
        ack("useitem", a.qid, a.item ~= nil, a.why)
        quiet = false
    end
    function WC.pmenu.qiInit(btn, col)
        if col ~= WC.pmenu.QITEM then return false end
        btn:SetAttribute("type", nil)
        btn:SetAttribute("item", nil)
        if not btn.wcQi then
            btn.wcQi = true
            btn:HookScript("PreClick", qiPre)
            btn:HookScript("PostClick", qiPost)
        end
        return true
    end
    -- q77 THE LEADER'S CELLS (cols 31 kick / 32 promote): at rest NO action (a stray tap does nothing). The PreClick - out of combat
    -- only, the q65 pattern - writes type "macro" and the game's own slash command for the menu's player (WC.pmenu.leadLine) on our own
    -- button for that one click, so the secure template runs it on this hardware click; the PostClick empties the cell and answers
    -- guestack "pmenurun" (who, or why not: "Not in combat", "Menu changed"), then the menu is read again. No macro saved, no binding.
    -- (fields of WC.pmenu, not locals: the main chunk is at Lua's 200-local limit)
    WC.pmenu.leadArm = nil
    function WC.pmenu.leadClear(btn)
        if TB(function() return InCombatLockdown() end) == true then return end
        pcall(btn.SetAttribute, btn, "type", nil)
        pcall(btn.SetAttribute, btn, "macrotext", nil)
    end
    function WC.pmenu.leadPre(btn)
        if WC.pmenu.leadArm then return end                      -- the tap's second edge: the first decided
        local op = btn.wcLead
        if TB(function() return InCombatLockdown() end) == true then WC.pmenu.leadArm = { why = "Not in combat" }; return end
        local line, who = WC.pmenu.leadLine(op)
        if not line then WC.pmenu.leadArm = { why = who }; return end
        if not pcall(function() btn:SetAttribute("type", "macro"); btn:SetAttribute("macrotext", line) end) then
            WC.pmenu.leadArm = { why = "Refused" }; WC.pmenu.leadClear(btn); return
        end
        local arm = { ok = true, to = who }
        WC.pmenu.leadArm = arm
        C_Timer.After(1, function() if WC.pmenu.leadArm == arm then WC.pmenu.leadArm = nil; WC.pmenu.leadClear(btn) end end)   -- a release that never came
    end
    function WC.pmenu.leadPost(btn, _, down)
        if down then return end
        local a = WC.pmenu.leadArm
        WC.pmenu.leadArm = nil
        WC.pmenu.leadClear(btn)
        if not a then return end
        gack(nil, "pmenurun", a.ok == true, a.why, a.to)
        if a.ok then C_Timer.After(0.3, function() pcall(WC.pmenu.read, WC.pmenu.lastUnit, WC.pmenu.lastSrc, true) end) end
    end
    function WC.pmenu.leadInit(btn, col)
        local op = (col == WC.pmenu.LEAD.kick and "kick") or (col == WC.pmenu.LEAD.promote and "promote") or nil
        if not op then return false end
        btn.wcLead = op
        btn:SetAttribute("type", nil)
        btn:SetAttribute("macrotext", nil)
        if not btn.wcLeadHooked then
            btn.wcLeadHooked = true
            btn:HookScript("PreClick", function(...) return WC.pmenu.leadPre(...) end)
            btn:HookScript("PostClick", function(...) return WC.pmenu.leadPost(...) end)
        end
        return true
    end
    -- q87: Spoken's columns have no secure action of their own; their click only calls Spoken's plain functions
    function WC.pmenu.spkClick(col)
        if col ~= WC.pmenu.SPK.read then
            if type(WC.spkTap) == "function" then pcall(WC.spkTap, col == WC.pmenu.SPK.book and "spkbook" or "spkpage") end
            return
        end
        local p = picked
        picked = nil
        quiet = true
        if not (p and p.id) or GetTime() - p.at > PICK_SECONDS then ack("read", nil, false, "No quest picked")
        else
            local ok, yes, why = pcall(WC.spk.press, p.id)
            ack("read", p.id, ok and yes == true, why)
        end
        quiet = false
    end
    function WC.pmenu.focusInit(btn, col)
        if WC.pmenu.qiInit(btn, col) then return end
        if col >= WC.pmenu.SPK.read then btn:SetAttribute("type", nil) return end                           -- q87
        if WC.pmenu.leadInit(btn, col) then return end
        if WC.pmenu.autoInit(btn, col) then return end
        if col == 2 then btn:SetAttribute("type", "macro"); btn:SetAttribute("macrotext", "/inspect"); return end
        if col == 4 then btn:SetAttribute("type", "macro"); btn:SetAttribute("macrotext", "/trade"); return end     -- q55
        if col == 7 then return end     -- q60: Revive Pet's old cell, left empty (no wheel offers Revive Pet; Smart Res casts it)
        for _, p in ipairs(WC.pmenu.PET) do
            if p.col == col then btn:SetAttribute("type", "macro"); btn:SetAttribute("macrotext", p.line or ("/cast " .. WC.pmenu.petName(p))); return end   -- q66: Dismiss = /petdismiss
        end
        btn:SetAttribute("type", (col == 0 or col == 3) and "focus" or "clearfocus")
        btn:SetAttribute("unit", col == 3 and "target" or "player")
    end
    function WC.pmenu.focusClick(col)
        if col == WC.pmenu.QITEM then return end            -- q65: its answer is the PostClick's
        if col >= WC.pmenu.SPK.read then return WC.pmenu.spkClick(col) end                                  -- q87
        if col == WC.pmenu.LEAD.kick or col == WC.pmenu.LEAD.promote then return end    -- q77: the PostClick answers and re-reads
        if col >= WC.pmenu.AUTO.cast then
            C_Timer.After(0.2, function() WC.pmenu.autoSoon(0) end)
            C_Timer.After(0.8, function() WC.pmenu.autoSoon(0) end)       -- a late PET_BAR_UPDATE
            return
        end
        C_Timer.After(0.3, function() pcall(WC.pmenu.read, WC.pmenu.lastUnit, WC.pmenu.lastSrc, true) end)   -- q56: again
    end
    WC.pmenu.focusRow = WC.pad.secureRow("pfocus", WC.pmenu.NCOLS, WC.pmenu.focusInit, WC.pmenu.focusClick)
    -- q62: the pet's autocast, event-driven (the coalesced scan; the cells again after a fight that changed the pet)
    local okF, af = pcall(CreateFrame, "Frame")
    if okF and af then
        for _, e in ipairs({ "PET_BAR_UPDATE", "PET_BAR_UPDATE_COOLDOWN", "PET_UI_UPDATE", "UNIT_PET", "PLAYER_ENTERING_WORLD",
                             "PLAYER_REGEN_ENABLED", "PLAYER_REGEN_DISABLED", "SPELLS_CHANGED" }) do pcall(af.RegisterEvent, af, e) end
        pcall(af.RegisterUnitEvent, af, "UNIT_HEALTH", "pet")
        af:SetScript("OnEvent", function(_, e, a1)
            if e == "UNIT_PET" and a1 ~= "player" then return end
            if e == "UNIT_HEALTH" and a1 ~= "pet" then return end
            WC.pmenu.autoSoon(e == "PLAYER_REGEN_ENABLED" and 0.2 or 0.1)
        end)
        WC.pmenu.autoFrame = af
    end
end
GACT[G_PLAYER_MENU] = function() WC.pmenu.read() end
-- q70: a run's two digits. A first digit whose second never comes answers "Tap lost" after RUN_WAIT (was: silence - the user's
-- "Nothing after Yes": the second tap of 7,7 fell in TapPad's REPEAT guard); a pair split by a new menu read answers "Menu changed",
-- except the fixed ids (62 the rename's close, 63 Abandon Pet), which name no menu position
WC.pmenu.RUN_WAIT = 2
function WC.pmenu.digit(d)
    local P = WC.pmenu
    local now = GetTime()
    if P.d1 ~= nil and now - P.d1at < P.RUN_WAIT then
        local id = P.d1 * 8 + d
        local gen = P.d1gen
        P.d1 = nil
        if gen ~= P.gen and id ~= P.ABANDON_ID and id ~= P.RENAME_OFF then return gack(nil, "pmenurun", false, "Menu changed") end
        return P.run(id)
    end
    P.d1 = d; P.d1at = now; P.d1gen = P.gen
    local at = now
    C_Timer.After(P.RUN_WAIT + 0.1, function()
        if P.d1 ~= nil and P.d1at == at then P.d1 = nil; gack(nil, "pmenurun", false, "Tap lost") end
    end)
end
for d = 0, 7 do
    GACT[33 - d] = function() WC.pmenu.digit(d) end
end
GACT[G_START_ROOMS] = function() startTo(true) end
GACT[G_START_GAME] = function() startTo(false) end

-- a guest that still wants the controller gets it again once nobody holds it (after a fight, or when an NPC window closes)
local function retake()
    local c = capture(); if not c then return end
    sync()
    if startDirty and not InCombatLockdown() then       -- q35: Start changed in a fight
        startDirty = false
        local id = holder()
        if id then takeFor(id) end
    end
    for _, id in ipairs(GUESTS) do
        local g = guest[id]
        if g.want and not g.held and not g.pending then
            local okS, st = pcall(c.state)
            if okS and type(st) == "table" and st.holder == nil then
                local ok, why = takeFor(id)
                if ok then gack(id, "hold", true, why == "pending" and "pending" or "taken again") end
            end
            return                          -- one guest at a time: only one room shows
        end
    end
end
if type(C_Timer) == "table" and type(C_Timer.NewTicker) == "function" then C_Timer.NewTicker(1, retake) end
-- THE IN-GAME CALL (q16, DirectPad step A, Home + Spells 2026-10-06): Spells' router takes a room's guest capture at the SAME click that
-- sends the room command (from that click's post-hook: add-on code, never a secure snippet), instead of the app's hold tap ~460 ms
-- later (Home's measured median). The same code and the same answers (one guestack per call, the capture's holder report) as the
-- qact columns, so the app cannot tell the two apart; a hold tap that arrives later answers "already held". Returns ok, why.
local function known(id) return type(id) == "string" and guest[id] ~= nil end
WC.questGuests = { list = GUESTS, state = guest, retake = retake,     -- list / state / retake: for the harness
    hold = function(id) if not known(id) then return false, "unknown guest" end; return holdGuest(id) end,
    free = function(id) if not known(id) then return false, "unknown guest" end; return freeGuest(id) end,
}

-- q25 THE QUEST LOG'S WAY IN AND OUT (with Map's mr2: Map.lua decides every WorldMapFrame open one frame after its OnShow, and hands
-- the Quests room's to WC.questsWindow.opened):
--   opened(false) = the GAME opened its quest log (the quest-log key, or the radial's QuestLogMicroButton): the Quests room takes the
--     controller here at once (q16's in-game call: the window never sits unheld on the top screen; a window take pre-empts the holder)
--     and a "questwin" document {n, own, shown} brings the room up on the bottom screen (the app: current documents only, n grew);
--   opened(true)  = the room's OWN open (Map's shared mapw open cell, clicked while "pad:quests" held): already held, nothing to take.
--   The window HIDING while the room holds -- not by B, which passed("PAD2") already handled -- is the room's way out too (the
--   app's close cell when it leaves, or the game's own close): let go here, as Map's room does on its OnHide.
local qwin = { n = 0, told = false }
local function sendWin(own, shown)
    qwin.told = shown and true or false                    -- q27: whether the app last heard "shown"
    WC.send(WC.encode({ type = "questwin", v = QV, n = qwin.n, own = own and true or false, shown = shown and true or false }))
    WC.push()
end
WC.questsWindow = {
    opened = function(own)
        if own then return sendWin(true, true) end
        -- n grows ACROSS sessions too (q23's rule for the pins' set): the app keeps its last n through a game reload, so a new
        -- session counts on from the server's second instead of from 1 again
        if qwin.n == 0 then
            local okT, t = pcall(GetServerTime)
            if not (okT and type(t) == "number") then okT, t = pcall(time) end
            qwin.n = (okT and type(t) == "number") and (math.floor(t) % 1000000) * 1000 or 0
        end
        qwin.n = qwin.n + 1
        local g = guest.quests
        if not (g.held or g.pending) then holdGuest("quests") end
        sendWin(false, true)
    end,
    state = qwin,                                          -- for the harness
}
local function questWinHidden()
    if worldMapShown() then return end                     -- shown again since (a toggle and back)
    -- q37: let go FIRST, then say "hidden": the app hears the free (held = false) before the window's close, so it can never take
    -- "closed while I hold" for a reason to open the log again
    local g = guest.quests
    if g.held or g.pending then freeGuest("quests") end
    -- q27: "hidden" only after we said "shown" (Map's logs, b107 / b108: every Map-room close sent an empty questwin)
    if qwin.told then sendWin(false, false) end
end
local hookedHide = false
local function hookWorldMap()
    if hookedHide then return end
    local fr = _G.WorldMapFrame
    if type(fr) ~= "table" or type(fr.HookScript) ~= "function" then return end
    hookedHide = true
    -- one frame later, as Map's own hooks: the click that hid it (B's passed, the app's close cell) has run its own code by then
    pcall(fr.HookScript, fr, "OnHide", function() C_Timer.After(0, function() pcall(questWinHidden) end) end)
end
hookWorldMap()
local hf = CreateFrame("Frame")
hf:SetScript("OnEvent", function() hookWorldMap(); hookMicro() end)
pcall(function() hf:RegisterEvent("PLAYER_LOGIN") end)

if WC.pad then
    WC.pad.op("qpick", "quest", function(key, col)
        -- a column no quest holds (a tap made from a stale document) picks nothing, and clears an older pick; q48: it is remembered
        -- as such, so the action's refusal says "a stale column" instead of "no quest picked" (a lost pick)
        picked = { id = key, col = col, at = GetTime() }
    end)
    WC.pad.op("qact", "questact", function(_, col)
        -- the generic guests' columns: no quest pick is read or spent here
        if GACT[col] then return GACT[col]() end
        local a = ACTS[col]
        local p = picked
        picked = nil
        quiet = true
        if not a then
            ack("qact", nil, false, "unknown action")
        elseif a.nopick then
            pcall(a.fn)
        elseif not p then
            ack(a.op, nil, false, "no quest picked")
        elseif p.id == nil then
            ack(a.op, nil, false, "column " .. tostring(p.col) .. " holds no quest (a stale document)", { col = p.col })
        elseif GetTime() - p.at > PICK_SECONDS then
            ack(a.op, p.id, false, "the pick was too old")
        else
            pcall(a.fn, p.id)
        end
        quiet = false
    end)
    -- a new UI scale moves every cell: re-publish the geometry at once, not at the next change
    WC.pad.onLayout(function() soon() end)
end

-- ---------------------------------------------------------------- q83 THE QUESTIE TAB (feat/questie-tab)
-- The user, 2026-12-08: "I want to add a tab to the quests room for questie where I can veiw the quest chains and my complete quests and
-- stuff."; their picks (all four): Quest chains (a quest's whole chain: the done steps ticked, the current one lit, the next ones after
-- it), Completed quests (every quest this character turned in, by zone, with a count), Available here (the map's quests not done yet:
-- q31's qdbavail, which now names the giver) and Zone progress (per zone, the quests done out of the quests this character can take).
-- QuestieDB stays a SOFT dependency: without it the add-on says {"type":"qie","ok":false} and the app shows no tab. Nothing of QuestieDB
-- ships in the app; everything comes from the player's own install at runtime. READ ONLY: the game's completed-quest list
-- (C_QuestLog.GetAllCompletedQuestIDs, else GetQuestsCompleted), the log, titles (C_QuestLog.GetTitleForQuestID, else QuestieDB's name),
-- area names (C_Map.GetAreaInfo, else the zone map's name); no cell, no pad row, no CVar / binding / macro, nothing saved.
-- WHEN: the quests guest taken (the room shows) - WC.qie.shown from holdGuest - and, while it holds, a turn-in / an accepted / a dropped
-- quest (SOON_S later). One build at a time, in slices (sliced, calm: it waits out a fight), and only when something changed or the last
-- complete send is AGAIN_S old (an app made again has no pages). The documents, one a frame:
--   {"type":"qie","v":QV,"ok":true,"set":n,"st":"indexing"}                        QuestieDB is there, its index not built yet
--   {"type":"qie","v":QV,"ok":true,"set":n,"n":done pages,"c":chain pages,"t":completed count,"hm":player's uiMap,"hn":its name,
--    "z":[ [zone, done, total, level, uiMap], ...],"zn":{"<zone>":"name"}}            zone progress (zone = QuestieDB's area id)
--   {"type":"qiedone","v":QV,"set":n,"p":k,"q":[ [id, title, zone, level, chain], ...]}  PAGE rows (zone 0 = other, chain 0 = none)
--   {"type":"qiechain","v":QV,"set":n,"p":k,"c":[ [ [id, title, level, st], ...], ...]}   CHAIN_PAGE chains (chain k = its place, from 1);
--                                                                                       st 2 done, 1 in the log, 0 not yet
WC.qie = (function()
    local M = { V = "qie1", PAGE = 120, CHAIN_PAGE = 20, CHAIN_MAX = 300, STEPS = 25, DONE_MAX = 3000, AGAIN_S = 20, SOON_S = 1.5,
                set = 0, at = -1000, busy = false, sig = nil, docs = nil, gen = 0, dirty = false }
    local PRE = { "preQuestSingle", "preQuestGroup" }
    local idx = nil
    function M.begin()
        idx = { zone = {}, pre = {}, nxt = {}, bad = {}, rep = {}, tot = {}, lvs = {}, lvn = {} }
        local okP, me = pcall(playerFacts)
        M.me = okP and me or nil
    end
    local function push(t, k, v)
        local l = t[k]
        if not l then l = {}; t[k] = l end
        for _, x in ipairs(l) do if x == v then return end end
        l[#l + 1] = v
    end
    -- one quest of QuestieDB (the background index's quests pass): its zone, its links, whether this character can take it
    function M.seen(qid)
        if not idx then M.begin() end
        local Q, me = qdb.Q, M.me
        local bad = false
        if me then
            local races = qdbCall(Q, "requiredRaces", qid)
            if type(races) == "number" and races > 0 and me.rbit and not hasBit(races, me.rbit) then bad = true end
            local classes = qdbCall(Q, "requiredClasses", qid)
            if not bad and type(classes) == "number" and classes > 0 and me.cbit and not hasBit(classes, me.cbit) then bad = true end
        end
        if bad then idx.bad[qid] = true end
        for _, k in ipairs(PRE) do
            for _, p in ipairs(idList(qdbCall(Q, k, qid))) do
                if type(p) == "number" and p > 0 and p ~= qid then push(idx.pre, qid, p); push(idx.nxt, p, qid) end
            end
        end
        local nq = qdbCall(Q, "nextQuestInChain", qid)
        if type(nq) == "number" and nq > 0 and nq ~= qid then push(idx.nxt, qid, nq); push(idx.pre, nq, qid) end
        local z = qdbCall(Q, "zoneOrSort", qid)
        if type(z) == "number" and z > 0 then
            idx.zone[qid] = z
            local sf, qf = qdbCall(Q, "specialFlags", qid), qdbCall(Q, "questFlags", qid)
            local rep = (type(sf) == "number" and sf % 2 == 1) or (type(qf) == "number" and hasBit(qf, 4096))
            if rep then idx.rep[qid] = true end
            if not bad and not rep then
                idx.tot[z] = (idx.tot[z] or 0) + 1
                local ql = qdbCall(Q, "questLevel", qid)
                if type(ql) == "number" and ql > 0 then idx.lvs[z] = (idx.lvs[z] or 0) + ql; idx.lvn[z] = (idx.lvn[z] or 0) + 1 end
            end
        end
    end
    local function title(qid)
        local t = TS(function() return C_QuestLog.GetTitleForQuestID(qid) end)
        if t and t ~= "" then return t end
        local n = qdbCall(qdb.Q, "name", qid)
        if type(n) == "string" and n ~= "" then return n end
    end
    local function level(qid)
        local ql = qdbCall(qdb.Q, "questLevel", qid)
        return (type(ql) == "number" and ql > 0) and ql or 0
    end
    local function completed()
        local out = {}
        local okA, a = pcall(function() return C_QuestLog.GetAllCompletedQuestIDs() end)
        if okA and type(a) == "table" then
            for i = 1, #a do local q = a[i]; if WC.isPlain(q) and type(q) == "number" and q > 0 then out[#out + 1] = q end end
        else
            local okB, b = pcall(GetQuestsCompleted)
            if okB and type(b) == "table" then for q, v in pairs(b) do if v and type(q) == "number" and q > 0 then out[#out + 1] = q end end end
        end
        table.sort(out)
        return out
    end
    local function logSet()
        local set, list = {}, {}
        local n = TN(function() return C_QuestLog.GetNumQuestLogEntries() end) or 0
        for i = 1, n do
            local okI, info = CALL(function() return C_QuestLog.GetInfo(i) end)
            if okI and type(info) == "table" and not info.isHeader and type(info.questID) == "number" and WC.isPlain(info.questID) then
                set[info.questID] = true; list[#list + 1] = info.questID
            end
        end
        return set, list
    end
    local function availList()
        local a = pins.alast and pins.alast[playerMap() or -1]
        local out = {}
        if a and a.doc and type(a.doc.q) == "table" then for _, q in ipairs(a.doc.q) do if type(q.i) == "number" then out[#out + 1] = q.i end end end
        return out
    end
    local function areaName(z)
        local n = TS(function() local i = C_Map.GetAreaInfo(z); return type(i) == "table" and i.name or i end)
        if n and n ~= "" then return n end
        local m = qdb.area2map and qdb.area2map[z]
        if m then
            n = TS(function() return C_Map.GetMapInfo(m).name end)
            if n and n ~= "" then return n end
        end
    end
    local function send(d) pcall(function() WC.send(WC.encode(d)); WC.push() end) end
    local function held()
        local g = guest.quests
        return g and (g.held or g.pending) and true or false
    end
    -- the chain through quest x: back along the prerequisites (a done one first), then on along the quests it opens (done, in the log,
    -- on this map, then the first one this character can take), STEPS at most, each quest once
    local function chainOf(x, done, log, here)
        local seq, seen = { x }, { [x] = true }
        local cur = x
        while #seq < M.STEPS do
            local best = nil
            for _, p in ipairs(idx.pre[cur] or {}) do
                if not seen[p] and not idx.bad[p] then
                    if done[p] then best = p; break end
                    best = best or p
                end
            end
            if not best then break end
            table.insert(seq, 1, best); seen[best] = true; cur = best
        end
        cur = x
        while #seq < M.STEPS do
            local best, rank = nil, 9
            for _, n in ipairs(idx.nxt[cur] or {}) do
                if not seen[n] and not idx.bad[n] then
                    local r = done[n] and 1 or (log[n] and 2) or (here[n] and 3) or 4
                    if r < rank then best, rank = n, r end
                end
            end
            if not best then break end
            seq[#seq + 1] = best; seen[best] = true; cur = best
        end
        return seq
    end
    -- the whole build, in slices (sliced: st.pause yields once QDB_SCAN_MS of work ran this frame)
    local function body(st)
        if not idx then error("no index") end
        local pause = st.pause
        local doneIds = completed()
        local done = {}
        for _, q in ipairs(doneIds) do done[q] = true end
        local log, logList = logSet()
        local hereList = availList()
        local here = {}
        for _, q in ipairs(hereList) do here[q] = true end
        -- 1. the completed quests (those with a name: the game's hidden flags have none)
        local rows, named = {}, {}
        for _, q in ipairs(doneIds) do
            if #rows >= M.DONE_MAX then break end
            local t = title(q)
            if t then
                local r = { q, t, idx.zone[q] or 0, level(q), 0 }
                rows[#rows + 1] = r; named[q] = r
            end
            pause()
        end
        -- 2. the chains: the log's quests first, then the map's available ones, then the completed ones
        local order = {}
        table.sort(logList)
        for _, q in ipairs(logList) do order[#order + 1] = q end
        for _, q in ipairs(hereList) do order[#order + 1] = q end
        for _, r in ipairs(rows) do order[#order + 1] = r[1] end
        local inChain, chains = {}, {}
        for _, x in ipairs(order) do
            if #chains >= M.CHAIN_MAX then break end
            if inChain[x] == nil and not idx.bad[x] then
                local seq = chainOf(x, done, log, here)
                if #seq >= 2 then
                    chains[#chains + 1] = seq
                    for _, q in ipairs(seq) do if not inChain[q] then inChain[q] = #chains end end
                else
                    inChain[x] = 0
                end
            end
            pause()
        end
        for _, r in ipairs(rows) do local c = inChain[ r[1] ]; if c and c > 0 then r[5] = c end end
        local steps = {}
        for k, seq in ipairs(chains) do
            local s = {}
            for _, q in ipairs(seq) do
                local r = named[q]
                s[#s + 1] = { q, r and r[2] or title(q) or "", r and r[4] or level(q), done[q] and 2 or (log[q] and 1) or 0 }
            end
            steps[k] = s
            pause()
        end
        -- 3. the zones: done out of the quests this character can take there (none repeatable)
        local doneZ = {}
        for _, q in ipairs(doneIds) do
            local z = idx.zone[q]
            if z and not idx.rep[q] and not idx.bad[q] then doneZ[z] = (doneZ[z] or 0) + 1 end
        end
        local zones, zn = {}, {}
        for z, tot in pairs(idx.tot) do
            local nm = areaName(z)
            if nm then
                zn[tostring(z)] = nm
                local lv = (idx.lvn[z] or 0) > 0 and math.floor(idx.lvs[z] / idx.lvn[z] + 0.5) or 0
                zones[#zones + 1] = { z, math.min(doneZ[z] or 0, tot), tot, lv, (qdb.area2map and qdb.area2map[z]) or 0 }
            end
            pause()
        end
        table.sort(zones, function(a, b) if a[4] ~= b[4] then return a[4] < b[4] end return zn[tostring(a[1])] < zn[tostring(b[1])] end)
        for _, r in ipairs(rows) do
            local z = r[3]
            if z > 0 and not zn[tostring(z)] then
                local nm = areaName(z)
                if nm then zn[tostring(z)] = nm else r[3] = 0 end
            end
        end
        pcall(qdb.Q.InvalidateCache)
        return { rows = rows, steps = steps, zones = zones, zn = zn }
    end
    -- what the tab shows depends on: the completed list, the log, the map's available quests, the level
    local function sig()
        local n = 0
        pcall(function() n = #(C_QuestLog.GetAllCompletedQuestIDs() or {}) end)
        local _, logList = logSet()
        table.sort(logList)
        return table.concat({ n, table.concat(logList, ","), table.concat(availList(), ","),
                              TN(function() return UnitLevel("player") end) or 0, playerMap() or 0 }, "|")
    end
    local function stamp()
        if M.set == 0 then                                -- unique across sessions, as the pins' set (q23)
            local okT, t = pcall(GetServerTime)
            if not (okT and type(t) == "number") then okT, t = pcall(time) end
            M.set = (okT and type(t) == "number") and (math.floor(t) % 1000000) * 1000 or 0
        end
        M.set = M.set + 1
        return M.set
    end
    -- the kept documents, one a frame (the header first)
    local function sendAll(list)
        local gen = M.gen
        local k = 0
        local function step()
            if gen ~= M.gen then return end
            k = k + 1
            if not list[k] then M.at = GetTime(); return end
            pcall(function() WC.send(list[k]); WC.push() end)
            C_Timer.After(0, step)
        end
        step()
    end
    local function build()
        if M.busy then M.dirty = true; return end
        M.busy = true
        local gen = M.gen
        local s = sig()
        sliced({ calm = true }, body, function(res, err)
            M.busy = false
            if gen ~= M.gen then return end
            if not res then
                send({ type = "qie", v = QV, ok = true, set = M.set, err = tostring(err):sub(1, 200) })
                return
            end
            local set = stamp()
            local pm = playerMap()
            local list = {}
            local nd = math.ceil(#res.rows / M.PAGE)
            local nc = math.ceil(#res.steps / M.CHAIN_PAGE)
            list[1] = WC.encode({ type = "qie", v = QV, ok = true, set = set, n = nd, c = nc, t = #res.rows, z = res.zones, zn = res.zn,
                                  hm = pm or 0, hn = pm and TS(function() return C_Map.GetMapInfo(pm).name end) or nil })
            for p = 1, nd do
                local q = {}
                for i = (p - 1) * M.PAGE + 1, math.min(p * M.PAGE, #res.rows) do q[#q + 1] = res.rows[i] end
                list[#list + 1] = WC.encode({ type = "qiedone", v = QV, set = set, p = p, q = q })
            end
            for p = 1, nc do
                local c = {}
                for i = (p - 1) * M.CHAIN_PAGE + 1, math.min(p * M.CHAIN_PAGE, #res.steps) do c[#c + 1] = res.steps[i] end
                list[#list + 1] = WC.encode({ type = "qiechain", v = QV, set = set, p = p, c = c })
            end
            M.docs, M.sig = list, s
            sendAll(list)
            if M.dirty then M.dirty = false; if held() then C_Timer.After(M.SOON_S, function() pcall(M.want) end) end end
        end)
    end
    -- the room wants the tab's documents: built again when something changed, else the kept ones again when AGAIN_S passed
    function M.want()
        if not qdbReady() then send({ type = "qie", v = QV, ok = false }); return "off" end
        if pins.state ~= "ready" then
            if pins.state == nil then pcall(pinsStart) end
            send({ type = "qie", v = QV, ok = true, set = M.set, st = "indexing" })
            return "indexing"
        end
        if M.busy then M.dirty = true; return "busy" end
        if M.docs and M.sig == sig() then
            if GetTime() - M.at < M.AGAIN_S then return "kept" end
            M.gen = M.gen + 1
            sendAll(M.docs)
            return "again"
        end
        M.gen = M.gen + 1
        build()
        return "build"
    end
    function M.shown() return M.want() end
    -- the background index is ready: the tab's documents if the room shows
    function M.ready() if held() then return M.want() end end
    -- a turn-in, a quest taken or dropped while the room shows: again, SOON_S later (coalesced)
    local soonAt = nil
    local function soon()
        if not held() or soonAt then return end
        soonAt = GetTime()
        C_Timer.After(M.SOON_S, function() soonAt = nil; if held() then pcall(M.want) end end)
    end
    M.soon = soon
    local okF, ef = pcall(CreateFrame, "Frame")
    if okF and ef then
        for _, e in ipairs({ "QUEST_TURNED_IN", "QUEST_ACCEPTED", "QUEST_REMOVED" }) do pcall(ef.RegisterEvent, ef, e) end
        ef:SetScript("OnEvent", function() pcall(soon) end)
    end
    M.reset = function() idx = nil; M.set, M.at, M.busy, M.sig, M.docs, M.dirty = 0, -1000, false, nil, nil, false; M.gen = M.gen + 1 end
    M.index = function() return idx end                   -- for the harness
    return M
end)()

-- ---------------------------------------------------------------- q84 THE DUNGEON JOURNAL TAB (feat/dj-pad, its second part)
-- The user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"; their picks, all four: Boss loot (a dungeon,
-- then a boss, its drops), Dungeon quests (each dungeon's quests and rewards; A shows the quest on the map as the journal does), Current
-- dungeon first (the tab opens on the dungeon the player is in, else their level's dungeons) and Mirror DJ's own tabs (its pages, in its
-- order). The third-party add-on DungeonJournal (folder ForeverDungeonJournal, All Rights Reserved) is a SOFT dependency read at RUNTIME:
-- its namespace's dungeon table (ForeverDungeonJournal_NS.DB) and its window's page buttons (mapTab / bossesTab / questsTab: their own
-- words, in their own order on the screen). NOTHING of it ships in the app: every name, word and number comes from the player's own
-- install while the game runs. Without it: {"type":"djt","ok":false} and the app shows no tab. READ ONLY: no cell, no row of its own,
-- no CVar / binding / macro, nothing saved, nothing of the journal's changed.
-- WHEN: the quests guest taken (the room shows) - WC.djt.shown from holdGuest - again only when the AGAIN_S passed or the dungeon /
-- level / done quests changed. The documents, one a frame:
--   {"type":"djt","v":QV,"ok":true,"set":n,"n":dungeons,"cur":k,"why":"here"|"level"|"","plv":level,"tabs":[ [key, words], ...],
--    "d":[ [name, lo, hi, place, bosses, quests, icon], ...]}                   k = a dungeon's place in d (1-based), 0 = none
--   {"type":"djtd","v":QV,"set":n,"k":k,"b":[ [boss, level, [ [item, name, slot, quality, icon], ...], npc, portrait, pic ], ...],
--    "q":[ [id, name, level, objective, st, faction, [ [item, name, quality, icon], ...], rewards words, spot], ...]}
-- q85: icon / pic = a game icon's file id (GetFileIDFromPath, C_Item.GetItemInfoInstant), 0 = none; npc = the boss's npc id, 0 = none;
-- portrait = the journal's own baked picture of the boss as a path inside Interface/AddOns ("<its folder>/Media/.../<n>", no
-- extension; the add-on's own path strings, never a name of ours), or "" (none): the app reads that file from the player's install
--    st 2 done, 1 in the log, 0 not yet; spot = {m = uiMap, x, y, c = continent, wx, wy, t = its words} or absent
-- Each list capped (D_MAX dungeons, B_MAX bosses, L_MAX drops, Q_MAX quests, R_MAX rewards), each text cut at TXT characters.
-- THE ITEMS' TOOLTIPS: the app asks for one dungeon's (the pause row's columns 16-19 + 28-39, Radial pr6: two taps, WC.djt.tips(k)): its
-- drops' and rewards' game tooltips go out as the reward tooltips do (q63's {"type":"qrtip"}, read by Interact's WC.tipOf), the
-- current dungeon's by themselves after the documents.
WC.djt = (function()
    local M = { V = "djt1", D_MAX = 48, B_MAX = 30, L_MAX = 40, Q_MAX = 40, R_MAX = 8, TXT = 240, AGAIN_S = 20,
                set = 0, at = -1000, sig = nil, docs = nil, gen = 0, order = nil }
    local function ns()
        local n = rawget(_G, "ForeverDungeonJournal_NS")
        if type(n) ~= "table" then return nil end
        local ok, db = pcall(function() return n.DB end)
        if ok and type(db) == "table" then return n, db end
    end
    local function str(v) if type(v) == "string" and v ~= "" then return v:sub(1, M.TXT) end end
    local function num(v) if type(v) == "number" and v == v then return v end end
    local function held()
        local g = guest.quests
        return g and (g.held or g.pending) and true or false
    end
    local function range(lv)
        local a, b = tostring(lv or ""):match("^%s*(%d+)%s*%-%s*(%d+)")
        if a then return tonumber(a), tonumber(b) end
        local one = tonumber(tostring(lv or ""):match("(%d+)"))
        return one or 0, one or 0
    end
    -- its page buttons in its own order on the screen (left to right) and its own words; none found = its documented three
    local function tabs()
        local f = rawget(_G, "ForeverDungeonJournalFrame")
        local out = {}
        for _, k in ipairs({ "map", "bosses", "quests" }) do
            local b = type(f) == "table" and f[k .. "Tab"] or nil
            if type(b) == "table" then
                local words = TS(function() return b:GetText() end)
                local x = TN(function() return b:GetLeft() end)
                out[#out + 1] = { k, words or "", x or #out }
            end
        end
        if #out == 0 then return { { "map", "" }, { "bosses", "" }, { "quests", "" } } end
        table.sort(out, function(a, b) return a[3] < b[3] end)
        for _, t in ipairs(out) do t[3] = nil end
        return out
    end
    local function questSt(id)
        if type(id) ~= "number" then return 0 end
        local okD, d = pcall(function() return C_QuestLog.IsQuestFlaggedCompleted(id) end)
        if okD and d == true then return 2 end
        local okL, i = pcall(function() return C_QuestLog.GetLogIndexForQuestID(id) end)
        if okL and type(i) == "number" and i > 0 then return 1 end
        return 0
    end
    local function spot(m)
        if type(m) ~= "table" then return nil end
        local map, x, y = num(m.mapID), num(m.x), num(m.y)
        if not (map and x and y) then return nil end
        local s = { m = map, x = x, y = y, t = str(m.label) }
        if type(WC.zoneRect) == "function" and type(WC.mapToWorld) == "function" then
            local okR, r = pcall(WC.zoneRect, map)
            if okR and type(r) == "table" then
                local okW, wx, wy = pcall(WC.mapToWorld, r, x, y)
                if okW and num(wx) and num(wy) then s.c, s.wx, s.wy = r.continent, wx, wy end
            end
        end
        return s
    end
    -- q85: a game icon's file id from its path (0: none / not a game file)
    local function fileId(path)
        if type(path) ~= "string" or path == "" then return 0 end
        local ok, fid = pcall(GetFileIDFromPath, path)
        return (ok and num(fid) and fid > 0) and fid or 0
    end
    -- q85: an item's icon file id (the game's own: its instant info, then its icon call)
    local function itemIcon(id)
        local ok, _, _, _, _, icon = pcall(function() return C_Item.GetItemInfoInstant(id) end)
        if ok and num(icon) then return icon end
        if ok and type(icon) == "string" then return fileId(icon) end
        local ok2, ic = pcall(function() return C_Item.GetItemIconByID(id) end)
        if ok2 and num(ic) then return ic end
        local ok3, ic3 = pcall(GetItemIcon, id)
        if ok3 and num(ic3) then return ic3 end
        return 0
    end
    local function items(list, withSlot)
        local out = {}
        if type(list) ~= "table" then return out end
        for _, it in ipairs(list) do
            if #out >= (withSlot and M.L_MAX or M.R_MAX) then break end
            if type(it) == "table" and num(it[1]) then
                if withSlot then out[#out + 1] = { it[1], str(it[2]) or "", str(it[3]) or "", num(it[4]) or 1, itemIcon(it[1]) }
                else out[#out + 1] = { it[1], str(it[2]) or "", num(it[3]) or 1, itemIcon(it[1]) } end
            end
        end
        return out
    end
    -- q85: a texture path inside Interface\AddOns as "<folder>/<...>" (forward slashes, no extension); nil for anything else
    local function addonRel(path)
        if type(path) ~= "string" then return nil end
        local rest = path:gsub("/", "\\"):match("^[Ii][Nn][Tt][Ee][Rr][Ff][Aa][Cc][Ee]\\[Aa][Dd][Dd][Oo][Nn][Ss]\\(.+)$")
        if not rest or rest:find("%.%.") then return nil end
        rest = rest:gsub("\\", "/"):gsub("%.[Tt][Gg][Aa]$", ""):gsub("%.[Bb][Ll][Pp]$", "")
        return rest:sub(1, 200)
    end
    -- q85: the boss's portrait as the journal itself picks it (read only): its own icon (a game icon -> pic; a picture of its add-on ->
    -- portrait), its chest / recipe / trash marks (game icons), else its baked portrait of the boss's display id (the boss's, else its
    -- npc's: the journal's static table, then the display ids it saved for itself)
    local function portraitOf(n, bo)
        local npc = num(bo.npcID) or num(bo.portraitNpcID) or 0
        if type(bo.customIcon) == "string" then
            local rel = addonRel(bo.customIcon)
            if rel then return npc, rel, 0 end
            return npc, nil, fileId(bo.customIcon)
        end
        if bo.recipeTab then return npc, nil, fileId("Interface\\Icons\\INV_Scroll_05") end
        if bo.lootChest then return npc, nil, fileId("Interface\\Icons\\INV_Box_01") end
        if bo.trash then return npc, nil, fileId("Interface\\Icons\\INV_Misc_Bag_10") end
        if not n then return npc, nil, 0 end
        local baked = rawget(n, "BAKED_PORTRAITS")
        if type(baked) ~= "table" then return npc, nil, 0 end
        local cands = { num(bo.displayID) }
        if npc > 0 then
            local st = rawget(n, "STATIC_DISPLAY_IDS")
            if type(st) == "table" then cands[#cands + 1] = num(st[npc]) end
            local db = rawget(_G, "ForeverDungeonJournalDB")
            if type(db) == "table" and type(db.displayIDs) == "table" then cands[#cands + 1] = num(db.displayIDs[npc]) end
        end
        for i = 1, 3 do
            local did = cands[i]
            if did and baked[did] then
                local path
                local fn = rawget(n, "BakedPortraitPath")
                if type(fn) == "function" then local okP, p = pcall(fn, nil, did); if okP and type(p) == "string" then path = p end end
                if path then
                    -- the larger picture where the journal has one (its own "128" folder beside the base path)
                    if baked[did] == 2 and not path:find("\\128\\") then
                        local base = path:match("^(.*\\)[^\\]+$")
                        if base then path = base .. "128\\" .. did end
                    end
                    local rel = addonRel(path)
                    if rel then return npc, rel, 0 end
                end
            end
        end
        return npc, nil, 0
    end
    -- the dungeons in level order (then name), at most D_MAX
    local function dungeons(db)
        local list = {}
        for name, d in pairs(db) do
            if type(name) == "string" and type(d) == "table" then
                local lo, hi = range(d.level)
                list[#list + 1] = { name = name, d = d, lo = lo, hi = hi }
            end
        end
        table.sort(list, function(a, b) if a.lo ~= b.lo then return a.lo < b.lo end return a.name < b.name end)
        while #list > M.D_MAX do table.remove(list) end
        return list
    end
    -- the dungeon the player is in (the instance's name), else the first one their level fits
    local function current(list, plv)
        local okI, iname, itype = pcall(GetInstanceInfo)
        if okI and type(iname) == "string" and (itype == "party" or itype == "raid") then
            for k, e in ipairs(list) do if e.name == iname or e.name:lower() == iname:lower() then return k, "here" end end
        end
        for k, e in ipairs(list) do if plv > 0 and e.lo > 0 and plv >= e.lo and plv <= e.hi then return k, "level" end end
        return 0, ""
    end
    local function detail(set, k, e)
        local d = e.d
        local b = {}
        local okB, bosses = pcall(function() return d.bosses end)
        if okB and type(bosses) == "table" then
            local lvs = nil
            local n = ns()
            if n then local okL, bl = pcall(function() return n.BOSS_LEVELS end); if okL and type(bl) == "table" then lvs = bl[e.name] end end
            for _, bo in ipairs(bosses) do
                if #b >= M.B_MAX then break end
                if type(bo) == "table" and str(bo.name) then
                    local okP, npc, portrait, pic = pcall(portraitOf, n, bo)
                    if not okP then npc, portrait, pic = 0, nil, 0 end
                    b[#b + 1] = { str(bo.name), tonumber(type(lvs) == "table" and lvs[bo.name] or nil) or 0, items(bo.loot, true),
                                  npc or 0, portrait or "", pic or 0 }
                end
            end
        end
        local q = {}
        local okQ, quests = pcall(function() return d.quests end)
        if okQ and type(quests) == "table" then
            for _, qu in ipairs(quests) do
                if #q >= M.Q_MAX then break end
                if type(qu) == "table" and str(qu.name) then
                    q[#q + 1] = { num(qu.id) or 0, str(qu.name), num(qu.level) or 0, str(qu.objective) or "", questSt(qu.id),
                                  str(qu.faction) or "", items(qu.rewardItems, false), str(qu.rewards) or "", spot(qu.startMap) }
                end
            end
        end
        return { type = "djtd", v = QV, set = set, k = k, b = b, q = q }
    end
    local function stamp()
        if M.set == 0 then
            local okT, t = pcall(GetServerTime)
            if not (okT and type(t) == "number") then okT, t = pcall(time) end
            M.set = (okT and type(t) == "number") and (math.floor(t) % 1000000) * 1000 or 0
        end
        M.set = M.set + 1
        return M.set
    end
    local function sig(plv)
        local okI, iname = pcall(GetInstanceInfo)
        local n = 0
        pcall(function() n = #(C_QuestLog.GetAllCompletedQuestIDs() or {}) end)
        local logN = TN(function() return C_QuestLog.GetNumQuestLogEntries() end) or 0
        return table.concat({ tostring(okI and iname or ""), plv, n, logN }, "|")
    end
    local function sendAll(list)
        local gen = M.gen
        local k = 0
        local function step()
            if gen ~= M.gen then return end
            k = k + 1
            if not list[k] then M.at = GetTime(); if M.cur and M.cur > 0 then pcall(M.tips, M.cur) end; return end
            pcall(function() WC.send(list[k]); WC.push() end)
            C_Timer.After(0, step)
        end
        step()
    end
    -- the room wants the tab's documents
    function M.want()
        local n, db = ns()
        if not db then
            M.docs, M.order = nil, nil
            pcall(function() WC.send(WC.encode({ type = "djt", v = QV, ok = false })); WC.push() end)
            return "off"
        end
        local plv = TN(function() return UnitLevel("player") end) or 0
        local s = sig(plv)
        if M.docs and M.sig == s then
            if GetTime() - M.at < M.AGAIN_S then return "kept" end
            M.gen = M.gen + 1
            sendAll(M.docs)
            return "again"
        end
        M.gen = M.gen + 1
        local list = dungeons(db)
        local cur, why = current(list, plv)
        local set = stamp()
        local d = {}
        for _, e in ipairs(list) do
            local nb, nq = 0, 0
            pcall(function() nb = #(e.d.bosses or {}) end)
            pcall(function() nq = #(e.d.quests or {}) end)
            local icon = 0
            pcall(function() icon = fileId(e.d.icon) end)
            d[#d + 1] = { e.name, e.lo, e.hi, str(e.d.location) or "", nb, nq, icon }
        end
        local docs = { WC.encode({ type = "djt", v = QV, ok = true, set = set, n = #list, cur = cur, why = why, plv = plv, tabs = tabs(), d = d }) }
        -- the current dungeon's page first, then the rest in order
        local orderK = {}
        if cur > 0 then orderK[1] = cur end
        for k = 1, #list do if k ~= cur then orderK[#orderK + 1] = k end end
        for _, k in ipairs(orderK) do
            local okD, doc = pcall(detail, set, k, list[k])
            if okD and doc then docs[#docs + 1] = WC.encode(doc) end
        end
        M.docs, M.sig, M.order, M.cur = docs, s, list, cur
        sendAll(docs)
        return "build"
    end
    function M.shown() return M.want() end
    -- the item tooltips of dungeon [k] (its drops, then its quests' rewards), queued as the reward tooltips are (q63)
    function M.tips(k)
        local e = M.order and M.order[k]
        if not e then return false end
        local ids = {}
        pcall(function()
            for _, bo in ipairs(e.d.bosses or {}) do for _, it in ipairs(bo.loot or {}) do if num(it[1]) then ids[#ids + 1] = it[1] end end end
            for _, qu in ipairs(e.d.quests or {}) do for _, it in ipairs(qu.rewardItems or {}) do if num(it[1]) then ids[#ids + 1] = it[1] end end end
        end)
        local fresh = {}
        for _, id in ipairs(ids) do
            if not tipSeen[id] then
                if tipSeenN >= TIP_KEEP then tipSeen, tipSeenN = {}, 0 end
                tipSeen[id] = true; tipSeenN = tipSeenN + 1
                fresh[#fresh + 1] = id
            end
        end
        -- this dungeon's first: before anything already waiting
        for i = #fresh, 1, -1 do table.insert(tipWant, 1, fresh[i]) end
        if #tipWant > 0 and not tipRunning then tipRunning = true; C_Timer.After(0.2, tipTick) end
        return true
    end
    M.reset = function() M.set, M.at, M.sig, M.docs, M.order, M.cur = 0, -1000, nil, nil, nil, nil; M.gen = M.gen + 1 end
    return M
end)()

SLASH_WCQ1 = "/wcq"
SlashCmdList["WCQ"] = function(arg)
    arg = (arg or ""):lower():gsub("^%s+", ""):gsub("%s+$", "")
    local cmd, rest = arg:match("^(%S*)%s*(.*)$")
    local id = tonumber(rest)
    if cmd == nil or cmd == "" then
        emitQuests(true); WC.push()
        local doc = WC.collectQuests()
        say("quests " .. QV .. ": " .. tostring(doc.n) .. " in log, focus " ..
            tostring(doc.focus or "none") .. ", text " .. doc.descMode ..
            ", secret " .. doc.sec.secret .. ", threw " .. doc.sec.threw)
        return
    end
    local op = OPS[cmd]
    if not op then say("/wcq [track <id> | untrack | watch <id> | unwatch <id> | abandon <id>]") return end
    op(id)
end
