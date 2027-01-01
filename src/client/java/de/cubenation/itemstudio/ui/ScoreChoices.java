package de.cubenation.itemstudio.ui;

import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.suggestion.Suggestion;
import de.cubenation.itemstudio.editor.RegistrySearchList.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.scores.Objective;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Objectives and targets to choose from for a scoreboard value. */
final class ScoreChoices {
	/** The last argument of it is an objective, so that the server completes it with the names of all of them. */
	private static final String COMPLETED_COMMAND = "/scoreboard players get @s ";

	private ScoreChoices() {
	}

	/** Whether the server tells this player all objectives, and not only the ones that are displayed somewhere. */
	static boolean knowsAll() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		// the command tree only has the commands the player may use
		return connection != null && connection.getCommands().getRoot().getChild("scoreboard") != null;
	}

	/** Asks the server for the objectives; the answer comes on the client thread, without one after a moment only the displayed ones. */
	static void objectives(Consumer<List<Entry>> then) {
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener connection = mc.getConnection();
		if (!knowsAll()) {
			then.accept(entries(Set.of()));
			return;
		}
		var provider = connection.getSuggestionsProvider();
		var context = new CommandContextBuilder<>(connection.getCommands(), provider, connection.getCommands().getRoot(), 0).build(COMPLETED_COMMAND);
		provider.customSuggestion(context).thenApply(s -> s).orTimeout(2, TimeUnit.SECONDS).whenComplete((suggestions, error) -> mc.execute(() -> {
			Set<String> names = new LinkedHashSet<>();
			if (suggestions != null) for (Suggestion s : suggestions.getList()) names.add(s.getText());
			then.accept(entries(names));
		}));
	}

	private static List<Entry> entries(Set<String> fromServer) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return List.of();
		var scoreboard = mc.level.getScoreboard();
		Set<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		names.addAll(fromServer);
		names.addAll(scoreboard.getObjectiveNames());
		List<Entry> out = new ArrayList<>();
		for (String name : names) {
			Objective objective = scoreboard.getObjective(name);
			if (objective == null) {
				out.add(Entry.of(name, name));
				continue;
			}
			String title = objective.getDisplayName().getString();
			var score = mc.player == null ? null : scoreboard.getPlayerScoreInfo(mc.player, objective);
			out.add(Entry.of(name, (title.equals(name) ? name : name + "  (" + title + ")") + (score != null ? "  —  you: " + score.value() : "")));
		}
		return out;
	}

	/** Selectors with what they mean at the place of the text, then the players that are online. */
	static List<Entry> targets(TextCapabilities caps) {
		List<Entry> out = new ArrayList<>();
		if (caps == TextCapabilities.FULL) {
			out.add(Entry.of("*", "*  —  everyone sees their own value (only in /tellraw and /title)"));
			out.add(Entry.of("@s", "@s  —  who runs the command"));
		} else if (caps == TextCapabilities.BOOK_PAGE) {
			out.add(Entry.of("@s", "@s  —  who opens the book first"));
		}
		out.add(Entry.of("@p", "@p  —  the nearest player"));
		out.add(Entry.of("@r", "@r  —  a random player"));
		out.addAll(players());
		return out;
	}

	static List<Entry> selectors() {
		List<Entry> out = new ArrayList<>(List.of(
			Entry.of("@s", "@s  —  who runs the command or opens the book"), Entry.of("@p", "@p  —  the nearest player"),
			Entry.of("@a", "@a  —  all players"), Entry.of("@r", "@r  —  a random player"),
			Entry.of("@a[distance=..10]", "@a[distance=..10]  —  players within 10 blocks"),
			Entry.of("@n[type=!player]", "@n[type=!player]  —  the nearest entity that is no player"),
			Entry.of("@e[type=villager,distance=..10]", "@e[type=villager,distance=..10]  —  all villagers within 10 blocks")));
		out.addAll(players());
		return out;
	}

	private static List<Entry> players() {
		return Choices.onlinePlayers().stream().map(e -> Entry.of(e.id().split("\\|")[0], e.displayName())).toList();
	}
}
