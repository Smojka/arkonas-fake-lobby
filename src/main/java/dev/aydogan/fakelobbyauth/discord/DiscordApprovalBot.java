package dev.aydogan.fakelobbyauth.discord;

import dev.aydogan.fakelobbyauth.approval.ApprovalCoordinator;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.db.PendingApproval;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.jetbrains.annotations.NotNull;

public final class DiscordApprovalBot extends ListenerAdapter implements AutoCloseable {
    private static final String PREFIX = "fakeauth:";

    private final PluginConfig.DiscordConfig config;
    private final ApprovalCoordinator coordinator;
    private volatile JDA jda;

    public DiscordApprovalBot(PluginConfig.DiscordConfig config, ApprovalCoordinator coordinator) {
        this.config = config;
        this.coordinator = coordinator;
    }

    public void start() {
        if (!config.enabled()) {
            return;
        }
        try {
            this.jda = JDABuilder.createLight(config.botToken(), GatewayIntent.GUILD_MESSAGES)
                .addEventListeners(this)
                .build()
                .awaitReady();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while starting Discord bot", e);
        }
    }

    public boolean isEnabled() {
        return config.enabled() && jda != null;
    }

    public CompletableFuture<Void> sendApproval(PendingApproval pending) {
        CompletableFuture<Void> result = new CompletableFuture<>();
        JDA current = jda;
        if (current == null) {
            result.completeExceptionally(new IllegalStateException("Discord bot is not started"));
            return result;
        }

        TextChannel channel = current.getTextChannelById(config.channelId());
        if (channel == null) {
            result.completeExceptionally(new IllegalStateException("Discord channel not found: " + config.channelId()));
            return result;
        }

        EmbedBuilder embed = new EmbedBuilder()
            .setTitle("Yeni IP onayi gerekiyor")
            .addField("Oyuncu", pending.realName(), true)
            .addField("Kullanici", pending.username(), true)
            .addField("IP", pending.ip(), true)
            .addField("Token", pending.token(), false)
            .setTimestamp(Instant.ofEpochMilli(pending.requestedAt()));

        channel.sendMessageEmbeds(embed.build())
            .addComponents(ActionRow.of(
                Button.success(PREFIX + "approve:" + pending.token(), "Onayla"),
                Button.danger(PREFIX + "reject:" + pending.token(), "Reddet")
            ))
            .queue(message -> result.complete(null), result::completeExceptionally);
        return result;
    }

    @Override
    public void onButtonInteraction(@NotNull ButtonInteractionEvent event) {
        String componentId = event.getComponentId();
        if (!componentId.startsWith(PREFIX)) {
            return;
        }
        if (!isAllowed(event.getMember(), event.getUser().getId())) {
            event.reply("Bu onay icin yetkin yok.").setEphemeral(true).queue();
            return;
        }
        String[] parts = componentId.substring(PREFIX.length()).split(":", 2);
        if (parts.length != 2) {
            event.reply("Gecersiz onay verisi.").setEphemeral(true).queue();
            return;
        }
        String action = parts[0];
        String token = parts[1];
        String actor = event.getUser().getId();
        if ("approve".equals(action)) {
            coordinator.approve(token, actor);
            event.reply("Onaylandi.").setEphemeral(true).queue();
            event.getMessage().editMessageComponents().queue();
        } else if ("reject".equals(action)) {
            coordinator.reject(token, actor);
            event.reply("Reddedildi.").setEphemeral(true).queue();
            event.getMessage().editMessageComponents().queue();
        } else {
            event.reply("Bilinmeyen aksiyon.").setEphemeral(true).queue();
        }
    }

    private boolean isAllowed(Member member, String userId) {
        if (config.allowedUserIds().contains(userId)) {
            return true;
        }
        return member != null && member.getRoles().stream()
            .anyMatch(role -> config.allowedRoleIds().contains(role.getId()));
    }

    @Override
    public void close() {
        JDA current = jda;
        if (current != null) {
            current.shutdownNow();
        }
    }
}
