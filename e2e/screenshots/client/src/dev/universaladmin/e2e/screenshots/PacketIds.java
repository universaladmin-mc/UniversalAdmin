package dev.universaladmin.e2e.screenshots;

import com.google.gson.JsonObject;
import net.minecraft.SharedConstants;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.login.LoginProtocols;
import net.minecraft.server.Bootstrap;

/** Prints the numbers of all packets of this version - for the other players, see ../../../../../../extras.mjs. */
public final class PacketIds {

    private PacketIds() {
    }

    public static void main(String[] args) {
        var out = System.out;
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        JsonObject all = new JsonObject();
        all.addProperty("protocol", SharedConstants.getProtocolVersion());
        list(all, "login", LoginProtocols.CLIENTBOUND_TEMPLATE.details(), LoginProtocols.SERVERBOUND_TEMPLATE.details());
        list(all, "configuration", ConfigurationProtocols.CLIENTBOUND_TEMPLATE.details(), ConfigurationProtocols.SERVERBOUND_TEMPLATE.details());
        list(all, "play", GameProtocols.CLIENTBOUND_TEMPLATE.details(), GameProtocols.SERVERBOUND_TEMPLATE.details());
        out.println("packets " + all);
        out.flush();
        Runtime.getRuntime().halt(0);
    }

    private static void list(JsonObject all, String phase, ProtocolInfo.Details toClient, ProtocolInfo.Details toServer) {
        JsonObject ids = new JsonObject();
        toClient.listPackets((type, id) -> ids.addProperty("in " + type.id().getPath(), id));
        toServer.listPackets((type, id) -> ids.addProperty("out " + type.id().getPath(), id));
        all.add(phase, ids);
    }
}
