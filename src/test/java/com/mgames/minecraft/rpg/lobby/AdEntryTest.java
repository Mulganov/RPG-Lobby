package com.mgames.minecraft.rpg.lobby;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdEntryTest {

    private static final String ID = "dd7eec17-701c-46b7-8f60-bac840e5eb28";
    private static final long JOINED_AT = 1798214400000L;

    @Test
    void preservesSessionAndNormalizesVirtualHost(){
        InetSocketAddress address = InetSocketAddress.createUnresolved("Video-02.PLAY.MulganovCraft.com.", 25565);
        LobbyApi.AdEntry entry = LobbyApi.AdEntry.from(ID, JOINED_AT, address, false);

        assertEquals(new LobbyApi.AdEntry(ID, "video-02.play.mulganovcraft.com", 25565, false, JOINED_AT), entry);
    }

    @Test
    void keepsTransferFlagAndExplicitPort(){
        InetSocketAddress address = InetSocketAddress.createUnresolved("play.mulganovcraft.com", 25566);

        assertEquals(new LobbyApi.AdEntry(ID, "play.mulganovcraft.com", 25566, true, JOINED_AT),
                LobbyApi.AdEntry.from(ID, JOINED_AT, address, true));
    }

    @Test
    void missingAddressPreservesTransferFlag(){
        assertEquals(new LobbyApi.AdEntry(ID, "", 0, true, JOINED_AT),
                LobbyApi.AdEntry.from(ID, JOINED_AT, null, true));
    }

    @Test
    void invalidNamesDoNotBecomeCampaigns(){
        for (String host: new String[]{"", "yt.play.mulganovcraft.com..", "yt.play.mulganovcraft.com\0extra", "x".repeat(254)}){
            InetSocketAddress address = InetSocketAddress.createUnresolved(host, 25565);
            assertEquals("", LobbyApi.AdEntry.from(ID, JOINED_AT, address, false).host());
        }
    }
}
