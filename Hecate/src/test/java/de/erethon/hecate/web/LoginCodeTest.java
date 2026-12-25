package de.erethon.hecate.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginCodeTest {

    @Test
    void codesAreEasyToType() {
        for (int i = 0; i < 200; i++) {
            assertTrue(WebAccountService.newLoginCode().matches("[A-HJKMNP-Z2-9]{8}"));
        }
    }

    /** The website computes the same. */
    @Test
    void hashIsPlainSha256() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", WebAccountService.hashLoginCode("abc"));
    }
}
