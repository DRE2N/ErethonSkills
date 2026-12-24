# ErethonSkills
Maaaagic!

* %skill_cooldown%
* %skill_range%
* %skill_duration%
* %skill_radius%
* %skill_energy%

* %attribute_<name>%

## Optional Hecate attribute curves

Add `attributeCurves` to a class file under `plugins/Hecate/classes/` to test
the `Skalierungen` progression formula over character levels 1–20. Each curve
sets that attribute's base before equipment and effects. Attributes without a
curve use the discipline's `levelBonuses` (see below). Restart the server to
test class configuration changes with existing characters.

```yaml
attributeCurves:
  "minecraft:advantage_physical":
    base: 7.1
    multiplier: 1.0
    growth: 0.045
    exponent: 1.15
```

The value is `base × multiplier × (1 + growth × (level − 1))^exponent`.
The optional `multiplier` defaults to `1.0`.

## Level bonuses of a discipline

`levelBonuses` in a file under `plugins/Hecate/traitlines/` adds to the default
of an attribute, from the bonus at level 1 to the one at level 20.

```yaml
levelBonuses:
  attack_speed: -2                                # the same at all levels
  stat_healingpower: {from: 10, to: 50}           # a straight line
  stat_cdr: {from: 0, to: 20, bend: 1.5, every: 5} # rises late, only at levels 5, 10, 15 and 20
levelUpMessage: {en: "Level <level>!", de: "Stufe <level>!"} # optional, for all levels
levelMessages:
  10: {en: "Pick a style.", de: "Wähle einen Stil."} # optional, instead of the one above
```

Files with a `characterLevels` table, one entry per level, still work. An
attribute in `levelBonuses` replaces its values in that table.
