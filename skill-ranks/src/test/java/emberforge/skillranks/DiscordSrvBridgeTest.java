package emberforge.skillranks;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import github.scarsz.discordsrv.dependencies.jda.api.Permission;
import github.scarsz.discordsrv.dependencies.jda.api.entities.*;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent;
import github.scarsz.discordsrv.dependencies.jda.api.exceptions.ErrorResponseException;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.OptionMapping;
import github.scarsz.discordsrv.dependencies.jda.api.requests.ErrorResponse;
import github.scarsz.discordsrv.dependencies.jda.api.requests.RestAction;
import github.scarsz.discordsrv.dependencies.jda.api.requests.restaction.*;
import github.scarsz.discordsrv.dependencies.jda.api.requests.restaction.interactions.ReplyAction;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Logger;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Discord side against stand-ins for Discord's objects, compiled against the real DiscordSRV jar. */
class DiscordSrvBridgeTest {
    static final String CHANNEL = "123456789012345678";
    @TempDir Path dir;
    Ranks ranks;
    Plugin plugin = mock(Plugin.class);
    TextChannel channel = mock(TextChannel.class);
    Guild guild = mock(Guild.class);
    Member self = mock(Member.class);

    @BeforeEach
    void setUp() {
        ranks = new Ranks(RanksTest.settings("discord: {leaderboard: {channel-id: '" + CHANNEL + "', size: 2}, roles: {enabled: true}}"));
        ranks.join(RanksTest.A, "Some_Player", 0);
        ranks.join(RanksTest.B, "Beta", 0);
        ranks.setPoints(RanksTest.A, 1200, 0);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(plugin.getName()).thenReturn("SkillRanks");
        when(channel.getId()).thenReturn(CHANNEL);
        when(guild.getSelfMember()).thenReturn(self);
        when(self.hasPermission(Permission.MANAGE_ROLES)).thenReturn(true);
        when(self.canInteract(any(Role.class))).thenReturn(true);
    }

    DiscordSrvBridge bridge() {
        return new DiscordSrvBridge(plugin, ranks, dir.resolve("state.yml").toFile()) {
            @Override
            TextChannel channel(String id) {
                return id.equals(CHANNEL) ? channel : null;
            }
        };
    }

    @Test
    void boardIsPostedOnceThenEditedOnlyWhenChanged() {
        MessageAction send = mock(MessageAction.class);
        MessageAction edit = mock(MessageAction.class);
        Message message = mock(Message.class);
        when(message.getId()).thenReturn("42");
        when(send.complete()).thenReturn(message);
        when(channel.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(send);
        when(channel.editMessageEmbedsById(anyString(), any(MessageEmbed.class))).thenReturn(edit);

        DiscordSrvBridge b = bridge();
        b.updateBoard();
        b.updateBoard();
        verify(channel, times(1)).sendMessageEmbeds(any(MessageEmbed.class));
        verify(channel, never()).editMessageEmbedsById(anyString(), any(MessageEmbed.class));
        ranks.otherDeath(RanksTest.B, "Beta", 0); // not shown on the board
        b.updateBoard();
        verify(edit, never()).complete();
        ranks.setPoints(RanksTest.B, 90, 0);
        b.updateBoard();
        verify(channel).editMessageEmbedsById(eq("42"), any(MessageEmbed.class));

        bridge().updateBoard(); // after a restart the same message is edited
        verify(edit, times(2)).complete();
        verify(channel, times(1)).sendMessageEmbeds(any(MessageEmbed.class));

        ErrorResponseException gone = mock(ErrorResponseException.class);
        when(gone.getErrorResponse()).thenReturn(ErrorResponse.UNKNOWN_MESSAGE);
        when(edit.complete()).thenThrow(gone);
        bridge().updateBoard(); // someone deleted it
        verify(channel, times(2)).sendMessageEmbeds(any(MessageEmbed.class));
    }

    @Test
    void boardAndCardText() {
        assertEquals("**#1** `Some_Player` **S** · 1200 points · 0 kills, 0 deaths\n**#2** `Beta` **F** · 0 points · 0 kills, 0 deaths\n",
                bridge().boardText());
        MessageEmbed card = bridge().card(ranks.get(RanksTest.B));
        assertTrue(card.getDescription().contains("**F tier**, 0 points, #2"), card.getDescription());
        assertTrue(card.getDescription().endsWith("75 more points to E tier"));
        assertEquals("Some\\_Player", bridge().card(ranks.get(RanksTest.A)).getTitle());
    }

    @Test
    void statsCommand() {
        assertEquals("stats", bridge().getSlashCommands().iterator().next().getCommandData().getName());
        SlashCommandEvent event = mock(SlashCommandEvent.class);
        OptionMapping option = mock(OptionMapping.class);
        ReplyAction reply = mock(ReplyAction.class);
        when(event.getOption("player")).thenReturn(option);
        when(event.reply(anyString())).thenReturn(reply);
        when(event.replyEmbeds(any(MessageEmbed.class))).thenReturn(reply);
        when(reply.setEphemeral(true)).thenReturn(reply);
        when(option.getAsString()).thenReturn("some_player", "nobody");
        bridge().onStats(event);
        verify(event).replyEmbeds(any(MessageEmbed.class));
        bridge().onStats(event);
        verify(event).reply(contains("No rank found"));
        verify(reply, times(2)).queue();
    }

    Role role(String id) {
        Role r = mock(Role.class);
        when(r.getId()).thenReturn(id);
        when(r.getName()).thenReturn(id);
        return r;
    }

    @Test
    void missingRolesAreCreatedWithoutPermissionsAndRemembered() {
        when(guild.getRolesByName(anyString(), eq(false))).thenReturn(List.of());
        List<String> made = new ArrayList<>();
        when(guild.createRole()).thenAnswer(i -> {
            RoleAction action = mock(RoleAction.class);
            when(action.setName(anyString())).thenAnswer(n -> {
                made.add(n.getArgument(0));
                Role r = role("id-" + n.getArgument(0));
                when(action.complete()).thenReturn(r);
                when(guild.getRoleById(r.getId())).thenReturn(r);
                return action;
            });
            when(action.setColor(any(Integer.class))).thenReturn(action);
            when(action.setPermissions(0L)).thenReturn(action);
            return action;
        });
        assertEquals(7, bridge().tierRoles(guild).size());
        assertEquals(List.of("S Tier", "A Tier", "B Tier", "C Tier", "D Tier", "E Tier", "F Tier"), made);
        assertEquals(7, bridge().tierRoles(guild).size());
        assertEquals(7, made.size(), "a restart must not create them again");
    }

    @Test
    void adminRolesAndMissingPermissionAreRefused() {
        Role admin = role("9");
        when(admin.hasPermission(Permission.ADMINISTRATOR)).thenReturn(true);
        when(guild.getRolesByName(anyString(), eq(false))).thenReturn(List.of(admin));
        assertNull(bridge().tierRoles(guild));
        when(self.hasPermission(Permission.MANAGE_ROLES)).thenReturn(false);
        assertNull(bridge().tierRoles(guild));
    }

    @Test
    @SuppressWarnings("unchecked")
    void memberGetsOneTierRoleAndKeepsOtherRoles() {
        Map<Tier, Role> roles = new EnumMap<>(Tier.class);
        for (Tier t : Tier.values()) {
            roles.put(t, role(t.name()));
        }
        Role vip = role("vip");
        Member member = mock(Member.class);
        RestAction<Member> find = mock(RestAction.class);
        AuditableRestAction<Void> change = mock(AuditableRestAction.class);
        when(guild.retrieveMemberById("7")).thenReturn(find);
        when(find.complete()).thenReturn(member);
        when(guild.modifyMemberRoles(any(Member.class), anyCollection(), anyCollection())).thenReturn(change);
        when(member.getRoles()).thenReturn(List.of(vip, roles.get(Tier.F)));
        bridge().apply(guild, "7", Tier.E, roles);
        verify(guild).modifyMemberRoles(member, List.of(roles.get(Tier.E)), List.of(roles.get(Tier.F)));
        bridge().apply(guild, "7", Tier.F, roles); // already right: no request
        verify(change, times(1)).complete();
        bridge().apply(guild, "7", null, roles); // unlinked
        verify(guild).modifyMemberRoles(member, List.of(), List.of(roles.get(Tier.F)));
    }
}
