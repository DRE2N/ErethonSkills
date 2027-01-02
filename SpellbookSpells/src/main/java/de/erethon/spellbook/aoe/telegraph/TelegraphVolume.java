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

    // The light around the ultimate of every discipline. Whatever is solid in it is a model of Daedalus.

    /** Threads woven around a creature. */
    LOOM,
    /** Wind and jumping sparks around a creature. */
    TEMPEST,
    /** A shield of honeycombs along the edge of a circle, with veils of light. */
    SANCTUM,
    /** Smoke and souls that wind around a creature and close in while the time of the area runs out. */
    SOULS,
    /** A shaft of light with rings of letters that sink during the charge and hit the ground with it. */
    VERDICT,
    /** A black ray along a rectangle or lane. Its source grows at the start during the charge. */
    SINGULARITY,
    /** Lava, dust and glowing stones, thrown out from the middle. */
    ERUPTION,
    /**
     * Burning wings on the back of a creature and a sun behind its head, without any mark on the ground. For floating
     * circles. Its stages are 0 rise and fly, 1 dive, 2 beat down and spread, 3 a short beat. What it is filled with lights
     * the rays of the sun.
     */
    SERAPH,
    /** Blood that is drawn in during the charge and bursts with it. */
    BLOODTIDE,
    /**
     * The burning trail of a blade that is swung in front of a creature, without any mark on the ground. For cones: the angle
     * says how the swing is tilted, with 0 for a level one from right to left and 90 for one from above, and the inner
     * radius is its height above the ground.
     */
    SWING,
    /**
     * A scythe of shadow that goes level through the middle of a circle and lands with the charge, and the souls it tears
     * out. The reaper stands behind the middle and looks along the direction of the area.
     */
    REAP,
    /**
     * A ray out of a dark sphere: light is drawn in during the charge, then the ray runs for as long as the area stays.
     * Without any mark on the ground. Only for cones that are aimed with {@link Telegraph#aim}.
     */
    FOCUS,
    /** A sun that bursts out of the middle with the charge, or at once without one: a shell of light, rays along the ground, sparks. */
    SUNBURST,
    /** Black fire close around a creature that only glows at its edges. It gets higher with the radius, from 1.65 to 2.3. */
    DARKFIRE,
    /** The ground tears open, glows and cools down, without any other mark. See {@link Telegraph#crack} and {@link Telegraph#cracks}. */
    CRACK,
    /** A thread of fire that hangs over the middle during the charge, then a crown of black fire that bursts to the edge. */
    HELLFIRE,
    /** Dark smoke that lies low over a circle and can be looked over. It puffs out at once and gets patchy before its time is over. */
    SMOKE,
    /** A wall of fire: across the middle of a rectangle without any mark on the ground, to be moved along, or around a circle. */
    CURTAIN
}
