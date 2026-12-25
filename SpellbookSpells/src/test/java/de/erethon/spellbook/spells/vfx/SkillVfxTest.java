package de.erethon.spellbook.spells.vfx;

import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillVfxTest {

    private static void assertDirection(Vector expected, Vector3f actual) {
        Vector unit = expected.clone().normalize();
        assertEquals(unit.getX(), actual.x, 1e-5);
        assertEquals(unit.getY(), actual.y, 1e-5);
        assertEquals(unit.getZ(), actual.z, 1e-5);
    }

    @Test
    void diagonalBladesPointAlongTheirTravel() {
        String blade = "sig_assassin_sharpshooter_piercinground_lance_f4";
        assertTrue(SkillSignatureVfx.isBlade(blade));
        Vector travel = new Vector(1, 0.4, -2);
        Vector3f painted = new Vector3f(1, 1, 0).normalize();

        assertDirection(travel, SkillVfx.upright(travel, 30).mul(SkillVfx.artRotation(blade)).transform(painted));
    }

    @Test
    void otherArtKeepsItsOwnDirection() {
        String art = "sig_paladin_inquisitor_spearthrust_f4";
        assertFalse(SkillSignatureVfx.isBlade(art));
        assertDirection(new Vector(0, 0, 1), SkillVfx.upright(new Vector(0, 0, 1), 0)
                .mul(SkillVfx.artRotation(art)).transform(new Vector3f(1, 0, 0)));
    }

    @Test
    void theShooterSeesTheFaceOfALyingPlane() {
        Vector travel = new Vector(0, 0, 1);
        Vector3f standing = SkillVfx.upright(travel, 0).transform(new Vector3f(0, 0, 1));
        Vector3f lying = SkillVfx.lying(travel, 0).transform(new Vector3f(0, 0, 1));

        // How much of the plane faces someone who looks along its travel.
        assertEquals(0, Math.abs(standing.z), 1e-5);
        assertTrue(Math.abs(lying.z) > 0.3);
    }

    @Test
    void swingsTurnTheWeaponOutwards() {
        Vector out = new Vector(0.6, 0, 0.8), along = new Vector(0.8, 0, -0.6);
        Quaternionf rotation = SkillSignatureVfx.facing(out, along);
        assertDirection(out, rotation.transform(new Vector3f(1, 0, 0)));
        assertDirection(along, rotation.transform(new Vector3f(0, 1, 0)));
    }

    @Test
    void burstsHaveNoJumps() {
        for (float progress = 0; progress < 1; progress += 0.01f) {
            assertEquals(SkillSignatureVfx.burst(progress), SkillSignatureVfx.burst(progress + 0.0001f), 0.01);
        }
    }
}
