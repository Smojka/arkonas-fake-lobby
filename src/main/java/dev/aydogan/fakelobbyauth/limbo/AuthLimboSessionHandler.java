package dev.aydogan.fakelobbyauth.limbo;

import com.velocitypowered.api.proxy.Player;
import dev.aydogan.fakelobbyauth.auth.AuthWorkflow;
import dev.aydogan.fakelobbyauth.util.PlayerMessages;
import net.elytrium.limboapi.api.Limbo;
import net.elytrium.limboapi.api.LimboSessionHandler;
import net.elytrium.limboapi.api.player.LimboPlayer;

final class AuthLimboSessionHandler implements LimboSessionHandler {
    private final AuthWorkflow workflow;
    private final Player player;

    AuthLimboSessionHandler(AuthWorkflow workflow, Player player) {
        this.workflow = workflow;
        this.player = player;
    }

    @Override
    public void onSpawn(Limbo server, LimboPlayer limboPlayer) {
        PlayerMessages.info(player, "Auth lobisine hos geldin.");
        workflow.sendUsage(player);
    }

    @Override
    public void onChat(String message) {
        if (!message.startsWith("/")) {
            PlayerMessages.info(player, "Devam etmek icin /login veya /register kullan.");
            return;
        }
        String alias = AuthWorkflow.parseCommandAlias(message);
        String[] args = AuthWorkflow.parseCommandArgs(message);
        workflow.handleCommand(player, alias, args);
    }
}
