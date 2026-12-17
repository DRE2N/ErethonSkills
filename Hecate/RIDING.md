# Riding in Erethon

Open `/mount` and select a creature to see both training ranks, its technique
and the summon action. Riding costs one account mastery point. The stable
is also accessible from `/mastery` and `/mastery stable`. Dismount to dismiss it. A friend can right-click a Wyrm or Tidewing to join the driver.

| Companion | Quick call | Technique | One-ride challenge |
| --- | --- | --- | --- |
| Lantern Wyrm | `/mount wyrm` | Follow the road for a passive speed bonus. Hold sprint after learning Gallop. | Visit 24 different road sections. |
| Tidewing | `/mount ray` | Call from open water. Steer like a raft. | Visit 16 different water sections. |
| Veilstrider | `/mount strider` | Learn Gallop. Run forward, charge a jump, tap sprint and release jump near the edge. | Land 12 blocks away with at most three blocks of descent. |
| Shardback | `/mount geode` | Learn High Leap. Walk over two-block steps or charge a full jump from a ledge. | Land seven blocks above takeoff. |

Each challenge awards one account mastery point once. A section is an 8 × 8
square. Dismounting ends the outing. Roads use the world datapack biome
`erethon:road`. Paving a floor does not make it a road.

## Companion training

Select a companion in `/mount` to spend the same account mastery points as
in `/mastery`. Each rank costs one point by default. Rank I requires the
creature’s riding unlock and rank II requires rank I. The one-ride challenges
remain optional sources of points. Riding distance no longer grants ranks.
Completed legacy ranks carry over without reducing the available balance.

When updating a customized masteries.yml, merge the eight companion entries
from the bundled defaults and adapt their track and prerequisite IDs in Hermes.

| Companion | Rank I | Rank II |
| --- | --- | --- |
| Lantern Wyrm | 12% faster on roads | 25% less gallop drain |
| Tidewing | Surface from 24 blocks deep | 8 seconds of Dolphin’s Grace on dismount outside combat |
| Veilstrider | Burst costs 60 energy | Burst lasts 0.2 seconds longer |
| Shardback | 12% faster on land | 12% stronger jumps |

## Content and art

Hermes manages the progression costs, prerequisites, names and descriptions in
Hecate → Masteries. Keep the MOUNT, GALLOP and HIGH_LEAP effects when editing.
Travel looks use the existing HORSE color field for the coat and TRAIL for
particles. Legacy style and armor fields do not affect the new geometry.
Looks can be rewarded through the existing QuestsXL travel_look action.

Daedalus exports the bundled models during resource pack generation. Edit
`mounts.mjs` in Daedalus and run `node mounts.mjs` with Node 24 to regenerate.
The item definitions reference per-coat models that inherit the shared body or
limb geometry. For each new species include all seven coat colors. Keep
textures under textures/item for the Minecraft 26.3 item atlas.

The companions use native vehicle prediction. The server keeps the carrier
tracked and animates item displays attached to the driver. Hecate sets hecate:steed and
hecate:steed_coat before the driver mounts. Hiding the carrier with hideEntity
would prevent steering. Test changes with two clients including a late viewer,
rear passenger dismount, combat, forbidden regions, logout and a pack reload.
