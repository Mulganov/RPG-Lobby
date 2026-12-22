package com.mgames.minecraft.rpg.lobby;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModeWakeTest {

    @Test
    void onlyAllowedSleepingAndStartingTestModesAreClickable(){
        for (String state: new String[]{"sleeping", "starting"}){
            assertTrue(mode("dev", false, state).canWake());
            assertTrue(mode("test", false, state).canWake());
            assertFalse(mode("test", true, state).canWake());
            assertFalse(mode("prod", false, state).canWake());
            assertFalse(mode(null, false, state).canWake());
        }
        assertFalse(mode("dev", false, null).canWake());
        assertFalse(mode("test", false, "offline").canWake());
    }

    private LobbyApi.Mode mode(String environment, boolean denied, String state){
        return new LobbyApi.Mode("server", "BuildBorn", null, environment, false, 0, 0, false, denied, false, state);
    }
}
