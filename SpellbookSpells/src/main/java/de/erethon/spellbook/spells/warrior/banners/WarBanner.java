package de.erethon.spellbook.spells.warrior.banners;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.spells.warrior.WarriorBaseSpell;
import de.erethon.spellbook.utils.TransformationUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Wolf;
import org.bukkit.inventory.ItemStack;

import java.util.List;

@AllySupport
public class WarBanner extends WarriorBaseSpell {
    protected ItemStack itemStack;
    private ItemDisplay banner;
    protected Wolf bannerHolder;
    public int radius = data.getInt("radius", 5);
    private final int bannerHealth = data.getInt("bannerHealth", 20);
    private Telegraph area;

    public WarBanner(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        itemStack = new ItemStack(Material.RED_BANNER);
    }

    protected void spawnBanner(Location location) {
        bannerHolder = location.getWorld().spawn(location, Wolf.class, wolf -> {
            wolf.setCustomName("War Banner");
            wolf.setInvisible(true);
            wolf.getAttribute(Attribute.MAX_HEALTH).setBaseValue(bannerHealth);
            wolf.setSilent(true);
            wolf.setOwner((AnimalTamer) caster);
            banner = location.getWorld().spawn(location, ItemDisplay.class, itemDisplay -> {
                itemDisplay.setItemStack(itemStack);
                itemDisplay.setPersistent(false);
                //itemDisplay.setTransformation(TransformationUtil.scale(itemDisplay.getTransformation(), 2));
            });
            wolf.addPassenger(banner);
        });
        area = telegraphCircle(location, radius).color(Spellbook.parseColor(data.getString("ringColor", "16777215")))
                .aura().follow(bannerHolder).show();
    }

    @Override
    protected void onTick() {
        if (area != null) area.radius(radius);
    }

    @Override
    protected void cleanup() {
        if (area != null) area.close();
        banner.remove();
        bannerHolder.remove();
    }

    @Override
    public List<Component> getPlaceholders(SpellCaster c) {
        spellAddedPlaceholders.add(Component.text(radius, VALUE_COLOR));
        placeholderNames.add("radius");
        return super.getPlaceholders(c);
    }
}
