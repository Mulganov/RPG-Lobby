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

    @Test
    void readsMaintenanceForEachServerIndependentlyOfLoadAndRoleAccess(){
        String json = """
                {"modes":[{"serverId":"mode:buildborn:prod","servers":[
                  {"serverId":"open","health":"green","canJoin":true},
                  {"serverId":"closed","health":"green","maintenanceSeconds":0,"canJoin":true},
                  {"serverId":"full","health":"red","maintenanceSeconds":0,"canJoin":false},
                  {"serverId":"scheduled","health":"green","maintenanceSeconds":90,"canJoin":true}
                ]}]}
                """;
        LobbyApi.Response response = new com.google.gson.Gson().fromJson(json, LobbyApi.Response.class);
        LobbyApi.Mode pool = response.modes().getFirst();
        assertFalse(pool.maintenance());
        assertFalse(pool.servers().getFirst().maintenance());
        assertTrue(pool.servers().get(1).maintenance());
        assertTrue(pool.servers().get(1).canJoin());
        assertTrue(pool.servers().get(2).maintenance());
        assertFalse(pool.servers().get(2).canJoin());
        assertFalse(pool.servers().getLast().maintenance());
        assertTrue(pool.servers().getLast().maintenanceSeconds() == 90);
    }

    @Test
    void readsServerChoicesWithoutChangingOldModeEntries(){
        String json = """
                {"modes":[{"serverId":"mode:buildborn:prod","servers":[
                  {"serverId":"prod-2","tps":19.75,"windowMs":10000,"health":"green","canJoin":true},
                  {"serverId":"prod-1","health":"red","canJoin":false}
                ]},{"serverId":"mode:buildborn:prod"}]}
                """;
        LobbyApi.Response response = new com.google.gson.Gson().fromJson(json, LobbyApi.Response.class);
        LobbyApi.Mode pool = response.modes().getFirst();
        assertTrue(pool.hasServers());
        assertFalse(response.modes().getLast().hasServers());
        LobbyApi.Mode server = pool.servers().getFirst();
        assertFalse(server.hasServers());
        assertTrue(server.canJoin());
        assertTrue("prod-2".equals(server.serverId()));
        assertTrue(server.tps() == 19.75 && server.windowMs() == 10000);
        assertFalse(pool.servers().getLast().canJoin());
    }

    private LobbyApi.Mode mode(String environment, boolean denied, String state){
        return mode(environment, denied, state, null);
    }

    private LobbyApi.Mode mode(String environment, boolean denied, String state, Integer seconds){
        return new LobbyApi.Mode("server", "BuildBorn", null, environment, false, 0, 0, false, denied, false,
                state, seconds, null, null, null, null);
    }
}
