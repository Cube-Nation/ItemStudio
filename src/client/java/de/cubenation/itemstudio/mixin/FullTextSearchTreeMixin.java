package de.cubenation.itemstudio.mixin;

import de.cubenation.itemstudio.SpawnEggs;
import net.minecraft.client.searchtree.FullTextSearchTree;
import net.minecraft.client.searchtree.IdSearchTree;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Creative inventory and recipe book search: vanilla looks at the item ids only when the query has a colon
 * ("minecraft:diamond"), so in a non-English game "diamond" finds nothing. This adds the id matches to the name
 * matches for queries without a colon, a space counting as "_" ("diamond sword" finds diamond_sword).
 */
@Mixin(FullTextSearchTree.class)
public abstract class FullTextSearchTreeMixin<T> extends IdSearchTree<T> {
	private FullTextSearchTreeMixin(Function<T, Stream<Identifier>> ids, List<T> contents) {
		super(ids, contents);
	}

	/** Spawn eggs that are chicken eggs inside: found by the id of what they spawn, not as chicken. */
	@Unique
	private List<T> itemstudio$disguisedEggs = List.of();

	@Inject(method = "<init>", at = @At("RETURN"))
	private void itemstudio$findDisguisedEggs(Function<T, Stream<String>> names, Function<T, Stream<Identifier>> ids, List<T> contents, CallbackInfo ci) {
		itemstudio$disguisedEggs = contents.stream().filter(t -> t instanceof ItemStack s && SpawnEggs.isDisguised(s)).toList();
	}

	@Inject(method = "searchPlainText", at = @At("RETURN"), cancellable = true)
	private void itemstudio$alsoSearchIds(String query, CallbackInfoReturnable<List<T>> cir) {
		if (!de.cubenation.itemstudio.ModConfig.get().enabled || !de.cubenation.itemstudio.ModConfig.get().idSearch) return;
		String path = query.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		if (path.isEmpty()) return;
		List<T> byId = new ArrayList<>(this.identifierSearchTree.searchPath(path));
		if (!itemstudio$disguisedEggs.isEmpty()) {
			byId.removeIf(t -> t instanceof ItemStack s && SpawnEggs.isDisguised(s));
			for (T t : itemstudio$disguisedEggs) {
				if (SpawnEggs.searchPath((ItemStack) t).contains(path)) byId.add(t);
			}
		}
		if (byId.isEmpty()) return;
		Set<T> merged = new LinkedHashSet<>(cir.getReturnValue());
		merged.addAll(byId);
		List<T> out = new ArrayList<>(merged);
		// keep the creative tab's order, as vanilla does for its own merged results
		out.sort(this.additionOrder);
		cir.setReturnValue(out);
	}
}
