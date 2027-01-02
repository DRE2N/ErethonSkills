# How skills look and feel

Plan for all skills that are not ultimates: models and effects, and what changes about movement, timing and mechanics so that
they are fun to use. Balance may change, numbers are set again afterwards. The idea of a skill stays.
The ultimates are done first and set the style.
Basics are in [skill-rework.md](skill-rework.md): bodies are blocky models, light comes from the shader.

**Planes and shaders first, models only for what a skill really spawns** (changed 2027-01-01 after the first look in game).
Models on every skill were too much. Flat planes and shader effects are cleaner, easier to read and what sets Erethon apart.
A model is right for something solid that is placed, thrown or summoned, such as the wings of Celestial Barrier. Dashes never
have one, a line is enough. Shaders draw light and flat shapes, no smooth bodies. If a skill is not clear enough, it gets
another plane or more light, not a model. The own weapon still shows where it is thrown, planted or strikes.
All nine disciplines are changed in code. Nobody has looked at it in the game yet.

## How anyone can tell them apart

1. **Silhouette, then movement, then sound, then colour.** Colours repeat (Cutthroat and Inquisitor are red, Hierophant,
   Bladeweaver and Vanguard orange, Guardian, Sharpshooter and Swordstorm blue), so no skill may rely on them.
2. **One key image for each skill,** a shape that no other skill has, usually a plane or a shader effect. If two skills do the same thing (dome, chain, dash,
   whirl), they differ in what it is made of and how it moves.
3. **The first three ticks already show it.** Whoever wants to dodge or interrupt has to recognise the windup, not the hit.
4. **The weapon is the one the caster holds.** Each discipline has one kind of weapon, so it always fits.
5. **Variants look different:** kindled, in demon form, from behind, full charge. Same silhouette, one clear addition.
6. **Little that is shared.** Rings, shards, shells and flashes are in nearly every skill today and make them look alike.
   At most one of them for each skill, and only if it says something (hit, area, end).
7. **The next skill is never hidden.** Nothing stays in front of the eyes of the caster or covers an enemy longer than half a second.

8. **No gunpowder.** It does not exist in Erethon. Nothing looks or sounds like a gun, cannon or powder explosion. Seekers
   are magic: they gather light and release it as a beam.

## How big

| | Skills | Size | Lasts | Model | Shader |
|---|---|---|---|---|---|
| **S** quick | cooldown up to 9 s, or up to 30 energy | the weapon and its reach, no higher than a player | up to 0.6 s | the weapon, at most 3 bones | a thin trail or a mark on the ground |
| **M** regular | 9 to 14 s, or 35 to 45 energy | up to 3 blocks | up to 1.5 s, then only what the rules need | one body, up to 8 bones | one own volume, small |
| **L** big | 16 s and more | up to 5 blocks, seen from afar | as long as it works | one landmark, up to 15 bones | own volume with a peak |
| **Ultimate** | rare, or protects a whole group | everything | | up to 25 bones | own volume, large |
| **Ultimate, frequent** | Cutthroat, Shadow, Sharpshooter | close to the target, hardly taller than a player | full strength for about a second | up to 15 bones | small, the hit is the peak |

What lasts gets quieter: full strength in the first half second, then about a third, and up again at the end.
Group fights: at most about 60 bones of skills around one viewer. Beyond that, S skills of others keep only trail and sound.

## Language of each discipline

| Discipline | Shape | Movement |
|---|---|---|
| Guardian | upright plates and shields | slams into place, stands still |
| Hierophant | flames and feathers, wide | rolls outwards along the ground |
| Inquisitor | thin and vertical, spear and sun | comes from above or in a straight line |
| Cutthroat | jagged teeth and hooks | tears, low over the ground, three strokes |
| Shadow | doubles of body and blade | appears behind, no way between two places |
| Sharpshooter | straight beams, rings and lenses of crystal and dark metal | line up, glow, release |
| Bladeweaver | gates and one huge blade | out of a gate, never along a visible path |
| Swordstorm | many slim blades, spirals | circles and rises |
| Vanguard | slabs, cracks, heavy edges | slow lift, hard stop |

## Skills

### Guardian (shield)
| Skill | Size | Key image |
|---|---|---|
| Shield of Faith | S | The own shield, slightly larger, as a wall in front, with three stars on its rim. Every block dents it back and lights one. A perfect block strikes the blow aside. The charge draws a flat blue line |
| Light of Purification | M | A lantern of white steel is slammed into the ground and opens its four shutters. What it takes off allies flies to the shield |
| Wave of Healing | M | A low row of small shields folds up and down one after the other, like dominoes, runs out and turns around on its return |
| Shout of Resolve | L | A blue line along the leap, and the shout leaves the body in three flat rings, one above the other. Guarded allies carry a small shield plate that breaks when it is used up |
| Bastion of Resolve | L | Eight broad shields, as high as the hips, lean inwards around the group. They crack one after the other, run off as a wall or fall outwards |

### Hierophant (glaive)
| Skill | Size | Key image |
|---|---|---|
| Kindle | S | Four flat tongues of fire turn around the hips and burn out one after the other. The next skill takes their fire. Right after a glaive hit a circle of fire strikes on the enemy |
| Wrathful Burst | M | Two wide flat sweeps of fire, one against the other. Kindled: a low ring of flames stays |
| Hierophant's Verdict | M | The own glaive, large, chops down and the ground cracks open and glows. Kindled: a wall of flames runs ahead |
| Chain of Purification | L | Golden chain with a censer at its end that opens three hooks and bites. Kindled it burns |
| Celestial Barrier | L | Two great wings close around the group instead of a dome and stay open in front. Each hit lights a feather, then they burst open. Kindled they walk along |

### Inquisitor (spear)
| Skill | Size | Key image |
|---|---|---|
| Spear Thrust | S | The own spear, straight ahead. Each thrust in a row goes through one more ring and is longer. A small sun flares at its tip only for a hit with the tip |
| Holy Smite | M | A judge's hammer drops head first. The more Judgement, the larger it is, and the beam from the sky only comes with all of it. The spear belongs to Condemn |
| Condemn | M | The own weapon really flies and comes back. Where it sticks, a red circle lies on the ground or a seal on the wall. The catch is one flat sweep |
| Purging Strike | M | The own spear swings around the enemy with one cut and drags. What it tears off is a flat seal, which flies to the caster |
| Holy Fire | L | A turning crown of thorns. Each Judgement lights the flame on one of its eight thorns. Thrown it closes around its victim |

### Cutthroat (shortsword)
| Skill | Size | Key image |
|---|---|---|
| Blade Dash | S | A low red line of blood behind the caster, pointed where the dash began, and one cut through each enemy. The free one is wider. Each Wound that opens flares up |
| Precise Stab | S | One short stab with the own weapon and a thin needle of light through the enemy. From behind a second ring and a star come out on the other side |
| Mangle | M | One bold, taut thread of blood for each Wound, next to each other from the hand to the enemy. Each rip tears one off and leaves three cuts at another angle, larger every time. The last one is crossed and by far the largest |
| Blood Craze | M | Eight flat marks around the hips, the first ones in front. Each hit lights one, and all of them throb with the heart. At the end a wall of blood runs to the edge, smaller if it was not full |
| Whirling Blades | M | Two flat trails of blades, half a turn each, in three hard jerks with a stop in between. Each is wider than the one before, and the last one has a ring. The own weapon is at the front of both trails |

### Shadow (dagger)
| Skill | Size | Key image |
|---|---|---|
| Shadow Jump | S | The flat shadow of a body, drawn out along the dash until it tears. No trail |
| Dagger Throw | S | The own weapon flies on a thin line and stays stuck, trembling. The mark is the same weapon over the head, point down. A blow that uses it up drives it into the enemy. The slash after the blink is one cut |
| Backstab | S | Two upright arcs close around the enemy, then the own weapon goes in between. Only from behind a long needle goes right through. The echo answers with a needle from the other side |
| Shadow Cloak | M | The shadow of the caster splits in two that part to both sides and tear, while a ring closes on the ground. The blow out of it is one wide level cut. The own weapon goes into the enemy with it |
| Shadow Echo | M | A flat shadow opens like a door, and the double stands in it. The cross cut is two lines and two cuts that cross. When the double ends, it is black glass for a moment and falls into pieces. The own weapon goes in from both sides with the cross cut |

### Sharpshooter (seeker)
| Skill | Size | Key image |
|---|---|---|
| Kinetic Launcher | S | A grapple with three claws around a crystal, folded in flight, that snap shut where it bites. The cable is twisted light |
| Concussive Blast | M | Three thin rings right after each other, each as wide as the wave is there, and a few streaks along its edge. The middle stays empty, so that the enemy is in sight |
| Gravity Snare | M | Four claws and a broken ring lie shut around a dark core in flight and spring open around the well, where a disc of light turns. When it is ripe they bend far open, shake, and light breaks out of them. A shot lets them fall in |
| Piercing Round | M | A triangle, a square and a hexagon, flat rims of light, fall into the line of sight in three ticks. The beam goes through and pulls them along |

### Paladin: basic attacks and traits

| Name | Key image |
| --- | --- |
| Judgement | A flat red sign above the enemy with one stroke for each. With all three it beats, and the strokes fall down when they are spent |
| Third hit of the Guardian | A punch with the own shield and four spikes of light behind it |
| Stars of the Guardian | When the shield is not raised, a small piece of its rim with three settings in front of the hips |
| Beacon | The lantern stands on three legs |
| Hallowed Ground | A ring of light runs outwards with every pulse, and the edge of the ground shows the time left |
| Oath Bond | A twisted line of light to the ally and a ring at their feet. The line swells with each shared hit |
| Passed Guard | Two curved halves of a shield at the sides of the ally that clap shut at the hit |
| Ramming Step | A flat blue line behind the caster, and a shield of light that punches into the enemy |
| Retribution | Broken blades stick out at the sides of the shield, more with every block. They fly apart around the first enemy |
| Rooted Stance | Two rings close together on the ground. At a hit a shield of light shows towards the attacker |
| Shield Wave | The shield becomes a plough with the lit stars on top |

### Assassin: basic attacks and traits
| What | Key image |
|---|---|
| Cutthroat, hits on one enemy | Only for the caster: one cut over the enemy, then two that glow, when the next hit is the strong one. That one is two crossed cuts, for everybody |
| Shadow, open back | Only for the caster: a flat dagger between the shoulders, point down. A blow from behind breaks it |
| Sharpshooter, aiming | A thin ring around the tip of the seeker closes in three steps, and is a star when the shot is full |
| Sharpshooter, shots | A light shot is a bolt that flies, a full one a wide ray with rings and a flash at the tip |
| Open Cut | A flat rip in the air along the dash, dark with a white core. It pulses, then it is torn wide open |
| Smoke Step | Dark grey smoke in separate round puffs that swells at once, drifts, and gets torn and thin at the end. Low enough to look over. Only the edge on the ground glows |
| Marked Prey | A broken ring with three claw marks over the enemy, one is gone with each hit of an ally |
| Ghostly Riposte | Four brackets over the enemy that look at the viewer |
| Shadow Return | The own weapon stuck in the ground with a red cloth that waves on it. Going back pulls it out |
| Razor Step | One flat swipe of three claws past each enemy, along the dash |
| Drawing Blades | Three flat trails that shrink from the rim to the hips during the windup |

### Bladeweaver (greatsword)
| Skill | Size | Key image |
|---|---|---|
| Blade Step | S | A tall narrow portal as high as a body, with a burning rim and a dark swirl, one where the caster leaves and one behind their back. Both snap shut |
| Blade Slash | S | One upright crescent of fire that leans to the side and grows on its way, with a line of embers behind it. In demon form three |
| Blade Dash | S | A low burning line that gets wider towards the caster, and an upright cut that rises with the enemy. The blow down puts the own greatsword in the ground, with short burning cracks around it |
| Blade Whirl | M | A burning sweep around the hips, faster each time. The third turn is wider and its edge burns white. The own weapon runs at its front |
| Blade Chains | M | Chains with blades as links, which glow under tension. A burning ring draws tight around each body they hold. After Blade Step the own greatsword falls out of a flat portal in the sky, many times larger |
| Blade Gate | M | Two round portals at the edges of the view. They flare up with every blade that comes out, burn white when all are out, and turn backwards when the blades are torn out |

In demon form all of this has the same shapes in black and blood red. They come from one second theme, `bladeweaver_demon`.

### Swordstorm (sword), kept simple
| Skill | Size | Key image |
|---|---|---|
| Blocking | S | The own sword crosswise, a spark at each block. A perfect block opens a fan of five cuts of light below the eyes |
| Harpoon | S | A bare hook with three claws on a thin line of light, which gets thicker and brighter when it is tight. The claws snap open when they bite |
| Charging Slash | M | A pale thin line of wind at the height of the chest, wider out of a sprint. The run ends with a level cut ahead. The own weapon points ahead at the right hand and leads that cut |
| Rising Cut | M | The own sword shoots up and hovers above the target as long as the follow-up hits count. A small whirlwind turns on the ground below |

### Vanguard (axe), kept simple
| Skill | Size | Key image |
|---|---|---|
| Shield Breaker | S | The own axe from overhead and one short thin crack straight ahead. If it breaks a guard, a shield of light shows for a moment, splits in two and slides apart |
| Sweeping Cleave | M | The own axe and its trail as a wide flat arc. The ground below shows cracks for a moment, and a few stones jump up at the edge one after the other |
| Executioner's Swing | L | The own axe is lifted beside the view. Each of the three steps slams a ring of light around its shaft: amber, orange, white. They meet at the blade and are all white for exactly as long as the blow is strongest. It lands as an upright cut with a wide crack, and after a kill the crack runs on to the next enemy |

The raised shield of the right click stays as it is in the game.

### Warrior: basic attacks and traits
| What | Key image |
|---|---|
| Bladeweaver, burning hit | A single slanted cut that burns on the body |
| Swordstorm, third hit and storm cuts | Two pale cuts cross on the enemy, from the other side each time |
| Vanguard, perfect block | A blunt wedge of light butts out of the shield, below the eyes |
| Vanguard, enough Momentum | Embers rise from the axe, seen by everybody else |
| Vanguard, burning hit | A level cut all around the enemy |
| Drag Chain | The hook stays in the enemy, and a line of light runs to the caster. It gets brighter the tighter it is and flashes when it holds them back |
| Echoing Slash | The image of the sword hangs where the run began, and a ring turns and closes around it until it leaves |
| Slipstream | Long flat streaks of wind run along both sides of the lane |
| Planted Blade | Up to three flat waves roll out one after another, more and larger ones the more the blade has held |
| Blade Counter | Two thin edges at the hips point to the attacker. The counter is one straight thrust with a star |
| Shared Rush | A soft ring rises along the ally who is healed |
| Wide Sweep | One wide level cut from right to left, and wind from its edge to where everybody is dragged |

## How they feel

The goal is the most fun action combat in Minecraft, good enough to stand next to games made only for that. So skills are
measured against those games and not against other Minecraft servers.

1. **Every press does something at once.** Body, sound and model react in the next tick, even if the hit comes later.
2. **A hit is seen where the player looks.** What happens behind the camera does not exist for the caster.
3. **Windup, hit, follow-through.** The hit takes 1 to 3 ticks. After it the body keeps a bit of the motion.
4. **Something builds up, and the player lets it go.** A skill that only makes other hits stronger needs a visible count and
   an end that the player triggers.
5. **The last hit is the biggest.** Series get faster or larger and do not just stop.
6. **One skill flows into the next.** Momentum stays, and every discipline has a combo that is fun without an enemy.
7. **Good play is seen and heard:** from behind, with the tip, perfectly timed, full count. Each has its own sound.
8. **Being hit is fair.** Whoever loses a fight knows which skill it was and what the answer would have been.

### Shared basics

They are built and tuned in the `feel` section of combat.yml. Skills call `impact(target, way, Impact.HEAVY)` and aim with `aimedStep`:

| Part | What it does | How |
|---|---|---|
| **Impact** in four levels | Light: sound and flash. Medium: 1 tick stop. Heavy: 2 ticks and a push. Huge: 3 ticks, the client of the caster slows down for 2 | One call in every skill instead of own rings and shards. Stops caster, target and the animation of the model together. In groups only the first target stops the caster |
| **View** | No shake. The picture gives way a little in the direction of the own heaviest blows and comes back at once | In our shader, by 0.7 % of the view at most, so aim never moves. Can be turned off in /settings |
| **Enemies react** | They bend away from the blow, stagger, are thrown with weight, slide and hit walls | Direction from the blow, poses in our mob models. Bosses show it in their stagger |
| **Cancel rules** | A windup can be left with a dodge (costs the cooldown in part), the end of a skill by any skill or hit | One table for all: windup, hit, end. Skills say when each begins |
| **Aim help** | Melee skills step up to 1.5 blocks to an enemy near the crosshair and turn the blow, not the camera, by up to 15° | Weaker against players. Off for everything that is thrown or shot |
| **Hit confirmation** | Hit, strong hit, kill and blocked each sound different, also in a crowd | Short dry layer under the sound of the skill, only for the caster |
| **Ping** | The body moves at once on the client, hits count from where the player saw the enemy, up to 150 ms | Look back at positions of the last ticks. Dodges always win against it |

To judge in game first: slowing the client down on huge hits, and the view in first person.

### What to measure against

| Discipline | Feels like | What we take |
|---|---|---|
| Guardian | Parry in Sekiro, Reinhardt | the perfect block is the best sound in the game |
| Hierophant | Paladins in Diablo, glaives in Monster Hunter | wide, heavy, burning follow-up |
| Inquisitor | the axe in God of War | throw, fight without it, call it back through everyone |
| Cutthroat | dash strikes in Hades | never standing still, rhythm of dash and cut |
| Shadow | Zed and Talon | being in two places, the enemy looks the wrong way |
| Sharpshooter | grapple in Titanfall, charged beams in Overwatch | swing, one shot that counts |
| Bladeweaver | Magik in Marvel Rivals, Devil May Cry | gates into the fight, drag, launch, finish |
| Swordstorm | 1.8 PvP with air combos | tempo, keeping somebody in the air |
| Vanguard | greatsword in Monster Hunter | commit, one blow that stops the world |

### Example: Blade Gate

Today each hit sends a blade out of a gate behind the shoulders. It is strong, but it does not feel like it:
the gates are behind the camera, the blade arrives four ticks after the own hit and looks like a late echo of it, there is
nothing to decide after the press, and after the last blade it simply ends.

New:
- The gates stand ahead on both sides, at the edge of the view. Hits alternate left and right, and the blade strikes from
  the side **together with** the hit, so every blow becomes a cross.
- **The blades stay stuck in the enemy,** up to six, also in different ones. Their hilts show the count, and each one sounds
  a step higher than the one before.
- **Press again: all of them are torn out at once** and fly back to the gates through everything between. Each one hurts again
  and drags its enemy towards the caster. With all six it is a huge impact that throws them up. If the time runs out, the
  gates do it themselves, but weaker.
- Hits with skills count too: Blade Slash, Dash and Whirl each put a blade into everyone they hit. So it opens a combo:
  Gate, Chains, Whirl, tear out, Dash after them into the air.
- Blade Step while blades are stuck: the caster can come out of the gate next to the aimed enemy that carries one.
- Demon form: two blades with each hit, up to twelve.
- Damage: about half of today's for the blade that goes in, the rest for the tear. Full count is worth more than today.

Blood Craze and Holy Fire have the same problem (a state without an end) and get the same cure.

### One combat language

Every discipline can start, carry and end a combo, and all of them use the same three things. So a player who knows one
discipline understands the others, and groups can work together without planning it.

| Part | What it is | In code |
|---|---|---|
| **In the air** | Somebody who was thrown up is held by every hit, together with a caster who is up there. Each hit holds less, up to six on creatures and two on players. A slam brings them down hard and leaves them off balance | `openings().launched(caster, target)` after the push, `openings().slam(caster, target, Impact.HEAVY)` |
| **Off balance** | For two seconds the next finisher of anybody deals 30 % more, 15 % against players, and sounds like it. It comes from perfect blocks, interrupts, broken guards, walls and slams. It is no control: whoever is off balance can still act | `openings().throwOff(caster, target)`, `damage * finisher(target)` |
| **Link** | A skill that comes right after a certain other one is different, not just stronger. The caster hears each link, a step higher every time | `linked(Other.class, ticks)`, `Combo.note` for second presses |

Every discipline has **openers** (O), which throw off balance or up, and one or two **finishers** (F), which use it.

### Does it feel good? The test for every skill

1. **Pressed without an enemy** it is already fun: the body moves, something swings, flies or breaks, and the sound fits.
2. **There is a moment the player hits:** a second press, a catch, a distance, an angle, a direction. Hitting it is seen and heard at once.
3. **It ends with its strongest moment.** Nothing just runs out. What builds up has a visible count and is let go by the player.
4. **The hit is where the eyes are,** in front of the caster, and never behind the camera or only in a number.
5. **It says what comes next:** where it leaves the caster and the enemy, another skill wants to be pressed.
6. **Nothing is waited for.** After a quick skill the next press counts within 6 ticks, after a heavy one within 12.

Keys on the hotbar cannot be held in Minecraft. What should be held or released uses a second press, right-click, jump or sneak.
What a support skill does for allies has to be felt by its caster too: a sound for each ally it reached, and something that comes back.

### What changes

The idea of every skill stays. Major changes are marked with **!**. Impact levels are L, M, H and X for huge.

**Guardian** *Sekiro in heavy armour: the block is the attack.* Combo: Shout into the group, block, bash three blocks through them, send the Bastion after them.

| Skill | Impact | Change |
|---|---|---|
| Shield of Faith **!** O F | L, perfect H | The first 7 ticks of the raised shield are a perfect block: nothing gets through, attacker off balance, half a second of hitstop for creatures, projectiles fly back to where the caster looks, all three stars light up and the shield is ready again. The bash after it charges three blocks and carries everyone in the way along. Each block lights one of three stars on the shield, and a bash with three lit ones is a finisher that heals allies |
| Light of Purification **!** | M | A lantern slams down in front of the caster. Each effect it takes off an ally becomes a light that flies to the caster's shield, one after the other, rising in tone, and lights studs there. Enemies inside are blinded off their swing: their running windup is set back |
| Wave of Healing **!** | L, caught M | The wave is thrown where the caster looks. Press again just as it comes back to catch it: speed, and the next one goes out at once, faster, up to three times with less healing. It pushes enemies a step along on its way |
| Shout of Resolve **!** O | H | Leaps to an ally or to any place aimed at, in a curve that gets faster. The landing throws enemies back and turns those who were about to strike off balance. Jump during the flight lands early |
| Bastion of Resolve **!** F | H | Press again: the shields fold together and run to where the caster looks as a wall of steel that pushes enemies. What it took decides how far and how hard. Blocks inside charge it. Sneaking no longer bursts it, as people sneak by accident |

**Hierophant** *Diablo's fire with the reach of a glaive.* Combo: Chain in, two hits with the outer edge, Burst, Kindle during it, ride the Verdict after them.

| Skill | Impact | Change |
|---|---|---|
| Kindle **!** | L | No pause and possible during every other skill, which then still catches fire. Kindling within 7 ticks after a hit with the glaive is a flash kindle: fire jumps to the target and gives back some Wrath |
| Wrathful Burst O | M, kindled H | Two ticks of drawing in, then it throws out. Enemies that hit a wall or the ring are off balance. Right after a Chain the burst throws up instead of back |
| Hierophant's Verdict **!** F | H | A real leap with the glaive, farther after a sprint. It strikes down enemies in the air. Kindled the caster rides the wall of fire as long as they walk forward and jumps off with jump, which keeps the speed |
| Chain of Purification **!** O | M | Jerk, then the enemy stops right at the outer edge of the glaive, where hits count double. Press again while it pulls to swing them around to where the caster looks. Against something too heavy the caster is pulled instead |
| Celestial Barrier **!** | H | Each hit it takes rings and lights a feather. Bursting it within half a second after a hit is a perfect burst: double, and allies inside get speed and a readied hit |

**Inquisitor** *God of War with a spear.* Combo: throw, three thrusts with the tip, call the spear back through them, catch, Purge, Smite.

| Skill | Impact | Change |
|---|---|---|
| Condemn **!** O | M | Thrown hard, sticks with a shudder. Call it back: it comes faster and faster and drags everyone along to just in front of the caster. Press again as it arrives to catch it: a spin that hits all around and the next throw is ready. Missing the catch costs nothing. Enemies dragged into each other are off balance |
| Spear Thrust | L, tip M | Step forward. A hit with the tip makes the next thrust ready at once, up to three in a row, each longer and faster, the third one goes through everything |
| Holy Smite **!** F | M to X | Without Judgement small and after 4 ticks, with all of it slow, heavy and the biggest normal hit of the kit. It follows the enemy until just before it lands. On the planted spear it first drags everyone around under the hammer and then drives the spear deeper |
| Purging Strike O | H | Pulls the enemy close. An interrupt stops them, and the enemy is off balance and turned away. Always tears off one good effect, which flies to the caster as light, heals and readies the weapon |
| Holy Fire **!** | L, end H | Each Judgement given lights a thorn of the crown, up to eight. Press again to throw the crown: it closes around whoever it reaches and bursts with every lit thorn |

**Cutthroat** *Hades. Never stand still.* Combo: dash through, stab in the back, dash, whirl, dash, Mangle.

| Skill | Impact | Change |
|---|---|---|
| Blade Dash **!** | L | Full speed at once, soft end. Press again while walking another way to turn once for free, or press the same way to queue the next dash. The Wounds open one per tick when the dash stops, each a tone higher |
| Precise Stab O | L, rear M | Windup of 2 ticks. Right after a dash it is a lunge that reaches twice as far. From behind it throws off balance |
| Mangle **!** F | M to H | Hooks go in on the press, rip after 5 ticks, with one tear for each Wound every 2 ticks, and the last is the loudest. They drag the caster along with somebody who runs, unless they sneak. With all Wounds the caster kicks off: forward leads over the enemy to their back, else away. A kill gives the energy back |
| Blood Craze **!** | L, end H | A heart that beats: each hit makes it faster and the caster too, up to eight. Press again or reach the top: it bursts, opens all Wounds around and heals for each. It never just runs out: at the end of the time it bursts with half |
| Whirling Blades | L, L, H | Turns in 7, 5 and 3 ticks, each one larger, the last one as strong as the two before. Can be used while dashing, and a dash carries it along. The last turn throws back whoever has no Wound and rips whoever has one |

**Shadow** *Zed: two places, one kill.* Combo: echo behind them, dagger from both, swap, backstab, the echo stabs from the front.

| Skill | Impact | Change |
|---|---|---|
| Shadow Jump | L | Shorter and harder. The attack out of it comes without delay and counts as from behind if the jump went through the enemy |
| Dagger Throw **!** | L | Faster dagger that leaves the hand with the press and sticks. Press again within 1.5 seconds: the caster appears in front of the enemy and a little above, where they still look at them, or at the wall, and slashes at once. Costs energy, but nothing else |
| Backstab **!** F | M, rear H | 3 ticks. After the slip the view of the caster already looks at the enemy's back. A kill gives energy for the next jump, and for 3 seconds the next blow counts as from behind. That says the same as a moment of Cloak, without hiding anybody |
| Shadow Cloak **!** | M | The body bursts into smoke that stays as decoy. The first hit out of it is a lunge over 5 blocks that counts as from behind and throws off balance |
| Shadow Echo **!** O | L | With an enemy at the crosshair it appears behind them and strikes at once. Swapping within 10 ticks before or after a hit is a cross cut: both strike at once through the enemy between them, who is off balance. Each swap is a short dark flash, never a loss of sight |

**Sharpshooter** *Titanfall with one shot that counts.* Combo: swing in, kick, blast them against the wall, shot in the air while they are off balance.

| Skill | Impact | Change |
|---|---|---|
| Kinetic Launcher **!** O | M | Real swinging on the cable, from blocks and from enemies. Jump lets go and keeps the speed, at the lowest point with a boost. Into an enemy it is a kick that throws off balance and bounces the caster up, ready to aim |
| Concussive Blast | H | Throws the caster back too, unless they sneak. Enemies fly in a line and crash into walls with a stop. In the air it is a second jump. Hitting a Snare throws the whole field |
| Gravity Snare **!** O | M, burst H | The pull grows with time and is heard. From half of its time on it is ripe: a full shot then throws everyone up, where the next shot is waiting for them. Without a shot it falls in by itself, but weaker |
| Piercing Round **!** F | H | Three ticks of stillness, then it releases at once and pushes the caster back in the air. Each further target sounds higher. On somebody in the air or off balance it always counts as a headshot. A kill gives all Focus back and it is ready again at once |

**Bladeweaver** *Magik and Devil May Cry.* Combo: Gate, Step in, Chains, Whirl up, hits in the air, tear out, Dash slams down.

| Skill | Impact | Change |
|---|---|---|
| Blade Step | L | Speed goes on through the gate. An attack within 10 ticks after it cuts already on the way out |
| Blade Slash | M | A step into it. Out of a Dash it is fired without stopping it. Each enemy hit is heard as a charge that comes back. On somebody in the air it carries them along |
| Blade Dash **!** O F | H | Takes the first enemy up. Attacks up there hold both. Press again in the air: both come down with the blade first, everyone below is hit |
| Blade Whirl O | L, L, H | Speeds up, the second turn pulls in, the third throws up |
| Blade Chains **!** O | M | Chains go in and pull tight, press again to pull everyone to where the caster looks: to the feet, to the side or up. Otherwise they pull by themselves. Who crashes into another is off balance |
| Blade Gate **!** F | M, end X | See the example above |

**Swordstorm** *1.8 PvP with air combos. Few rules, high tempo.* Combo: sprint slash, hook, rise together, four hits, slam.

| Skill | Impact | Change |
|---|---|---|
| Blocking O | L, perfect M | A block in the first five ticks throws the attacker off balance and turns the next three hits into storm cuts |
| Harpoon **!** | M | Fast flight. The hook bites, and three ticks later it tugs hard to the side the caster looks to by then, without a stun. In the air, or while sneaking, it pulls the caster to the enemy instead |
| Charging Slash | M | A run through everyone without a windup. Ends behind the enemy if they are close. Each enemy on the way takes a second off its cooldown |
| Rising Cut **!** O F | H | Hold jump to go up with the enemy. Up to four hits hold both. Press again in the air, or the last hit: slam down. Into thin air it costs half the cooldown |

**Vanguard** *Monster Hunter: commit, then one blow that stops the world.* Combo: break the guard, cleave them together, charged swing.

| Skill | Impact | Change |
|---|---|---|
| Shield (right-click) O | L, perfect H | The same perfect block as the others, so a duel with swords and axes is about timing |
| Shield Breaker O | M, guard X | Step in with the weight of the axe. On a guard it is the loudest hit of the discipline and throws off balance. On nobody the axe sticks in the ground for a moment, and the next skill pulls it out faster |
| Sweeping Cleave | H | Carries the caster a step along. Each enemy slows the swing a little, like cutting through something heavy, and the last one flies. Pressed again right away it swings back once, the other way |
| Executioner's Swing **!** F | H to X | Press once to lift, and again to strike. The axe passes three steps within a second, each with a sound and a glow, and the caster walks slowly. Released exactly on the third step it is a true charge. It strikes whoever is aimed at by then. Momentum is only spent on a hit. A dodge in between charges on. A kill sends the blow on through the ground to the next enemy |

### How we know it is fun

- **Feel room:** a training place with one dummy, a group, a moving enemy and one that hits back. Every skill is played
  there for five minutes. If nobody wants to press it again without a reason, it is not done.
- **Film of each skill** in ticks: press, first reaction, hit, stop, next action possible. First reaction within one tick,
  the next action no later than 6 ticks after a quick hit and 12 after a heavy one.
- Numbers are only set again when the feel is right. Then tooltips in both languages and the settings in Hermes follow.

## Skills that could look alike

| Group | Solved by |
|---|---|
| Bastion, Celestial Barrier, Aegis: three domes | roof of shields, closing wings, and only the ultimate keeps the dome |
| Holy Smite, Light of Purification: two pillars | falling hammer, lantern on the ground |
| Wrathful Burst, Holy Fire: two rings of fire | low flames around a flat ring, walking crown of thorns |
| Whirling Blades, Blade Whirl: two whirls | two trails in three hard jerks, one sweep that goes round without a stop |
| Blade Chains, Chain of Purification, Harpoon, Kinetic Launcher: four ropes | blades as links, censer, bare hook, grapple with winch |
| Precise Stab, Backstab: the same dagger | short stab with a needle, two arcs that close around the enemy |
| Six short dashes | red line, torn shadow, flat portals, low burning line, pale line at the chest, cable |
| Cleave, Verdict, Purging Strike, Shield Breaker: the same swing | wide arc over cracked ground, burning crack, cut that pulls back, thin crack and split shield |

## Order

1. **Shared basics,** above all impact, camera and cancel rules. Tried out with the plain weapon hit and one skill.
2. **Samples: Inquisitor and Blade Gate.** The Inquisitor has skills of all sizes, Blade Gate shows if "build up and let go" works.
   Malte plays both, then size, strength and stops are set for all.
3. Rest of the Bladeweaver, Guardian and Hierophant, then Shadow, Cutthroat and Sharpshooter.
4. Swordstorm and Vanguard. They need few models, but live from the shared basics more than all others.

Also shared: own weapon on thrown and swung effects, quieter versions for others in crowds, one short volume for trails.

**Check for each discipline:** all skills in one grey picture from 15 blocks, three ticks after the start. If two of them
can be confused, one changes. The same picture exists once for all 42 skills together at the end.
