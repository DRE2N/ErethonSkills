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
    BEAM
}
