package dev.aydogan.fakelobbyauth.auth;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import dev.aydogan.fakelobbyauth.util.PlayerMessages;

public final class AuthCommand implements SimpleCommand {
    private final AuthWorkflow workflow;

    public AuthCommand(AuthWorkflow workflow) {
        this.workflow = workflow;
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        if (!(source instanceof Player player)) {
            PlayerMessages.error(source, "Bu komut sadece oyuncular icin.");
            return;
        }
        workflow.handleCommand(player, invocation.alias(), invocation.arguments());
    }
}
