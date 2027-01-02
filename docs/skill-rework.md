# Hecate skill rework

Working notes for the rework of all nine disciplines. Numbers are starting points.

## Goal
Surpass Wynncraft in visuals and gameplay. High skill ceiling, easy first discipline. Inspirations: LoL, Deadlock,
Guild Wars 2; Bladeweaver is Magik from Marvel Rivals. Vanguard (1.9 PvP) and Swordstorm (1.8 PvP) stay simple on purpose.
It should feel extremely polished, "much more than just some Minecraft stuff".

## Visual direction
1. **Blocky bodies, smooth light.** Everything solid (weapons, creatures, stones, machines) is a Daedalus model in the style of
   our mobs: clear silhouette, few materials, one glowing accent. The telegraph shader and the skill pack draw the light around
   it: ground marks, flames, rays, sparks, smoke. The shader does not draw bodies. Both move in the same tick and share colours.
   `SkillProp` shows and plays the models.
   Where a skill shows a weapon, it is the one the caster holds, with its appearance (`HeldWeapon`, `SkillProp.wield`).
   The smaller effects come from `Hecate/tools/skill-pack/models.py`, `preview.py` renders them,
   `sounds.py` mixes the sounds from recorded CC0 samples (`SOUND_CREDITS.md`). In first person, effects close to the eyes
   and around the crosshair fade, in the item shader and in the telegraph shader.
2. **Weight in every hit:** wind-up, matching swing or stab at the skill's own speed, short impact pause, small camera
   kick, own sounds instead of reused dragon growls and anvils. Sounds are recorded, not synthesized, come in variants and
   get quieter when they repeat. Not every on-attack effect has one.
3. **The body moves with the skill.** Few skills moved the caster; the server can trigger swings and stabs at any speed.
4. **Ultimates change the world, stay a while and can be played with.**
5. **Clarity:** own effects full, allies' fainter, boss warnings always first. Add an effect strength setting.
6. Every great play has its own sound and flash.

| Discipline | Visual signature | Ultimate |
|---|---|---|
| Sharpshooter | Clean tech lines, tether, orb | Beam ends in a black hole that bends allied shots |
| Bladeweaver | Portals, burning greatsword, demon | Grow into the demon, aimed closing slam |
| Shadow | Living echo that mirrors you | Echo and you strike the seal at once |
| Cutthroat | Fast red cuts, blood arcs | Leap from kill to kill |
| Guardian | Golden shields and domes | Stopped projectiles charge a final blast |
| Inquisitor | Thrown and recalled spear | Trial circle with chains |
| Hierophant | Kindled holy fire, gold and white | Real wings: short flight, then dive |
| Vanguard | Heavy axe, broken ground | Rock slabs that Cleave launches |
| Swordstorm | Quick steel, wind | Blade Dance merged into Adrenaline Rush |

## Gameplay rules
- One idea and at most one resource or mark per discipline. Aim at a place or direction, not a locked target.
- Useful when pressed plainly, great when played well. Mastery pays in tempo: resets, movement, openings.
- Every strong hit has an answer: sidestep, dodge, block or interrupt.
- Done as shared basics: early presses count, a dodge or dash readies the next weapon hit.
- Stability stops one stun, fear, silence, interrupt, launch, pull or knockback per stack. One skill costs one stack, slows go through.
- A dodge also stops pulls, launches and knockbacks. Dashes that count as a dodge evade for 6 ticks, at most every 40.
- Supportive classes give the common effects. Guardian: Stability, Resistance, Regeneration. Hierophant: Power, Fury. Inquisitor: Weakness on enemies.
- Weapons differ in `attack_speed` and `entity_interaction_range` (`baseAttributes` of the item). Slower ones hit harder on their own.
- `gearShare` in a skill: how much of the health from gear counts for its heals and shields.
- At least 7 ticks of warning for strong hits on players. An ultimate without a target costs 5 s.

## Kits
**Sharpshooter** LMB instant light shot. RMB hold to aim, release to fire, full after 1 s, no auto-fire, headshots heal.
Kinetic Launcher: one press hooks, press again lets go and keeps speed. Concussive Blast: at your feet launches you.
Gravity Snare: orb pulls, shoot it to burst it. Piercing Round: only Focus spender. Aiming in the air slows the fall.

**Bladeweaver** RMB Blade Step: 2 charges, portal, untouchable, follows movement. LMB within 3 s: Whirl, three hits.
Chains pull enemies in, after Step the demon's blade falls on them. Dash launches the first enemy and rises with it.
Slash recharges Step 1 s per enemy. Blade Gate opens two portals at the edges of the view. Every hit sends a blade out of them
that stays stuck in the enemy, and the second press tears all of them out. No Razor Marks, four slots. Demon: Step recharges twice as fast and its portal bursts,
Dash hits everyone, Slash fires three, ends in an aimed slam (press again, or when the time is up).

**Shadow** Echo copies skills, press again to swap. Dagger from both marks. Backstab from behind refunds Jump. Cloak leaves
the echo as a decoy. Seal stores damage for 4 s, then bursts.

**Cutthroat** Dash wounds, resets on kill. Stab only adds Wounds, two from behind. Mangle spends them and interrupts.
Whirl does it for groups. Blood Craze sustains. Ultimate leaps again on a kill.

**Guardian** Keep the timed block. Shout leaps to an ally, both guarded. Wave travels out and back. Bastion collapses.

**Inquisitor** RMB throws the spear, again recalls it, hits both ways. Thrust tip adds two Judgement. Smite is the only
spender, at the aim or the spear. Purging interrupt gives full Judgement. Holy Fire around you or the spear.

**Hierophant** RMB Kindle spends 40 Wrath to transform the next skill: Chain pulls an ally, Burst leaves a fire ring,
Verdict is a travelling fire wall, Barrier follows an ally and can be burst. Outer edge of the glaive gives double Wrath.

**Vanguard** polish only, three skills next to block and ultimate: Shield Breaker, Sweeping Cleave, Executioner's Swing.
Every blow is aimed and moves the body. Executioner's Swing has a real cooldown and gives Momentum
back on a kill. Shield Breaker also breaks a raised block. Groundbreaker leaves slabs of rock that Sweeping Cleave sends
flying. Right-click raises the shield: 60% less damage from the front, an axe hit knocks it down for 5 s. Impale and
Unflinching Stance are no longer part of the discipline.

**Swordstorm** polish only: Blade Dance is part of Adrenaline Rush now (every hit also cuts everyone around the target), so
three skills are left next to block and ultimate. Charging Slash steps in. Hits keep a launched target of Rising Cut in the
air.

**Combos between players** (`combat/SkillField`: a skill leaves a field, skills of allies use it, both players see and hear it)
- Fire: Sharpshooter shots through the ring of Wrathful Burst or the wall of Hierophant's Verdict burn whoever they hit.
- Light: each turn of Whirling Blades or the Bladeweaver whirl inside Bastion or Aegis heals the allies around the whirl.
- Gravity: enemies in a Gravity Snare or a singularity count as hit from behind (Precise Stab, Backstab, Shadow weapon hits).
- Spear: Chain of Purification takes hold on a planted Condemn spear, flies on at the closest enemy and pulls to the spear.

**Choosable traits** (Guardian, Cutthroat, Swordstorm) use the models and sounds of their discipline: guards, marks and wards
turn above whoever carries them, bonds are a beam between both players. The other six disciplines have no choosable traits.

## Per discipline: definition of done
Research and design pass, skills, body movement, 3D models, sounds, tooltips in English and German, Hermes settings,
tests, checked on the local test server with a real client.

## Status
All disciplines are on the local test server. A test plugin cast every skill there with creatures (damage, movement, heals,
nothing left behind). Righteous Blow (creatures only) was out of reach in that test. Nobody has looked at any of it in the
game yet.

Each stack of Bleeding deals x0.25 attack a second. The Vanguard shield and this value were not part of that test.

- [x] Shared basics (code and unit tests; in-game check open)
- [ ] Sharpshooter (code, models, sounds, configs and unit tests; in-game check open)
- [ ] Bladeweaver (code, models, sounds, configs and unit tests; in-game check open)
- [ ] Shadow (code, models, sounds, configs and unit tests; in-game check open)
- [ ] Cutthroat (code, models, sounds and configs; in-game check open)
- [ ] Guardian (code, models, sounds and configs; in-game check open)
- [ ] Inquisitor (code, models, sounds and configs; in-game check open)
- [ ] Hierophant (code, models, sounds and configs; in-game check open)
- [ ] Vanguard (code, models, sounds and configs; in-game check open)
- [ ] Swordstorm (code, models, sounds and configs; in-game check open)
- [ ] Combos between players (code, sound and configs; in-game check open)
- [ ] Looks of the choosable traits (code; in-game check open)
