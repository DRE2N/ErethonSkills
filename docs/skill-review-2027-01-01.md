# Critical review of all skills, 1 January 2027

Mechanics and looks of all nine disciplines. Three independent reviews of the code, plus the shared rules. **Nobody has played this
version.** What is called verified was read in code. Scores, feel and all proposed numbers are judgement and need a playtest.
Damage assumes the level 20 PvP profile of `server/plugins/docs/balance.yml` (1800 health, 220 attack) and that everything hits, without crits.
Whether real gear reaches that profile was not checked. The proposals are implemented since 2027-01-02, with changes: no pauses for Bladeweaver, existing effects instead of special rules, and weapons with their own speed and reach. Not played yet.

Scores are from 1 to 10: Use (fun to press), Against (fair and readable for the enemy), Fantasy, Visuals.

## Shared rules

1. **A dodge does not stop pulls, knockbacks and launches.** `Spellbook.push` only asks the rules of `Hostility`, and no rule knows about dodging.
   Change: harmful pushes spare whoever is dodging. Pulls and pushes of allies and of the own skills still work. (S)
2. **Skill dodges have no limit.** `DodgeState.evadeBySkill` gives the full 12 ticks each time. (S)
3. **Control immunity covers stun and fear only.** Nothing limits how long pulls, launches and slows follow each other. Change: after about 2 s of
   being moved by enemies, the next pushes on that player lose half their strength for 3 s. (M)
4. **No way out of a stun.** Player stuns are short today (4 to 16 ticks), so this is not urgent. It is if longer ones are added. (M)
5. **The windup of all ultimates looks and sounds the same.** 10 ticks, one gold ring. Change: colour, sign and sound of the discipline. (M)
6. **An ultimate that finds no target still costs 60 s.** (S)
7. **Areas hit through walls.** (S-M)
8. **Damage over time counts as a hit for perfect blocks** (sword and Shield of Faith). (S)

## Our own visuals, critically

- **Wave of Healing** is drawn 20% narrower than it heals. That was our change, and it breaks the rule that the picture shows the real area. Full width again, lower instead. (S)
- **Marks that matter are too small:** third hit of the Cutthroat, Blood Craze. Larger before they get brighter. (S)
- **Judgement of God** reads pink in the preview. It should be deep red and gold. Check in game first. (S)
- **Fire wall of Verdict** has a blurred lower edge that looks like a strip. (S)
- **Slam of the demon** is many thin red lines at once. Fewer and thicker cracks would read better from afar. (S)
- **Demon form** depends on the fire around the body. If it looks weak in game, small horns alone are not enough.
- **Hidden effects:** the immunity of Light of Purification and the ready rescue of Aegis are not shown at all. (S-M)

**Models:** nothing placed, thrown or summoned lacks one. The only candidate is the demon form, with two small shoulder spikes next to the horns,
and only if it looks too weak in game. All dashes stay without.

---

# Warrior review: Bladeweaver, Vanguard, Swordstorm

Read from code and config only. Nothing was played. "Verified" means read in code. Scores, feel and looks are judgement.
Numbers use the reference fight: 1800 health, 220 attack, coefficient 1.0 = about 190 damage. 20 ticks = 1 s.
Paths are relative to `C:/Dev/Erethon-Workspace/sources/ErethonSkills/SpellbookSpells/src/main/java/de/erethon/spellbook/` unless another one is given. Sizes: S < 1 h, M half a day, L more.

## Scores

| Skill | Use | Against | Fantasy | Visuals |
| --- | --- | --- | --- | --- |
| **Bladeweaver** basic + Blade Whirl | 8 | 5 | 9 | 8 |
| Blade Step (right-click) | 8 | 6 | 9 | 8 |
| Blade Dash | 8 | 4 | 9 | 8 |
| Blade Slash | 6 | 6 | 7 | 7 |
| Blade Chains | 9 | 7 | 9 | 8 |
| Blade Gate | 9 | 4 | 10 | 9 |
| Weave (ultimate) | 8 | 6 | 9 | 9 |
| **Vanguard** basic + Momentum | 6 | 7 | 6 | 7 |
| Shield (right-click) | 8 | 7 | 8 | 7 |
| Shield Breaker | 7 | 7 | 8 | 8 |
| Sweeping Cleave | 5 | 6 | 7 | 8 |
| Executioner's Swing | 9 | 8 | 9 | 9 |
| Groundbreaker (ultimate) | 5 | 8 | 5 | 8 |
| **Swordstorm** basic | 8 | 5 | 9 | 7 |
| Sword block (right-click) | 8 | 6 | 8 | 8 |
| Charging Slash | 6 | 6 | 7 | 7 |
| Fishing Hook | 9 | 7 | 8 | 8 |
| Rising Cut | 8 | 3 | 9 | 8 |
| Adrenaline Rush (ultimate) | 8 | 6 | 9 | 8 |

---

# Bladeweaver

### Basic attack and Blade Whirl: 8 / 5 / 9 / 8
- Skill, hit, skill, hit is rewarded (next hit within 40 ticks of a skill: x1.25 and 4% health). Right idea, keep it.
- Whirl is a real choice after a Step (Whirl or demon blade) and hits at ticks 0, 6 and 10.
- The problem is the price: 3.6 coefficient = about 684 damage, 38% of a player, for one left click after a Step that has 2 charges. It is also melee range without aim (radius 4).
- The first turn lands on tick 0. The victim sees the Step, and that is the only warning. The third turn at tick 10 is dodgeable, the first is not.
- It heals on top. Losing 38% while the enemy goes up is what the victim will complain about.
- **Change (S):** 3.6 to 2.6 against players, with the weight on the last turn (0.5 / 0.6 / 1.5), so the part that can be dodged is the part that matters.

### Blade Step: 8 / 6 / 9 / 8
- Follows the movement keys and keeps momentum. Good. Step to a marked enemy through the Gate is the best movement in the three kits.
- Protection is 6 ticks out of a longer cast. It is not full protection, and a second quick Step can lose it (bugs 3 and 4). A skill whose text promises safety must keep that promise.
- Against: 2 charges plus 2 dodges make four escapes. Acceptable only if its damage needs commitment, which it does not today.
- No model. Portals at the edges are right.
- **Change (S):** fix the shared modifier. Really cancel damage for those 6 ticks, or change the text.

### Blade Dash: 8 / 4 / 9 / 8
- Dash, launch, rise, slam is the signature combo and it is good. The steering only toward airborne targets is a fine skill reward.
- 1.4 blocks per tick over 8 blocks: at most about 6 ticks from press to hit, with no draw before it. Nobody reacts to that. They can only guess.
- 2.6 + 1.82 for the slam on a 6 s cooldown is too much for one button.
- Presses during the dash and in the first 4 air ticks are swallowed and the buffer is cleared, so an eager slam press is lost. That feels like a broken key.
- **Change (S):** 3 ticks of visible draw on the ground, none when it chains on an airborne target (the combo stays fast, the opener becomes readable). Keep an early slam press and run it at tick 4.

### Blade Slash: 6 / 6 / 7 / 7
- 2.2 (418 damage, 23%), piercing, 20 blocks, every 4 s. For a melee this is the best poke in the class, and the correct way to play a retreating enemy is to throw it on cooldown. That is not the Magik fantasy.
- At long range it is fair: 13 ticks of flight. Point blank it is instant.
- "Carries airborne targets" and "-1 s on Step per hit" are good jobs for it.
- **Change (S):** 1.5 base, 2.2 on airborne or off-balance targets. Then it is a combo part, not a poke.

### Blade Chains: 9 / 7 / 9 / 8
- The best designed skill of the class. Where you look on the recast decides where they go, crash = off balance, and the demon blade version has an honest 14-tick telegraph.
- Counter that works in code: after the pull the victim has about 5 free ticks, so a dodge about 2 ticks into the pull avoids the blade.
- Not intuitive: a dodge does not break the pull, it only prevents damage. Victims will call this a bug.
- Minor: range and sight are checked on the press only, the bite comes 4 ticks later (`spells/warrior/bladeweaver/BladeChains.java:230-241`).
- Leave it. **Optional (S):** check range and sight again at the bite.

### Blade Gate: 9 / 4 / 10 / 9
- Stick blades, hear the count climb, tear them all out: the best great play in the three disciplines, with a real "now or one more" decision.
- Against, it breaks its own fairness: the tear has no range or sight check and no warning (bug 7). An enemy who did everything right, ran 40 blocks and is behind a wall, still takes up to 485 damage (557 off balance) and a drag.
- Blades stuck in a body are physical things. Models are right here. Keep them small, six on a player can already hide the silhouette.
- **Change (M):** tear works within 16 blocks and with sight. The blades shake and light up for 5 ticks before they leave. Out of range they fall out. That gives the victim two answers: leave, or dodge the pull.

### Weave: 8 / 6 / 9 / 9
- 10 s of visibly being more, and the slam ends it. Clear, loud, right.
- The slam deals 1000 to 1476 (55-82% of a player). From the middle it cannot be walked out of: about 3.4 blocks in 12 ticks against radius 5. So it is a dodge check, or dead. No falloff, so the edge hurts as much as the centre.
- **Change (S):** full damage within 2.5 blocks, down to 50% at the edge. Aim is rewarded and running helps.

### As a discipline
- **Loop 1v1:** Step in, Whirl, hit, Dash, slam, hit, Slash, leave with the second Step. Gate and Chains for the kill.
- **Group:** very good with Chains (up to 6) and the Gate. **Dungeon:** self healing makes it comfortable.
- **Great play:** chains on three, drag them together, demon blade, tear.
- **Every button has a job:** yes. Slash has too good a second one.
- **Control time on one player:** 0 hard control, but displaced or in the air nearly all the time. Pull, launch and slow do not count for control immunity, so the victim never gets the relief the system promises.
- **Resource:** energy only fills the ultimate. Fine, the kit has enough to think about.
- **Kill time (verified coefficients):** Whirl 3.6 + Dash 2.6 + slam 2.1 (off balance) + Slash 2.2 = 10.5, about 1995 damage. That is more than 1800, in about 1.5-2 s, without Chains, Gate, basic hits or ultimate. Everything together is about 17-18, or 3300.
- **Weakness:** there is none worth the name. Every skill has castTicks 0 and no recovery. Magik is high risk: her swings commit her. Here a missed combo costs only cooldowns, and both Steps may still be left.
- **The one big change (M):** about 6 ticks between two damage skills (the press is buffered, movement skills stay free). With the coefficients above, a full combo takes 3-4 s and has gaps to dodge, block or hit back in.

---

# Vanguard

### Basic attack and Momentum: 6 / 7 / 6 / 7
- Waiting for the chime and hitting x1.2 is right for 1.9 PvP. Jump crit at about 340 is a good moment.
- **It is probably not slow at all (bug 9).** In code every equipment weapon swings at the same speed: full charge every 10 ticks. A vanilla axe needs 20-25. Axe, greatsword and dagger only differ by damage and traits. If this is what happens in game, the timed heavy swing of this discipline does not exist, and 227 per half second (about 454/s) is as much as Swordstorm does with fast clicks.
- Momentum (20 per full hit) is a simple, honest resource: only good timing fills it.
- **Change (S):** give the Vanguard `attack_speed: -2.9` (about 18 ticks) and raise its hit in return (x1.2 to about x1.7). Fewer and heavier hits. Check the value in game first.

### Shield: 8 / 7 / 8 / 7
- -60% from the front, 6-tick perfect window that throws the attacker off balance. The mind game is there and the 10-tick rest stops spam.
- Against: holding it has no cost. Only another axe or Shield Breaker opens it. Everyone else has to walk around it, which 180 degrees of cover makes hard in 1v1.
- **Optional (S):** each blocked hit past the third within 3 s gives 5% less, back after 2 s without a hit. Otherwise leave it.

### Shield Breaker: 7 / 7 / 8 / 8
- 6 ticks of windup, direction fixed on the press, axe stuck for 30 ticks on a miss. This is how commitment should look. Copy it to others.
- The reward (stun 16 ticks + off balance) only comes against a guard, which is a good read.
- It fails against exactly the other blocking discipline (bug 1).
- **Change (S):** fix bug 1.

### Sweeping Cleave: 5 / 6 / 7 / 8
- 2 + 4 ticks, wide, readable. The problem is the throw: with a single target it sends them about 1.16 blocks per tick sideways (`spells/warrior/vanguard/SweepingCleave.java:207-210`).
- So in 1v1 a discipline without a gap closer throws its only target away, and the back swing (0.6, 5 blocks) mostly misses. The skill works against its user.
- In a group it is good, and with the slabs of Groundbreaker it is great.
- **Change (S):** the first swing pushes at most 0.35 and keeps them in reach. Only the back swing throws. The recast becomes a decision: stay on them, or clear space.

### Executioner's Swing: 9 / 8 / 9 / 9
- The best skill of this discipline. Three audible steps, an exact window of 6 ticks, hold to feint, punish the early dodge. Aim and range count at the hit, a stun ends it.
- Counter works: 18+ ticks of warning, a dodge in the 2 ticks of the fall, distance, or a stun.
- Two dents. (a) Against players Momentum alone fills the cap of x1.8 at 60 (`spells/warrior/vanguard/ExecutionersSwing.java:259-260`). Missing health then means nothing, so it is a full-health opener instead of an execution. (b) A quick tap after 3 ticks deals 62.5% (`:216`): up to 428 damage 5 ticks after the press. That dodges the whole idea.
- Other skills and basic hits are not blocked while the axe is up. Shield Breaker during the lift shows two axes. Decide whether that is intended.
- **Change (S):** Momentum gives at most +0.4, missing health the rest. No hit before the first step (6 ticks), with about 40% there.

### Groundbreaker: 5 / 8 / 5 / 8
- 30 ticks of warning for 342 damage (19%) and a 4-tick stun. That is fair, and weak. An ultimate that an enemy can ignore is worse than an unfair one for the player who saved for it.
- The text says everyone is thrown up. Players are not (bug 5), so nobody is airborne for a follow-up.
- The 6 slabs are a real placed thing, so models are right. Cleaving them at someone is the best idea in the kit.
- **Change (S-M):** really launch players (vertical 0.4-0.45, counted as launched), 2.6 instead of 1.8 against players, and let the 10 ticks of ultimate windup count, so 20 ticks in total.

### As a discipline
- **Loop 1v1:** charged hit, block, charged hit, Shield Breaker on the guard, lift, wait for the dodge, drop. Good and simple.
- **Group:** front line with Cleave and slabs, fine. **Dungeon:** works, the perfect block carries it.
- **Great play:** holding the axe until the dodge is gone, then the exact drop: 2.0 x 1.8 x 1.3 = 889 damage (49%), 1022 off balance.
- **Weakness:** being kited. Nothing holds a target except 20% slow. That is a fair weakness for plate, but Cleave must not make it worse. No new skill needed.
- **Control on one player:** 16 ticks of stun at most, +4 from the ultimate. Fine.
- **Kill time:** about 5-6 s with a slow axe. At the speed in the code (bug 9) about 3-4 s. The victim can answer all of it.

---

# Swordstorm

### Basic attack: 8 / 5 / 9 / 7
- Full damage on every click from 3 ticks, limited by 8 ticks of target immunity. Count to three, fall for crits. This is 1.8, leave the structure.
- About 475-500/s on the ground and far more with jump crits: a player dies in 3.6 s, or about 2.3 s with perfect crits, without any skill. High, but the attacker has to stay in reach all the time. Watch it, do not change it blindly.

### Sword block: 8 / 6 / 8 / 8
- Half damage, perfect 5 ticks, three storm cuts as reward. Good rhythm between attack and defence.
- It also parries bleeding (bug 2) and can beat Shield Breaker (bug 1). Both take the answer away from the enemy.
- **Change (S):** fix both.

### Charging Slash: 6 / 6 / 7 / 7
- The gap closer that refunds itself by hitting. Sprinting first (1.2 to 2.0) is a good 1.8 habit to reward.
- Impact is LIGHT or MEDIUM, so no hit stop, and it ends behind the enemy. The user has to turn 180 degrees after each use and sees nothing of the hit. It has speed but no weight.
- From standing it goes 4.5 blocks in about 4 ticks: unreadable, but 228 damage is bearable. The sprint version at 380 is announced by the sprint.
- A dash needs no model, right as it is.
- **Change (S):** with exactly one enemy hit by the sprint version, stop 1 block in front of them instead of behind, unless sneak is held. Use HEAVY impact there.

### Fishing Hook: 9 / 7 / 8 / 8
- One throw, three outcomes by where you look, plus reeling yourself in. Aim counts, 10 blocks are short enough. The thrown hook is a real object, so the model is right.
- Leave it. Text fix only (bug 11).

### Rising Cut: 8 / 3 / 9 / 8
- Great for the user: up with them, four strong hits, slam.
- The worst skill of the three disciplines to play against: 0 ticks of windup, 30 degrees of aim help at 4.5 blocks, interrupt and 10 ticks of silence, so the press is the hit.
- Then 209 + three to four hits of about 380 + slam 144 = **1493 to 1873 damage in about 25-32 ticks**. That is full health to dead from one button.
- In code the victim can dodge in the air. That is one answer, and only if a charge is left.
- Text and code disagree: four hits are promised "in the air", players are held by two (bug 10).
- **Change (S-M):** 4 ticks of visible low stance before it. Against players x1.25 instead of x1.5-2.0, and two hits, then the slam. About 209 + 2 x 285 + 144 = 920, or 51%. Still the best moment of the kit.

### Adrenaline Rush: 8 / 6 / 9 / 8
- Six light cuts and a big seventh, refilled by staying on the enemy. The rhythm is audible and the enemy can walk away from it. 7 s is short enough.
- No change to the mechanics. Text only (bug 6).

### As a discipline
- **Loop 1v1:** hook or dash in, combo, block the answer, Rising Cut at 40 Rage. Fun and simple.
- **Group:** weak without the ultimate, as intended for a duellist. **Dungeon:** fine.
- **Great play:** perfect block, storm cuts, Rising Cut, slam.
- **Resource:** Rage is good: every hit pays, missing costs the combo.
- **Weakness:** range and slows, and the enemy who keeps their dodge. The last one is the only thing between them and Rising Cut.
- **Control on one player:** no stun. 10 ticks of silence and about 1.5 s in the air.
- **Traits:** Storm Run (three dashes) makes the overshoot of Charging Slash a feature, so a changed stop should only count without it. Blade Counter and Planted Blade make defence more active, good. None of them gives the enemy an answer to Rising Cut.

---

# Verified bugs and wrong texts

1. **Shield Breaker against the sword block.** The guard is opened first, the damage comes right after (`spells/warrior/vanguard/ShieldBreaker.java:115-116`). `Blocking.onDamage` only asks `currentlyBlocking` (`Blocking.java`, from line 141), which is still set: `clearActiveItem()` calls `stopUsingItem()`, and that does not fire the event `Blocking` waits for (Papyrus `LivingEntity.java:4666-4680`), so the block ends in its next tick. The damage is halved, or in the first 5 ticks counts as a perfect parry that throws the Vanguard off balance. Also, `VanguardBaseSpell.java:80-85` sets a cooldown only for a shield, so a sword can block again at once although the text says 5 s.
2. **The sword parries bleeding.** `Blocking.java:141` does not ask where damage comes from, and `BleedingEffect.java:42-44` deals it with its caster. Ticks from the front are halved or give a free perfect block. The Vanguard has the check (`VanguardBasicAttack.java:173`).
3. **The second Blade Step loses its protection.** Both casts share one modifier key. The end of the first one removes it from the second (`BladeStep.java:39, 61, 192, 209-224`).
4. **Blade Step: "nothing can hurt you" is not true.** +9999 resistance still lets about 9% through, and pulls and control work (`BladeStep.java:209-217`).
5. **Groundbreaker does not throw players up.** The push is only for non-players (`WarStomp.java:190-192`), and the impact straight up gives none (`Reactions.java:76-77`). "After 1 s" is 1.5 s with the ultimate windup.
6. **Ultimates say 45 s, but wait at least 60 s.** Groundbreaker and Adrenaline Rush: `ultimate.cooldownSeconds` in `server/plugins/Hecate/combat.yml`, used in Hecate `CharacterCastingManager.java:311`.
7. **The Gate tear ignores range and sight** (`BladeGate.java:231-272`).
8. **Executioner's cap makes missing health meaningless at 60 Momentum** against players (`ExecutionersSwing.java:259-260`).
9. **All equipment weapons attack at the same speed (read in code, check once in game).** `HItemStack.rebuildAttributes` (Hephaestus `items/HItemStack.java:889-952`) builds the attribute list from base attributes and upgrades only and replaces the one of the item. The vanilla -3.1 of an axe and -2.4 of a sword are gone, and no base attribute brings them back. What is left is 4.0 with `attack_speed: -2` of the traitline (`WarriorVanguard.yml:50`, same in the other eight): 2.0, or 10 ticks for everything.
10. **Rising Cut promises four hits in the air**, players are held by two (`combat/Openings.java:77-78`).
11. **Fishing Hook "stops mobs for 1 s"**: it is the normal 20% slow (`Harpoon.java:218`, `effects/Slow.yml`).
12. **Dead setting:** `slowStacks: 2` in `ShieldBreaker.yml`, as Slow has one stack at most.

# The most important changes, in order

1. Rising Cut: 4 ticks of stance, x1.25 and two hits against players (S-M).
2. Bladeweaver: 6 ticks between damage skills, draw on Dash, lower player coefficients for Whirl, Dash and Slash (M).
3. Gate tear: 16 blocks, sight, 5 ticks of warning (M).
4. Vanguard feels heavy: real axe speed with heavier hits (after a check in game), Cleave keeps its target, Executioner needs missing health (S each).
5. Groundbreaker launches players and hits for 2.6 in 20 ticks (S-M).

Bugs 1-4 are S each and can go in first.

# Leave as it is

Executioner's rhythm and feint. Perfect blocks and off balance. Hook direction by view. Chains with the aim on the recast. The audible count of the Gate. Step along the movement keys. The cut rhythm of Adrenaline Rush. Models only for blades in bodies, the thrown hook, the falling greatsword and the slabs.

# Unsure

- Attack speed in game (bug 9). The kill times of Vanguard depend on it.
- Exact air time of a launched player. The number of Rising Cut hits that fit is an estimate.
- How crowded Gate, Whirl and Chains look together. From code it is a lot around one body.
- All feel and looks. Nobody has played this version.

---

# Paladin: Guardian, Inquisitor, Hierophant

Read from code, not played. "Verified" means read in the source. Everything about feel, and every proposed number, is judgement.

Reference for all arithmetic: level 20 PvP profile in `server/plugins/docs/balance.yml` (1800 health, advantage 220, resistance 160). Coefficient 1.0 is about 190 damage. Crits are left out.
Java paths are relative to `C:/Dev/Erethon-Workspace/sources/ErethonSkills/SpellbookSpells/src/main/java/de/erethon/spellbook/`.

## Scores

| Skill | Use | Against | Fantasy | Visuals |
|---|---|---|---|---|
| **Guardian** basic attack | 7 | 8 | 7 | 7 |
| Shield of Faith (right-click) | 9 | 7 | 9 | 8 |
| Wave of Healing | 8 | 8 | 8 | 8 |
| Light of Purification | 6 | 4 | 7 | 7 |
| Shout of Resolve | 8 | 7 | 9 | 7 |
| Bastion of Resolve | 7 | 6 | 9 | 9 |
| Aegis of Divinity | 7 | 7 | 9 | 8 |
| **Inquisitor** basic attack | 8 | 8 | 8 | 8 |
| Condemn (right-click) | 9 | 3 | 9 | 7 |
| Spear Thrust | 8 | 4 | 8 | 7 |
| Holy Smite | 8 | 4 | 9 | 8 |
| Purging Strike | 7 | 5 | 8 | 7 |
| Holy Fire | 7 | 6 | 8 | 7 |
| Judgement of God | 8 | 8 | 10 | 9 |
| **Hierophant** basic attack | 7 | 7 | 7 | 7 |
| Kindle (right-click) | 9 | 6 | 9 | 7 |
| Wrathful Burst | 6 | 4 | 7 | 7 |
| Chain of Purification | 9 | 7 | 8 | 8 |
| Hierophant's Verdict | 9 | 6 | 9 | 8 |
| Celestial Barrier | 6 | 4 | 8 | 8 |
| Avatar of Wrath | 9 | 6 | 10 | 8 |

Visual scores judge intent, size, telegraph and hit area as the code defines them. They say nothing about how it looks in game.

---

## Finding that outranks the single skills: protection does not grow with gear

`Spellbook.byHealth` scales every heal and shield with the BASE value of max health (`Spellbook.java:405-412`). Hecate sets that base from the class curve (`Hecate/.../casting/CharacterCastingManager.java:1046-1051`). For a Paladin it is 71.4 x 1.2 x (1 + 0.028 x 19)^1.15 = **about 140 at level 20** (`server/plugins/Hecate/classes/Paladin.yml`). Gear and orbs are added as modifiers and do not count. Healing power is also clamped at 100 in all these skills, while the reference gear has 220.

Damage does grow with gear. Against the level 20 profile:

| Protection | Amount | Share of 1800 |
|---|---|---|
| Bastion pool: (60 + 32) x 1.4 | 129 | 7%, less than one coefficient-1.0 hit |
| Shout guard, per ally: (25 + 12.8) x 1.4 | 53 | 3% |
| Barrier pool: (24 + 6.4) x 1.4 | 43 | 2% |
| Barrier pool, kindled | 62 | 3% |
| Wave, per pass, before the PvP reduction | 134 | 7% |
| Light heal, PvP | 34 | 2% |
| Aegis heal | up to 140 | 8% |

- Bastion and Barrier break on the first real hit. The caps of 70% and 40% of max health are never reached.
- The cracks, falling feathers and shrinking plates show a fight between damage and shield that does not take place.
- With little gear (health close to 140) the same numbers are sensible. The problem grows with gear, so it is easy to miss in a test without gear.
- The comment in the code says the base value is intended. I think the intent was fine and the consequence was not seen.

**Change (M, all disciplines with heals or shields):** scale with `base + 0.3 x (max - base)`, about 640 in the reference profile. Bastion becomes about 590 (three hits) and Wave about 400 after the PvP reduction. Shout becomes about 240 and Light about 155. Barrier stays too small at about 195, so raise its `baseAbsorb` from 24 to 50, which gives about 360 (two hits). Go through the other `byHealth` users once afterwards.

How much health real level 20 gear gives was not checked against an actual character. The 1800 is the project's own profile.

---

## Guardian

### Basic attack
Every third hit is a shield blow with a small self heal, a star and more impact. It gives a rhythm and a reason to stay on the target. Fair to face. **Leave it.**

### Shield of Faith
Best button of the discipline. The first 8 ticks are a perfect block: no damage, attacker off balance and pushed, three stars, shield ready again. After that it blocks 65% from the front for up to 60 ticks. Release is a 3-block charge with a 5-tick windup.
- Use: a real read with a loud reward, and the reward is another chance to do it again. This is the level the game wants.
- Against: bait the 8 ticks, walk around it, or attack after the release. All three work in code.
- Frustrating part: the perfect block also answers damage over time. `ShieldOfFaith.onDamage:186` does not ask what hit. A Burning tick from an enemy in front gives a perfect block nobody earned.
- A perfect block against somebody more than 6 blocks away sends an instant hit back to whoever is in the crosshair, up to 28 blocks. No travel time, so no answer.
- Tooltip shows 0 for the bash. The yml has no `coefficients`, the code falls back to 1.0. "(12-32)" is stale and `counterDamage` unused.

**Changes:** ignore periodic damage for perfect blocks and stars (S). Let the returned shot fly at about 2.5 blocks per tick (S-M). Fix the tooltip (S).

### Wave of Healing
Thrown shields heal on the way out and back. Catching them (6 ticks early, 4 late) gives speed and a faster rethrow, up to three throws. Active, visible to the healed, and enemies can stand in the way or interrupt the rhythm. A support skill with a skill ceiling is rare, **keep it exactly like this**.
- It silently takes up to 40 extra Devotion for only +0.15 raw healing each. 40 Devotion buy about 8 health before gear scaling. That is a trap, because Aegis needs 100.

**Change:** remove the automatic extra cost, or make it 0.5 per point and only while sneaking (S).

### Light of Purification
A 3-tick slam in 5 blocks: heal, two cleanses, small damage, interrupts windups. Good emergency button, little decision.
- Hidden: every ally gets "Resistance" for 40 ticks (`LightOfPurification.java:167`). That effect refuses every negative effect, including stun, Judgement and Burning, and lowers damage by 20%. Neither the tooltip nor anything in the world says so.
- For the enemy this is the worst kind of counter: their stun fails and they cannot know why.

**Changes:** shorten it to 20 ticks, put it in the tooltip and show it as a thin gold outline plane on the ally for exactly that time (S-M). Tooltip damage and heal use the wrong placeholders: 8/9 and 12 should be 11/12 and 15 (S).

### Shout of Resolve
Leap up to 16 blocks to an ally, land, and take over 70% of each hit for the group from a pool. The best "I am here" moment in the game for a tank. The landing is telegraphed, a stun ends the leap, and the plate shows what is left. Good.
- The pool is currently about 53 health, see above.
- The plate does not shrink at first, because the full size is computed without the toughness part (`ShoutOfResolve.java:253` against `:222`).

**Change:** store the starting pool and use it for the size (S).

### Bastion of Resolve
Plant a place, hold it, then throw everything it swallowed forward as a wall. Clear story, clear silhouette, cracks tell both sides how long it lasts. A model is right here, because it is a placed thing.
- Breaking it sets off a burst of 4.5 blocks in the same tick as the breaking hit. Melee attackers get punished for the correct answer without warning.
- It absorbs 100%, also from an enemy standing inside. That is acceptable once the pool is honest and visible.

**Change:** on breaking, 7 ticks of bright cracks with the circle in the warning colour, then the burst (S).

### Aegis of Divinity
Throws enemies out, stops all shots, saves one ally from death, and ends in a blast that grew with everything it stopped. Large, rare, and worth its size. Enemies can walk back in and fight, since it does not reduce melee or skill damage. The wheel dropping over 9 ticks announces the blast. Good counterplay.
- The save is the strongest moment and the enemy should know it is still there.
- Tooltip: the blast for players uses placeholder 14 (the heal) and the heal uses 13. Should be 15 and 14.

**Changes:** keep one bright sign at the centre until the rescue is used, then let it break (S). Tooltip (S).

### Guardian as a whole
- **1v1:** block, star, bash, repeat. Interesting because of the parry. Finisher bash is about 350, so nobody dies quickly, which is right.
- **Group:** Shout in, Bastion, Wave through the friends, wall out. Every button has a job.
- **Great play:** perfect block a finisher, leap to the dying healer, catch the wave there.
- **Weakness:** flanks, baited blocks, Devotion. It only comes from fighting: passive regeneration is at most 0.25 per second. Good.
- **Kill time:** not a killer. About 350 per full shield cycle plus basics. I did not work out a full kill time.
- **Support quality:** active and visible. Plates, stars and a sound per helped ally all exist. Only the numbers let it down.

---

## Inquisitor

### Basic attack
One Judgement per hit, two with the tip of the spear, three at most. The sign above the head tells both sides. Spacing is the skill. **Leave it**, apart from one thing: a full target does not get its time refreshed (`InquisitorBaseSpell.java:51-52`), so the stacks end after 160 ticks even while you keep hitting. Refresh the time (S).

### Condemn
Throw your spear, call it back through them, catch it, spin. Excellent toy, and visibly your own weapon.
- **Broken:** every catch clears the cooldown (`Condemn.java:335`). No cost, no limit. Close to a target one loop takes about 20 ticks for 0.9 + 0.9 + 0.7 = 2.5, about 475, with Judgement about 570. That is a full health bar in 3 to 4 seconds from one button, and it fills Judgement alone.
- Against: the throw is fast (2.2 per tick), readable only from a distance. The return can be sidestepped. Up close there is nothing to read.
- While the spear is gone, I found nothing in Condemn that empties the hand. Not checked in the shared weapon code.

**Changes:** a catch shortens the cooldown to 3 s, not to zero (S). The spin only damages when the recall flew at least 5 blocks, so the trick rewards distance (S).

### Spear Thrust
Crisp: hits at tick 1, and a tip hit gives the next thrust for free, up to three. Great to use.
- Against: three thrusts, 359 + 269 + about 310, can land within a few ticks of each other. Nobody can answer the second, although the chain is exactly where an answer would be interesting.
- The automatic step keeps the right distance for the user, which removes part of the skill and part of the answer.

**Change:** at least 7 ticks between thrusts, the third with a visible 5-tick draw (S). Keep the first instant.

### Holy Smite
A hammer from the sky that gets bigger and slower with Judgement. Spending three feels like a verdict.
- At three stacks 2.1 x 2.05 x 1.2 is about 980, plus Burning. More than half a health bar.
- It falls for 8 ticks and follows until 3 ticks before the end. Leaving a 2.5-block circle in 3 ticks is impossible on foot. Only dodge or block work, and with normal reaction time even those are tight.
- It is paid twice: +35% per stack and +20% magic damage from the same Judgement.

**Changes:** at three stacks 12 ticks, fixed 6 ticks before landing (S). At 0-1 stacks stay quick. Tell players in the tooltip that Judgement raises magic damage taken by 20%, or remove that part (S).

### Purging Strike
The punish button: hit somebody who is casting for full Judgement, off balance and silence. Good idea and good reward.
- The target is locked at the press and hit 2 ticks later. Against a caster that is fine, since the windup was the opening. Against everybody else it is a free 1.6 with a pull.
- It fails correctly against a dodge or when the target gets away.

**Change:** 1.2 without a cast and 1.9 with one (S). The reward belongs to the read.

### Holy Fire
A crown with eight thorns that light up as you judge, then you throw it. Lovely progress display, readable for enemies.
- The damaging area is shown as a friendly aura without the warning colour (`HolyFire.java:104`).
- The throw is homing and still follows during the 5-tick close.

**Changes:** warning colour for enemies (S). Stop following once it starts to close (S).

### Judgement of God
Chains, a slow pull, 50 ticks or an early recast with a 15-tick fall, and a way out by tearing the chain. Everybody understands it, everybody can react, and it still looks terrifying. **The model for how an ultimate should work here. Leave it.**

### Inquisitor as a whole
- **1v1 kill time:** three thrusts about 940, Smite about 980, Burning up to 570 is about 2490 against 1800. That takes roughly 20 to 30 ticks. The only readable part is the 8-tick hammer. Too fast, and no conversation.
- With the changes above the same combo takes about 45 ticks and has two clear answers.
- **Great play:** interrupt a cast, tip, tip, hammer.
- **Weakness:** staying inside the tip distance, or forcing it to miss. Good, once Condemn no longer wins up close.
- **Resource:** simple, visible, shared knowledge. But it is stored without an owner, so a second Inquisitor can spend yours. Fine in groups as teamwork, should be a decision, not an accident.
- No energy cost at all, so cooldowns are the only brake. That is why the Condemn reset matters so much.

---

## Hierophant

### Basic attack
8 Wrath, 16 with the blade. Three blade hits set the enemy on fire. Good spacing game with a different distance than the spear. The counter for the three hits has no time limit and does not care who was hit. Reset it after 60 ticks or on a new target (S).

### Kindle
Pay 40 Wrath, and the next skill, or even the one already running, burns. **The best resource idea of the three**, because the question is always which skill. Half comes back if unused.
- Against: the burning blade is visible. Kindling in the middle of a windup is not, see Verdict.

**Change:** only the one under Verdict.

### Wrathful Burst
Draws enemies in and bursts. After a Chain it launches instead.
- The yml sets 3 ticks (`delayTicks: 3`, the code default is 6). After being pulled in, nobody can react to 3 ticks.
- On its own it is a plain circle around the caster, the least interesting button of the kit.

**Change:** 7 ticks (S).

### Chain of Purification
Projectile, 13-tick pull to exactly blade distance, then an optional swing into a wall. The target sees it, can dodge it, and a miss costs half the cooldown. Excellent.
- Kindled, an ally within 8 degrees of the crosshair takes the throw (`ChainOfPurification.java:171`) and is pulled without being asked, unless sneaking (`:357`). In melee groups this will steal aimed hooks.

**Change:** ally only if closer to the crosshair than any enemy, and 4 degrees instead of 8 (S).

### Hierophant's Verdict
Leap, slam, and kindled a wall of fire you can ride. Riding your own fire wall is a moment people will show each other. 8 ticks of lane are fair.
- Kindling during the leap keeps the narrow 6-block lane (`HierophantsVerdict.java:92`, `ignite` at `:134`), although a wall of 5 x 16 follows. The enemy dodges correctly and is hit.
- Blow and wall both hit the same target (`:186`): 1.7 + 2.0 = 3.7, about 700, plus Burning.

**Changes:** redraw the lane on ignite (S). Whoever was hit by the blow takes 40% from the wall (S).

### Celestial Barrier
Two wings close around an ally and can be blown open. Good image, feathers show what is left.
- Meant as a timed answer: recast within 10 ticks after a hit for double. But when it breaks, it bursts on its own 7 ticks after the last hit (`CelestialBarrier.java:61,184,215`), which always counts as perfect. Doing nothing gives the best result and the enemy is punished for breaking it.
- With a pool of about 43, this happens on the first hit, every time.

**Changes:** a broken Barrier returns the normal amount, only a press gives the perfect one (S). Pool as above.

### Avatar of Wrath
Fly, aim, dive, then eight seconds in which everything burns. The strongest power fantasy of the three disciplines. The marker below warns enemies during the flight.
- The sun burst at the end has no mark on the ground, only wings and sound for 4 ticks (`AvatarOfWrath.java:257-272`), with 6 blocks and up to 2.1.
- Using it ends the form 16 ticks later. Not in the tooltip, and players will feel robbed.

**Changes:** ground circle and 9 ticks before the burst (S). Explain the early end (S).

### Hierophant as a whole
- **1v1 kill time:** Chain 209, blade hits, kindled Burst 333, Verdict about 370 and wall 380, with Burning about 1900 to 2200 in 4 to 5 seconds. Chain and Verdict can be answered. That is close to right once Burst is readable and Burning is fixed.
- **Group:** pulls, launches, saves an ally with the chain. Helping is active, and the helped person notices it at once.
- **Great play:** hook, swing into the wall, kindle in mid-leap, ride the fire into the next group.
- **Weakness:** empty Wrath and a missed Chain. Both are visible and can be exploited.

---

## Shared bugs

1. **Burning is twice as strong as written.** `server/plugins/Spellbook/effects/Burning.yml` uses the old layout `coefficients: adv_physical: 0.5`, which is not read, so 1.0 applies. 60 ticks cost about 570, a third of a player. Already noted in `server/plugins/docs/erethon-review-2026-12-31.md` and still open. Hits the Hierophant's balance most. (S)
2. **Areas hit through walls.** `SpellbookBaseSpell.enemies()` (`:813`) has no line-of-sight check. Affects Smite, Burst, Holy Fire, Judgement of God, Avatar, Barrier and Aegis. Only Bastion's burst checks. Add the check for bursts from a centre, and leave it out for things falling from the sky. (S-M)
3. Small tooltip values for Barrier ("14 more") and Wave ("+0.15") are raw and do not follow the scaling. (S)

## Models
No skill here needs a new one. Everything placed, thrown or summoned already has one: shields, lantern, bastion, hammer, crown, judgement spear, censer, wings. Nothing that is a dash has one. Keep it that way.

## Order of work
1. Protection that grows with gear (M)
2. Condemn cooldown on a catch (S)
3. Burning coefficient (S)
4. Reaction time: Smite 12/6, Thrust gap 7, Burst 7, Bastion break 7, sun burst 9 (S each)
5. Honest signals: Barrier no free perfect, Light's hidden immunity, Verdict lane on ignite, no perfect block from Burning (S each)

## Not verified
- Whether real level 20 gear reaches the 1800 health of the profile.
- Whether Bastion and Aegis end when their caster dies. I found no check in them.
- Guardian's choosable traits: only their yml and a few classes were read, so there is no judgement on them.
- Everything about how it looks, sounds and feels.

---

# Warlock review: Cutthroat, Shadow, Sharpshooter

Read-only code review. Nobody has played this version. "Verified" means read in code. Scores, and every sentence about feel, are judgement.

Paths: **J** = `sources/ErethonSkills/SpellbookSpells/src/main/java/de/erethon/spellbook/`, **H** = `sources/ErethonSkills/Hecate/src/main/java/de/erethon/hecate/`, **Y** = `server/plugins/Spellbook/spells/assassin/`.

Numbers use the PvP reference of the brief: 1800 health, coefficient 1.0 = 189 damage = 10.5% of a player. No crits unless said. A full weapon hit is also about 190, because its base is the physical advantage (Papyrus `Player.java:1108`).

## Verdict in short

- The offensive side is very good. Each discipline has its own verb: leap, be in two places, aim. Most buttons have a second decision.
- None of the three has a stun or a fear. That is the best decision in the class. Keep it.
- The enemy's side is the weak part, for four reasons:
  1. Two 15-energy dashes without cooldown each give the full 12 ticks of dodge immunity.
  2. The decisive hits land 3 to 5 ticks after the first sign.
  3. Shadow can go invisible and heal again and again, with no cooldown.
  4. Most of Cutthroat's damage is bleeding, which the enemy cannot easily connect to a mistake.
- All four are mostly number fixes. No skill needs a rework.
- No skill needs a new model. The visuals can mostly stay as they are.

## Scores

| Skill | Use | Against | Fantasy | Visuals |
|---|---|---|---|---|
| **Cutthroat** basic attack | 7 | 6 | 8 | 7 |
| Blade Dash | 9 | 4 | 9 | 8 |
| Precise Stab | 8 | 5 | 8 | 7 |
| Mangle | 9 | 5 | 10 | 8 |
| Whirling Blades | 6 | 8 | 7 | 7 |
| Blood Craze | 7 | 6 | 8 | 7 |
| Coup de Grace | 9 | 7 | 10 | 8 |
| **Shadow** basic attack | 7 | 6 | 8 | 7 |
| Shadow Jump | 8 | 3 | 9 | 8 |
| Dagger Throw | 9 | 7 | 9 | 8 |
| Backstab | 7 | 3 | 8 | 7 |
| Shadow Cloak | 7 | 3 | 8 | 7 |
| Shadow Echo | 10 | 7 | 10 | 8 |
| Seal of Death | 8 | 7 | 9 | 8 |
| **Sharpshooter** basic attack and aim | 9 | 7 | 9 | 8 |
| Kinetic Launcher | 10 | 7 | 9 | 8 |
| Concussive Blast | 8 | 6 | 8 | 8 |
| Gravity Snare | 9 | 5 | 9 | 7 |
| Piercing Round | 8 | 6 | 9 | 8 |
| Singularity Cannon | 8 | 5 | 9 | 7 |

---

# Cutthroat

### Basic attack (7 / 6 / 8 / 7)
- Each hit gives 5 energy. The third hit on the same enemy gives 10 more, deals x1.2 and opens a Wound. A kill makes the next dash free for 80 ticks.
- Three hits pay for one Precise Stab. That is a clear, quick loop that rewards staying on one enemy.
- The count over the enemy is shown only to the caster (J `traits/assassin/cutthroat/CutthroatBasicAttack.java:129`). The victim cannot see that the next hit is the strong one. That is acceptable for a hit of this size.
- The real problem is what a Wound is worth, see "Wounds" below.
- **Change:** none here.

### Wounds (the shared mechanic)
- Verified: bleeding has a coefficient of 0.25 per second per Wound, for players too (`server/plugins/Spellbook/effects/Bleeding.yml`).
- One Wound is about 47 damage per second. Seven seconds are about 331 (18% of a player), ten seconds about 473 (26%).
- Four Wounds are about 190 per second: a free full weapon hit every second, without aiming.
- So opening a Wound is often worth more than the hit that opened it. The victim mostly dies to a number that ticks. A strong hit should be the reason somebody dies.
- **Change (S for the number, M with tuning):** bleeding against players from 0.25 to about 0.12. In return Mangle pays out all of the remaining bleeding instead of half. The damage moves into the moment the player lands something.

### Blade Dash, right-click (9 / 4 / 9 / 8)
- Moves on the first tick, 6 blocks in about 4 to 5 ticks with a soft end. One free turn within 10 ticks. Wounds open at the stop. This is the best-feeling basic movement in the class.
- It costs 15 energy, has no cooldown, and gives back 5 energy per enemy hit.
- It counts as a dodge (J `spells/assassin/cutthroat/BladeDash.java:120`). Each press opens the full 12 ticks of immunity, costs no endurance and has no lockout (H `combat/DodgeState.java:146`).
- With 100 energy that is 6 dashes in a row. A dash plus its stop lasts about 8 ticks, its immunity 12. Pressed in rhythm, there is no gap at all.
- The enemy has two dodges with 8.3 s each. The Cutthroat has six, and they also deal damage.
- Three traits react to every dash as if it were a dodge: Ghostly Riposte, Razor Step and Smoke Step. They multiply the same problem.
- **Change (S):** a skill dodge gives 6 ticks of immunity, and only if the last skill immunity began at least 40 ticks ago. The free dash after a kill is exempt, so a kill chain still feels untouchable. Dashes in between still move and wound.

### Precise Stab (8 / 5 / 8 / 7)
- 2 ticks, then 246 damage, or 320 from behind with two Wounds and off balance. Right after a dash it is a lunge of 8 blocks.
- Good: it rewards where you stand, and a miss gives back half the energy.
- 2 ticks cannot be reacted to. For a 25-energy stab to the front that is fine.
- From behind it is worth up to about 980 once both Wounds have run out. That is far too much for the cheapest attack. The bleeding change brings it to about 640.
- **Change:** none beyond the Wound numbers.

### Mangle (9 / 5 / 10 / 8)
- The signature skill. Hooks go in on the press, the first rip comes after 5 ticks, then one every 2 ticks. Threads, rips and sounds grow with each one. Design and picture fit together perfectly.
- There is a real counter: whoever dodges the first rip is free (J `spells/assassin/cutthroat/Mangle.java:177-181`). But 5 ticks is exactly the reaction time without ping. In practice it is a guess.
- With four fresh Wounds it deals about 1200 to 1370, which is **67 to 76% of a player within 11 ticks**. The ultimate does at most about 41%.
- If the target gets out of reach or sight, the full 40 energy are gone (`Mangle.java:139-142`). Pressing it into the air gives back half (`:82-88`). The worse decision is refunded and the better one is not.
- **Change 1 (S):** windup from 5 to 8 ticks. The leash already keeps the caster attached, so it stays reliable against anybody who does not dodge. At 8 ticks the dodge becomes a skill.
- **Change 2 (S):** the bonus per Wound against players from 20% to 10%. With the bleeding change, four Wounds then give 423 plus 640 to 900 of bleeding if all are fresh, and around 800 in total in a normal fight where they are half gone. Refund half the energy if the target escapes before the first rip.

### Whirling Blades (6 / 8 / 7 / 7)
- Turns at ticks 3, 10 and 15, each wider. The last one deals half of the 284 damage. About 12 readable ticks before the big turn, so it is the fairest skill of the kit. It can be combined with a dash.
- **Verified:** the last turn closes all Wounds of an enemy and pays 25% extra for it, about +71 damage against a player (J `spells/assassin/cutthroat/WhirlingBlades.java:134-146`). It throws away up to 331 to 473 of bleeding per Wound. On a wounded enemy it is a damage loss.
- A good player therefore learns not to use it on wounded enemies, which is the opposite of what it says.
- **Change (S):** the last turn deals the same share of the remaining bleeding as Mangle does, and keeps spreading. Then the two finishers are a real choice: Mangle for one, Whirling Blades for many.

### Blood Craze (7 / 6 / 8 / 7)
- Eight heartbeats, each hit one beat, faster with each. A great picture of the fantasy.
- The eighth beat bursts at once. There is no windup, 3 blocks, 212 damage plus half of the bleeding, and healing per Wound. The enemy can read the lit marks around the hips, but the moment itself is invisible.
- The eighth beat is also forced. The player cannot save the full heart for the right moment, which would be the interesting decision.
- **Change (S):** at eight beats the heart stays full for up to 40 ticks and beats loudly. The press bursts it, after 4 ticks. The player gains timing and the enemy gains a warning.

### Coup de Grace (9 / 7 / 10 / 8)
- 10 ticks of windup, a homing leap of up to 12 ticks with a mark and trap under the victim, then a bite after 3 ticks. 454 to 726 damage. A kill lets you leap again, up to three times.
- Long and clear warning. Line of sight is checked at the bite, and dodging works. This is how an ultimate should treat its victim.
- It does not use up Wounds, so Mangle right after it is still at full strength. With the changes above that is fine.
- **Verified:** the target is picked after the windup (J `spells/assassin/cutthroat/CoupDeGrace.java:71-73`). If there is none at that moment, the 60 s cooldown of the ultimate still starts (H `casting/CharacterCastingManager.java:309-311`). Stepping behind a tree costs the Cutthroat a minute.
- **Change (S):** see "Ultimates without a target" under shared fixes.

### Cutthroat as a whole
- **1v1 loop:** dash through, stab the back, hit, dash, Mangle. It never stands still. The fantasy is complete.
- **Group:** Coup from kill to kill is the great play. Whirling Blades should be the setup for it, and is not because of the rip.
- **Dungeon:** good. Wounds tick while the player avoids a boss attack.
- **Weakness:** meant to be a fragile body that must stay close. Today the dash immunity hides it.
- **Resource:** energy is good. Every hit matters and there are no cooldowns to watch.
- **Control on one player:** none that is hard. Mangle interrupts a running cast and silences for 10 ticks.
- **Kill time:** dash 76, rear stab 320, three hits about 600, bleeding meanwhile about 200, Mangle with four Wounds 1200 or more. **About 2400 for 80 energy in 2.5 to 3 s.** A player has 1800. With three Wounds and a single hit it is still about 1790 in roughly 1.5 s.
- **Can the victim answer?** Only by predicting Mangle. After the changes: about 1900 in 3 s if everything hits, with an 8-tick window on the largest part (about 800).

---

# Shadow

### Basic attack (7 / 6 / 8 / 7)
- 10 energy per hit, 20 and x1.2 damage from behind. The open back is marked only for the caster, which is right.
- The double energy from behind is a good reason to move. Together with Shadow Jump it breaks, see below.
- **Change:** none.

### Shadow Jump, right-click (8 / 3 / 9 / 8)
- About 6 blocks in 3 to 4 ticks. Through an enemy, the next hit counts as from behind and the caster takes less damage for a second.
- It is a dodge like Blade Dash (J `spells/assassin/shadow/ShadowJump.java:65`): 15 energy, no cooldown, 12 ticks of immunity.
- **Jump through an enemy and one weapon hit return 20 energy. The jump costs 15.** The loop pays for itself and gains energy. The caster is immune for most of it, and playing well does not help the enemy against that.
- This is the largest balance and frustration problem of the three disciplines.
- **Change (S):** the same rule as Blade Dash, 6 ticks of immunity at most every 40 ticks. Keep the reduced damage after the jump, it softens the loss.

### Dagger Throw (9 / 7 / 9 / 8)
- 208 damage at up to 32 blocks, and the echo throws one too (125). Then a second decision: press again within 30 ticks and appear at the enemy.
- It lands **in front of** the enemy. That is the right call, the victim sees who came. Keep it.
- The dagger over the head is an honest sign that Backstab will hurt. Keep it.
- **Bug, small:** if there is no free place, the blink counts as used and nothing is shown or said (J `spells/assassin/shadow/DaggerThrow.java:131-134`).
- **Change (S):** in that case keep the recast and show a short message.

### Backstab (7 / 3 / 8 / 7)
- Teleports at once, stabs 3 ticks later. 265 damage from the front. 450 from behind. 630 with the dagger mark. 882 with the echo. About 1014 (56%) on somebody off balance.
- 3 ticks are 150 ms. Nobody reacts to that. The tooltip says to turn around in time. That is not possible.
- **Verified:** it lands on the far side from the caster, not behind the back (J `spells/assassin/shadow/Backstab.java:76-90`). Against an enemy who looks at the caster that is the back. Against somebody who **runs away** it is the face, and the stab is the weak one. The skill called Backstab is worst at chasing.
- Off balance and the Unseen state are used up even if the enemy dodged (`:143-144`).
- **Change 1 (S):** delay from 3 to 7 ticks, with a loud sound at the landing that only the target hears at full volume. The closing arcs already show the time left. They only need the time to be seen.
- **Change 2 (S):** land at the real back of the target. It is reliable for the user, and the enemy knows where to look.
- The stab then needs to be worth the wait. Leave the damage as it is.

### Shadow Cloak (7 / 3 / 8 / 7)
- 3 s invisible, faster, healing in four pulses, a double stays behind. The first hit is a lunge that counts as from behind.
- The user's side is good: escape, trick and opening in one button.
- **Verified:** 35 energy and no cooldown (Y `shadow/ShadowCloak.yml`). Two or three hits buy the next one.
- **Verified:** it heals about 497 against players at 220 healing power, 28% of the health. The cap is 30% (`ShadowCloak.java:93-102`). That is the strongest heal in the kit, without a cooldown.
- **Verified:** taking damage does not reveal the caster. It only weakens the later pulses (`:143-148`). Attacking or casting does end it. I found nothing in any kit that reveals.
- Every stealth in the benchmark games has a weakness: a shimmer when close, a sound, or a reveal on damage. This one has none.
- It uses the vanilla potion effects for invisibility and speed (`:88`, `:105`), against the rule in this project.
- **Change 1 (S):** cooldown of 14 s.
- **Change 2 (M):** a torn outline for 10 ticks whenever the caster takes damage, and a faint one within 4 blocks. Area skills become the counter.
- **Change 3 (S):** replace the speed potion with our own Speed effect. Invisibility may have to stay a potion for technical reasons.

### Shadow Echo (10 / 7 / 10 / 8)
- The best idea in the class, maybe in the game. The double has the player's skin, copies hits, can be swapped with at any time, and a swap near a hit is a cross cut.
- It is also fair: two hits destroy the double, and the cross cut asks for timing within 10 ticks.
- One thing to watch: swaps are free and unlimited for 8 s, with a pause of only 10 ticks. Each cross cut throws off balance again, so every following finisher gets the bonus.
- **Change (S):** the cross cut throws off balance once per echo. Everything else stays.

### Seal of Death (8 / 7 / 9 / 8)
- Marks for 4 s, stores 40% of the damage, then reaps for up to 945 (52%). The player chooses when.
- The reaper takes 9 ticks, with sound, and can be dodged. That is a great duel moment: both know it comes.
- Applying the mark cannot be dodged. That is fine, because the strike can.
- The same problem with the lost ultimate cooldown as Coup (J `spells/assassin/shadow/SealOfDeath.java:78-82`).
- The tooltip describes blades from all sides. The code shows a reaper.
- **Change (S):** the shared fix, and a new tooltip text.

### Shadow as a whole
- **1v1 loop:** echo behind them, dagger from both, swap, backstab. The great play is a swap out of a big attack that becomes a cross cut.
- **Group:** good at picking one target. Has no reason to hit several, and that is fine.
- **Dungeon:** the echo draws mobs, bosses always count as from behind. Works.
- **Weakness:** should be the moment after a failed Backstab. Today there is always a jump or a cloak left. With a cooldown on the cloak and limited immunity, the kit gets its weakness back.
- **Control on one player:** none at all.
- **Kill time:** echo 66, daggers 333, one hit 190, cross cut 132, Backstab with everything 1014. **About 1735, 96% of a player, in 35 to 45 ticks.** Copied hits of the echo finish it. It needs about 115 energy, so one or two hits on the way.
- **Can the victim answer?** They see the echo and the dagger mark, so they know it is coming. At the hit itself they have 3 ticks. With 7 ticks this becomes one of the best duels on the server.

---

# Sharpshooter

### Basic attack and aim (9 / 7 / 9 / 8)
- Quick shot 114, or 170 to the head. Full shot after 20 ticks 397, or 596 to the head. Releasing within 5 ticks of full makes the next shot ready after 3 ticks.
- That perfect release is the best rhythm mechanic in the class. It rewards practice.
- Everybody sees the laser while aiming, thicker when full. That is very fair for a hitscan weapon with 32 blocks of range. Keep it.
- **Verified:** the shot is tested against where enemies are now on the server, not where the player saw them (J `traits/assassin/sharpshooter/SharpshooterBasicAttack.java:346-352`). Melee skills do use the position history. The one discipline about aim has to lead its targets by its own ping.
- The head box is a cube of one block around the eyes (`:426-429`). Generous, and right for Minecraft.
- A full shot pushes and holds a player for 2 ticks every time. At one per second that feels sticky to the enemy.
- **Change 1 (M):** use the position history for shots, capped at about 200 ms.
- **Change 2 (S):** full body shots against players have MEDIUM impact. Only headshots stay HEAVY.

### Kinetic Launcher (10 / 7 / 9 / 8)
- A real swing on a cable, a jump boost at the lowest point, a kick that bounces the player up into a shot. This is the movement skill other kits will envy.
- The enemy sees the claw and the cable. Dodging makes the kick harmless. The cable itself cannot be broken, which is fine with 12 s of cooldown.
- The kick deals 189, and the tooltip does not mention it.
- **Change:** leave it. Only add the number to the tooltip.

### Concussive Blast (8 / 6 / 8 / 8)
- Instant, 5.5 blocks, 265 damage, knockback, 199 more at a wall. Also a second jump in the air. Three uses in one button, all clear.
- No windup. For a skill that pushes an attacker away, that is right.
- **Bug, small:** the slam throws off balance even if its damage was avoided (J `spells/assassin/sharpshooter/ConcussiveBlast.java:107-108`). It also counts anybody within the full wall distance of the impact point (`:106`), not only those who reached the wall.
- **Change (S):** throw off balance only if the damage landed, and only within 1.5 blocks of the wall.

### Gravity Snare (9 / 5 / 9 / 7)
- A slow orb, easy to read and to sidestep. Then a field of 4.5 blocks for 3.5 s that the player bursts with a shot. Waiting until it is ripe is a good decision.
- From the inside it is the most annoying skill of the discipline. The pull sets the velocity every 2 ticks (J `spells/assassin/sharpshooter/GravityWell.java:105-116`).
- **Verified:** it asks only whether the two may fight, not whether the target is dodging (`Spellbook.push`, and the rule in Factions). A dodge roll is stopped after about 2 ticks. The player spends a charge and stays where they are.
- It works like a root, but control immunity does not cover it.
- The four claws and the broken ring are a thrown and placed object. The model is justified.
- **Change (S):** the pull leaves dodging players alone for the whole 12 ticks. One dodge is then the clear way out (check that a roll from the middle gets far enough).

### Piercing Round (8 / 6 / 9 / 8)
- 3 ticks, then 397 damage, 596 with a full charge, 893 to the head. About 1027 (57%) on somebody off balance. In the air or off balance it always hits the head.
- The combination is the point of the kit: kick, blast or snare first, then the shot. It rewards planning.
- 3 ticks alone are too short, but the setup before it warns the enemy. Fine.
- It always bursts a Snare like a full shot (J `spells/assassin/sharpshooter/PiercingRound.java:151-152`). Good, but written nowhere.
- **Change (S):** only the tooltip.

### Singularity Cannon (8 / 5 / 9 / 7)
- 30 ticks until the beam starts, then 50 ticks of beam, then a hole for 4.5 s that collapses. Up to 757, plus shots into the hole. Cancelling early is a good choice to have.
- The beam turns 3 degrees per tick. At 20 blocks that is one block per tick, faster than anybody runs. The answer is cover, a dodge, or getting very close.
- **Verified:** only the first 20 ticks count as casting (J `spells/assassin/sharpshooter/SingularityCannon.java:107`). Stunning the caster during the beam does not stop it. The bold play of reaching the Sharpshooter is not rewarded.
- It is still the most crowded picture of the class: a focus, 20 pieces of ray, knots and the hole. For an ultimate once a minute that is acceptable. If something should go, take the knots.
- **Change (S):** a stun, fear or interrupt ends the beam and opens the hole where it points. The player keeps part of the value.

### Sharpshooter as a whole
- **1v1 loop:** swing in, kick, blast to a wall, shot in the air. The great play is the headshot at the top of a swing.
- **Group:** very strong. Snare, full shot and Piercing hit everybody in it.
- **Dungeon:** good, with enough movement to do boss mechanics.
- **Weakness:** somebody who stays within 3 blocks. Aiming slows to 65%. Launcher and Blast answer it, with 12 and 9 s of cooldown. That is honest.
- **Resource:** focus from accuracy. Headshots give 2.5 times as much. Good.
- **Control on one player:** no hard control. Slow, push and up to 3.5 s of pull.
- **Kill time:** full headshot 596, quick headshot 170, charged Piercing to the head 893. **About 1659 (92%) in about 50 ticks**, if every shot hits the head. With body shots only, about 1107 (62%).
- **Can the victim answer?** Yes. The laser shows when and where. Cover, strafing and a dodge at the release all work. This is the fairest of the three.
- The description of the discipline still says "advanced technology" in both languages (`server/plugins/Hecate/traitlines/WarlockSharpshooter.yml:10` and `:14`). The seeker is magic.

---

# Shared fixes

1. **Skill dodges** (S): 6 ticks of immunity, at most once every 40 ticks, and not limited after a kill. One place: `DodgeState.evadeBySkill`. It is shared by all classes, so check the other skills that use `isDodge`.
2. **Ultimates without a target** (S): start the 60 s only if the cast went through. If there is no target, 5 s are enough. H `casting/CharacterCastingManager.java:309-311`.
3. **Pulls respect dodging** (S).
4. **Lag compensation for shots** (M).

# Verified bugs and mismatches

| # | What | Where |
|---|---|---|
| 1 | Ultimate cooldown starts even if there was no target after the windup (Coup, Seal) | H `casting/CharacterCastingManager.java:309-311`, J `CoupDeGrace.java:71-73`, J `SealOfDeath.java:78-82` |
| 2 | Mangle tooltip shows the bleeding shares (1.0 and 0.5) as its damage, in both languages. The damage is placeholder 8 and 9 | Y `cutthroat/Mangle.yml:31`, `:44` |
| 3 | The last turn of Whirling Blades loses damage on wounded enemies | J `WhirlingBlades.java:134-146` |
| 4 | Mangle keeps all energy if the target gets away, but refunds half for no target | J `Mangle.java:139-142`, `:82-88` |
| 5 | Backstab lands in the face of enemies who look away | J `Backstab.java:76-90` |
| 6 | Backstab uses up off balance and Unseen even if it was dodged | J `Backstab.java:143-144` |
| 7 | The Singularity beam ignores stuns | J `SingularityCannon.java:107` |
| 8 | The pull of the Snare overrides a dodge | J `GravityWell.java:105-116` |
| 9 | Blast slam throws off balance without having hit | J `ConcussiveBlast.java:107-108` |
| 10 | Dagger blink without a free place is used up silently | J `DaggerThrow.java:131-134` |
| 11 | The Coup tooltip says 1 to 8 extra damage for up to three Wounds. The code has no upper limit, gives about 26 per Wound at 220, and counts all Wounds | J `CoupDeGrace.java:214-217`, Y `cutthroat/CoupDeGrace.yml:39`, `:54` |
| 12 | Cloak uses vanilla potion effects | J `ShadowCloak.java:88`, `:105` |
| 13 | Outdated or missing texts: Seal (blades), Sharpshooter (technology), Launcher (no kick damage), Piercing (bursts a Snare) | yml files |

# Models

- Nothing new is needed. The objects that exist are all really placed, thrown or summoned: the thrown dagger, the trap of Coup, the reaper, the grapple, the core of the Snare, the echo.
- The dashes rightly have none.

# Unsure

- **Weapon hits:** the 190 per hit follows from the attribute. The real attack speed and the strength of typical weapons are not checked. I assumed about two hits per second.
- **Kill times** assume no crits, no healing, no armour traits and that everything hits.
- **Bleeding at 0.12** is a first guess. It touches dungeons only if the value for mobs is changed too, which I would not do.
- **Shared change to skill dodges:** other classes may rely on the 12 ticks. I read only these three disciplines.
- **Backstab at 7 ticks** may feel slow to the user after an instant teleport. If so, 6 ticks is the lower limit I would accept.
- **Readability in game** (arcs, hip marks, laser) is judged from sizes and durations in code only.
