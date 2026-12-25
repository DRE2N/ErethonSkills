package de.erethon.spellbook.aoe.telegraph;

/**
 * Light that stands in the air above an area. With a charge it appears when the charge lands, unless noted otherwise.
 * It gets faint for whoever stands inside it, so that they still see what they are fighting.
 */
public enum TelegraphVolume {

    // The order is the number the shader knows the volume by.
    NONE,
    /** Blades that circle at different heights for as long as the area stays. */
    BLADES,
    /** One sweep through a cone, or once around a circle. */
    SLASH,
    /** A funnel of torn ribbons that already grows during the charge. */
    VORTEX,
    /** A shield over the area. Small ones close around a single creature. Frost and shadow look like ice. */
    DOME,
    /** Light that falls from the sky and arrives when the charge lands. */
    PILLAR,
    /** A wall that runs from the middle to the edge. */
    WAVE,
    /** A level ray along a rectangle or lane. */
    BEAM,
    /** Thorns that break out of the ground from the middle to the edge and stay as long as the area. */
    SPIKES,
    /** Slabs of rock that are thrown up from the middle to the edge. */
    ROCKS,
    /** Spears that fall from the sky and stick in the ground. They land with the charge. */
    SPEARS,
    /** A black sphere with a glowing disc that already grows during the charge. */
    ORB,
    /** Fire on the whole area, highest along its edge. */
    FLAMES,
    /** Bolts from above that strike the area again and again. */
    LIGHTNING,

    // One for the ultimate of every discipline.

    /** Threads woven around a creature, with daggers that circle outside of them. */
    LOOM,
    /** Wind and jumping sparks around a creature. */
    TEMPEST,
    /** A cathedral of coloured glass along the edge of a circle. */
    SANCTUM,
    /** A skull above a creature. Its jaw drops while the time of the area runs out. */
    SKULL,
    /** One huge sword that hangs in the air during the charge and falls with it. */
    SWORD,
    /** A black ray along a rectangle or lane. Its source grows at the start during the charge. */
    SINGULARITY,
    /** Slabs, lava and flying stones, thrown out from the middle. */
    ERUPTION,
    /** Six wings of fire and a halo behind a creature. */
    SERAPH,
    /** Fangs around the edge that grow during the charge and snap shut with it. */
    MAW
}
