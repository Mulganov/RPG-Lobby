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

    @Test
    void onlyZeroMeansClosedAndTheServerDecidesWhoCanWake(){
        assertFalse(mode("prod", false, null).maintenance());
        assertFalse(mode("prod", false, null, 30).maintenance());
        assertTrue(mode("prod", false, null, 0).maintenance());
        assertFalse(mode("test", false, null, 0).canWake());
        assertTrue(mode("test", false, "sleeping", 0).canWake());
    }

    private LobbyApi.Mode mode(String environment, boolean denied, String state){
        return mode(environment, denied, state, null);
    }

    private LobbyApi.Mode mode(String environment, boolean denied, String state, Integer seconds){
        return new LobbyApi.Mode("server", "BuildBorn", null, environment, false, 0, 0, false, denied, false,
                state, seconds);
    }
}
