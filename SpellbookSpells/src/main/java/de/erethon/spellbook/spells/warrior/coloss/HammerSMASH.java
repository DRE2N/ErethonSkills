package de.erethon.spellbook.spells.warrior.coloss;

import de.erethon.spellbook.utils.SpellbookFeedback;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.warrior.WarriorBaseSpell;
import de.erethon.spellbook.utils.SpellListeners;
import de.slikey.effectlib.EffectManager;
import de.slikey.effectlib.EffectType;
import de.slikey.effectlib.effect.CylinderEffect;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class HammerSMASH extends WarriorBaseSpell implements Listener {

    private final EffectManager manager = Spellbook.getInstance().getEffectManager();

    private int animationTicks = 0;
    private final Sound sound = Sound.sound(Key.key("entity.bat.takeoff"), Sound.Source.PLAYER, 0.5f, 0);
    private final Sound chargeSound = Sound.sound(Key.key("block.note_block.basedrum"), Sound.Source.PLAYER, 0.5f, 0);
    private final Sound impactSound = Sound.sound(Key.key("entity.ender_dragon.hurt"), Sound.Source.PLAYER, 0.5f, 0);
    private final double pushVector = data.getDouble("pushVector", 0.3);

    private final int smashAfterTicks = data.getInt("smashAfterTicks", 20);

    private final Set<FallingBlock> blocks = new HashSet<>();

    public HammerSMASH(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = 120;
    }

    @Override
    public void onReady() {
        SpellListeners.register(this);
    }

    @Override
    public boolean onCast() {
        return super.onCast();
    }

    @Override
    protected void onTick() {
        animationTicks++;
        if (animationTicks < 5) {
            caster.playSound(chargeSound);
        }
        if (animationTicks == 5) {
            Vector loc = caster.getLocation().getDirection().clone().setY(0);
            caster.setVelocity(new Vector(0, pushVector, 0).add(loc));
        }
        if (animationTicks >= 5 && animationTicks <= 10) {
            caster.playSound(sound);
        }
        if (animationTicks == 10) {
            //new Animation(new AnimationStage(new AnimationPart(0, 20))).run(caster);
        }
        if (animationTicks == smashAfterTicks) {
            SpellbookFeedback.send(caster, "<red><bold>SMASH!");
            spawnFallingBlocks(caster.getLocation());
            CylinderEffect effect = new CylinderEffect(manager);
            effect.setLocation(caster.getLocation());
            effect.iterations = 100;
            effect.type = EffectType.REPEATING;
            effect.particle = Particle.DUST;
            effect.particleSize = 1f;
            effect.color = Color.GRAY;
            effect.duration = 20 * 50;
            effect.height = 0.5f;
            effect.radius = 6.5f;
            effect.start();
            caster.playSound(impactSound);
            Set<LivingEntity> affectedForTrait = new HashSet<>();
            caster.getLocation().getNearbyEntitiesByType(LivingEntity.class, 6).forEach(entity -> {
                if (entity == caster || !Spellbook.canAttack(caster, entity)) {
                    return;
                }
                entity.damage(Spellbook.getVariedAttributeBasedDamage(getData(), caster, entity, false, Attribute.ADVANTAGE_PHYSICAL), caster, PDamageType.PHYSICAL);
                affectedForTrait.add(entity);
            });
            triggerTraits(affectedForTrait);
          }
    }

    private void spawnFallingBlocks(Location origin) {
        Random random = new Random();
        for (int i = 0; i < 10; i++) {
            Location location = origin.clone().add(random.nextInt(-2, 2), 1, random.nextInt(-2, 2));
            BlockData blockData = location.getWorld().getHighestBlockAt(location).getBlockData();
            FallingBlock block = origin.getWorld().spawnFallingBlock(location.getWorld().getHighestBlockAt(location).getLocation(), blockData);
            block.setDropItem(false);
            block.setHurtEntities(false);
            block.setVelocity(new Vector(random.nextDouble(-1, 1), 0.8, random.nextDouble(-1, 1)));
            blocks.add(block);
        }
    }

    @EventHandler
    private void onBlockLand(EntityChangeBlockEvent event) {
        if (blocks.contains(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @Override
    protected int lingerTicks() {
        return 600; // The blocks would become part of the world where they land. The server removes them after that time.
    }

    @Override
    protected void onTickFinish() {
        blocks.forEach(FallingBlock::remove);
        SpellListeners.unregister(this);
    }

    @Override
    public List<Component> getPlaceholders(SpellCaster c) {
        spellAddedPlaceholders.add(Component.text(Spellbook.getVariedAttributeBasedDamage(getData(), caster, caster, false, Attribute.ADVANTAGE_PHYSICAL), ATTR_PHYSICAL_COLOR));
        placeholderNames.add("damage");
        return super.getPlaceholders(c);
    }
}
