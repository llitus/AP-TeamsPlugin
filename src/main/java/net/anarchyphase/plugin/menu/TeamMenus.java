package net.anarchyphase.plugin.menu;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.anarchyphase.plugin.TeamActions;
import net.anarchyphase.plugin.TeamActions.Outcome;
import net.anarchyphase.plugin.team.Team;
import net.anarchyphase.plugin.team.TeamColor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

@SuppressWarnings("UnstableApiUsage")
public final class TeamMenus {

    private static final int PLAYERS_PER_PAGE = 20;
    private static final int BUTTON_WIDTH = 150;
    private static final int BODY_WIDTH = 300;
    private static final ClickCallback.Options CALLBACK_OPTIONS = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(10))
            .build();

    private final Plugin plugin;
    private final TeamActions actions;

    public TeamMenus(Plugin plugin, TeamActions actions) {
        this.plugin = plugin;
        this.actions = actions;
    }

    public void openMain(Player player, Component notice) {
        Team team = actions.teams().teamOf(player.getUniqueId());
        List<DialogBody> body = new ArrayList<>();
        addNotice(body, notice);
        List<ActionButton> buttons = new ArrayList<>();

        if (team == null) {
            body.add(text(Component.text("You are currently in no team. Create your own team, or ask to be invited.")));
            buttons.add(button("Create team", "Pick your team color", p -> openCreate(p, TeamColor.AQUA.id(), null)));
        } else {
            body.add(text(Component.text("Team color: ")
                    .append(Component.text(team.color().displayName(), team.color().textColor()).decorate(TextDecoration.BOLD))
                    .append(Component.text("   Owner: " + TeamActions.nameOf(team.owner()), NamedTextColor.GRAY))));
            body.add(text(Component.text("Only your teammates see your name in this color.", NamedTextColor.GRAY)));
            String remaining = actions.remainingTime(team);
            if (remaining != null) {
                body.add(text(Component.text("Team expires in " + remaining, NamedTextColor.YELLOW)));
            }
            body.add(text(memberList(team)));

            boolean owner = team.isOwner(player.getUniqueId());
            if (owner) {
                buttons.add(button("Invite players", "Search online players and invite them", p -> openInvite(p, "", 0, null)));
                buttons.add(button("Invite claim members /gehtnicht", "Invite everyone in your claim (coming soon)",
                        p -> openMain(p, actions.inviteClaim(p).message())));
                buttons.add(button("Invite last team", "Invite everyone from your previous team",
                        p -> openMain(p, actions.inviteLastTeam(p).message())));
                buttons.add(button("Manage members", "Remove members or hand over the team", p -> openMembers(p, null)));
                buttons.add(button("Change color", "Pick a different team color",
                        p -> openEdit(p, team.color().id(), null)));
            }
            boolean chatOn = actions.isTeamChatToggled(player.getUniqueId());
            buttons.add(button("Team chat: " + (chatOn ? "ON" : "OFF"), "When on, your chat messages only go to your team",
                    p -> openMain(p, actions.toggleTeamChat(p).message())));
            if (owner) {
                buttons.add(button("Delete team", "Delete the team for everyone", p -> confirm(p,
                        "Delete team?", Component.text("This removes the team for all members. This cannot be undone."),
                        "Delete", q -> {
                            Outcome outcome = actions.disband(q);
                            openMain(q, outcome.message());
                        }, q -> openMain(q, null))));
            } else {
                buttons.add(button("Leave team", "Leave this team", p -> confirm(p,
                        "Leave team?", Component.text("youre sure? ").append(TeamActions.label(team)).append(Component.text("?")),
                        "Leave", q -> openMain(q, actions.leave(q).message()), q -> openMain(q, null))));
            }
        }
        show(player, Component.text("Team"), body, List.of(), buttons, closeButton(), 2);
    }

    private Component memberList(Team team) {
        var builder = Component.text()
                .append(Component.text("Members (" + team.size() + "/" + actions.teams().settings().maxMembers() + "):", NamedTextColor.WHITE));
        for (UUID member : team.members()) {
            boolean online = Bukkit.getPlayer(member) != null;
            builder.append(Component.newline())
                    .append(Component.text(online ? "● " : "○ ", online ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY))
                    .append(Component.text(TeamActions.nameOf(member), online ? NamedTextColor.WHITE : NamedTextColor.GRAY))
                    .append(team.isOwner(member) ? Component.text("  (owner)", NamedTextColor.GOLD) : Component.empty());
        }
        return builder.build();
    }

    public void openCreate(Player player, String colorId, Component notice) {
        openColorForm(player, "Create team", "Create", colorId, notice, (p, c) -> {
            Outcome outcome = actions.create(p, c);
            if (outcome.ok()) openMain(p, outcome.message());
            else openCreate(p, c, outcome.message());
        });
    }

    private void openEdit(Player player, String colorId, Component notice) {
        openColorForm(player, "Change color", "Save", colorId, notice, (p, c) -> {
            Outcome outcome = actions.recolor(p, c);
            if (outcome.ok()) openMain(p, outcome.message());
            else openEdit(p, c, outcome.message());
        });
    }

    private interface FormSubmit {
        void submit(Player player, String colorId);
    }

    private void openColorForm(Player player, String title, String submitLabel, String colorId,
                               Component notice, FormSubmit submit) {
        List<DialogBody> body = new ArrayList<>();
        addNotice(body, notice);
        body.add(text(Component.text("Your teammates will see each other's names in this color. Everyone else sees you normally.",
                NamedTextColor.GRAY)));

        List<SingleOptionDialogInput.OptionEntry> colors = new ArrayList<>();
        for (TeamColor color : TeamColor.values()) {
            colors.add(SingleOptionDialogInput.OptionEntry.create(color.id(),
                    Component.text(color.displayName(), color.textColor()), color.id().equals(colorId)));
        }
        List<DialogInput> inputs = List.of(
                DialogInput.singleOption("color", Component.text("Color"), colors).width(200).build());

        ActionButton submitButton = button(submitLabel, null, (p, view) -> submit.submit(p, view.getText("color")));
        show(player, Component.text(title), body, inputs, List.of(submitButton), backButton(), 1);
    }

    public void openInvite(Player player, String query, int page, Component notice) {
        Team team = actions.teams().teamOf(player.getUniqueId());
        if (team == null) {
            openMain(player, null);
            return;
        }
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Player> candidates = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.equals(player) || !player.canSee(online) || team.isMember(online.getUniqueId())) continue;
            if (!needle.isEmpty() && !online.getName().toLowerCase(Locale.ROOT).contains(needle)) continue;
            candidates.add(online);
        }
        candidates.sort(Comparator.comparing(p -> p.getName().toLowerCase(Locale.ROOT)));

        int pages = Math.max(1, (candidates.size() + PLAYERS_PER_PAGE - 1) / PLAYERS_PER_PAGE);
        int current = Math.clamp(page, 0, pages - 1);
        List<Player> shown = candidates.subList(current * PLAYERS_PER_PAGE,
                Math.min(candidates.size(), (current + 1) * PLAYERS_PER_PAGE));

        List<DialogBody> body = new ArrayList<>();
        addNotice(body, notice);
        body.add(text(Component.text(candidates.isEmpty()
                ? (needle.isEmpty() ? "keiner da ):" : "No online player matches \"" + query.trim() + "\".")
                : "Click a player to invite them. Page " + (current + 1) + "/" + pages + " (" + candidates.size() + " players)",
                NamedTextColor.GRAY)));

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(button("Search", "Filter the list by the name above", (p, view) -> openInvite(p, view.getText("search"), 0, null)));
        buttons.add(button("Clear search", "Show all online players", p -> openInvite(p, "", 0, null)));
        for (Player target : shown) {
            UUID targetId = target.getUniqueId();
            Team other = actions.teams().teamOf(targetId);
            boolean invited = actions.invites().has(targetId, team);
            Component label = Component.text(target.getName() + (invited ? " ✔" : ""), invited ? NamedTextColor.GRAY : NamedTextColor.WHITE);
            Component tooltip = invited ? Component.text("Already invited")
                    : other != null ? Component.text("Already a in team")
                    : Component.text("Invite " + target.getName());
            buttons.add(ActionButton.builder(label).tooltip(tooltip).width(BUTTON_WIDTH)
                    .action(callback(player, (p, view) -> {
                        Outcome outcome = actions.invite(p, Bukkit.getPlayer(targetId));
                        openInvite(p, query, current, outcome.message());
                    })).build());
        }
        if (current > 0) buttons.add(button("◀ Previous page", null, p -> openInvite(p, query, current - 1, null)));
        if (current < pages - 1) buttons.add(button("Next page ▶", null, p -> openInvite(p, query, current + 1, null)));

        List<DialogInput> inputs = List.of(DialogInput.text("search", Component.text("Search player"))
                .initial(query == null ? "" : query).maxLength(16).width(200).build());
        show(player, Component.text("Invite players"), body, inputs, buttons, backButton(), 2);
    }

    private void openMembers(Player player, Component notice) {
        Team team = actions.teams().teamOf(player.getUniqueId());
        if (team == null || !team.isOwner(player.getUniqueId())) {
            openMain(player, null);
            return;
        }
        List<DialogBody> body = new ArrayList<>();
        addNotice(body, notice);
        List<ActionButton> buttons = new ArrayList<>();
        for (UUID member : team.members()) {
            if (member.equals(player.getUniqueId())) continue;
            String name = TeamActions.nameOf(member);
            buttons.add(button(name, "Manage " + name, p -> openMemberActions(p, member)));
        }
        if (buttons.isEmpty()) {
            body.add(text(Component.text("Your team has no other members yet.", NamedTextColor.GRAY)));
            buttons.add(button("Invite players", null, p -> openInvite(p, "", 0, null)));
        } else {
            body.add(text(Component.text("Pick a member.", NamedTextColor.GRAY)));
        }
        show(player, Component.text("Manage members"), body, List.of(), buttons, backButton(), 2);
    }

    private void openMemberActions(Player player, UUID member) {
        String name = TeamActions.nameOf(member);
        List<ActionButton> buttons = List.of(
                button("Remove from team", "Kick " + name, p -> openMembers(p, actions.kick(p, member).message())),
                button("Make owner", "Hand the team over to " + name, p -> confirm(p, "Transfer ownership?",
                        Component.text(name + " becomes owner and you become normal member."),
                        "Transfer", q -> openMain(q, actions.transfer(q, member).message()), q -> openMemberActions(q, member))));
        show(player, Component.text(name), List.of(text(Component.text("What do you want to do with " + name + "?"))),
                List.of(), buttons, ActionButton.builder(Component.text("Back")).width(BUTTON_WIDTH)
                        .action(callback(player, (p, view) -> openMembers(p, null))).build(), 2);
    }

    private void confirm(Player player, String title, Component message, String yesLabel,
                         Consumer<Player> onYes, Consumer<Player> onNo) {
        ActionButton yes = ActionButton.builder(Component.text(yesLabel, NamedTextColor.RED)).width(BUTTON_WIDTH)
                .action(callback(player, (p, view) -> onYes.accept(p))).build();
        ActionButton no = ActionButton.builder(Component.text("Cancel")).width(BUTTON_WIDTH)
                .action(callback(player, (p, view) -> onNo.accept(p))).build();
        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text(title)).canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(text(message))).build())
                .type(DialogType.confirmation(yes, no)));
        player.showDialog(dialog);
    }

    private void show(Player player, Component title, List<DialogBody> body, List<DialogInput> inputs,
                      List<ActionButton> buttons, ActionButton exit, int columns) {
        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(title)
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(body)
                        .inputs(inputs)
                        .build())
                .type(DialogType.multiAction(buttons).exitAction(exit).columns(columns).build()));
        player.showDialog(dialog);
    }

    private interface Click {
        void run(Player player, DialogResponseView view);
    }

    private ActionButton button(String label, String tooltip, Consumer<Player> onClick) {
        return button(label, tooltip, (p, view) -> onClick.accept(p));
    }

    private ActionButton button(String label, String tooltip, Click onClick) {
        return new ButtonSpec(label, tooltip, onClick).build(this);
    }

    private record ButtonSpec(String label, String tooltip, Click onClick) {
        ActionButton build(TeamMenus menus) {
            var builder = ActionButton.builder(Component.text(label)).width(BUTTON_WIDTH)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) menus.runFor(p, () -> onClick.run(p, view));
                    }, CALLBACK_OPTIONS));
            if (tooltip != null) builder.tooltip(Component.text(tooltip));
            return builder.build();
        }
    }

    private DialogAction callback(Player owner, Click onClick) {
        return DialogAction.customClick((view, audience) -> {
            Player p = audience instanceof Player clicked ? clicked : owner;
            runFor(p, () -> onClick.run(p, view));
        }, CALLBACK_OPTIONS);
    }

    private void runFor(Player player, Runnable task) {
        player.getScheduler().run(plugin, t -> task.run(), null);
    }

    private ActionButton closeButton() {
        return ActionButton.builder(Component.text("Close")).width(BUTTON_WIDTH).build();
    }

    private ActionButton backButton() {
        return new ButtonSpec("Back", null, (p, view) -> openMain(p, null)).build(this);
    }

    private static DialogBody text(Component component) {
        return DialogBody.plainMessage(component, BODY_WIDTH);
    }

    private static void addNotice(List<DialogBody> body, Component notice) {
        if (notice != null && !notice.equals(Component.empty())) body.add(text(notice));
    }
}
